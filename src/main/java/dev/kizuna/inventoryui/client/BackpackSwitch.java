package dev.kizuna.inventoryui.client;

import static dev.kizuna.inventoryui.theme.ThemeTokens.*;

import dev.kizuna.inventoryui.window.UiWindowManager.Rect;
import dev.kizuna.inventoryui.workspace.UiVersion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * E 背包里切换新旧两版界面的按钮。两版画在同一个位置：贴左边，底边让出旧版底栏卡片的高度，
 * 新版入口列排在它上面。颜色取当前这一版的主题，所以两版各自像自己的按钮。
 */
final class BackpackSwitch {
    /** 按钮边长，和新版入口列的格子一样大，GUI 像素。 */
    static final int SIZE = 20;
    /** 离屏幕左边的距离，GUI 像素。 */
    static final int LEFT = 4;
    /** 旧版有收起的窗口时底栏卡片占屏幕底部这么高；按钮再往上空出两个像素。 */
    private static final int BOTTOM_CLEARANCE = WorkspaceMetrics.MINIMIZED_BAR_HEIGHT + 2;
    private static final String GLYPH = "⇄";
    private static final String TO_CLASSIC = "kizuna_inventory_ui.backpack.to_classic";
    private static final String TO_MODERN = "kizuna_inventory_ui.backpack.to_modern";

    private BackpackSwitch() {}

    static Rect bounds(int width, int height) {
        int top = Math.max(0, height - BOTTOM_CLEARANCE - SIZE);
        return new Rect(LEFT, top, SIZE, SIZE);
    }

    /** 从这一版切过去的那一版。 */
    static UiVersion target(UiVersion current) {
        return switch (current) {
            case CLASSIC -> UiVersion.MODERN;
            case MODERN -> UiVersion.CLASSIC;
        };
    }

    static Component name(UiVersion current) {
        return switch (target(current)) {
            case CLASSIC -> Component.translatable(TO_CLASSIC);
            case MODERN -> Component.translatable(TO_MODERN);
        };
    }

    static void extract(GuiGraphicsExtractor context, ClientRuntime runtime, Rect bounds, int mouseX, int mouseY) {
        // 底板、按钮色和描边都走主题令牌；指着时换高亮色并在指针旁显示要切到哪一版。
        boolean hovered = bounds.contains(mouseX, mouseY);
        int right = bounds.x() + bounds.width();
        int bottom = bounds.y() + bounds.height();
        context.fill(bounds.x(), bounds.y(), right, bottom, runtime.color(PANEL));
        int face = runtime.color(CONTROL);
        int edge = runtime.color(BORDER);
        if (hovered) {
            face = runtime.color(CONTROL_HOVER);
            edge = runtime.color(ACCENT);
        }
        context.fill(bounds.x(), bounds.y(), right, bottom, face);
        context.outline(bounds.x(), bounds.y(), bounds.width(), bounds.height(), edge);
        var font = Minecraft.getInstance().font;
        int textX = bounds.x() + (bounds.width() - font.width(GLYPH)) / 2;
        int textY = bounds.y() + (bounds.height() - font.lineHeight) / 2;
        context.text(font, GLYPH, textX, textY, runtime.color(TEXT), false /* shadow */);
        if (hovered) {
            context.setTooltipForNextFrame(font, name(runtime.uiVersion()), mouseX, mouseY);
        }
    }
}
