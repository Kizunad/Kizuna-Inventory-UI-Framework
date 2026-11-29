package dev.kizuna.inventoryui.client;

import dev.kizuna.inventoryui.window.UiWindowManager.Rect;
import dev.kizuna.inventoryui.window.UiWindowManager.WindowKey;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.Util;

/**
 * 把窗口层挂到容器界面上的公共部件：框架用它把窗口挂到 E 背包（生存页和创造页）。
 * 挂上以后窗口浮在背包内容之上、手里的物品和物品说明之下；鼠标和键盘先给窗口这一层，它没接的再给背包。
 * 每一版界面在背包上画什么、怎么接输入，由当前界面版本给出的 {@link BackpackOverlay} 决定；
 * 玩家在背包里切换版本后，下一次输入或下一帧换成另一版的那一层。所有调用都在客户端线程。
 */
public final class BackpackWindows {
    /** 原版鼠标双击的判定间隔，毫秒；Fabric 的点击事件不带双击标记，这里按同一规则自己判。 */
    private static final long DOUBLE_CLICK_MILLIS = 250;
    private static Hosted current;

    private BackpackWindows() {}

    /** 框架初始化时调用一次：E 背包的生存页和创造页都挂上窗口层。 */
    static void install(ClientRuntime runtime) {
        mount(runtime, screen -> screen instanceof InventoryScreen || screen instanceof CreativeModeInventoryScreen);
    }

    /**
     * 让符合条件的容器界面挂上窗口层。同一时刻只有当前显示的那块界面挂着；
     * 界面初始化和改尺寸时重新挂，关闭时撤下，窗口本身留在窗口模型里，下次打开照旧摆出来。
     */
    public static void mount(ClientRuntime runtime, Predicate<Screen> hosts) {
        Objects.requireNonNull(runtime);
        Objects.requireNonNull(hosts);
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            // 生存页初始化时可能当场换成创造页：只挂确实显示着的那块容器界面。
            if (!(screen instanceof AbstractContainerScreen<?>) || !hosts.test(screen)
                    || client.gui.screen() != screen) {
                return;
            }
            var hosted = current;
            if (hosted == null || hosted.screen != screen) {
                hosted = new Hosted(runtime, screen);
                current = hosted;
            }
            hosted.init(width, height);
            listen(hosted);
        });
    }

    private static void listen(Hosted hosted) {
        // Fabric 在每次初始化时重建逐屏事件，这里跟着重新登记；返回 false 表示窗口层接了，背包不再处理。
        Screen screen = hosted.screen;
        ScreenEvents.afterForeground(screen).register(
                (shown, context, mouseX, mouseY, delta) -> hosted.overlay().extract(context, mouseX, mouseY, delta));
        ScreenMouseEvents.allowMouseClick(screen).register((shown, event) -> !hosted.click(event));
        ScreenMouseEvents.allowMouseDrag(screen).register((shown, event, dx, dy) -> !hosted.drag(event, dx, dy));
        ScreenMouseEvents.allowMouseRelease(screen).register((shown, event) -> !hosted.release(event));
        ScreenMouseEvents.allowMouseScroll(screen).register(
                (shown, x, y, scrollX, scrollY) -> !hosted.overlay().mouseScrolled(x, y, scrollX, scrollY));
        ScreenKeyboardEvents.allowKeyPress(screen).register((shown, event) -> !hosted.overlay().keyPressed(event));
        ScreenKeyboardEvents.allowKeyRelease(screen).register((shown, event) -> !hosted.overlay().keyReleased(event));
        ScreenKeyboardEvents.allowCharType(screen).register((shown, event) -> !hosted.overlay().charTyped(event));
        ScreenEvents.remove(screen).register(shown -> {
            hosted.close();
            if (current == hosted) {
                current = null;
            }
        });
    }

    /** 这块界面挂着窗口层，并且指针落在这一层画的东西上；容器界面据此不显示底下格子的悬停。 */
    public static boolean blocksPointer(Screen screen, double x, double y) {
        var hosted = current;
        return hosted != null && hosted.screen == screen && hosted.overlay().blocksPointer(x, y);
    }

    /**
     * 挂着窗口层的这块界面上，新版入口列里某一格的屏幕矩形；key 是功能 ID，「外观」格是 {@code kiui:appearance}。
     * 旧版、没挂着、或这一格放不下没画时为空。验收和别的模组用它找格子，不用照抄排版尺寸。
     */
    public static Optional<Rect> entryBounds(Screen screen, String key) {
        var hosted = current;
        if (hosted == null || hosted.screen != screen) {
            return Optional.empty();
        }
        return hosted.overlay().entryBounds(key);
    }

    /** 关掉最上面一个展开着的窗口；收成小窗或底栏卡片的不算。关了返回 true。 */
    static boolean closeTopWindow(ClientRuntime runtime, Consumer<WindowKey> close) {
        for (var state : runtime.workspace().windowBar().reversed()) {
            if (!state.minimized()) {
                close.accept(state.key());
                return true;
            }
        }
        return false;
    }

    /** 最上面的展开窗里有输入框正在打字；这时按键都归窗口，不让背包拿去关页面或丢物品。 */
    static boolean typing(ClientRuntime runtime) {
        for (var state : runtime.workspace().windowBar().reversed()) {
            if (!state.minimized()) {
                var view = runtime.view(state.key());
                return view != null && view.typing();
            }
        }
        return false;
    }

    /** 一块挂着窗口层的容器界面，和当前界面版本给它的那一层。 */
    private static final class Hosted {
        private final ClientRuntime runtime;
        private final Screen screen;
        private BackpackOverlay overlay;
        private int width;
        private int height;
        private long lastClick;
        private int lastButton = -1;
        /** 按下时归了窗口层的鼠标键：之后的拖动和松开也归它，背包不会把松开当成放下或丢出物品。 */
        private final Set<Integer> held = new HashSet<>();

        Hosted(ClientRuntime runtime, Screen screen) {
            this.runtime = runtime;
            this.screen = screen;
        }

        void init(int width, int height) {
            this.width = width;
            this.height = height;
            overlay().init(width, height);
        }

        BackpackOverlay overlay() {
            // 玩家刚切了版本：撤下旧版那一层，换上新版本给的一层并按当前尺寸挂好。
            if (overlay == null || overlay.version() != runtime.uiVersion()) {
                if (overlay != null) {
                    overlay.close();
                }
                overlay = runtime.backpackOverlay(screen);
                if (width > 0 && height > 0) {
                    overlay.init(width, height);
                }
            }
            return overlay;
        }

        boolean click(MouseButtonEvent event) {
            long now = Util.getMillis();
            boolean doubleClick = event.button() == lastButton && now - lastClick < DOUBLE_CLICK_MILLIS;
            lastClick = now;
            lastButton = event.button();
            boolean taken = overlay().mouseClicked(event, doubleClick);
            if (taken) {
                held.add(event.button());
            }
            return taken;
        }

        boolean drag(MouseButtonEvent event, double dx, double dy) {
            return overlay().mouseDragged(event, dx, dy) || held.contains(event.button());
        }

        boolean release(MouseButtonEvent event) {
            // 窗口层先收尾自己的拖动；按下归了它的，松开也不再交给背包。
            boolean taken = overlay().mouseReleased(event);
            boolean owned = held.remove(event.button());
            return taken || owned;
        }

        void close() {
            if (overlay != null) {
                overlay.close();
            }
        }
    }
}
