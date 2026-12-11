package dev.kizuna.inventoryui.client;

import static org.junit.jupiter.api.Assertions.*;

import dev.kizuna.inventoryui.registry.FrameworkCatalog;
import dev.kizuna.inventoryui.window.UiWindowDefinition;
import dev.kizuna.inventoryui.window.UiWindowManager.Rect;
import dev.kizuna.inventoryui.window.UiWindowManager.WindowState;
import dev.kizuna.inventoryui.workspace.IconStyle;
import dev.kizuna.inventoryui.workspace.UiVersion;
import io.wispforest.owo.ui.core.UIComponent;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

/** 新版叠在背包上的一层：入口列、切换按钮、窗口和背包之间谁接输入，Esc 关窗的先后。 */
class BackpackOverlayTest implements ClientModule, CompactProvider {
    private static final int WIDTH = 427;
    private static final int HEIGHT = 240;
    private static final String BODY = "fixture:body";
    private static final String BREATH = "fixture:breath";
    private static final String LOCKED = "fixture:locked";
    private static final int BODY_ORDER = 10;
    private static final int BREATH_ORDER = 40;
    private static final int LOCKED_ORDER = 20;
    private static final String LOCKED_REASON = "还没读过前置的功法卷";
    private static final int RAIL_CELL_LEFT = 4;
    private static final int RAIL_FIRST_TOP = 8;
    private static final int RAIL_CELL = 20;
    private static final Rect EMPTY_SPOT = new Rect(300, 120, 1, 1);
    private static final int COMPACT_WIDTH = 36;
    private static final int COMPACT_HEIGHT = 12;
    private final ClientRuntime runtime = new ClientRuntime(List.of(this));
    private final Screen backpack = backpack();
    private final ModernBackpackOverlay overlay = modernOverlay();

    private ModernBackpackOverlay modernOverlay() {
        // 缺省是旧版；这里验的是新版那一层。
        runtime.uiVersion(UiVersion.MODERN);
        var created = (ModernBackpackOverlay) runtime.backpackOverlay(backpack);
        created.init(WIDTH, HEIGHT);
        return created;
    }

    @Override
    public FrameworkCatalog.Module definition() {
        return FrameworkCatalog.Module.of("fixture:module", Set.of(),
                window(BODY), feature(BODY), window(BREATH), feature(BREATH), window(LOCKED), feature(LOCKED));
    }

    private static FrameworkCatalog.Window window(String feature) {
        return new FrameworkCatalog.Window(new UiWindowDefinition(feature + "_window", feature, 120, 80,
                Set.of(UiWindowDefinition.Capability.WINDOW)));
    }

    private static FrameworkCatalog.Feature feature(String id) {
        return new FrameworkCatalog.Feature(id, id, "测试", id, id + "_window");
    }

    @Override
    public void register(ClientBindings bindings) {
        for (String id : List.of(BODY, BREATH, LOCKED)) {
            bindings.window(id + "_window", BackpackOverlayTest::unused);
        }
        bindings.featureAccess(LOCKED, () -> false, () -> net.minecraft.network.chat.Component.literal(LOCKED_REASON));
        bindings.compact(LOCKED + "_window", this);
        bindings.entry(BREATH, BREATH_ORDER, Identifier.fromNamespaceAndPath("fixture", "breath"));
        bindings.entry(BODY, BODY_ORDER, Identifier.fromNamespaceAndPath("fixture", "body"));
        bindings.entry(LOCKED, LOCKED_ORDER, Identifier.fromNamespaceAndPath("fixture", "locked"));
    }

    @Override
    public List<CompactVariant> variants() {
        return List.of(new CompactVariant("value", "fixture.compact.value", COMPACT_WIDTH, COMPACT_HEIGHT));
    }

    @Override
    public void draw(GuiGraphicsExtractor g, WindowState state, String variant, float delta) { }

    private static UIComponent unused(ClientRuntime runtime, WindowState state) {
        throw new AssertionError("用例不建窗口内容");
    }

    @Test
    void railStacksEntriesByOrderFromTheTopLeft() {
        var cells = new EntryRail(runtime).cells(WIDTH, HEIGHT);
        // 框架自己的「外观」排位 85，排在这几个模块入口后面。
        assertEquals(List.of(BODY, LOCKED, BREATH, AppearanceItem.KEY),
                cells.stream().map(cell -> cell.item().key()).toList());
        for (int i = 0; i < cells.size(); i++) {
            var expected = new Rect(RAIL_CELL_LEFT, RAIL_FIRST_TOP + i * RAIL_CELL, RAIL_CELL, RAIL_CELL);
            assertEquals(expected, cells.get(i).bounds());
        }
        var toggle = BackpackSwitch.bounds(WIDTH, HEIGHT);
        assertEquals(RAIL_CELL_LEFT, toggle.x());
        assertTrue(cells.getLast().bounds().y() + RAIL_CELL <= toggle.y());
    }

    @Test
    void lockedEntryTooltipSaysWhyAndOpenEntriesShowOnlyTheirName() {
        // 走查 D4：灰图标悬停时名字下面多一行锁定原因；能打开的入口只有名字。
        var rail = new EntryRail(runtime);
        for (var cell : rail.cells(WIDTH, HEIGHT)) {
            if (!(cell.item() instanceof EntryIcon entry)) {
                continue;
            }
            var lines = rail.tooltip(entry).stream().map(net.minecraft.network.chat.Component::getString).toList();
            if (entry.feature().equals(LOCKED)) {
                assertEquals(2, lines.size(), "锁着的入口悬停没有原因：" + lines);
                assertEquals(LOCKED_REASON, lines.get(1));
            } else {
                assertEquals(1, lines.size(), "能打开的入口不该有原因行：" + lines);
            }
        }
        assertEquals(java.util.Optional.empty(), runtime.lockedReason(BODY));
    }

    @Test
    void railClickClosesAnOpenFeatureAndIgnoresLockedOnes() {
        var body = open(BODY, new Rect(40, 40, 140, 90));
        assertTrue(new EntryRail(runtime).open(BODY));
        assertTrue(click(cellCenterX(), cellCenterY(0)));
        assertTrue(body.closed());
        assertFalse(new EntryRail(runtime).open(BODY));
        // 没有权限的入口点了也不开窗，点击照样被入口列接住、不落到背包上。
        assertTrue(click(cellCenterX(), cellCenterY(1)));
        assertTrue(runtime.workspace().windowBar().isEmpty());
    }

    @Test
    void windowsSitRightOfTheRailAndOnlyTheyCatchThePointer() {
        var body = open(BODY, new Rect(0, 40, 140, 90));
        int screenLeft = new EntryRail(runtime).reservedWidth(WIDTH, HEIGHT);
        assertTrue(overlay.blocksPointer(screenLeft + 1, 41));
        assertFalse(overlay.blocksPointer(EMPTY_SPOT.x(), EMPTY_SPOT.y()));
        assertFalse(overlay.mouseClicked(left(EMPTY_SPOT.x(), EMPTY_SPOT.y()), false /* doubleClick */));
        assertTrue(overlay.mouseClicked(left(screenLeft + 1, 60), false /* doubleClick */));
        assertFalse(body.closed());
    }

    @Test
    void escapeClosesTopExpandedWindowsBeforeTheBackpack() {
        var below = open(BODY, new Rect(40, 40, 140, 90));
        var parked = open(LOCKED, new Rect(60, 60, 140, 90));
        var top = open(BREATH, new Rect(80, 80, 140, 90));
        assertTrue(runtime.workspace().windows().minimize(parked.key()));
        var escape = new KeyEvent(GLFW.GLFW_KEY_ESCAPE, 0, 0);
        assertTrue(overlay.keyPressed(escape));
        assertTrue(top.closed());
        assertTrue(overlay.keyPressed(escape));
        assertTrue(below.closed());
        // 只剩收起的窗口：Esc 交还背包，由背包自己关掉。
        assertFalse(overlay.keyPressed(escape));
        assertFalse(parked.closed());
    }

    @Test
    void switchButtonFlipsVersionAtTheSamePlace() {
        var toggle = BackpackSwitch.bounds(WIDTH, HEIGHT);
        assertTrue(overlay.blocksPointer(toggle.x() + 1, toggle.y() + 1));
        var click = left(toggle.x() + toggle.width() / 2.0, toggle.y() + toggle.height() / 2.0);
        assertTrue(overlay.mouseClicked(click, false /* doubleClick */));
        assertEquals(UiVersion.CLASSIC, runtime.uiVersion());
        assertEquals(UiVersion.MODERN, BackpackSwitch.target(UiVersion.CLASSIC));
        assertEquals(toggle, BackpackSwitch.bounds(WIDTH, HEIGHT));
    }

    @Test
    void withoutEntriesOnlyTheAppearanceCellRemains() {
        // 没有任何模块登记入口（只装了背包类附属）时，入口列只剩「外观」一格，第二格的位置不挡指针。
        var bare = new ClientRuntime(List.of());
        bare.uiVersion(UiVersion.MODERN);
        var empty = (ModernBackpackOverlay) bare.backpackOverlay(backpack);
        empty.init(WIDTH, HEIGHT);
        var cells = new EntryRail(bare).cells(WIDTH, HEIGHT);
        assertEquals(List.of(AppearanceItem.KEY), cells.stream().map(cell -> cell.item().key()).toList());
        assertTrue(empty.blocksPointer(cellCenterX(), cellCenterY(0)));
        assertFalse(empty.blocksPointer(cellCenterX(), cellCenterY(1)));
        var toggle = BackpackSwitch.bounds(WIDTH, HEIGHT);
        assertTrue(empty.blocksPointer(toggle.x() + 1, toggle.y() + 1));
    }

    @Test
    void appearanceCellOpensTheAppearanceMenu() {
        // 点「外观」弹出图标风格、主题、动画和恢复布局；选一种图标风格就换过去，菜单随即收起。
        var cell = overlay.entryBounds(AppearanceItem.KEY).orElseThrow();
        assertTrue(click(cell.x() + 1, cell.y() + 1));
        var menu = runtime.contextMenu();
        assertTrue(menu.isOpen());
        for (String id : List.of(AppearanceMenu.ICONS_PREFIX + "item", AppearanceMenu.THEME_PREFIX + "kiui:glass",
                AppearanceMenu.MOTION, AppearanceMenu.RESET)) {
            assertTrue(menu.row(id, WIDTH, HEIGHT).isPresent(), id);
        }
        var ink = menu.row(AppearanceMenu.ICONS_PREFIX + IconStyle.INK.id(), WIDTH, HEIGHT).orElseThrow();
        assertTrue(overlay.mouseClicked(left(ink.left() + 1, ink.top() + 1), false /* doubleClick */));
        assertEquals(IconStyle.INK, runtime.iconStyle());
        assertFalse(menu.isOpen());
    }

    @Test
    void railClickFiresOnReleaseAndOnlyWithoutDragging() {
        // 入口格在松手时才算点击；按下后挪了几个像素（不超过拖动阈值）照样算点击。
        var body = open(BODY, new Rect(40, 40, 140, 90));
        assertTrue(overlay.mouseClicked(left(cellCenterX(), cellCenterY(0)), false /* doubleClick */));
        assertFalse(body.closed(), "按下还不算点击");
        assertTrue(overlay.mouseDragged(left(cellCenterX() + 2, cellCenterY(0) + 1), 2, 1));
        assertTrue(overlay.mouseReleased(left(cellCenterX() + 2, cellCenterY(0) + 1)));
        assertTrue(body.closed());
        assertNull(runtime.modern().railPosition(), "没拖开不改位置");
    }

    @Test
    void draggingFromACellMovesTheRailWithoutTriggeringTheEntry() {
        var body = open(BODY, new Rect(200, 40, 140, 90));
        var before = new EntryRail(runtime).cells(WIDTH, HEIGHT);
        assertTrue(overlay.mouseClicked(left(cellCenterX(), cellCenterY(0)), false /* doubleClick */));
        assertTrue(overlay.mouseDragged(left(cellCenterX() + 30, cellCenterY(0) + 20), 30, 20));
        assertTrue(overlay.mouseDragged(left(cellCenterX() + 60, cellCenterY(0) + 40), 30, 20));
        assertTrue(overlay.mouseReleased(left(cellCenterX() + 60, cellCenterY(0) + 40)));
        assertFalse(body.closed(), "拖动不能误开、误关入口");
        var after = new EntryRail(runtime).cells(WIDTH, HEIGHT);
        for (int i = 0; i < before.size(); i++) {
            var from = before.get(i).bounds();
            var to = after.get(i).bounds();
            assertEquals(from.x() + 60, to.x());
            assertEquals(from.y() + 40, to.y());
        }
        assertNotNull(runtime.modern().railPosition(), "松手就记进偏好");
        // 原来的地方不再挡指针，新地方挡。
        assertFalse(overlay.blocksPointer(cellCenterX(), cellCenterY(0)));
        assertTrue(overlay.blocksPointer(cellCenterX() + 60, cellCenterY(0) + 40));
    }

    @Test
    void gripDragsAndDoubleClickOnGripResets() {
        var grip = new EntryRail(runtime).grip(WIDTH, HEIGHT);
        double x = grip.x() + grip.width() / 2.0;
        double y = grip.y() + 2;
        assertTrue(overlay.blocksPointer(x, y));
        assertTrue(overlay.mouseClicked(left(x, y), false /* doubleClick */));
        assertTrue(overlay.mouseDragged(left(x + 100, y + 30), 100, 30));
        assertTrue(overlay.mouseReleased(left(x + 100, y + 30)));
        var moved = new EntryRail(runtime).grip(WIDTH, HEIGHT);
        assertEquals(grip.x() + 100, moved.x());
        assertEquals(grip.y() + 30, moved.y());
        double mx = moved.x() + moved.width() / 2.0;
        double my = moved.y() + 2;
        assertTrue(overlay.mouseClicked(left(mx, my), false /* doubleClick */));
        assertTrue(overlay.mouseReleased(left(mx, my)));
        assertTrue(overlay.mouseClicked(left(mx, my), true /* doubleClick */));
        assertTrue(overlay.mouseReleased(left(mx, my)));
        assertNull(runtime.modern().railPosition());
        assertEquals(grip, new EntryRail(runtime).grip(WIDTH, HEIGHT));
    }

    @Test
    void railIsClampedIntoTheScreenAfterResizeOrDraggingOut() {
        // 拖出屏幕停在边上；屏幕变小（改窗口、改 GUI 缩放）按新大小夹回来，偏好里的值不改。
        var grip = new EntryRail(runtime).grip(WIDTH, HEIGHT);
        double x = grip.x() + 3;
        double y = grip.y() + 2;
        assertTrue(overlay.mouseClicked(left(x, y), false /* doubleClick */));
        assertTrue(overlay.mouseDragged(left(x + 2000, y + 2000), 2000, 2000));
        assertTrue(overlay.mouseReleased(left(x + 2000, y + 2000)));
        assertInside(WIDTH, HEIGHT);
        int small = 200;
        int low = 120;
        overlay.init(small, low);
        assertInside(small, low);
        overlay.init(WIDTH, HEIGHT);
        assertInside(WIDTH, HEIGHT);
    }

    @Test
    void resetLayoutFromTheAppearanceMenuAlsoResetsTheRail() {
        var grip = new EntryRail(runtime).grip(WIDTH, HEIGHT);
        assertTrue(overlay.mouseClicked(left(grip.x() + 3, grip.y() + 2), false /* doubleClick */));
        assertTrue(overlay.mouseDragged(left(grip.x() + 80, grip.y() + 50), 77, 48));
        assertTrue(overlay.mouseReleased(left(grip.x() + 80, grip.y() + 50)));
        assertNotNull(runtime.modern().railPosition());
        runtime.resetWindowLayout();
        assertNull(runtime.modern().railPosition());
    }

    private void assertInside(int width, int height) {
        var rail = new EntryRail(runtime);
        var grip = rail.grip(width, height);
        assertTrue(grip.x() >= 0 && grip.y() >= 0, grip.toString());
        assertTrue(grip.x() + grip.width() <= width, grip.toString());
        var cells = rail.cells(width, height);
        assertFalse(cells.isEmpty());
        for (var cell : cells) {
            var bounds = cell.bounds();
            assertTrue(bounds.x() + bounds.width() <= width && bounds.y() + bounds.height() <= height,
                    bounds + " 在 " + width + "×" + height + " 外");
        }
    }

    /** 左键按下再在原地松开。 */
    private boolean click(double x, double y) {
        boolean pressed = overlay.mouseClicked(left(x, y), false /* doubleClick */);
        boolean released = overlay.mouseReleased(left(x, y));
        return pressed && released;
    }

    private WindowState open(String feature, Rect bounds) {
        var windows = runtime.workspace().windows();
        var definition = runtime.catalog().windows().get(feature + "_window").definition();
        return windows.openOrFocus(definition, windows.key(definition.windowType(), "singleton"), bounds);
    }

    private static double cellCenterX() {
        return RAIL_CELL_LEFT + RAIL_CELL / 2.0;
    }

    private static double cellCenterY(int index) {
        return RAIL_FIRST_TOP + index * RAIL_CELL + RAIL_CELL / 2.0;
    }

    private static MouseButtonEvent left(double x, double y) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(GLFW.GLFW_MOUSE_BUTTON_LEFT, 0));
    }

    private static Screen backpack() {
        // 输入和布局不访问字体或客户端；无需 OpenGL 上下文。
        var screen = new Screen(null, null, null) {};
        screen.width = WIDTH;
        screen.height = HEIGHT;
        return screen;
    }
}
