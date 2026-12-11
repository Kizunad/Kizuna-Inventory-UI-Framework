package dev.kizuna.inventoryui.client;

import static dev.kizuna.inventoryui.theme.ThemeTokens.*;

import dev.kizuna.inventoryui.window.UiWindowManager.Rect;
import dev.kizuna.inventoryui.workspace.RailPosition;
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
 * 屏幕矮、格子多时行距从 20 往下收，最少收到和图标一样高；一列还放不下就分成几列，每列先从上往下排，不丢格子。
 *
 * <p>整列可以拖：按住顶上的把手或任意一格，移动超过 {@link #DRAG_SLOP} 像素才算拖，松手停在哪就在哪，
 * 位置记进界面偏好（{@code modern.rail}）。没拖开就松手才算点了那一格，拖动不会误开入口。
 * 双击把手（或外观菜单的「恢复布局」）回到缺省位置。屏幕大小、GUI 缩放变了按当时的屏幕夹回来。
 * 缺省位置在屏幕左上角；JEI 之类的书签也画在左边，挡住了就拖开（不依赖它们，也不去探测它们）。
 */
final class EntryRail {
    /** 锁定原因可能一两句话，悬停框到这个宽度折行。 */
    private static final int REASON_WRAP_PIXELS = 200;
    /** 入口列底板离屏幕左边和上边的距离，GUI 像素。 */
    private static final int LEFT = 2;
    private static final int TOP = 6;
    /** 底板内边距；格子和切换按钮一样宽，左边和切换按钮对齐。 */
    private static final int PADDING = BackpackSwitch.LEFT - LEFT;
    private static final int CELL = BackpackSwitch.SIZE;
    /** 底板顶上的把手条高度，GUI 像素：一排小点，按住它拖、双击它复位。 */
    static final int GRIP = 5;
    /** 按下后指针移动超过这么多 GUI 像素才算拖；之内松手算点击。 */
    static final int DRAG_SLOP = 4;
    private static final int GRIP_DOT = 1;
    private static final int GRIP_DOT_GAP = 3;
    private static final int ICON = 16;
    /** 整张贴图缩放到图标格子里；UV 按这个单位归一化，与贴图文件实际尺寸无关。 */
    private static final int TEXTURE_UNITS = 16;
    private static final int UNTINTED = 0xFFFFFFFF;
    private static final int DIMMED = 0x66FFFFFF;
    /** 「外观」格画的符号：半明半暗的圆，代表外观和主题；放大两倍，和 16 像素的图标一样大。 */
    private static final String APPEARANCE_GLYPH = "◐";
    private static final float GLYPH_SCALE = 2f;
    private static final String APPEARANCE_NAME = "kizuna_inventory_ui.workspace.appearance";

    private final ClientRuntime runtime;
    /** 正在拖的时候底板左上角跟着指针走的位置；松手才写进偏好。 */
    private RailPosition dragging;

    EntryRail(ClientRuntime runtime) {
        this.runtime = runtime;
    }

    record Cell(RailItem item, Rect bounds) {}

    /** 分几列、每列几格。 */
    private record Grid(int columns, int rows) {
        int width() {
            return columns * CELL + PADDING * 2;
        }
    }

    private Grid grid(int width, int height) {
        // 按缺省位置算：行距收到图标那么高，一列最多排几格，排不下就加列。与拖到哪无关，拖动时列数不变。
        int count = runtime.modern().rail().size();
        int usable = BackpackSwitch.bounds(width, height).y() - PADDING - (TOP + PADDING);
        int perColumn = Math.max(1, usable / ICON);
        int fitting = Math.max(1, (width - PADDING * 2) / CELL);
        int columns = Math.clamp(Math.ceilDiv(count, perColumn), 1, fitting);
        return new Grid(columns, Math.ceilDiv(count, columns));
    }

    /** 新版窗口从屏幕左边这么远开始摆，不压在缺省位置的入口列上。 */
    int reservedWidth(int width, int height) {
        return LEFT + grid(width, height).width() + PADDING;
    }

    /** 底板左上角：拖动中的、偏好里的或缺省的，夹回当前屏幕内。 */
    RailPosition origin(int width, int height) {
        var wanted = dragging != null ? dragging : runtime.modern().railPosition();
        if (wanted == null) {
            // 缺省：把手条占上边距，格子的位置和加把手之前一样。
            return new RailPosition(LEFT, TOP - GRIP);
        }
        return clamp(wanted, width, height);
    }

    /**
     * 夹回屏幕：左右整列都在屏幕里；上下至少让整列按标准格高放得下，屏幕太矮就贴顶、格子再往下收。
     * 和切换按钮在同一竖条时，底边夹到按钮上沿：再往下格子会被按钮截掉，格子少时整列会消失、抓不回来。
     */
    RailPosition clamp(RailPosition wanted, int width, int height) {
        var grid = grid(width, height);
        int natural = GRIP + PADDING * 2 + CELL * grid.rows();
        int x = Math.max(0, Math.min(wanted.x(), width - grid.width()));
        int bottom = height;
        var toggle = BackpackSwitch.bounds(width, height);
        if (x < toggle.x() + toggle.width() && toggle.x() < x + grid.width()) {
            bottom = toggle.y();
        }
        int y = Math.max(0, Math.min(wanted.y(), bottom - natural));
        return new RailPosition(x, y);
    }

    /** 拖动中：底板左上角放到这里（还没存）。 */
    void drag(RailPosition next, int width, int height) {
        dragging = clamp(next, width, height);
    }

    /** 拖动结束：有拖动就把位置写进偏好。 */
    void drop(int width, int height) {
        if (dragging != null) {
            runtime.railPosition(clamp(dragging, width, height));
            dragging = null;
        }
    }

    void cancelDrag() {
        dragging = null;
    }

    /** 回到缺省位置。 */
    void reset() {
        dragging = null;
        runtime.railPosition(null);
    }

    /** 把手条：底板顶上那一条。 */
    Rect grip(int width, int height) {
        var origin = origin(width, height);
        return new Rect(origin.x(), origin.y(), grid(width, height).width(), GRIP + PADDING);
    }

    List<Cell> cells(int width, int height) {
        // 行距按可用高度均分，夹在图标高度和标准格高之间。切换按钮的位置两版固定：
        // 入口列和它在同一竖条、又在它上面时给它让路，否则一直排到屏幕底。
        var items = runtime.modern().rail();
        var grid = grid(width, height);
        var origin = origin(width, height);
        int left = origin.x() + PADDING;
        int first = origin.y() + GRIP + PADDING;
        var toggle = BackpackSwitch.bounds(width, height);
        boolean aboveToggle = origin.x() < toggle.x() + toggle.width() && toggle.x() < origin.x() + grid.width()
                && origin.y() < toggle.y();
        int limit = (aboveToggle ? toggle.y() : height) - PADDING;
        int pitch = CELL;
        if (!items.isEmpty()) {
            pitch = Math.max(ICON, Math.min(CELL, (limit - first) / grid.rows()));
        }
        var cells = new ArrayList<Cell>();
        for (int index = 0; index < items.size(); index++) {
            int y = first + index % grid.rows() * pitch;
            if (y + pitch <= limit) {
                int x = left + index / grid.rows() * CELL;
                cells.add(new Cell(items.get(index), new Rect(x, y, CELL, pitch)));
            }
        }
        return cells;
    }

    /** 入口列的底板，含顶上的把手条；调用方先确认至少有一格（矩形不能是空的）。 */
    private Rect panel(List<Cell> cells) {
        // 第一列总是最高的，最后一列可能不满。
        var first = cells.getFirst().bounds();
        int left = first.x() - PADDING;
        int top = first.y() - PADDING - GRIP;
        int right = cells.getLast().bounds().x() + CELL + PADDING;
        int bottom = cells.stream().mapToInt(cell -> cell.bounds().y() + cell.bounds().height()).max().orElseThrow()
                + PADDING;
        return new Rect(left, top, right - left, bottom - top);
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
        // 把手：顶上居中一排小点，指着或正在拖时用强调色。
        var grip = new Rect(panel.x(), panel.y(), panel.width(), GRIP + PADDING);
        boolean gripHot = dragging != null || !runtime.contextMenu().isOpen() && grip.contains(mouseX, mouseY);
        int dotColor = runtime.color(gripHot ? ACCENT : MUTED_TEXT);
        int dots = 3;
        int dotsWidth = dots * GRIP_DOT + (dots - 1) * GRIP_DOT_GAP;
        int dotX = panel.x() + (panel.width() - dotsWidth) / 2;
        int dotY = panel.y() + PADDING + (GRIP - GRIP_DOT) / 2;
        for (int dot = 0; dot < dots; dot++) {
            int x = dotX + dot * (GRIP_DOT + GRIP_DOT_GAP);
            context.fill(x, dotY, x + GRIP_DOT, dotY + GRIP_DOT, dotColor);
        }
        for (var cell : cells) {
            var bounds = cell.bounds();
            boolean hovered = dragging == null && !runtime.contextMenu().isOpen() && bounds.contains(mouseX, mouseY);
            if (hovered) {
                context.outline(bounds.x(), bounds.y(), bounds.width(), bounds.height(), runtime.color(ACCENT));
            }
            switch (cell.item()) {
                case EntryIcon entry -> extractEntry(context, entry, bounds);
                case AppearanceItem appearance -> extractAppearance(context, bounds);
            }
            if (hovered) {
                var font = Minecraft.getInstance().font;
                var lines = new java.util.ArrayList<net.minecraft.util.FormattedCharSequence>();
                for (Component line : tooltip(cell.item())) {
                    lines.addAll(font.split(line, REASON_WRAP_PIXELS));
                }
                context.setTooltipForNextFrame(font, lines, mouseX, mouseY);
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

    /** 悬停：名字一行；锁着而且登记了原因的入口，名字下面灰字多一行原因（走查 D4）。 */
    java.util.List<Component> tooltip(RailItem item) {
        var lines = new java.util.ArrayList<Component>();
        lines.add(name(item));
        if (item instanceof EntryIcon entry) {
            runtime.lockedReason(entry.feature())
                    .ifPresent(reason -> lines.add(reason.copy().withStyle(net.minecraft.ChatFormatting.GRAY)));
        }
        return lines;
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
