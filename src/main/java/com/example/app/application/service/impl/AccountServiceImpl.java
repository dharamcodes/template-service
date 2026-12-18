package com.example.app.application.service.impl;

import com.example.app.application.service.AccountService;
import com.example.app.application.service.mapper.AccountServiceMapper;
import com.example.app.common.mapper.MapperFactory;
import com.example.app.common.mapper.MapperType;
import com.example.app.exception.AppException;
import com.example.app.exception.ServerException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.security.helper.IdentityPolicyValidator;
import com.example.app.security.model.entity.AccountEntity;
import com.example.app.security.model.entity.IdentityEntity;
import com.example.app.security.model.request.AccountRequest;
import com.example.app.security.model.response.AccountResponse;
import com.example.app.security.repository.AccountRepository;
import com.example.app.security.repository.IdentityRepository;
import com.mongodb.client.result.UpdateResult;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountServiceImpl implements AccountService {

    private final AccountRepository accountRepository;
    private final IdentityRepository identityRepository;
    private final MongoTemplate mongoTemplate;
    private final MapperFactory<AccountServiceMapper> mapperFactory;

    @Override
    public AccountResponse createAccount(AccountRequest accountRequest, String username) {
        if (identityRepository.findByUserName(username) == null) {
            log.warn(
                    "Authenticated user '{}' not found while creating account",
                    IdentityContextUtils.sanitizeForLog(username));
            throw new AppException(ErrorType.USER_NOT_FOUND);
        }

        String normalizedEmail = IdentityPolicyValidator.normalizeEmail(accountRequest.email());
        if (normalizedEmail != null && accountRepository.findByEmailAndIsActive(normalizedEmail, true) != null) {
            log.warn(
                    "Account creation rejected: duplicate active email for user '{}'",
                    IdentityContextUtils.sanitizeForLog(username));
            throw new AppException(ErrorType.DATA_EXISTS);
        }

        // Identifier and isActive are always server-assigned (ignored by mapper) to prevent mass assignment
        AccountServiceMapper mapper = accountMapper();
        AccountEntity toSave = mapper.requestToEntity(accountRequest);
        if (normalizedEmail != null) {
            toSave.setEmail(normalizedEmail);
        }
        toSave.setIsActive(Boolean.TRUE);

        AccountEntity savedAccount = saveHandlingDuplicate(toSave);
        linkIdentifierAtomicallyOrCompensate(username, savedAccount);
        log.info(
                "Created account with identifier '{}'",
                IdentityContextUtils.sanitizeForLog(savedAccount.getIdentifier()));
        return mapper.entityToResponse(savedAccount);
    }

    @Override
    public AccountResponse getAccount(String identifier, String username) {
        requireNonBlankIdentifier(identifier);
        return accountMapper().entityToResponse(findOwnedAccountOrThrow(identifier, username));
    }

    @Override
    public AccountResponse updateAccountDetails(String identifier, AccountRequest accountRequest, String username) {
        requireNonBlankIdentifier(identifier);
        AccountEntity entity = findOwnedAccountOrThrow(identifier, username);
        boolean isAdmin = IdentityContextUtils.isAdminOrSuperUser();

        enforceActiveUpdateGuard(entity, accountRequest.isActive(), isAdmin);
        String normalizedEmail = validateAndResolveUpdatedEmail(identifier, entity, accountRequest.email());

        AccountServiceMapper mapper = accountMapper();
        mapper.merge(accountRequest, entity);
        if (normalizedEmail != null) {
            entity.setEmail(normalizedEmail);
        }
        return mapper.entityToResponse(saveHandlingDuplicate(entity));
    }

    @Override
    public void deactivateAccount(String identifier, String username) {
        requireNonBlankIdentifier(identifier);
        AccountEntity entity = findOwnedAccountOrThrow(identifier, username);
        entity.setIsActive(false);
        accountRepository.save(entity);
    }

    private void enforceActiveUpdateGuard(AccountEntity entity, Boolean requestedActive, boolean isAdmin) {
        if (!Boolean.TRUE.equals(entity.getIsActive()) && !isAdmin) {
            throw new AppException(ErrorType.ACCESS_DENIED);
        }
        if (requestedActive != null && !requestedActive.equals(entity.getIsActive())) {
            if (!isAdmin) {
                throw new AppException(ErrorType.ACCESS_DENIED);
            }
            entity.setIsActive(requestedActive);
        }
    }

    private String validateAndResolveUpdatedEmail(String identifier, AccountEntity entity, String rawEmail) {
        String normalizedEmail = IdentityPolicyValidator.normalizeEmail(rawEmail);
        String currentEmail = IdentityPolicyValidator.normalizeEmail(entity.getEmail());
        if (normalizedEmail != null && !normalizedEmail.equals(currentEmail)) {
            AccountEntity conflict = accountRepository.findByEmailAndIsActive(normalizedEmail, true);
            if (conflict != null && !Objects.equals(conflict.getIdentifier(), identifier)) {
                throw new AppException(ErrorType.DATA_EXISTS);
            }
        }
        return normalizedEmail;
    }

    private void linkIdentifierAtomicallyOrCompensate(String username, AccountEntity accountEntity) {
        try {
            Query query = Query.query(Criteria.where("userName").is(username));
            Update update = new Update().addToSet("identifiers", accountEntity.getIdentifier());
            UpdateResult result = mongoTemplate.updateFirst(query, update, IdentityEntity.class);
            if (result.getMatchedCount() == 0) {
                compensateOrphanAccount(accountEntity);
                throw new AppException(ErrorType.USER_NOT_FOUND);
            }
        } catch (AppException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            compensateOrphanAccount(accountEntity);
            throw new ServerException(ErrorType.INTERNAL_ERROR, ex);
        }
    }

    private void compensateOrphanAccount(AccountEntity accountEntity) {
        try {
            accountRepository.delete(accountEntity);
        } catch (RuntimeException cleanupEx) {
            log.error(
                    "Failed to roll back orphan account '{}'",
                    IdentityContextUtils.sanitizeForLog(accountEntity.getIdentifier()),
                    cleanupEx);
        }
    }

    /**
     * Enforces ownership before revealing existence so non-admin callers receive a uniform {@code 404 DATA_NOT_FOUND}
     * for both missing and unowned account identifiers.
     */
    private AccountEntity findOwnedAccountOrThrow(String identifier, String username) {
        if (!IdentityContextUtils.isAdminOrSuperUser()) {
            IdentityEntity authDetails = identityRepository.findByUserName(username);
            if (authDetails == null || !authDetails.getIdentifiers().contains(identifier)) {
                log.warn(
                        "Account not found or unowned for user '{}' on identifier '{}'",
                        IdentityContextUtils.sanitizeForLog(username),
                        IdentityContextUtils.sanitizeForLog(identifier));
                throw new AppException(ErrorType.DATA_NOT_FOUND);
            }
        }
        AccountEntity accountEntity = accountRepository.findByIdentifier(identifier);
        if (accountEntity == null) {
            log.warn("Account not found for identifier '{}'", IdentityContextUtils.sanitizeForLog(identifier));
            throw new AppException(ErrorType.DATA_NOT_FOUND);
        }
        return accountEntity;
    }

    private AccountEntity saveHandlingDuplicate(AccountEntity entity) {
        try {
            return accountRepository.save(entity);
        } catch (DuplicateKeyException ex) {
            log.warn("Duplicate account constraint conflict");
            throw new AppException(ErrorType.DATA_EXISTS, ex);
        }
    }

    private static void requireNonBlankIdentifier(String identifier) {
        if (!StringUtils.hasText(identifier)) {
            log.warn("Account operation rejected: blank identifier");
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
    }

    private AccountServiceMapper accountMapper() {
        return mapperFactory.getMapper(MapperType.ACCOUNT_MAPPER);
    }
}
