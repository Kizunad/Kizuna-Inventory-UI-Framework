package dev.kizuna.inventoryui.client;

import dev.kizuna.inventoryui.window.UiWindowManager.Rect;
import dev.kizuna.inventoryui.workspace.RailPosition;
import dev.kizuna.inventoryui.workspace.UiVersion;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.lwjgl.glfw.GLFW;

/**
 * 新版界面叠在 E 背包上的一层：左边一列入口图标、底下的切换按钮，窗口摆在入口列右边。
 * 窗口的画法和输入沿用新版窗口层，收小的窗口就地画成小窗。
 */
final class ModernBackpackOverlay implements BackpackOverlay {
    /** 外观菜单离入口格右边的距离，GUI 像素。 */
    private static final int MENU_GAP = 2;
    private final ClientRuntime runtime;
    private final Screen backpack;
    private final EntryRail rail;
    private ModernWindowLayer layer;
    /** 左键按在入口列上，还没松手：在哪按的、按的哪一格、那时入口列在哪、拖开了没有。 */
    private RailPress railPress;
    private int width;
    private int height;

    ModernBackpackOverlay(ClientRuntime runtime, Screen backpack) {
        this.runtime = runtime;
        this.backpack = backpack;
        this.rail = new EntryRail(runtime);
    }

    @Override
    public UiVersion version() {
        return UiVersion.MODERN;
    }

    @Override
    public void init(int width, int height) {
        // 窗口的可用区从入口列右边开始，到屏幕右下角为止。
        this.width = width;
        this.height = height;
        int left = Math.min(rail.reservedWidth(width, height), Math.max(0, width - 1));
        var viewport = new Rect(left, 0, Math.max(1, width - left), Math.max(1, height));
        layer = (ModernWindowLayer) runtime.attach(backpack, viewport);
    }

    @Override
    public void extract(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // 窗口在下，入口列和切换按钮另起一层压在窗口上，右键菜单和拖着的物品最上。
        layer.extractWindows(context, mouseX, mouseY, delta);
        context.nextStratum();
        rail.extract(context, width, height, mouseX, mouseY);
        BackpackSwitch.extract(context, runtime, BackpackSwitch.bounds(width, height), mouseX, mouseY);
        layer.extractOverlay(context, mouseX, mouseY);
    }

    @Override
    public Optional<Rect> entryBounds(String key) {
        return rail.bounds(width, height, key);
    }

    @Override
    public boolean blocksPointer(double x, double y) {
        return BackpackSwitch.bounds(width, height).contains(x, y)
                || rail.covers(width, height, x, y)
                || layer.blocksPointer(x, y);
    }

    private record RailPress(double x, double y, EntryRail.Cell cell, RailPosition origin, boolean dragging) {
        RailPress dragged() {
            return new RailPress(x, y, cell, origin, true);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        // 弹出菜单和拖动先收尾；切换按钮和入口列压在窗口上，先于窗口命中；都没点到才看窗口。
        if (layer.clickOverlay(event)) {
            return true;
        }
        double x = event.x();
        double y = event.y();
        if (BackpackSwitch.bounds(width, height).contains(x, y)) {
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                runtime.uiVersion(BackpackSwitch.target(version()));
            }
            return true;
        }
        if (rail.covers(width, height, x, y)) {
            // 入口列上的左键先记下来：拖开了是挪入口列，没拖开松手才算点了那一格。双击把手复位。
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                if (doubleClick && rail.grip(width, height).contains(x, y)) {
                    rail.reset();
                    // 复位后这次松开仍归入口列（不点任何格子），不漏给背包或窗口。
                    railPress = new RailPress(x, y, null /* cell */, rail.origin(width, height), false /* dragging */);
                } else {
                    railPress = new RailPress(x, y, rail.hit(width, height, x, y), rail.origin(width, height),
                            false /* dragging */);
                }
            }
            return true;
        }
        return layer.mouseClicked(event, doubleClick);
    }

    private void press(EntryRail.Cell cell) {
        switch (cell.item()) {
            case EntryIcon entry -> toggle(entry.feature());
            case AppearanceItem appearance -> openAppearance(cell.bounds());
        }
    }

    private void openAppearance(Rect cell) {
        // 外观菜单从格子右边弹出；再点一次格子时，菜单外的点击先把它收起（窗口层的弹出菜单规则）。
        layer.cancelInput();
        int x = cell.x() + cell.width() + MENU_GAP;
        runtime.contextMenu().open(x, cell.y(), AppearanceMenu.actions(runtime), () -> true);
    }

    private void toggle(String feature) {
        // 开着就关掉这个功能的所有窗口（包括收成的小窗）；没开且有权限就打开并聚焦。
        if (rail.open(feature)) {
            String type = runtime.catalog().features().get(feature).windowType();
            for (var state : List.copyOf(runtime.workspace().windowBar())) {
                if (state.key().windowType().equals(type)) {
                    layer.closeWindow(state.key());
                }
            }
            return;
        }
        if (runtime.workspace().canOpen(feature)) {
            layer.cancelInput();
            runtime.open(feature, null);
        }
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (railPress != null && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            double moveX = event.x() - railPress.x();
            double moveY = event.y() - railPress.y();
            if (!railPress.dragging()
                    && Math.max(Math.abs(moveX), Math.abs(moveY)) > EntryRail.DRAG_SLOP) {
                railPress = railPress.dragged();
            }
            if (railPress.dragging()) {
                var origin = railPress.origin();
                rail.drag(new RailPosition(origin.x() + (int) Math.round(moveX), origin.y() + (int) Math.round(moveY)),
                        width, height);
            }
            return true;
        }
        return layer.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (railPress != null && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            var press = railPress;
            railPress = null;
            if (press.dragging()) {
                rail.drop(width, height);
            } else if (press.cell() != null) {
                // 没拖开：松手时还在按下的那一格上才算点击。
                var released = rail.hit(width, height, event.x(), event.y());
                if (released != null && released.item().key().equals(press.cell().item().key())) {
                    press(released);
                }
            }
            return true;
        }
        return layer.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        // 入口列和切换按钮上的滚轮不往下传；其余交给窗口层，没落在窗口上就还给背包。
        if (layer.scrollOverlay(scrollY)) {
            return true;
        }
        if (BackpackSwitch.bounds(width, height).contains(x, y) || rail.covers(width, height, x, y)) {
            return true;
        }
        return layer.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // 窗口层先处理拖动、菜单和活动窗口；Esc 没人接时关最上面的展开窗，一个都没有才让背包关。
        if (layer.keyPressed(event)) {
            return true;
        }
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            return BackpackWindows.closeTopWindow(runtime, layer::closeWindow);
        }
        return BackpackWindows.typing(runtime);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        return layer.keyReleased(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return layer.charTyped(event);
    }

    @Override
    public void close() {
        // 拖到一半关掉背包：不存半截的位置。
        railPress = null;
        rail.cancelDrag();
        layer.detach();
    }
}
