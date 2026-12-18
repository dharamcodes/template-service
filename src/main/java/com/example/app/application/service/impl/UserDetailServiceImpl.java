package com.example.app.application.service.impl;

import com.example.app.application.service.UserDetailService;
import com.example.app.common.cache.CacheSpec;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.security.helper.VersionedUserDetails;
import com.example.app.security.repository.IdentityRepository;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserDetailServiceImpl implements UserDetailService {

    private static final String ROLE_PREFIX = "ROLE_";

    private final IdentityRepository identityRepository;

    @Override
    @Cacheable(cacheNames = CacheSpec.Names.USER_DETAILS, key = "#username")
    public @NonNull UserDetails loadUserByUsername(@NonNull String username) throws UsernameNotFoundException {
        var userDetail = identityRepository.findByUserName(username);
        if (userDetail == null) {
            log.warn("User details not found for username '{}'", IdentityContextUtils.sanitizeForLog(username));
            throw new UsernameNotFoundException("User not found");
        }
        // Fail closed when persisted role is missing instead of silently granting APP_USER
        List<GrantedAuthority> authorities =
                userDetail.getRole() != null
                        ? List.of(new SimpleGrantedAuthority(ROLE_PREFIX + userDetail.getRole().getValue()))
                        : List.of();
        boolean isActive = Boolean.TRUE.equals(userDetail.getIsActive());
        return new CachedUserDetails(
                userDetail.getUserName(),
                userDetail.getPassword(),
                isActive,
                userDetail.currentTokenVersion(),
                authorities);
    }

    /**
     * Immutable {@link VersionedUserDetails} snapshot safe to share across requests in Caffeine without implementing
     * {@code CredentialsContainer} (which would allow {@code ProviderManager} to null out the cached password hash in
     * place on first authentication).
     */
    private record CachedUserDetails(
            String username,
            String password,
            boolean enabled,
            long tokenVersion,
            Collection<? extends GrantedAuthority> authorities)
            implements VersionedUserDetails {

        @Override
        public @NonNull Collection<? extends GrantedAuthority> getAuthorities() {
            return authorities;
        }

        @Override
        public String getPassword() {
            return password;
        }

        @Override
        public @NonNull String getUsername() {
            return username;
        }

        @Override
        public boolean isEnabled() {
            return enabled;
        }

        @Override
        public String toString() {
            return "CachedUserDetails[username="
                    + username
                    + ", enabled="
                    + enabled
                    + ", tokenVersion="
                    + tokenVersion
                    + ", authorities="
                    + authorities
                    + "]";
        }
    }
}
