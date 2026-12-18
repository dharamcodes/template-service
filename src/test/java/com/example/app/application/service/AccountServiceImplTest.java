package com.example.app.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.app.application.service.impl.AccountServiceImpl;
import com.example.app.application.service.mapper.AccountServiceMapper;
import com.example.app.common.mapper.MapperFactory;
import com.example.app.common.mapper.MapperType;
import com.example.app.exception.AppException;
import com.example.app.exception.ServerException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.model.entity.AccountEntity;
import com.example.app.security.model.entity.IdentityEntity;
import com.example.app.security.model.request.AccountRequest;
import com.example.app.security.model.response.AccountResponse;
import com.example.app.security.repository.AccountRepository;
import com.example.app.security.repository.IdentityRepository;
import com.mongodb.client.result.UpdateResult;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class AccountServiceImplTest {

    private AccountRepository accountRepository;
    private IdentityRepository identityRepository;
    private MongoTemplate mongoTemplate;
    private AccountServiceMapper mapper;
    private AccountServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        accountRepository = mock(AccountRepository.class);
        identityRepository = mock(IdentityRepository.class);
        mongoTemplate = mock(MongoTemplate.class);
        MapperFactory<AccountServiceMapper> mapperFactory = mock(MapperFactory.class);
        mapper = mock(AccountServiceMapper.class);
        when(mapperFactory.getMapper(MapperType.ACCOUNT_MAPPER)).thenReturn(mapper);
        service = new AccountServiceImpl(accountRepository, identityRepository, mongoTemplate, mapperFactory);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Should reject missing auth user or duplicate active email on account creation")
    void shouldRejectMissingAuthOrDuplicateActiveEmail() {
        AccountRequest req =
                AccountRequest.builder()
                        .name("Alice")
                        .email("alice@example.com")
                        .identifier("CLIENT_SUPPLIED_ID")
                        .phoneNumber(9876543210L)
                        .build();

        when(identityRepository.findByUserName("missing")).thenReturn(null);
        assertThatThrownBy(() -> service.createAccount(req, "missing"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.USER_NOT_FOUND);

        when(identityRepository.findByUserName("alice")).thenReturn(IdentityEntity.builder().userName("alice").build());
        when(accountRepository.findByEmailAndIsActive("alice@example.com", true))
                .thenReturn(AccountEntity.builder().identifier("A4U1234567890123456").build());

        assertThatThrownBy(() -> service.createAccount(req, "alice"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.DATA_EXISTS);
    }

    @Test
    @DisplayName("Should allow admin to retrieve any account by identifier")
    void shouldAllowAdminAccountAccess() {
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "admin", null, List.of(new SimpleGrantedAuthority("ROLE_APP_ADMIN"))));

        AccountEntity entity = AccountEntity.builder().identifier("A4U1234567890123456").name("Alice").build();
        when(accountRepository.findByIdentifier("A4U1234567890123456")).thenReturn(entity);
        when(mapper.entityToResponse(entity))
                .thenReturn(AccountResponse.builder().identifier("A4U1234567890123456").build());

        AccountResponse resp = service.getAccount("A4U1234567890123456", "admin");
        assertThat(resp.identifier()).isEqualTo("A4U1234567890123456");
    }

    @Test
    @DisplayName(
            "Should atomically link identifier on create, compensate on failure, and return uniform 404 for unowned")
    void shouldLinkAtomicallyCompensateAndEnforceUniform404() {
        AccountRequest req =
                AccountRequest.builder()
                        .name("Alice")
                        .email("alice@example.com")
                        .identifier("   ")
                        .phoneNumber(9876543210L)
                        .build();
        IdentityEntity alice = IdentityEntity.builder().userName("alice").build();
        AccountEntity saved =
                AccountEntity.builder()
                        .identifier("A4U9999999999999999")
                        .name("Alice")
                        .email("alice@example.com")
                        .build();
        when(identityRepository.findByUserName("alice")).thenReturn(alice);
        when(accountRepository.findByEmailAndIsActive("alice@example.com", true)).thenReturn(null);
        when(mapper.requestToEntity(req)).thenReturn(saved);
        when(accountRepository.save(saved)).thenReturn(saved);
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(IdentityEntity.class)))
                .thenReturn(UpdateResult.acknowledged(1L, 1L, null));
        when(mapper.entityToResponse(saved))
                .thenReturn(AccountResponse.builder().identifier("A4U9999999999999999").build());

        assertThat(service.createAccount(req, "alice").identifier()).isEqualTo("A4U9999999999999999");

        // Compensating delete when MongoTemplate updateFirst matches 0 rows or throws
        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(IdentityEntity.class)))
                .thenReturn(UpdateResult.acknowledged(0L, 0L, null));
        assertThatThrownBy(() -> service.createAccount(req, "alice"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.USER_NOT_FOUND);
        verify(accountRepository).delete(saved);

        when(mongoTemplate.updateFirst(any(Query.class), any(Update.class), eq(IdentityEntity.class)))
                .thenThrow(new IllegalStateException("mongo write error"));
        assertThatThrownBy(() -> service.createAccount(req, "alice"))
                .isInstanceOf(ServerException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.INTERNAL_ERROR);

        // Non-admin unowned or missing identity receives uniform 404 DATA_NOT_FOUND (anti-oracle)
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "bob", null, List.of(new SimpleGrantedAuthority("ROLE_APP_USER"))));
        when(accountRepository.findByIdentifier("A4U9999999999999999")).thenReturn(saved);
        when(identityRepository.findByUserName("bob")).thenReturn(null);

        assertThatThrownBy(() -> service.getAccount("A4U9999999999999999", "bob"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.DATA_NOT_FOUND);

        when(identityRepository.findByUserName("bob"))
                .thenReturn(IdentityEntity.builder().userName("bob").identifiers(null).build());
        assertThatThrownBy(() -> service.getAccount("A4U9999999999999999", "bob"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.DATA_NOT_FOUND);
    }

    @Test
    @DisplayName(
            "Should block non-admin edits to deactivated accounts, detect email conflicts, and map DuplicateKeyException")
    void shouldEnforceAccountUpdateGuardsAndEmailNormalization() {
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                "alice", null, List.of(new SimpleGrantedAuthority("ROLE_APP_USER"))));

        IdentityEntity alice =
                IdentityEntity.builder().userName("alice").identifiers(Set.of("A4U1111111111111111")).build();
        AccountEntity inactiveExisting =
                AccountEntity.builder()
                        .identifier("A4U1111111111111111")
                        .email("alice@example.com")
                        .isActive(false)
                        .build();
        when(identityRepository.findByUserName("alice")).thenReturn(alice);
        when(accountRepository.findByIdentifier("A4U1111111111111111")).thenReturn(inactiveExisting);

        // Non-admin cannot modify or reactivate a deactivated account
        assertThatThrownBy(() ->
                        service.updateAccountDetails(
                                "A4U1111111111111111", AccountRequest.builder().isActive(true).build(), "alice"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.ACCESS_DENIED);

        // Active account: non-admin cannot toggle isActive, duplicate email fails 409, DuplicateKey maps 409
        AccountEntity activeExisting =
                AccountEntity.builder()
                        .identifier("A4U1111111111111111")
                        .email("alice@example.com")
                        .isActive(true)
                        .build();
        when(accountRepository.findByIdentifier("A4U1111111111111111")).thenReturn(activeExisting);

        assertThatThrownBy(() ->
                        service.updateAccountDetails(
                                "A4U1111111111111111", AccountRequest.builder().isActive(false).build(), "alice"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.ACCESS_DENIED);

        AccountEntity otherActive =
                AccountEntity.builder()
                        .identifier("A4U2222222222222222")
                        .email("taken@example.com")
                        .isActive(true)
                        .build();
        when(accountRepository.findByEmailAndIsActive("taken@example.com", true)).thenReturn(otherActive);
        assertThatThrownBy(() ->
                        service.updateAccountDetails(
                                "A4U1111111111111111",
                                AccountRequest.builder().email("  TAKEN@Example.com ").build(),
                                "alice"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.DATA_EXISTS);

        when(accountRepository.findByEmailAndIsActive("fresh@example.com", true)).thenReturn(null);
        when(accountRepository.save(activeExisting)).thenThrow(new DuplicateKeyException("dup"));
        assertThatThrownBy(() ->
                        service.updateAccountDetails(
                                "A4U1111111111111111",
                                AccountRequest.builder().email("FRESH@Example.com").build(),
                                "alice"))
                .isInstanceOf(AppException.class)
                .hasFieldOrPropertyWithValue("errorType", ErrorType.DATA_EXISTS);
        assertThat(activeExisting.getEmail()).isEqualTo("fresh@example.com");
    }
}
