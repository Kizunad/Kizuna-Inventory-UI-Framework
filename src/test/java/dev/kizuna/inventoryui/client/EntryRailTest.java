package dev.kizuna.inventoryui.client;

import static org.junit.jupiter.api.Assertions.*;

import dev.kizuna.inventoryui.registry.FrameworkCatalog;
import dev.kizuna.inventoryui.window.UiWindowDefinition;
import dev.kizuna.inventoryui.window.UiWindowManager.Rect;
import dev.kizuna.inventoryui.workspace.RailPosition;
import dev.kizuna.inventoryui.workspace.UiVersion;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.Identifier;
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

    @Test
    void oneColumnUntilItIsFullThenWraps() {
        // 427×240（默认窗口、GUI 缩放 2）一列最多 11 格：第 11 格还是一列，第 12 格起分两列，一格都不丢。
        int full = 11;
        int narrow = rail(full).reservedWidth(WIDTH, HEIGHT);
        assertEquals(1, columns(rail(full).cells(WIDTH, HEIGHT)));
        for (int count = full + 1; count <= full * 2; count++) {
            var rail = rail(count);
            var cells = rail.cells(WIDTH, HEIGHT);
            assertEquals(count, cells.size(), count + " 格没画全");
            assertEquals(2, columns(cells), count + " 格应分两列");
            assertSeparate(cells);
            assertTrue(rail.reservedWidth(WIDTH, HEIGHT) > narrow, "窗口没给第二列让开");
            for (var cell : cells) {
                assertSame(cell.item(), rail.hit(WIDTH, HEIGHT, cell.bounds().x() + 1, cell.bounds().y() + 1).item());
                assertTrue(cell.bounds().x() + cell.bounds().width() <= rail.reservedWidth(WIDTH, HEIGHT));
            }
        }
    }

    @Test
    void wrappedRailKeepsEveryCellWhereverItIsDragged() {
        int count = 12;
        var rail = rail(count);
        for (int x : new int[] {0, 10, WIDTH / 2, WIDTH}) {
            for (int y = 0; y <= HEIGHT; y++) {
                rail.drag(new RailPosition(x, y), WIDTH, HEIGHT);
                var cells = rail.cells(WIDTH, HEIGHT);
                assertEquals(count, cells.size(), "拖到 (" + x + ", " + y + ") 格数变了");
                assertSeparate(cells);
            }
        }
    }

    /** 共 count 格：框架自带「外观」，其余是测试模块登记的入口。 */
    private static EntryRail rail(int count) {
        var runtime = new ClientRuntime(List.of(new Entries(count - 1)));
        runtime.uiVersion(UiVersion.MODERN);
        return new EntryRail(runtime);
    }

    private static long columns(List<EntryRail.Cell> cells) {
        return cells.stream().map(cell -> cell.bounds().x()).distinct().count();
    }

    private static void assertSeparate(List<EntryRail.Cell> cells) {
        // 都在屏幕里，互不重叠，也不压切换按钮。
        var taken = new ArrayList<Rect>(List.of(BackpackSwitch.bounds(WIDTH, HEIGHT)));
        var keys = new HashSet<String>();
        for (var cell : cells) {
            var bounds = cell.bounds();
            assertTrue(keys.add(cell.item().key()));
            assertTrue(bounds.x() >= 0 && bounds.y() >= 0 && bounds.x() + bounds.width() <= WIDTH
                    && bounds.y() + bounds.height() <= HEIGHT, bounds + " 出了屏幕");
            for (var other : taken) {
                assertFalse(bounds.x() < other.x() + other.width() && other.x() < bounds.x() + bounds.width()
                        && bounds.y() < other.y() + other.height() && other.y() < bounds.y() + bounds.height(),
                        bounds + " 压着 " + other);
            }
            taken.add(bounds);
        }
    }

    /** 登记 count 个入口，每个功能一个窗口。 */
    private record Entries(int count) implements ClientModule {
        @Override
        public FrameworkCatalog.Module definition() {
            var parts = new ArrayList<FrameworkCatalog.Entry>();
            for (int index = 0; index < count; index++) {
                String id = id(index);
                parts.add(new FrameworkCatalog.Window(new UiWindowDefinition(id + "_window", id, 120, 80,
                        Set.of(UiWindowDefinition.Capability.WINDOW))));
                parts.add(new FrameworkCatalog.Feature(id, id, "测试", id, id + "_window"));
            }
            return FrameworkCatalog.Module.of("rail:module", Set.of(),
                    parts.toArray(FrameworkCatalog.Entry[]::new));
        }

        @Override
        public void register(ClientBindings bindings) {
            for (int index = 0; index < count; index++) {
                bindings.window(id(index) + "_window", (runtime, state) -> {
                    throw new AssertionError("用例不建窗口内容");
                });
                bindings.entry(id(index), index, Identifier.fromNamespaceAndPath("rail", "entry"));
            }
        }

        private static String id(int index) {
            return "rail:entry_" + index;
        }
    }
}
