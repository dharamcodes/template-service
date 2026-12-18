package com.example.app.security.helper;

import com.example.app.exception.AppException;
import com.example.app.exception.constant.ErrorType;
import com.example.app.security.constant.RoleType;
import com.example.app.security.model.entity.IdentityEntity;
import java.util.function.LongSupplier;
import lombok.experimental.UtilityClass;

/** Vertical RBAC policy helper enforcing role-hierarchy management and last-super-user invariants. */
@UtilityClass
public class RoleAuthorizationPolicy {

    /** Ensures the authenticated caller strictly outranks {@code targetRole} (or is {@code SUPER_USER}). */
    public void requireCanManageTarget(RoleType targetRole) {
        RoleType callerRole =
                IdentityContextUtils.getHighestRole().orElseThrow(() -> new AppException(ErrorType.ACCESS_DENIED));
        if (callerRole == RoleType.SUPER_USER) {
            return;
        }
        RoleType effectiveTarget = targetRole != null ? targetRole : RoleType.APP_USER;
        if (!callerRole.outranks(effectiveTarget)) {
            throw new AppException(ErrorType.ACCESS_DENIED);
        }
    }

    /** Returns {@code true} if the caller holds admin privileges sufficient to grant {@code requestedRole}. */
    public boolean canAssignRole(RoleType requestedRole) {
        RoleType callerRole = IdentityContextUtils.getHighestRole().orElse(null);
        if (callerRole == null || !callerRole.isAtLeast(RoleType.APP_ADMIN)) {
            return false;
        }
        return callerRole == RoleType.SUPER_USER || callerRole.outranks(requestedRole);
    }

    /** Prevents deactivating or demoting the final active {@code SUPER_USER} in the system. */
    public void ensureNotLastActiveSuperUser(IdentityEntity entity, LongSupplier activeSuperUserCount) {
        if (entity.getRole() == RoleType.SUPER_USER
                && Boolean.TRUE.equals(entity.getIsActive())
                && activeSuperUserCount.getAsLong() <= 1L) {
            throw new AppException(ErrorType.OPERATION_NOT_ALLOWED);
        }
    }
}
