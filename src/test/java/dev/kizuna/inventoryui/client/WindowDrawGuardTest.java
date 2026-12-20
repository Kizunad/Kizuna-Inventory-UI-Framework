package dev.kizuna.inventoryui.client;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WindowDrawGuardTest {
    private final List<String> warnings = new ArrayList<>();

    private WindowDrawGuard guard(boolean strict) {
        return new WindowDrawGuard(strict, (window, failure) -> warnings.add(window));
    }

    private static void broken() {
        throw new IllegalArgumentException("rectangle size must be positive");
    }

    @Test
    void releaseContainsTheFailureAndWarnsOncePerWindow() {
        var guard = guard(false);
        for (int frame = 0; frame < 3; frame++) {
            assertFalse(guard.run("a", WindowDrawGuardTest::broken));
        }
        assertFalse(guard.run("b", WindowDrawGuardTest::broken));
        assertTrue(guard.run("a", () -> { }));
        assertEquals(List.of("a", "b"), warnings);
    }

    @Test
    void developmentRethrowsTheOriginalFailure() {
        assertThrows(IllegalArgumentException.class, () -> guard(true).run("a", WindowDrawGuardTest::broken));
        assertTrue(warnings.isEmpty());
    }
}
