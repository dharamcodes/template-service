package com.example.app.application.service.impl;

import com.example.app.application.service.IdentityService;
import com.example.app.application.service.mapper.IdentityServiceMapper;
import com.example.app.common.cache.CacheSpec;
import com.example.app.common.mapper.MapperFactory;
import com.example.app.common.mapper.MapperType;
import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.security.helper.IdentityEmailHelper;
import com.example.app.security.helper.IdentityPolicyValidator;
import com.example.app.security.helper.JwtTokenHelper;
import com.example.app.security.helper.RoleAuthorizationPolicy;
import com.example.app.security.model.entity.AccountEntity;
import com.example.app.security.model.entity.IdentityEntity;
import com.example.app.security.model.entity.PasswordResetTokenEntity;
import com.example.app.security.model.request.IdentityRequest;
import com.example.app.security.model.request.LoginRequest;
import com.example.app.security.model.request.PasswordRequest;
import com.example.app.security.model.request.UpdateIdentityRequest;
import com.example.app.security.model.response.IdentityResponse;
import com.example.app.security.model.response.LoginResponse;
import com.example.app.security.repository.IdentityRepository;
import com.example.app.security.repository.PasswordResetTokenRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Slf4j
@Service
@RequiredArgsConstructor
public class IdentityServiceImpl implements IdentityService {

    private static final String TIMING_EQUALIZER_HASH = "$2a$12$abcdefghijklmnopqrstuuABCDEFGHIJKLMNOPQRSTUVWXYZ01234";

    private final AuthenticationManager authenticationManager;
    private final PasswordEncoder passwordEncoder;
    private final IdentityRepository identityRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final MongoTemplate mongoTemplate;
    private final MapperFactory<IdentityServiceMapper> mapperFactory;

    @Override
    public LoginResponse login(LoginRequest loginRequest) {
        String normalizedUserName = IdentityPolicyValidator.normalizeUserName(loginRequest.userName());
        if (!StringUtils.hasText(normalizedUserName)
                || IdentityPolicyValidator.exceedsBcryptLimit(loginRequest.password())) {
            throw new AppException(ErrorType.INVALID_CREDENTIALS);
        }
        authenticateCredentials(normalizedUserName, loginRequest.password());

        IdentityEntity userDetails = identityRepository.findByUserName(normalizedUserName);
        if (userDetails == null || userDetails.getRole() == null) {
            throw new AppException(ErrorType.INVALID_CREDENTIALS);
        }
        String token =
                JwtTokenHelper.generateAccessToken(
                        userDetails.getUserName(), userDetails.getRole(), userDetails.currentTokenVersion());
        return LoginResponse.builder().userName(userDetails.getUserName()).token(token).build();
    }

    @Override
    public IdentityResponse signup(IdentityRequest identityRequest) {
        RoleType requestedRole = identityRequest.role();
        boolean callerIsAdmin = IdentityContextUtils.isAdminOrSuperUser();
        if (requestedRole != null
                && requestedRole != RoleType.APP_USER
                && (!callerIsAdmin || !RoleAuthorizationPolicy.canAssignRole(requestedRole))) {
            log.warn(
                    "Blocked unauthorized privileged signup attempt for role '{}'",
                    IdentityContextUtils.sanitizeForLog(requestedRole.name()));
            throw new AppException(ErrorType.ACCESS_DENIED);
        }
        RoleType effectiveRole = callerIsAdmin && requestedRole != null ? requestedRole : RoleType.APP_USER;
        boolean allowCustomActive = callerIsAdmin && identityRequest.isActive() != null;
        return createUser(identityRequest, effectiveRole, allowCustomActive, false);
    }

    @Override
    public IdentityResponse bootstrapSuperUser(IdentityRequest identityRequest) {
        return createUser(identityRequest, RoleType.SUPER_USER, false, true);
    }

    @Override
    @CacheEvict(cacheNames = CacheSpec.Names.USER_DETAILS, key = "#identityRequest?.userName()?.trim() ?: ''")
    public boolean syncBootstrapSuperUser(IdentityRequest identityRequest) {
        String resolvedUserName = IdentityPolicyValidator.normalizeUserName(identityRequest.userName());
        IdentityPolicyValidator.validateUserName(resolvedUserName, true);
        IdentityPolicyValidator.validatePasswordPolicy(identityRequest.password());

        IdentityEntity existing = identityRepository.findByUserName(resolvedUserName);
        if (existing == null) {
            createUser(identityRequest, RoleType.SUPER_USER, false, true);
            return true;
        }
        if (existing.getRole() != RoleType.SUPER_USER) {
            log.warn(
                    "Skipped dev super-user password sync for '{}' because existing role is {}",
                    IdentityContextUtils.sanitizeForLog(resolvedUserName),
                    existing.getRole());
            return false;
        }
        boolean passwordMismatch = !passwordEncoder.matches(identityRequest.password(), existing.getPassword());
        boolean reactivate = !Boolean.TRUE.equals(existing.getIsActive());
        if (!passwordMismatch && !reactivate) {
            return false;
        }
        if (passwordMismatch) {
            existing.setPassword(passwordEncoder.encode(identityRequest.password()));
            existing.setTokenVersion(existing.currentTokenVersion() + 1L);
        }
        if (reactivate) {
            existing.setIsActive(true);
        }
        identityRepository.save(existing);
        return true;
    }

    @Override
    public IdentityResponse getByUserName(String userName) {
        String normalizedUserName = IdentityPolicyValidator.normalizeUserName(userName);
        IdentityContextUtils.requireSelfOrAdmin(normalizedUserName);
        IdentityEntity userDetails = identityRepository.findByUserName(normalizedUserName);
        if (userDetails == null) {
            log.warn("User does not exist for userName '{}'", IdentityContextUtils.sanitizeForLog(normalizedUserName));
            throw new AppException(ErrorType.DATA_NOT_FOUND);
        }
        return authMapper().entityToResponse(userDetails);
    }

    @Override
    @CacheEvict(cacheNames = CacheSpec.Names.USER_DETAILS, key = "#userName.trim()")
    public IdentityResponse updateAuthenticationDetails(String userName, UpdateIdentityRequest request) {
        String normalizedUserName = IdentityPolicyValidator.normalizeUserName(userName);
        String callerUsername = IdentityContextUtils.requireAuthenticatedUsername();
        IdentityContextUtils.requireSelfOrAdmin(normalizedUserName);

        IdentityEntity entity = findUserOrThrow(normalizedUserName, ErrorType.USER_NOT_FOUND);
        boolean isSelf = callerUsername.equals(normalizedUserName);
        boolean isAdmin = IdentityContextUtils.isAdminOrSuperUser();
        if (!isSelf) {
            RoleAuthorizationPolicy.requireCanManageTarget(entity.getRole());
        }

        boolean roleChanged = applyRoleChange(entity, request.role(), isSelf, isAdmin);
        boolean activeChanged = applyActiveStatusChange(entity, request.isActive(), isAdmin);
        boolean passwordChanged = applyCredentialUpdates(entity, request, isSelf, isAdmin);

        if (roleChanged || activeChanged || passwordChanged) {
            entity.setTokenVersion(entity.currentTokenVersion() + 1L);
        }

        log.info(
                "Updated authentication details for userName '{}'",
                IdentityContextUtils.sanitizeForLog(normalizedUserName));
        return authMapper().entityToResponse(identityRepository.save(entity));
    }

    @Override
    @CacheEvict(cacheNames = CacheSpec.Names.USER_DETAILS, key = "#passwordRequest.userName().trim()")
    public void changePassword(PasswordRequest passwordRequest) {
        String normalizedUserName = IdentityPolicyValidator.normalizeUserName(passwordRequest.userName());
        String callerUsername = IdentityContextUtils.requireAuthenticatedUsername();
        boolean isResetFlow = IdentityContextUtils.isPasswordResetAuthentication();

        authorizePasswordChange(normalizedUserName, callerUsername, isResetFlow);
        if (!Objects.equals(passwordRequest.password(), passwordRequest.confirmPassword())) {
            throw new AppException(ErrorType.PASSWORD_MISMATCH);
        }
        IdentityPolicyValidator.validatePasswordPolicy(passwordRequest.password());

        IdentityEntity authDetails = findUserOrThrow(normalizedUserName, ErrorType.USER_NOT_FOUND);
        if (!Boolean.TRUE.equals(authDetails.getIsActive())) {
            log.warn("User is not active for userName '{}'", IdentityContextUtils.sanitizeForLog(normalizedUserName));
            throw new AppException(ErrorType.USER_NOT_ACTIVE);
        }

        verifyPasswordChangeProof(passwordRequest, authDetails, normalizedUserName, callerUsername, isResetFlow);
        authDetails.setPassword(passwordEncoder.encode(passwordRequest.password()));
        authDetails.setTokenVersion(authDetails.currentTokenVersion() + 1L);
        identityRepository.save(authDetails);
    }

    @Override
    @CacheEvict(cacheNames = CacheSpec.Names.USER_DETAILS, key = "#userName.trim()")
    public void deactivateAuthentication(String userName) {
        String normalizedUserName = IdentityPolicyValidator.normalizeUserName(userName);
        String callerUsername = IdentityContextUtils.requireAuthenticatedUsername();
        IdentityContextUtils.requireSelfOrAdmin(normalizedUserName);

        IdentityEntity entity = findUserOrThrow(normalizedUserName, ErrorType.DATA_NOT_FOUND);
        if (!callerUsername.equals(normalizedUserName)) {
            RoleAuthorizationPolicy.requireCanManageTarget(entity.getRole());
        }
        RoleAuthorizationPolicy.ensureNotLastActiveSuperUser(entity, this::countActiveSuperUsers);

        entity.setIsActive(false);
        entity.setTokenVersion(entity.currentTokenVersion() + 1L);
        identityRepository.save(entity);
        cascadeDeactivateOwnedAccounts(entity);
    }

    @Override
    public void resetPassword(String userName) {
        String normalizedUserName = IdentityPolicyValidator.normalizeUserName(userName);
        if (!StringUtils.hasText(normalizedUserName)) {
            return;
        }
        IdentityEntity userDetails = identityRepository.findByUserName(normalizedUserName);
        // Return uniformly (202 Accepted) for unknown or inactive accounts to prevent username enumeration
        if (userDetails == null || !Boolean.TRUE.equals(userDetails.getIsActive())) {
            log.debug(
                    "Password reset requested for absent or inactive user '{}'",
                    IdentityContextUtils.sanitizeForLog(normalizedUserName));
            return;
        }
        String jti = UUID.randomUUID().toString();
        Instant now = Instant.now();
        passwordResetTokenRepository.save(
                PasswordResetTokenEntity.builder()
                        .userName(normalizedUserName)
                        .tokenHash(IdentityPolicyValidator.sha256Hex(jti))
                        .createdAt(now)
                        .expiresAt(now.plus(JwtTokenHelper.getResetPasswordExpiryMinutes(), ChronoUnit.MINUTES))
                        .used(false)
                        .build());

        String token = JwtTokenHelper.generateResetPasswordToken(normalizedUserName, jti);
        IdentityEmailHelper.sendPasswordResetEmail(userDetails.getEmail(), token);
    }

    private void authenticateCredentials(String normalizedUserName, String rawPassword) {
        String safeUsername = IdentityContextUtils.sanitizeForLog(normalizedUserName);
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(normalizedUserName, rawPassword));
        } catch (DisabledException _) {
            // Equalize password verification latency and return generic error to prevent disabled-account enumeration
            passwordEncoder.matches(rawPassword, TIMING_EQUALIZER_HASH);
            log.warn("Login denied for inactive user '{}'", safeUsername);
            throw new AppException(ErrorType.INVALID_CREDENTIALS);
        } catch (AuthenticationException _) {
            log.warn("Authentication failed for user '{}'", safeUsername);
            throw new AppException(ErrorType.INVALID_CREDENTIALS);
        }
    }

    private IdentityResponse createUser(
            IdentityRequest request, RoleType effectiveRole, boolean allowCustomActive, boolean bootstrap) {
        String normalizedEmail = IdentityPolicyValidator.normalizeEmail(request.email());
        String resolvedUserName =
                StringUtils.hasText(request.userName())
                        ? IdentityPolicyValidator.normalizeUserName(request.userName())
                        : normalizedEmail;

        IdentityPolicyValidator.validateUserName(resolvedUserName, bootstrap);
        if (!IdentityPolicyValidator.isValidEmail(normalizedEmail)) {
            throw new AppException(ErrorType.INVALID_EMAIL_FORMAT);
        }
        IdentityPolicyValidator.validatePasswordPolicy(request.password());

        if (identityRepository.findByUserName(resolvedUserName) != null) {
            log.warn("User with userName '{}' already exists", IdentityContextUtils.sanitizeForLog(resolvedUserName));
            throw new AppException(ErrorType.DATA_EXISTS);
        }

        IdentityServiceMapper mapper = authMapper();
        IdentityEntity userEntity = mapper.requestToEntity(request);
        mapper.merge(request, userEntity);
        userEntity.setUserName(resolvedUserName);
        userEntity.setEmail(normalizedEmail);
        userEntity.setPassword(passwordEncoder.encode(request.password()));
        userEntity.setRole(effectiveRole);
        userEntity.setTokenVersion(0L);
        userEntity.setIsActive(allowCustomActive ? request.isActive() : Boolean.TRUE);

        try {
            return mapper.entityToResponse(identityRepository.save(userEntity));
        } catch (DuplicateKeyException ex) {
            log.warn(
                    "Concurrent signup duplicate username '{}'", IdentityContextUtils.sanitizeForLog(resolvedUserName));
            throw new AppException(ErrorType.DATA_EXISTS, ex);
        }
    }

    private boolean applyRoleChange(IdentityEntity entity, RoleType requestedRole, boolean isSelf, boolean isAdmin) {
        if (requestedRole == null || requestedRole == entity.getRole()) {
            return false;
        }
        if (!isAdmin || !RoleAuthorizationPolicy.canAssignRole(requestedRole)) {
            throw new AppException(ErrorType.ACCESS_DENIED);
        }
        if (isSelf && !IdentityContextUtils.isSuperUser()) {
            throw new AppException(ErrorType.ACCESS_DENIED);
        }
        if (entity.getRole() == RoleType.SUPER_USER && requestedRole != RoleType.SUPER_USER) {
            RoleAuthorizationPolicy.ensureNotLastActiveSuperUser(entity, this::countActiveSuperUsers);
        }
        entity.setRole(requestedRole);
        return true;
    }

    private boolean applyActiveStatusChange(IdentityEntity entity, Boolean requestedActive, boolean isAdmin) {
        if (requestedActive == null || requestedActive.equals(entity.getIsActive())) {
            return false;
        }
        if (!isAdmin) {
            throw new AppException(ErrorType.ACCESS_DENIED);
        }
        if (Boolean.FALSE.equals(requestedActive)) {
            RoleAuthorizationPolicy.ensureNotLastActiveSuperUser(entity, this::countActiveSuperUsers);
        }
        entity.setIsActive(requestedActive);
        return true;
    }

    private boolean applyCredentialUpdates(
            IdentityEntity entity, UpdateIdentityRequest request, boolean isSelf, boolean isAdmin) {
        boolean emailChanging = request.email() != null;
        boolean passwordChanging = request.password() != null;
        if (isSelf && !isAdmin && (emailChanging || passwordChanging)) {
            IdentityPolicyValidator.verifyCurrentPassword(
                    request.currentPassword(), entity.getPassword(), passwordEncoder);
        }

        String normalizedEmail =
                emailChanging ? IdentityPolicyValidator.requireValidNormalizedEmail(request.email()) : null;
        authMapper().mergeUpdate(request, entity);
        if (normalizedEmail != null) {
            entity.setEmail(normalizedEmail);
        }

        if (passwordChanging) {
            IdentityPolicyValidator.validatePasswordPolicy(request.password());
            entity.setPassword(passwordEncoder.encode(request.password()));
            return true;
        }
        return false;
    }

    private void authorizePasswordChange(String targetUserName, String callerUsername, boolean isResetFlow) {
        if (isResetFlow) {
            if (!callerUsername.equals(targetUserName)) {
                throw new AppException(ErrorType.ACCESS_DENIED);
            }
            return;
        }
        IdentityContextUtils.requireSelfOrAdmin(targetUserName);
    }

    private void verifyPasswordChangeProof(
            PasswordRequest request,
            IdentityEntity authDetails,
            String normalizedUserName,
            String callerUsername,
            boolean isResetFlow) {
        if (isResetFlow) {
            consumeResetTokenOrThrow(normalizedUserName);
        } else if (callerUsername.equals(normalizedUserName)) {
            IdentityPolicyValidator.verifyCurrentPassword(
                    request.currentPassword(), authDetails.getPassword(), passwordEncoder);
        } else {
            RoleAuthorizationPolicy.requireCanManageTarget(authDetails.getRole());
        }
    }

    private void consumeResetTokenOrThrow(String userName) {
        String jti =
                IdentityContextUtils.getResetTokenId().orElseThrow(() -> new AppException(ErrorType.INVALID_TOKEN));
        Query query =
                Query.query(
                        Criteria.where("userName")
                                .is(userName)
                                .and("tokenHash")
                                .is(IdentityPolicyValidator.sha256Hex(jti))
                                .and("used")
                                .is(false)
                                .and("expiresAt")
                                .gt(Instant.now()));
        PasswordResetTokenEntity consumed =
                mongoTemplate.findAndModify(query, Update.update("used", true), PasswordResetTokenEntity.class);
        if (consumed == null) {
            throw new AppException(ErrorType.INVALID_TOKEN);
        }
    }

    private void cascadeDeactivateOwnedAccounts(IdentityEntity entity) {
        if (entity.getIdentifiers().isEmpty()) {
            return;
        }
        Query accountQuery =
                Query.query(Criteria.where("identifier").in(entity.getIdentifiers()).and("isActive").is(true));
        mongoTemplate.updateMulti(accountQuery, Update.update("isActive", false), AccountEntity.class);
    }

    private IdentityEntity findUserOrThrow(String normalizedUserName, ErrorType notFoundError) {
        IdentityEntity entity = identityRepository.findByUserName(normalizedUserName);
        if (entity == null) {
            log.warn("User not found for userName '{}'", IdentityContextUtils.sanitizeForLog(normalizedUserName));
            throw new AppException(notFoundError);
        }
        return entity;
    }

    private long countActiveSuperUsers() {
        return identityRepository.countByRoleAndIsActive(RoleType.SUPER_USER, true);
    }

    private IdentityServiceMapper authMapper() {
        return mapperFactory.getMapper(MapperType.AUTH_MAPPER);
    }
}
