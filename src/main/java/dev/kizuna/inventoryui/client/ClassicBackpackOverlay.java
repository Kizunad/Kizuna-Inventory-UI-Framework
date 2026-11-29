package dev.kizuna.inventoryui.client;

import dev.kizuna.inventoryui.window.UiWindowManager.Rect;
import dev.kizuna.inventoryui.workspace.UiVersion;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.lwjgl.glfw.GLFW;

/**
 * 旧版界面叠在 E 背包上的一层：整套旧版工作台（顶栏菜单、窗口、底栏卡片）照原样画在背包上，
 * 外加一个切换按钮。指针落在工作台画的东西上时输入归工作台，其余交给背包。
 */
final class ClassicBackpackOverlay implements BackpackOverlay {
    private final ClientRuntime runtime;
    private final Screen backpack;
    private final ClassicBackpackShell shell;
    private int width;
    private int height;

    ClassicBackpackOverlay(ClientRuntime runtime, Screen backpack) {
        this.runtime = runtime;
        this.backpack = backpack;
        this.shell = new ClassicBackpackShell(runtime, backpack);
    }

    @Override
    public UiVersion version() {
        return UiVersion.CLASSIC;
    }

    @Override
    public void init(int width, int height) {
        // 工作台挂窗口层时，运行时把这一层记在背包名下：活动宿主、状态图标让位和窗口打开都认背包。
        this.width = width;
        this.height = height;
        runtime.embed(shell, backpack);
        shell.init(width, height);
    }

    @Override
    public void extract(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        shell.extractRenderState(context, mouseX, mouseY, delta);
        if (switchShown()) {
            context.nextStratum();
            BackpackSwitch.extract(context, runtime, BackpackSwitch.bounds(width, height), mouseX, mouseY);
        }
    }

    private boolean switchShown() {
        // 工作台展开的菜单伸到切换按钮那里时让菜单完整可用，按钮等菜单收起再出现；窗口照旧压在按钮下面。
        var bounds = BackpackSwitch.bounds(width, height);
        double centerX = bounds.x() + bounds.width() / 2.0;
        double centerY = bounds.y() + bounds.height() / 2.0;
        return !shell.coversPointer(centerX, centerY);
    }

    private boolean onSwitch(double x, double y) {
        return switchShown() && BackpackSwitch.bounds(width, height).contains(x, y);
    }

    @Override
    public Optional<Rect> entryBounds(String key) {
        // 旧版没有入口列。
        return Optional.empty();
    }

    @Override
    public boolean blocksPointer(double x, double y) {
        // 弹出菜单打开时窗口层在框外也拦点击，blocksPointer 已含这一条。
        return onSwitch(x, y)
                || shell.coversPointer(x, y)
                || runtime.layer(backpack).map(layer -> layer.blocksPointer(x, y)).orElse(false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        // 切换按钮压在最上面；落在工作台画的东西上就整次点击归工作台，哪怕工作台自己没有动作。
        if (onSwitch(event.x(), event.y())) {
            if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                runtime.uiVersion(BackpackSwitch.target(version()));
            }
            return true;
        }
        if (!blocksPointer(event.x(), event.y())) {
            return false;
        }
        shell.mouseClicked(event, doubleClick);
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return shell.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return shell.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (!blocksPointer(x, y)) {
            return false;
        }
        shell.mouseScrolled(x, y, scrollX, scrollY);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // Esc 由工作台按原顺序处理，走到底时 ClassicBackpackShell.onClose 关窗或关背包。
        if (shell.keyPressed(event)) {
            return true;
        }
        return typingInShell() || BackpackWindows.typing(runtime);
    }

    private boolean typingInShell() {
        // 功能菜单的搜索框、尺寸输入框在打字时，字母键不能被背包当成关背包。
        return shell.getFocused() instanceof EditBox box && box.isFocused() && box.canConsumeInput();
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        return shell.keyReleased(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return shell.charTyped(event);
    }

    @Override
    public void close() {
        shell.removed();
    }
}
