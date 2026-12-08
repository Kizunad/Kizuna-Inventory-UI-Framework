package dev.kizuna.inventoryui.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SceneBookTagTest {
    @Test
    void idsKeepTheirOrderAndIgnoreExtraSpaces() {
        // 玩家挑示范时看到的顺序就是书上写的顺序。
        assertEquals(List.of("example:b", "example:a"), SceneBookTag.ids("  example:b   example:a "));
    }

    @Test
    void repeatedIdsAreListedOnce() {
        assertEquals(List.of("example:a", "example:b"), SceneBookTag.ids("example:a example:b example:a"));
    }

    @Test
    void emptyTextMeansNoScenes() {
        assertTrue(SceneBookTag.ids("").isEmpty());
        assertTrue(SceneBookTag.ids("   ").isEmpty());
    }
}
