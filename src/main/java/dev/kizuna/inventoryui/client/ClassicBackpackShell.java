package dev.kizuna.inventoryui.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

/**
 * 叠在 E 背包上的旧版工作台：顶栏菜单、窗口和底栏卡片都是整屏工作台原来的画法和输入，
 * 只是不铺底色（底下是背包和世界），Esc 走到头时先关最上面的展开窗，没有窗口才关背包。
 */
final class ClassicBackpackShell extends WorkspaceScreen {
    private final ClientRuntime runtime;
    private final Screen backpack;

    ClassicBackpackShell(ClientRuntime runtime, Screen backpack) {
        super(runtime);
        this.runtime = runtime;
        this.backpack = backpack;
    }

    @Override
    void extractBackdrop(GuiGraphicsExtractor context) {
        // 背包和世界已经画在下面。
    }

    @Override
    public void onClose() {
        // 工作台自己的尺寸面板、菜单、拖动和活动窗口都没接这次 Esc，才走到这里。
        var layer = runtime.layer(backpack);
        if (layer.isPresent() && BackpackWindows.closeTopWindow(runtime, layer.get()::closeWindow)) {
            return;
        }
        backpack.onClose();
    }
}
