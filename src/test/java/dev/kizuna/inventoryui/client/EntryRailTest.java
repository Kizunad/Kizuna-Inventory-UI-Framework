package dev.kizuna.inventoryui.client;

import static org.junit.jupiter.api.Assertions.*;

import dev.kizuna.inventoryui.workspace.RailPosition;
import dev.kizuna.inventoryui.workspace.UiVersion;
import java.util.List;
import org.junit.jupiter.api.Test;

class EntryRailTest {
    private static final int WIDTH = 427;
    private static final int HEIGHT = 240;

    @Test
    void draggingToTheBottomKeepsEveryCell() {
        // 入口列只有「外观」一格（n≤3）：拖到切换按钮所在的竖条最底下，格子数不变，整列也还抓得回来。
        var runtime = new ClientRuntime(List.of());
        runtime.uiVersion(UiVersion.MODERN);
        var rail = new EntryRail(runtime);
        int expected = rail.cells(WIDTH, HEIGHT).size();
        assertTrue(expected > 0, "缺省位置一格都没画");
        for (int x : new int[] {0, 2, 10, WIDTH}) {
            for (int y = 0; y <= HEIGHT; y++) {
                rail.drag(new RailPosition(x, y), WIDTH, HEIGHT);
                var cells = rail.cells(WIDTH, HEIGHT);
                assertEquals(expected, cells.size(), "拖到 (" + x + ", " + y + ") 格数变了");
                var grip = rail.grip(WIDTH, HEIGHT);
                assertTrue(rail.covers(WIDTH, HEIGHT, grip.x() + 1, grip.y() + 1),
                        "拖到 (" + x + ", " + y + ") 以后把手抓不到");
                var toggle = BackpackSwitch.bounds(WIDTH, HEIGHT);
                for (var cell : cells) {
                    var bounds = cell.bounds();
                    boolean overlapsToggle = bounds.x() < toggle.x() + toggle.width() && toggle.x() < bounds.x() + bounds.width()
                            && bounds.y() < toggle.y() + toggle.height() && toggle.y() < bounds.y() + bounds.height();
                    assertFalse(overlapsToggle, "拖到 (" + x + ", " + y + ") 格子压到切换按钮");
                }
            }
        }
        rail.drop(WIDTH, HEIGHT);
        assertEquals(expected, rail.cells(WIDTH, HEIGHT).size(), "松手存下的位置格数变了");
    }
}
