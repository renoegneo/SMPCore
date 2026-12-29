package com.maxut.smpcore.adminmode;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminModeAccessTest {
    @Test
    void requiresPermissionAndAllowedName() {
        assertTrue(AdminModeAccess.canEnter(true, true, "Alice", List.of("Alice")));
        assertFalse(AdminModeAccess.canEnter(true, false, "Alice", List.of("Alice")));
        assertFalse(AdminModeAccess.canEnter(true, true, "Alice", List.of("Bob")));
    }

    @Test
    void matchesNamesWithoutCaseSensitivity() {
        assertTrue(AdminModeAccess.canEnter(true, true, "aLiCe", List.of("ALICE")));
    }

    @Test
    void disabledOrEmptyAllowedListDeniesEntry() {
        assertFalse(AdminModeAccess.canEnter(false, true, "Alice", List.of("Alice")));
        assertFalse(AdminModeAccess.canEnter(true, true, "Alice", List.of()));
        assertFalse(AdminModeAccess.canEnter(true, true, "Alice", null));
    }
}
