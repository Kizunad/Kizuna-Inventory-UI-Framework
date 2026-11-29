package dev.kizuna.inventoryui.client;

import static dev.kizuna.inventoryui.theme.ThemeTokens.*;

import dev.kizuna.inventoryui.window.UiWindowManager.Rect;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;

/**
 * 新版 E 背包左边的一列入口：每个登记了入口图标的功能一格，另有框架自己的「外观」格，从上往下排到切换按钮上沿。
 * 功能的窗口开着（展开或收成小窗）时格子亮着；指着显示名字；没有权限的功能图标变暗、点了不开。
 * 屏幕矮、格子多时行距从 20 往下收，最少收到和图标一样高；还放不下的不画。
 */
final class EntryRail {
    /** 入口列底板离屏幕左边和上边的距离，GUI 像素。 */
    private static final int LEFT = 2;
    private static final int TOP = 6;
    /** 底板内边距；格子和切换按钮一样宽，左边和切换按钮对齐。 */
    private static final int PADDING = BackpackSwitch.LEFT - LEFT;
    private static final int CELL = BackpackSwitch.SIZE;
    private static final int ICON = 16;
    /** 新版窗口从屏幕左边这么远开始摆，不压在入口列上。 */
    static final int RESERVED_WIDTH = LEFT + CELL + PADDING * 2 + PADDING;
    /** 整张贴图缩放到图标格子里；UV 按这个单位归一化，与贴图文件实际尺寸无关。 */
    private static final int TEXTURE_UNITS = 16;
    private static final int UNTINTED = 0xFFFFFFFF;
    private static final int DIMMED = 0x66FFFFFF;
    /** 「外观」格画的符号：半明半暗的圆，代表外观和主题；放大两倍，和 16 像素的图标一样大。 */
    private static final String APPEARANCE_GLYPH = "◐";
    private static final float GLYPH_SCALE = 2f;
    private static final String APPEARANCE_NAME = "kizuna_inventory_ui.workspace.appearance";

    private final ClientRuntime runtime;

    EntryRail(ClientRuntime runtime) {
        this.runtime = runtime;
    }

    record Cell(RailItem item, Rect bounds) {}

    List<Cell> cells(int width, int height) {
        // 行距按可用高度均分，夹在图标高度和标准格高之间；切换按钮的位置两版固定，入口列给它让路。
        var items = runtime.modern().rail();
        int first = TOP + PADDING;
        int limit = BackpackSwitch.bounds(width, height).y() - PADDING;
        int pitch = CELL;
        if (!items.isEmpty()) {
            pitch = Math.max(ICON, Math.min(CELL, (limit - first) / items.size()));
        }
        var cells = new ArrayList<Cell>();
        int y = first;
        for (var item : items) {
            if (y + pitch > limit) {
                break;
            }
            cells.add(new Cell(item, new Rect(LEFT + PADDING, y, CELL, pitch)));
            y += pitch;
        }
        return cells;
    }

    /** 入口列的底板；调用方先确认至少有一格（矩形不能是空的）。 */
    private Rect panel(List<Cell> cells) {
        var last = cells.getLast().bounds();
        int bottom = last.y() + last.height() + PADDING;
        return new Rect(LEFT, TOP, CELL + PADDING * 2, bottom - TOP);
    }

    Cell hit(int width, int height, double x, double y) {
        for (var cell : cells(width, height)) {
            if (cell.bounds().contains(x, y)) {
                return cell;
            }
        }
        return null;
    }

    boolean covers(int width, int height, double x, double y) {
        var cells = cells(width, height);
        return !cells.isEmpty() && panel(cells).contains(x, y);
    }

    /** 某一格现在的屏幕矩形，按格子的稳定身份找；放不下没画的为空。 */
    Optional<Rect> bounds(int width, int height, String key) {
        return cells(width, height).stream()
                .filter(cell -> cell.item().key().equals(key))
                .map(Cell::bounds)
                .findFirst();
    }

    /** 这个功能的窗口开着：展开或收成小窗都算。 */
    boolean open(String feature) {
        var definition = runtime.catalog().features().get(feature);
        return runtime.workspace().windowBar().stream()
                .anyMatch(state -> state.key().windowType().equals(definition.windowType()));
    }

    void extract(GuiGraphicsExtractor context, int width, int height, int mouseX, int mouseY) {
        // 底板和展开窗同一套琉璃令牌；开着的格子铺高亮色，指着的格子描强调色并显示名字。
        // 弹出菜单开着时它是模态的，入口列不显示悬停，名字提示不会压在菜单上。
        var cells = cells(width, height);
        if (cells.isEmpty()) {
            return;
        }
        var panel = panel(cells);
        int right = panel.x() + panel.width();
        int bottom = panel.y() + panel.height();
        context.fillGradient(panel.x(), panel.y(), right, bottom,
                runtime.color(EXPANDED_PANEL_TOP), runtime.color(EXPANDED_PANEL_BOTTOM));
        context.outline(panel.x(), panel.y(), panel.width(), panel.height(), runtime.color(BORDER));
        for (var cell : cells) {
            var bounds = cell.bounds();
            boolean hovered = !runtime.contextMenu().isOpen() && bounds.contains(mouseX, mouseY);
            if (hovered) {
                context.outline(bounds.x(), bounds.y(), bounds.width(), bounds.height(), runtime.color(ACCENT));
            }
            switch (cell.item()) {
                case EntryIcon entry -> extractEntry(context, entry, bounds);
                case AppearanceItem appearance -> extractAppearance(context, bounds);
            }
            if (hovered) {
                context.setTooltipForNextFrame(Minecraft.getInstance().font, name(cell.item()), mouseX, mouseY);
            }
        }
    }

    private void extractEntry(GuiGraphicsExtractor context, EntryIcon entry, Rect bounds) {
        if (open(entry.feature())) {
            context.fill(bounds.x(), bounds.y(), bounds.x() + bounds.width(), bounds.y() + bounds.height(),
                    runtime.color(CONTROL_HOVER));
        }
        int tint = UNTINTED;
        if (!runtime.workspace().canOpen(entry.feature())) {
            tint = DIMMED;
        }
        int insetX = (bounds.width() - ICON) / 2;
        int insetY = (bounds.height() - ICON) / 2;
        context.blit(RenderPipelines.GUI_TEXTURED, runtime.icon(entry.icon()),
                bounds.x() + insetX, bounds.y() + insetY, 0, 0, ICON, ICON,
                TEXTURE_UNITS, TEXTURE_UNITS, TEXTURE_UNITS, TEXTURE_UNITS, tint);
    }

    private void extractAppearance(GuiGraphicsExtractor context, Rect bounds) {
        // 外观不是窗口，不亮格子；符号用正文色，放大后和图标同样居中。
        var font = Minecraft.getInstance().font;
        float glyphWidth = font.width(APPEARANCE_GLYPH) * GLYPH_SCALE;
        float glyphHeight = font.lineHeight * GLYPH_SCALE;
        var pose = context.pose();
        pose.pushMatrix();
        try {
            float left = bounds.x() + (bounds.width() - glyphWidth) / 2;
            float top = bounds.y() + (bounds.height() - glyphHeight) / 2;
            pose.translate(left, top);
            pose.scale(GLYPH_SCALE, GLYPH_SCALE);
            context.text(font, APPEARANCE_GLYPH, 0, 0, runtime.color(TEXT), false /* shadow */);
        } finally {
            pose.popMatrix();
        }
    }

    private Component name(RailItem item) {
        return switch (item) {
            case EntryIcon entry -> {
                var definition = runtime.catalog().features().get(entry.feature());
                yield Component.literal(ModernEdition.featureLabel(definition, "title", definition.title()));
            }
            case AppearanceItem appearance -> Component.translatable(APPEARANCE_NAME);
        };
    }
}
