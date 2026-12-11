package dev.kizuna.inventoryui.demo;

import dev.kizuna.inventoryui.client.ClientModule;
import dev.kizuna.inventoryui.client.InventoryUiClient;
import dev.kizuna.inventoryui.theme.BuiltinThemes;
import dev.kizuna.inventoryui.window.UiWindowManager;
import dev.kizuna.inventoryui.workspace.UiVersion;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** 开发演示启动后打开工作台；smoke 模式截屏并退出，不连接业务服务器。 */
public final class DemoClient implements ClientModInitializer {
    // 演示窗口使用物理像素尺寸，点击坐标则按固定 GUI scale 的逻辑像素书写。
    private static final int WINDOW_WIDTH = 1280;
    private static final int WINDOW_HEIGHT = 720;
    private static final int GUI_SCALE = 2;
    private static final int INVENTORY_WINDOW_X = 20;
    private static final int INVENTORY_WINDOW_Y = 38;
    private static final int STATUS_WINDOW_X = 306;
    private static final int STATUS_WINDOW_Y = 60;

    // smoke 时间线按客户端 tick 编排，预留资源加载和界面绘制时间。
    private static final int SMOKE_TIMEOUT_TICKS = 1200;
    private static final int ACCEPT_MOVE_TICK = 20;
    private static final int REJECT_MOVE_TICK = 30;
    private static final int SWITCH_THEME_TICK = 40;
    private static final int CAPTURE_LIGHT_THEME_TICK = 45;
    private static final int OPEN_HUD_TICK = 50;
    private static final int CAPTURE_HUD_TICK = 55;
    private static final int RESTORE_THEME_TICK = 60;
    private static final int CANCEL_DRAG_TICK = 65;
    private static final int CAPTURE_WORKSPACE_TICK = 80;
    private static final int OPEN_CASE_TICK = 90;
    private static final int TRANSFER_TICK = 100;
    private static final int SPLIT_TICK = 110;
    private static final int BIND_TICK = 140;
    private static final int CAPTURE_FRAMEWORK_TICK = 130;
    private static final int OPEN_COMPONENTS_TICK = 132;
    private static final int CAPTURE_COMPONENTS_TICK = 145;
    private static final int OPEN_SIZE_TICK = 155;
    private static final int APPLY_SIZE_TICK = 160;
    private static final int PIN_WINDOW_TICK = 170;
    private static final int MINIMIZE_WINDOW_TICK = 180;
    private static final int RESTORE_WINDOW_TICK = 190;
    private static final int CAPTURE_MINIMIZED_TICK = 185;
    private static final int MINIMIZE_COMPONENTS_TICK = 202;
    private static final int CLOSE_MINIMIZED_TICK = 206;
    private static final int CAPTURE_CHROME_TICK = 200;
    private static final int OPEN_BACKGROUNDS_TICK = 210;
    private static final int CAPTURE_BACKGROUNDS_TICK = 220;
    private static final int THEME_MENU_TICK = 230;
    private static final int FINISH_SMOKE_TICK = 270;
    private static final String SMOKE_OK = "KIUI_DEMO_SMOKE_OK";
    private static final int SIZE_ACTION_OFFSET = 75;
    private static final int PIN_ACTION_OFFSET = 31;
    private static final int MINIMIZE_ACTION_OFFSET = 53;
    private static final int HEADER_CLICK_Y = 10;
    private static final int CASE_WINDOW_X = 330;
    private static final int CASE_WINDOW_Y = 60;
    private static final int FRUIT_COLUMN = 3;
    private static final int FRUIT_ROW = 1;
    // 第一张卡片是前面缩小的共享状态窗口，本段验证第二张卡片，确保操作不串到相邻窗口。
    private static final int MINIMIZED_RESTORE_X = 240;
    private static final int MINIMIZED_CLOSE_X = 258;
    private static final int MINIMIZED_Y_FROM_BOTTOM = 13;
    private static final int COMPONENT_WINDOW_WIDTH = 245;
    private static final int COMPONENT_WINDOW_HEIGHT = 245;

    // 相对库存窗口左上角的测试命中点，移动距离由示例网格格子尺寸推导。
    private static final int GRID_GRAB_X = 10;
    private static final int GRID_GRAB_Y = 30;
    private static final int ACCEPT_MOVE_COLUMNS = 3;
    private static final int REJECT_MOVE_COLUMNS = 2;
    private static final int ACCEPT_MOVE_DISTANCE = ACCEPT_MOVE_COLUMNS * DemoModule.CELL_SIZE;
    private static final int REJECT_MOVE_DISTANCE = REJECT_MOVE_COLUMNS * DemoModule.CELL_SIZE;
    private static final int MOVED_ITEM_GRAB_X = GRID_GRAB_X + ACCEPT_MOVE_DISTANCE;
    private static final int REJECT_BUTTON_X = 14;
    private static final int REJECT_BUTTON_Y = 118;
    private static final int HUD_MENU_X = 100;
    private static final int HUD_MENU_Y = 12;

    private boolean opened;
    private boolean displayPrepared;
    private int ticks;
    private int totalTicks;
    private UiWindowManager.WindowState inventory;
    private UiWindowManager.WindowState status;
    private UiWindowManager.WindowState storage;
    private UiWindowManager.WindowState components;
    private ThemeJourney themeJourney;
    private SceneSmoke sceneSmoke;

    @Override
    public void onInitializeClient() {
        if (Boolean.getBoolean("kiui.modernSmoke")) {
            // 新版界面有自己的一条冒烟，不和下面旧版的流程混跑。
            ModernSmoke.register();
            return;
        }
        if (Boolean.getBoolean("kiui.sceneSmoke")) {
            // 只验示范组件的那一条，不走下面工作台的流程。
            SceneSoloSmoke.register();
            return;
        }
        // 普通演示停留在可交互工作台；只有显式启用 smoke 才自动操作、截屏并退出。
        ClientTickEvents.END_CLIENT_TICK.register(
                client -> {
                    boolean smoke = Boolean.getBoolean("kiui.smoke");
                    if (smoke && ++totalTicks > SMOKE_TIMEOUT_TICKS) {
                        throw new IllegalStateException("demo smoke timed out");
                    }
                    if (client.gui.screen() instanceof AccessibilityOnboardingScreen) {
                        client.gui.setScreen(new TitleScreen());
                    }
                    if (!opened
                            && client.gui.screen() instanceof TitleScreen
                            && client.gui.overlay() == null) {
                        // 等待资源加载遮罩消失再打开窗口，确保 owo 组件能够正确挂载和测量。
                        if (!displayPrepared) {
                            GLFW.glfwSetWindowSize(client.getWindow().handle(), WINDOW_WIDTH, WINDOW_HEIGHT);
                            client.options.guiScale().set(GUI_SCALE);
                            client.resizeGui();
                            displayPrepared = true;
                            return;
                        }
                        // GLFW 的尺寸回调在后续帧到达；用最终视口开窗，避免拖动位置被旧视口裁切。
                        if (client.getWindow().getGuiScaledWidth() != WINDOW_WIDTH / GUI_SCALE
                                || client.getWindow().getGuiScaledHeight() != WINDOW_HEIGHT / GUI_SCALE) {
                            return;
                        }
                        var runtime = InventoryUiClient.runtime();
                        // 这套演示走的是旧版界面：整屏工作台、底栏卡片、尺寸输入和整窗锁。
                        runtime.uiVersion(UiVersion.CLASSIC);
                        runtime.openWorkspace();
                        inventory = runtime.open("demo:inventory", null);
                        placeWindow(inventory, INVENTORY_WINDOW_X, INVENTORY_WINDOW_Y);
                        status = runtime.open("demo:status", null);
                        placeWindow(status, STATUS_WINDOW_X, STATUS_WINDOW_Y);
                        opened = true;
                    }
                    if (opened && smoke && ticks == ACCEPT_MOVE_TICK) {
                        // 从真实组件的鼠标入口发起移动，确认回调产生新的模拟权威版本。
                        var screen = client.gui.screen();
                        var bounds = inventory.bounds();
                        double x = bounds.x() + GRID_GRAB_X;
                        double y = bounds.y() + GRID_GRAB_Y;
                        screen.mouseClicked(mouse(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT), false);
                        require(InventoryUiClient.runtime().drag().current() != null,
                                "grid press must start dragging at " + x + "," + y + "; window=" + bounds);
                        screen.mouseDragged(mouse(
                                x + ACCEPT_MOVE_DISTANCE,
                                y,
                                GLFW.GLFW_MOUSE_BUTTON_LEFT),
                                ACCEPT_MOVE_DISTANCE,
                                0);
                        require(InventoryUiClient.runtime().drag().current() != null,
                                "grid drag must retain its payload");
                        screen.mouseReleased(mouse(
                                x + ACCEPT_MOVE_DISTANCE, y, GLFW.GLFW_MOUSE_BUTTON_LEFT));
                        require(
                                demo().revision() == 1,
                                "drag must submit an accepted move through the component");
                    }
                    if (opened && smoke && ticks == REJECT_MOVE_TICK) {
                        // 同一拖动路径被模拟端拒绝后，库存版本和原位置应保持不变。
                        var screen = client.gui.screen();
                        var bounds = inventory.bounds();
                        screen.mouseClicked(mouse(
                                bounds.x() + REJECT_BUTTON_X,
                                bounds.y() + REJECT_BUTTON_Y,
                                GLFW.GLFW_MOUSE_BUTTON_LEFT), false);
                        screen.mouseReleased(mouse(
                                bounds.x() + REJECT_BUTTON_X,
                                bounds.y() + REJECT_BUTTON_Y,
                                GLFW.GLFW_MOUSE_BUTTON_LEFT));
                        double x = bounds.x() + MOVED_ITEM_GRAB_X;
                        double y = bounds.y() + GRID_GRAB_Y;
                        screen.mouseClicked(mouse(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT), false);
                        screen.mouseDragged(mouse(
                                x + REJECT_MOVE_DISTANCE,
                                y,
                                GLFW.GLFW_MOUSE_BUTTON_LEFT),
                                REJECT_MOVE_DISTANCE,
                                0);
                        screen.mouseReleased(mouse(
                                x + REJECT_MOVE_DISTANCE, y, GLFW.GLFW_MOUSE_BUTTON_LEFT));
                        require(
                                demo().revision() == 1,
                                "rejected move must preserve the authoritative snapshot");
                    }
                    if (opened && smoke && ticks == SWITCH_THEME_TICK) {
                        // 验证恢复单例不会重新创建窗口，并切换主题和背景触发真实绘制。
                        var runtime = InventoryUiClient.runtime();
                        runtime.workspace().windows().minimize(status.key());
                        require(
                                runtime.open("demo:status", null) == status && !status.minimized(),
                                "opening a singleton must restore the same window");
                        runtime.theme(BuiltinThemes.LIGHT.id());
                        runtime.background("demo:stone");
                    }
                    if (opened && smoke && ticks == CAPTURE_LIGHT_THEME_TICK) {
                        // 在菜单覆盖网格前记录浅色主题，验证同一网格实例随主题切换更新颜色。
                        Screenshot.grab(
                                client.gameDirectory,
                                "theme-light.png",
                                client.gameRenderer.mainRenderTarget(),
                                1,
                                message -> {});
                    }
                    if (opened && smoke && ticks == RESTORE_THEME_TICK) {
                        InventoryUiClient.runtime().theme(BuiltinThemes.INK_JADE.id());
                        InventoryUiClient.runtime().background(null);
                    }
                    if (opened && smoke && ticks == OPEN_HUD_TICK) {
                        // 打开 HUD 管理入口，使真实绘制器在没有游戏世界时也参与验收。
                        client.gui.screen().mouseClicked(mouse(
                                HUD_MENU_X, HUD_MENU_Y, GLFW.GLFW_MOUSE_BUTTON_LEFT), false);
                        client.gui.screen().mouseReleased(mouse(
                                HUD_MENU_X, HUD_MENU_Y, GLFW.GLFW_MOUSE_BUTTON_LEFT));
                    }
                    if (opened && smoke && ticks == CAPTURE_HUD_TICK) {
                        Screenshot.grab(
                                client.gameDirectory,
                                "hud-preview.png",
                                client.gameRenderer.mainRenderTarget(),
                                1,
                                message -> {});
                    }
                    if (opened && smoke && ticks == CANCEL_DRAG_TICK) {
                        // 在拖动中关闭工作台，再重开并释放鼠标，旧交互不得补发移动请求。
                        client.gui.screen().keyPressed(new KeyEvent(GLFW.GLFW_KEY_ESCAPE, 0, 0));
                        InventoryUiClient.runtime().open("demo:inventory", null);
                        var bounds = inventory.bounds();
                        client.gui.screen().mouseClicked(mouse(
                                bounds.x() + MOVED_ITEM_GRAB_X,
                                bounds.y() + GRID_GRAB_Y,
                                GLFW.GLFW_MOUSE_BUTTON_LEFT), false);
                        client.gui.screen().onClose();
                        InventoryUiClient.runtime().openWorkspace();
                        client.gui.screen().mouseReleased(mouse(
                                bounds.x() + MOVED_ITEM_GRAB_X + REJECT_MOVE_DISTANCE,
                                bounds.y() + GRID_GRAB_Y,
                                GLFW.GLFW_MOUSE_BUTTON_LEFT));
                        require(
                                demo().revision() == 1,
                                "closing a workspace must cancel an in-progress drag");
                    }
                    if (opened && smoke && ++ticks == CAPTURE_WORKSPACE_TICK) {
                        Screenshot.grab(
                                client.gameDirectory,
                                "workspace.png",
                                client.gameRenderer.mainRenderTarget(),
                                1,
                                message -> {});
                    }
                    if (opened && smoke && ticks == OPEN_CASE_TICK) {
                        var runtime = InventoryUiClient.runtime();
                        runtime.workspace().windows().minimize(status.key());
                        storage = runtime.open("demo:case", null);
                        placeWindow(storage, CASE_WINDOW_X, CASE_WINDOW_Y);
                    }
                    if (opened && smoke && ticks == TRANSFER_TICK) {
                        // 跨窗口释放必须到达鼠标下的容器，而不是回到来源窗口组件树。
                        var screen = client.gui.screen();
                        screen.mouseClicked(mouse(
                                inventory.bounds().x() + MOVED_ITEM_GRAB_X,
                                inventory.bounds().y() + GRID_GRAB_Y,
                                GLFW.GLFW_MOUSE_BUTTON_LEFT), false);
                        screen.mouseReleased(mouse(
                                storage.bounds().x() + GRID_GRAB_X,
                                storage.bounds().y() + GRID_GRAB_Y,
                                GLFW.GLFW_MOUSE_BUTTON_LEFT));
                        require(
                                demo().snapshot().placements().stream()
                                        .anyMatch(
                                                value ->
                                                        value.item().instanceId().equals("tool-1")
                                                                && value.containerId()
                                                                        .equals("case")),
                                "cross-window release must move to the target container");
                    }
                    if (opened && smoke && ticks == SPLIT_TICK) {
                        // 中键拆半堆并跨窗落下，源堆数量与服务器分配的新实例同时更新。
                        var screen = client.gui.screen();
                        screen.mouseClicked(mouse(
                                inventory.bounds().x()
                                        + GRID_GRAB_X
                                        + FRUIT_COLUMN * DemoModule.CELL_SIZE,
                                inventory.bounds().y()
                                        + GRID_GRAB_Y
                                        + FRUIT_ROW * DemoModule.CELL_SIZE,
                                GLFW.GLFW_MOUSE_BUTTON_MIDDLE), false);
                        screen.mouseReleased(mouse(
                                storage.bounds().x() + GRID_GRAB_X,
                                storage.bounds().y() + GRID_GRAB_Y + DemoModule.CELL_SIZE,
                                GLFW.GLFW_MOUSE_BUTTON_MIDDLE));
                        require(
                                demo().snapshot().placements().stream()
                                                .filter(
                                                        value ->
                                                                value.item()
                                                                        .itemId()
                                                                        .equals("demo:fruit"))
                                                .mapToInt(value -> value.item().count())
                                                .sum()
                                        == 8,
                                "split must conserve total count");
                        require(
                                demo().snapshot().placements().stream()
                                                .filter(
                                                        value ->
                                                                value.item()
                                                                        .itemId()
                                                                        .equals("demo:fruit"))
                                                .count()
                                        == 2,
                                "split must create two authoritative stacks");
                    }
                    if (opened && smoke && ticks == BIND_TICK) {
                        // 注册槽位由模块组件承载；移除自动底栏后仍应收到同样的绑定意图。
                        var before = demo().snapshot();
                        var screen = client.gui.screen();
                        screen.mouseClicked(mouse(
                                storage.bounds().x() + GRID_GRAB_X,
                                storage.bounds().y() + GRID_GRAB_Y,
                                GLFW.GLFW_MOUSE_BUTTON_LEFT), false);
                        screen.mouseReleased(mouse(
                                components.bounds().x() + GRID_GRAB_X,
                                components.bounds().y() + GRID_GRAB_Y,
                                GLFW.GLFW_MOUSE_BUTTON_LEFT));
                        require(
                                demo().hasBinding(),
                                "registered slot component must receive drag payload");
                        require(
                                demo().snapshot().equals(before),
                                "binding must not move inventory items");
                    }
                    if (opened && smoke && ticks == CAPTURE_FRAMEWORK_TICK) {
                        Screenshot.grab(
                                client.gameDirectory,
                                "framework.png",
                                client.gameRenderer.mainRenderTarget(),
                                1,
                                message -> {});
                    }
                    if (opened && smoke && ticks == OPEN_COMPONENTS_TICK) {
                        var runtime = InventoryUiClient.runtime();
                        components = runtime.open("demo:components", null);
                        runtime.workspace()
                                .windows()
                                .resize(
                                        components.key(),
                                        Integer.toString(COMPONENT_WINDOW_WIDTH),
                                        Integer.toString(COMPONENT_WINDOW_HEIGHT));
                        placeWindow(components, INVENTORY_WINDOW_X, INVENTORY_WINDOW_Y);
                    }
                    if (opened && smoke && ticks == CAPTURE_COMPONENTS_TICK) {
                        Screenshot.grab(
                                client.gameDirectory,
                                "components.png",
                                client.gameRenderer.mainRenderTarget(),
                                1,
                                message -> {});
                    }
                    if (opened && smoke && ticks == OPEN_SIZE_TICK) {
                        // 从真实标题栏进入宽高输入，覆盖外框动作与文本焦点接线。
                        var runtime = InventoryUiClient.runtime();
                        runtime.open("demo:inventory", null);
                        click(
                                client.gui.screen(),
                                inventory.bounds().x()
                                        + inventory.bounds().width()
                                        - SIZE_ACTION_OFFSET,
                                inventory.bounds().y() + HEADER_CLICK_Y);
                    }
                    if (opened && smoke && ticks == APPLY_SIZE_TICK) {
                        var screen = client.gui.screen();
                        for (int i = 0; i < 10; i++) {
                            screen.keyPressed(new KeyEvent(GLFW.GLFW_KEY_BACKSPACE, 0, 0));
                        }
                        for (char digit : "320".toCharArray()) {
                            screen.charTyped(new CharacterEvent(digit));
                        }
                        screen.keyPressed(new KeyEvent(GLFW.GLFW_KEY_ENTER, 0, 0));
                        require(
                                inventory.desiredBounds().width() == 320,
                                "size editor must apply typed width");
                    }
                    if (opened && smoke && ticks == PIN_WINDOW_TICK) {
                        click(
                                client.gui.screen(),
                                inventory.bounds().x()
                                        + inventory.bounds().width()
                                        - PIN_ACTION_OFFSET,
                                inventory.bounds().y() + HEADER_CLICK_Y);
                        require(
                                inventory.hudVisible(),
                                "title pin action must expose the existing window to HUD");
                    }
                    if (opened && smoke && ticks == MINIMIZE_WINDOW_TICK) {
                        click(
                                client.gui.screen(),
                                inventory.bounds().x()
                                        + inventory.bounds().width()
                                        - MINIMIZE_ACTION_OFFSET,
                                inventory.bounds().y() + HEADER_CLICK_Y);
                        require(
                                inventory.minimized() && !inventory.hudVisible(),
                                "minimize must also hide pinned HUD");
                    }
                    if (opened && smoke && ticks == CAPTURE_MINIMIZED_TICK) {
                        Screenshot.grab(
                                client.gameDirectory,
                                "minimized-windows.png",
                                client.gameRenderer.mainRenderTarget(),
                                1,
                                message -> {});
                    }
                    if (opened && smoke && ticks == RESTORE_WINDOW_TICK) {
                        // 直接点击底部恢复按钮，验证布局与命中区，而不是绕过界面调用 open。
                        click(
                                client.gui.screen(),
                                MINIMIZED_RESTORE_X,
                                client.getWindow().getGuiScaledHeight() - MINIMIZED_Y_FROM_BOTTOM);
                        require(
                                !inventory.minimized() && !inventory.scope().isClosed(),
                                "bottom restore must keep the same live window");
                        require(inventory.hudVisible(), "restore must retain the HUD pin");
                        require(
                                status.minimized(),
                                "restoring a card must not restore its neighbor");
                        verifyLocalBackground(client);
                    }
                    if (opened && smoke && ticks == MINIMIZE_COMPONENTS_TICK) {
                        InventoryUiClient.runtime()
                                .workspace()
                                .windows()
                                .minimize(components.key());
                    }
                    if (opened && smoke && ticks == CLOSE_MINIMIZED_TICK) {
                        // 最小化卡片的关闭按钮必须真正释放窗口及订阅，不能只移除卡片。
                        click(
                                client.gui.screen(),
                                MINIMIZED_CLOSE_X,
                                client.getWindow().getGuiScaledHeight() - MINIMIZED_Y_FROM_BOTTOM);
                        require(
                                components.scope().isClosed(),
                                "bottom close must release window scope");
                        require(
                                !status.scope().isClosed(),
                                "closing a card must not close its neighbor");
                    }
                    if (opened && smoke && ticks == CAPTURE_CHROME_TICK) {
                        Screenshot.grab(
                                client.gameDirectory,
                                "window-chrome.png",
                                client.gameRenderer.mainRenderTarget(),
                                1,
                                message -> {});
                    }
                    if (opened && smoke && ticks == OPEN_BACKGROUNDS_TICK) {
                        // 按可见标题定位入口，主题数量变化不应让验收点到其他按钮。
                        clickButton(client.gui.screen(), menu("appearance"));
                        clickButton(client.gui.screen(), menu("backgrounds"));
                    }
                    if (opened && smoke && ticks == CAPTURE_BACKGROUNDS_TICK) {
                        Screenshot.grab(
                                client.gameDirectory,
                                "background-gallery.png",
                                client.gameRenderer.mainRenderTarget(),
                                1,
                                message -> {});
                    }
                    if (opened && smoke && ticks >= THEME_MENU_TICK) {
                        if (themeJourney == null) {
                            themeJourney = new ThemeJourney(client);
                        }
                        themeJourney.tick(client, ticks - THEME_MENU_TICK);
                    }
                    if (opened && smoke && ticks == FINISH_SMOKE_TICK) {
                        // 截图存在且窗口生命周期清理通过后才写成功标记，最后正常退出客户端。
                        if (!Files.isRegularFile(
                                client.gameDirectory
                                        .toPath()
                                        .resolve("screenshots/workspace.png"))) {
                            throw new IllegalStateException("smoke screenshot missing");
                        }
                        InventoryUiClient.runtime().workspace().disconnect();
                        require(
                                inventory.scope().isClosed()
                                        && status.scope().isClosed()
                                        && storage.scope().isClosed(),
                                "disconnect must close window scopes");
                        require(
                                InventoryUiClient.runtime().workspace().windowBar().isEmpty(),
                                "disconnect must clear window identities");
                        // 工作台验完，接着验示范组件；它验完才写成功标记。
                        sceneSmoke = new SceneSmoke();
                    }
                    if (sceneSmoke != null && sceneSmoke.tick(client)) {
                        sceneSmoke = null;
                        try {
                            Files.writeString(
                                    Path.of(client.gameDirectory.toString(), "smoke-ok.txt"),
                                    "client initialized; drag accepted; rejection preserved"
                                        + " snapshot; singleton restored; themes, background and"
                                        + " HUD rendered; closing cancels drag; disconnect clears"
                                        + " scopes; cross-window transfer; stack split; slot"
                                        + " binding; scene demo drawn at four moments\n");
                        } catch (IOException failure) {
                            throw new UncheckedIOException(failure);
                        }
                        System.out.println(SMOKE_OK);
                        client.stop();
                    }
                });
    }

    private static void placeWindow(UiWindowManager.WindowState window, int x, int y) {
        // 跨窗口拖放要求来源和目标都可见，固定机位不依赖默认居中布局。
        var windows = InventoryUiClient.runtime().workspace().windows();
        var bounds = window.bounds();
        windows.beginDrag(window.key(), bounds.x(), bounds.y());
        windows.dragTo(x, y);
        windows.endDrag();
    }

    static String menu(String name, Object... args) {
        // 菜单文字跟着客户端语言走，按翻译键找按钮。
        return net.minecraft.client.resources.language.I18n.get("kizuna_inventory_ui.workspace." + name, args);
    }

    static void clickButton(net.minecraft.client.gui.screens.Screen screen, String label) {
        // 使用实际控件矩形点击，既核验入口存在，也保留工作台的输入分发路径。
        for (var child : screen.children()) {
            if (child instanceof net.minecraft.client.gui.components.Button button
                    && button.getMessage().getString().equals(label)) {
                click(screen, button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2);
                return;
            }
        }
        throw new IllegalStateException("菜单按钮不存在：" + label);
    }

    private static void verifyLocalBackground(net.minecraft.client.Minecraft client) {
        // 用现有资源构造隔离的本地文件，覆盖真实纹理上传、失败回退和缩略图路径。
        var directory = client.gameDirectory.toPath().resolve("backgrounds");
        try {
            Files.createDirectories(directory);
            try (var source =
                    client.getResourceManager()
                            .open(
                                    net.minecraft.resources.Identifier.fromNamespaceAndPath(
                                            "kizuna_inventory_ui",
                                            "textures/gui/workspace/cosmos.png"))) {
                Files.copy(
                        source,
                        directory.resolve("fixture.png"),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            Files.writeString(directory.resolve("broken.png"), "not an image");
            var runtime = InventoryUiClient.runtime();
            runtime.configureBackgroundDirectory(directory);
            runtime.background("local:fixture.png");
            try {
                runtime.background("local:broken.png");
                throw new IllegalStateException("broken local background must be rejected");
            } catch (IllegalArgumentException expected) {
                require(
                        "local:fixture.png".equals(runtime.background()),
                        "failed replacement must retain the selected background");
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static void click(net.minecraft.client.gui.screens.Screen screen, double x, double y) {
        // 完整点击包含释放，避免下个验收步骤继承鼠标按下捕获。
        screen.mouseClicked(mouse(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT), false);
        screen.mouseReleased(mouse(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT));
    }

    private static MouseButtonEvent mouse(double x, double y, int button) {
        // 合成输入不带修饰键，坐标为 GUI 逻辑像素。
        return new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0));
    }

    private static DemoModule demo() {
        // 从 Fabric 的已加载入口取同一个示例模块，避免另建实例导致验收读错状态。
        return FabricLoader.getInstance()
                .getEntrypoints("kizuna_inventory_ui", ClientModule.class)
                .stream()
                .filter(DemoModule.class::isInstance)
                .map(DemoModule.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private static void require(boolean condition, String message) {
        // smoke 失败必须中断并保留具体契约提示，不能仍然生成成功标记。
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
