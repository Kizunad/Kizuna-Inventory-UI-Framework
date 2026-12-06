package dev.kizuna.inventoryui.client;

import static dev.kizuna.inventoryui.theme.ThemeTokens.*;

import dev.kizuna.inventoryui.workspace.UiVersion;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 一块面板的外框：四周的扩散阴影、窗下的平投影、两段渐变的底、细边和三道斜边。两版界面的窗口外框和接入方
 * 自己摆在别处的面板（不归窗口层管、没有标题栏的那种）都调这里，所以换主题、换界面版本时它们一起变。
 * 每一层的颜色都读主题令牌；主题把哪一层设成全透明就没有那一层。坐标和尺寸是 GUI 逻辑像素。
 */
public final class PanelFrame {
    /** 扩散阴影往外铺几圈、整体往下偏多少。 */
    private static final int SHADOW_SPREAD = 7;
    private static final int SHADOW_OFFSET_Y = 3;
    private static final int DROP_SHADOW_HEIGHT = 3;

    /** 阴影在面板矩形之外最多占的像素：左右和上边、下边。接入方留白或裁剪时用。 */
    public static final int SHADOW_SIDE = SHADOW_SPREAD;
    public static final int SHADOW_BELOW = SHADOW_SPREAD + SHADOW_OFFSET_Y;

    private PanelFrame() {}

    /** 按玩家现在用的界面版本和主题画。 */
    public static void draw(GuiGraphicsExtractor context, ClientRuntime runtime, int x, int y, int width, int height) {
        if (runtime.uiVersion() == UiVersion.MODERN) {
            modern(context, runtime, x, y, width, height);
        } else {
            classic(context, runtime, x, y, width, height);
        }
    }

    /** 新版界面：展开窗的底色，多一条窗下平投影。 */
    static void modern(GuiGraphicsExtractor context, ClientRuntime runtime, int x, int y, int w, int h) {
        shadow(context, runtime, x, y, w, h);
        context.fill(x, y + h, x + w, y + h + DROP_SHADOW_HEIGHT, runtime.color(SHADOW_DROP));
        body(context, runtime, x, y, w, h, runtime.color(EXPANDED_PANEL_TOP), runtime.color(EXPANDED_PANEL_BOTTOM));
    }

    /** 旧版界面。 */
    static void classic(GuiGraphicsExtractor context, ClientRuntime runtime, int x, int y, int w, int h) {
        shadow(context, runtime, x, y, w, h);
        body(context, runtime, x, y, w, h, runtime.color(PANEL), runtime.color(PANEL_BOTTOM));
    }

    private static void shadow(GuiGraphicsExtractor context, ClientRuntime runtime, int x, int y, int w, int h) {
        for (int spread = SHADOW_SPREAD; spread >= 1; spread--) {
            context.fill(
                    x - spread,
                    y - spread + SHADOW_OFFSET_Y,
                    x + w + spread,
                    y + h + spread + SHADOW_OFFSET_Y,
                    runtime.color(SHADOW));
        }
    }

    private static void body(
            GuiGraphicsExtractor context, ClientRuntime runtime, int x, int y, int w, int h, int top, int bottom) {
        context.fillGradient(x, y, x + w, y + h, top, bottom);
        context.outline(x, y, w, h, runtime.color(BORDER));
        context.fill(x + 1, y + 1, x + w - 1, y + 2, runtime.color(EDGE_LIGHT));
        context.fill(x + 1, y + 2, x + 2, y + h - 1, runtime.color(EDGE_SIDE));
        context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, runtime.color(EDGE_DARK));
    }
}
