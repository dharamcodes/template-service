package com.example.app.security.constant;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum RoleType {
    APP_USER("APP_USER", 1),
    APP_MANAGER("APP_MANAGER", 2),
    APP_ADMIN("APP_ADMIN", 3),
    SUPER_USER("SUPER_USER", 4);

    private final String value;
    private final int rank;

    public boolean outranks(RoleType other) {
        return other != null && this.rank > other.rank;
    }

    public boolean isAtLeast(RoleType other) {
        return other != null && this.rank >= other.rank;
    }

    /** Returns this role together with all lower-ranked roles in the privilege hierarchy. */
    public List<RoleType> expandedRoles() {
        return switch (this) {
            case APP_USER -> List.of(APP_USER);
            case APP_MANAGER -> List.of(APP_USER, APP_MANAGER);
            case APP_ADMIN -> List.of(APP_USER, APP_MANAGER, APP_ADMIN);
            case SUPER_USER -> List.of(APP_USER, APP_MANAGER, APP_ADMIN, SUPER_USER);
        };
    }
}
