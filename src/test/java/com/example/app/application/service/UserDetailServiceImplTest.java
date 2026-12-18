package com.example.app.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.app.application.service.impl.UserDetailServiceImpl;
import com.example.app.security.constant.RoleType;
import com.example.app.security.helper.VersionedUserDetails;
import com.example.app.security.model.entity.IdentityEntity;
import com.example.app.security.repository.IdentityRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

class UserDetailServiceImplTest {

    @Test
    @DisplayName("Should throw UsernameNotFoundException when user does not exist")
    void shouldThrowWhenUserNotFound() {
        IdentityRepository repo = mock(IdentityRepository.class);
        when(repo.findByUserName("missing")).thenReturn(null);
        UserDetailServiceImpl service = new UserDetailServiceImpl(repo);

        assertThatThrownBy(() -> service.loadUserByUsername("missing")).isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    @DisplayName("Should fail closed with empty authorities when persisted role is null and expose tokenVersion")
    void shouldLoadUserDetailsSafely() {
        IdentityRepository repo = mock(IdentityRepository.class);
        when(repo.findByUserName("alice"))
                .thenReturn(
                        IdentityEntity.builder()
                                .userName("alice")
                                .password("encoded")
                                .isActive(false)
                                .role(null)
                                .tokenVersion(3L)
                                .build());

        UserDetailServiceImpl service = new UserDetailServiceImpl(repo);
        UserDetails details = service.loadUserByUsername("alice");

        assertThat(details.getUsername()).isEqualTo("alice");
        assertThat(details.getPassword()).isEqualTo("encoded");
        assertThat(details.isEnabled()).isFalse();
        assertThat(details.getAuthorities()).isEmpty();
        assertThat(details).isInstanceOf(VersionedUserDetails.class);
        assertThat(((VersionedUserDetails) details).tokenVersion()).isEqualTo(3L);
        assertThat(details.toString()).doesNotContain("encoded");

        when(repo.findByUserName("admin"))
                .thenReturn(
                        IdentityEntity.builder()
                                .userName("admin")
                                .password("encoded")
                                .isActive(true)
                                .role(RoleType.SUPER_USER)
                                .tokenVersion(0L)
                                .build());
        UserDetails adminDetails = service.loadUserByUsername("admin");
        assertThat(adminDetails.isEnabled()).isTrue();
        assertThat(adminDetails.getAuthorities()).extracting("authority").containsExactly("ROLE_SUPER_USER");
        assertThat(((VersionedUserDetails) adminDetails).tokenVersion()).isEqualTo(0L);
    }
}
