package com.example.app.traffic.service;

import com.example.app.common.cache.CacheSpec;
import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.helper.IdentityContextUtils;
import com.example.app.traffic.model.entity.TenantMembershipEntity;
import com.example.app.traffic.model.request.TenantMembershipRequest;
import com.example.app.traffic.model.response.PagedResponse;
import com.example.app.traffic.model.response.TenantMembershipResponse;
import com.example.app.traffic.repository.TenantMembershipRepository;
import java.time.Instant;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

/** Manages tenant user memberships and atomic {@link CacheSpec#TENANT_MEMBERSHIPS} eviction. */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenantMembershipService {

    private static final int MIN_USERNAME_LENGTH = 3;
    private static final int MAX_USERNAME_LENGTH = 64;
    private static final int MIN_PAGE_SIZE = 1;
    private static final int MAX_PAGE_SIZE = 100;

    private final TenantMembershipRepository tenantMembershipRepository;
    private final CacheManager cacheManager;

    /** Checks active tenant membership through stampede-safe Caffeine cache lookup. */
    public boolean hasActiveMembership(String tenantId, String username) {
        Boolean active =
                membershipCache()
                        .get(
                                cacheKey(tenantId, username),
                                () ->
                                        tenantMembershipRepository
                                                .findByTenantIdAndUsername(tenantId, username)
                                                .map(TenantMembershipEntity::isActive)
                                                .orElse(false));
        return Boolean.TRUE.equals(active);
    }

    /** Creates an active tenant membership (relying on unique index for 409 conflict) and evicts cache. */
    public TenantMembershipResponse createMembership(String tenantId, TenantMembershipRequest request) {
        String normalizedUsername = normalizeUsername(request.username());
        Instant now = Instant.now();
        TenantMembershipEntity entity =
                TenantMembershipEntity.builder().tenantId(tenantId).username(normalizedUsername).active(true).build();
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        TenantMembershipEntity saved = tenantMembershipRepository.insert(entity);
        evictMembership(tenantId, normalizedUsername);
        log.info(
                "Created tenant membership tenantId='{}' username='{}'",
                IdentityContextUtils.sanitizeForLog(tenantId),
                IdentityContextUtils.sanitizeForLog(normalizedUsername));
        return toResponse(saved);
    }

    /** Lists memberships for a single tenant with clamped pagination sorted by username. */
    public PagedResponse<TenantMembershipResponse> listMemberships(String tenantId, int page, int size) {
        int clampedPage = Math.max(0, page);
        int clampedSize = Math.clamp(size, MIN_PAGE_SIZE, MAX_PAGE_SIZE);
        Page<TenantMembershipResponse> result =
                tenantMembershipRepository
                        .findAllByTenantId(
                                tenantId,
                                PageRequest.of(clampedPage, clampedSize, Sort.by(Sort.Direction.ASC, "username")))
                        .map(TenantMembershipService::toResponse);
        return PagedResponse.from(result);
    }

    /** Soft-deactivates an existing tenant membership and immediately evicts the cached entry. */
    public TenantMembershipResponse deactivateMembership(String tenantId, String username) {
        String normalizedUsername = normalizeUsername(username);
        TenantMembershipEntity existing =
                tenantMembershipRepository
                        .findByTenantIdAndUsername(tenantId, normalizedUsername)
                        .orElseThrow(() -> new AppException(ErrorType.DATA_NOT_FOUND));
        existing.setActive(false);
        existing.setUpdatedAt(Instant.now());
        TenantMembershipEntity saved = tenantMembershipRepository.save(existing);
        evictMembership(tenantId, normalizedUsername);
        log.info(
                "Deactivated tenant membership tenantId='{}' username='{}'",
                IdentityContextUtils.sanitizeForLog(tenantId),
                IdentityContextUtils.sanitizeForLog(normalizedUsername));
        return toResponse(saved);
    }

    private void evictMembership(String tenantId, String username) {
        membershipCache().evict(cacheKey(tenantId, username));
    }

    private Cache membershipCache() {
        return Objects.requireNonNull(
                cacheManager.getCache(CacheSpec.Names.TENANT_MEMBERSHIPS), "tenantMemberships cache not configured");
    }

    private static String cacheKey(String tenantId, String username) {
        return tenantId + ":" + username;
    }

    private static String normalizeUsername(String rawUsername) {
        if (rawUsername == null || rawUsername.isBlank()) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        String trimmed = rawUsername.trim();
        if (trimmed.length() < MIN_USERNAME_LENGTH || trimmed.length() > MAX_USERNAME_LENGTH) {
            throw new AppException(ErrorType.INVALID_PARAMETER);
        }
        return trimmed;
    }

    private static TenantMembershipResponse toResponse(TenantMembershipEntity entity) {
        return new TenantMembershipResponse(
                entity.getTenantId(), entity.getUsername(), entity.isActive(), entity.getUpdatedAt());
    }
}
