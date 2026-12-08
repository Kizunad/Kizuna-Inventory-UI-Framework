package dev.kizuna.inventoryui.demo;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.lwjgl.glfw.GLFW;

/**
 * 只验示范组件：标题画面一出来就跑 {@link SceneSmoke}，不排在工作台那一长串冒烟后面。
 * 工作台冒烟里前面哪一步挂了都走不到示范；改示范组件时跑这一条。
 */
final class SceneSoloSmoke {
    private static final String OK = "KIUI_SCENE_SMOKE_OK";
    private static final int WINDOW_WIDTH = 1280;
    private static final int WINDOW_HEIGHT = 720;
    private static final int GUI_SCALE = 2;
    private static final int SETTLE_TICKS = 10;
    private static final int TIMEOUT_TICKS = 2400;
    private static final int NOT_READY = -1;
    private static final String CHINESE = "zh_cn";

    private final SceneSmoke scene = new SceneSmoke();
    private int ticks;
    private int readyAt = NOT_READY;
    private boolean done;

    static void register() {
        var smoke = new SceneSoloSmoke();
        ClientTickEvents.END_CLIENT_TICK.register(smoke::tick);
    }

    private void tick(Minecraft client) {
        // 等资源加载的遮罩消失、窗口大小定下来再开示范；之后每刻交给示范冒烟自己往下走。
        if (done) {
            return;
        }
        if (++ticks > TIMEOUT_TICKS) {
            throw new IllegalStateException("示范冒烟超时");
        }
        if (client.gui.screen() instanceof AccessibilityOnboardingScreen) {
            client.gui.setScreen(new TitleScreen());
        }
        if (client.gui.overlay() != null) {
            return;
        }
        if (readyAt == NOT_READY) {
            if (client.gui.screen() instanceof TitleScreen) {
                // 新运行目录默认英文：先切到中文并等重载结束，留图要看中文怎么断行；只改本次运行，不写进选项文件。
                if (!CHINESE.equals(client.getLanguageManager().getSelected())) {
                    client.getLanguageManager().setSelected(CHINESE);
                    client.reloadResourcePacks();
                    return;
                }
                GLFW.glfwSetWindowSize(client.getWindow().handle(), WINDOW_WIDTH, WINDOW_HEIGHT);
                client.options.guiScale().set(GUI_SCALE);
                client.resizeGui();
                readyAt = ticks + SETTLE_TICKS;
            }
            return;
        }
        if (ticks < readyAt) {
            return;
        }
        if (scene.tick(client)) {
            done = true;
            System.out.println(OK);
            client.stop();
        }
    }
}
