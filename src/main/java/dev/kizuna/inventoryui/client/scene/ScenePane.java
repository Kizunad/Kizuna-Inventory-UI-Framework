package dev.kizuna.inventoryui.client.scene;

import dev.kizuna.inventoryui.scene.SceneDocument;
import dev.kizuna.inventoryui.scene.SceneText;
import dev.kizuna.inventoryui.scene.SceneTimeline;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/**
 * 一段示范连同它的操作件：会动的画面、一行说明、进度条、播放按钮、逐层查看、收起来的「详细」，地方够宽时
 * 右边再排一列步骤。只用原版的界面绘制，放进原版界面或别的界面库都行；宿主每帧给它一块地方并把鼠标键盘转给它。
 *
 * <p>字不截断：说明、步骤列表里的一行、「详细」放不下就换行，说明和步骤因此变高，「详细」比画面还高时用滚轮滚。</p>
 *
 * <p>用完要 {@link #close()}。</p>
 */
public final class ScenePane implements AutoCloseable {
    private static final String KEY = "kizuna_inventory_ui.scene.";
    private static final int GAP = 4;
    private static final int BUTTON = 14;
    private static final int BAR_HEIGHT = 3;
    private static final int ROW_HEIGHT = 14;
    private static final int ROW_PADDING = 4;
    /** 不到这么宽就不排步骤列表，只留进度条上的分段可以点。 */
    private static final int LIST_MIN_PANE_WIDTH = 300;
    private static final int LIST_MIN_WIDTH = 96;
    /** 步骤列表照最长的一步要多宽就给多宽，但最多占面板这么大一份，再长的步骤换行。 */
    private static final float LIST_MAX_SHARE = 0.4f;
    /** 步骤列表里步号那一栏照两位数留宽，各行的字对齐。 */
    private static final String NUMBER_COLUMN = "00. ";
    private static final int DETAIL_PADDING = 6;
    private static final int DETAIL_SCROLL_STEP = 12;
    private static final int SCROLLBAR_WIDTH = 2;
    private static final int SCROLLBAR_MIN_LENGTH = 8;
    /** 记下的断行结果超过这么多条就清空重来，免得宿主不停换字时越攒越多。 */
    private static final int WRAP_CACHE_LIMIT = 256;
    private static final int ICON = 8;
    private static final int LAYER_LABEL_WIDTH = 46;
    private static final int NO_STEP = -1;
    private static final int MARK_WIDTH = 2;

    private final SceneView view;
    private final SceneTheme theme;
    private final List<Hit> hits = new ArrayList<>();
    private final Map<Integer, Area> stepRows = new HashMap<>();
    private final Map<String, List<String>> wrapped = new HashMap<>();
    private int x;
    private int y;
    private int width;
    private int height;
    private Area stage = new Area(0, 0, 0, 0);
    private Area list = new Area(0, 0, 0, 0);
    private Area bar = new Area(0, 0, 0, 0);
    private Area detailPanel = new Area(0, 0, 0, 0);
    private int listScroll;
    private int followedStep = -1;
    private boolean detailOpen;
    private int detailScroll;
    private int detailOverflow;
    private int detailStep = NO_STEP;
    private boolean dragging;
    private int markedStep = NO_STEP;
    private Component markTag = Component.empty();

    /** 界面上的一块，左上角加宽高。 */
    private record Area(int x, int y, int width, int height) {
        boolean contains(double pointX, double pointY) {
            return pointX >= x && pointX < x + width && pointY >= y && pointY < y + height;
        }
    }

    /** 这一帧画出来的一个可以点的东西。 */
    private record Hit(Area area, Runnable action) {}

    private enum Icon {
        REPLAY,
        BACK,
        PLAY,
        PAUSE,
        FORWARD,
        LOWER,
        HIGHER
    }

    public ScenePane(SceneScript script, SceneTheme theme) {
        this.view = new SceneView(script, theme);
        this.theme = theme;
    }

    public SceneView view() {
        return view;
    }

    /**
     * 在某一步旁边立个记号、写一个词，表示真实的进度到了这一步（例如炉子正在做的那一步）；它和示范放到哪一步
     * 是两回事。
     *
     * @param step 步号，从 0 数；负数表示不标
     * @param tag 写在那一行末尾的词
     */
    public void mark(int step, Component tag) {
        markedStep = step;
        markTag = tag;
    }

    /** 记号标在第几步，从 0 数；没标时是负数。 */
    public int markedStep() {
        return markedStep;
    }

    /** 步骤列表里某一步那一行的中心，界面坐标；没排列表或这一步卷在外面时为空。 */
    public Optional<ScreenPosition> stepCenter(int step) {
        Area row = stepRows.get(step);
        if (row == null) {
            return Optional.empty();
        }
        return Optional.of(new ScreenPosition(row.x() + row.width() / 2, row.y() + row.height() / 2));
    }

    /**
     * 示范场景占的那一块，界面坐标；还没画过时是空的一块。示范里有按键提示时，画面底下另有一条放提示，
     * 不算在这一块里。
     */
    public ScreenRectangle stageArea() {
        return view.sceneArea();
    }

    /** 步骤列表占的那一块，界面坐标；没排列表时宽是 0。 */
    public ScreenRectangle listArea() {
        return new ScreenRectangle(list.x(), list.y(), list.width(), list.height());
    }

    /** 「详细」现在是不是展开的。 */
    public boolean detailOpen() {
        return detailOpen;
    }

    /** 画在 (x, y) 起、宽 width 高 height 的一块里；鼠标位置用来画悬停。 */
    public void extract(GuiGraphicsExtractor graphics, int x, int y, int width, int height, int mouseX,
                        int mouseY) {
        // 从下往上分：按钮一行、说明、进度条，剩下的给画面；够宽时右边切一列给步骤。
        // 说明照整段示范里最长的那一步留行数，换步时画面不跟着忽大忽小。
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        hits.clear();
        stepRows.clear();
        Font font = Minecraft.getInstance().font;
        int listWidth = listWidth(font);
        int mainWidth = listWidth > 0 ? width - listWidth - GAP : width;
        list = new Area(x + mainWidth + GAP, y, listWidth, height);
        int controlsY = y + height - BUTTON;
        int captionY = controlsY - GAP - captionLines(font, mainWidth) * font.lineHeight;
        int barY = captionY - GAP - BAR_HEIGHT;
        stage = new Area(x, y, mainWidth, Math.max(1, barY - GAP - y));
        bar = new Area(x, barY, mainWidth, BAR_HEIGHT);
        graphics.fillGradient(stage.x(), stage.y(), stage.x() + stage.width(), stage.y() + stage.height(),
                theme.stageTop(), theme.stageBottom());
        view.extract(graphics, stage.x(), stage.y(), stage.width(), stage.height());
        graphics.outline(stage.x(), stage.y(), stage.width(), stage.height(), theme.frame());
        progress(graphics);
        caption(graphics, font, captionY, mainWidth);
        controls(graphics, font, controlsY, mainWidth, mouseX, mouseY);
        if (listWidth > 0) {
            steps(graphics, font, mouseX, mouseY);
        }
        detailPanel = new Area(0, 0, 0, 0);
        if (detailOpen) {
            detail(graphics, font);
        }
    }

    private int listWidth(Font font) {
        // 最长的一步要多宽就给多宽；超过面板的四成就封顶，那几步换行。窄面板和只有一步的示范不排列表。
        List<Component> captions = view.script().captions();
        if (width < LIST_MIN_PANE_WIDTH || captions.size() <= 1) {
            return 0;
        }
        int widest = 0;
        for (Component caption : captions) {
            widest = Math.max(widest, font.width(caption));
        }
        int wanted = ROW_PADDING * 2 + font.width(NUMBER_COLUMN) + widest;
        if (markedStep != NO_STEP) {
            wanted += font.width(markTag) + ROW_PADDING;
        }
        return Mth.clamp(wanted, LIST_MIN_WIDTH, Math.max(LIST_MIN_WIDTH, Math.round(width * LIST_MAX_SHARE)));
    }

    private List<String> lines(Font font, Component text, int room) {
        // 同一句话在同一个宽度下只断一次行，记下来每帧直接用。
        if (wrapped.size() > WRAP_CACHE_LIMIT) {
            wrapped.clear();
        }
        String plain = text.getString();
        return wrapped.computeIfAbsent(room + "\n" + plain,
                ignored -> SceneText.wrap(plain, Math.max(1, room), font::width));
    }

    private int captionIndent(Font font) {
        // 说明前面的步号照最宽的那个留地方，各步的说明从同一处写起。
        int steps = view.timeline().stepCount();
        return font.width(steps + "/" + steps) + GAP * 2;
    }

    private int captionRoom(Font font, int mainWidth) {
        // 没排步骤列表又立了记号时，记号的词写在说明第一行的最右边，说明让出地方。
        int room = mainWidth - captionIndent(font);
        if (markedStep != NO_STEP && list.width() == 0) {
            room -= font.width(markTag) + GAP;
        }
        return Math.max(1, room);
    }

    private int captionLines(Font font, int mainWidth) {
        int room = captionRoom(font, mainWidth);
        int most = 1;
        for (Component caption : view.script().captions()) {
            most = Math.max(most, lines(font, caption, room).size());
        }
        return most;
    }

    private void progress(GuiGraphicsExtractor graphics) {
        // 进度条按各步的时长分段，段与段之间留一条缝；点哪一段就跳到哪一步。
        List<SceneDocument.Step> steps = view.script().document().steps();
        int total = steps.stream().mapToInt(SceneDocument.Step::ticks).sum();
        SceneTimeline timeline = view.timeline();
        double progress = timeline.totalProgress(SceneClock.partialTick());
        int filledTo = bar.x() + (int) Math.round(bar.width() * progress);
        int passed = 0;
        for (int index = 0; index < steps.size(); index++) {
            int from = bar.x() + Math.round(bar.width() * (passed / (float) total));
            passed += steps.get(index).ticks();
            int to = bar.x() + Math.round(bar.width() * (passed / (float) total)) - 1;
            graphics.fill(from, bar.y(), to, bar.y() + BAR_HEIGHT, theme.frame());
            graphics.fill(from, bar.y(), Mth.clamp(filledTo, from, to), bar.y() + BAR_HEIGHT, theme.accent());
            int step = index;
            // 条本身太细，上下各多让出一点好点中。
            hits.add(new Hit(new Area(from, bar.y() - GAP / 2, to - from + 1, BAR_HEIGHT + GAP),
                    () -> timeline.jump(step)));
        }
    }

    private void caption(GuiGraphicsExtractor graphics, Font font, int captionY, int mainWidth) {
        // 这一步的说明，前面带步号；一行放不下就换行，不截短。
        SceneTimeline timeline = view.timeline();
        Component text = view.script().captions().get(timeline.step());
        String number = (timeline.step() + 1) + "/" + timeline.stepCount();
        graphics.text(font, number, x, captionY, theme.mutedText(), false /* shadow */);
        int textX = x + captionIndent(font);
        if (timeline.step() == markedStep && list.width() == 0) {
            graphics.text(font, markTag, x + mainWidth - font.width(markTag), captionY, theme.accent(),
                    false /* shadow */);
        }
        int lineY = captionY;
        for (String line : lines(font, text, captionRoom(font, mainWidth))) {
            graphics.text(font, line, textX, lineY, theme.text(), false /* shadow */);
            lineY += font.lineHeight;
        }
    }

    private void controls(GuiGraphicsExtractor graphics, Font font, int controlsY, int mainWidth, int mouseX,
                          int mouseY) {
        // 左边四个播放按钮；有不止一层方块时跟着逐层查看；这一步有长说明时最右边是「详细」。
        SceneTimeline timeline = view.timeline();
        int cursor = x;
        cursor = button(graphics, Icon.REPLAY, "replay", cursor, controlsY, mouseX, mouseY, timeline::replay);
        cursor = button(graphics, Icon.BACK, "back", cursor, controlsY, mouseX, mouseY, timeline::stepBack);
        cursor = button(graphics, timeline.playing() ? Icon.PAUSE : Icon.PLAY,
                timeline.playing() ? "pause" : "play", cursor, controlsY, mouseX, mouseY, timeline::toggle);
        cursor = button(graphics, Icon.FORWARD, "forward", cursor, controlsY, mouseX, mouseY,
                timeline::stepForward);
        Component detailLabel = Component.translatable(KEY + "detail");
        boolean hasDetail = !view.script().details().get(timeline.step()).getString().isEmpty();
        int detailWidth = hasDetail ? font.width(detailLabel) + ROW_PADDING * 2 : 0;
        boolean layered = view.stage().hasBlocks() && view.stage().maxLayer() > view.stage().minLayer();
        int layersWidth = BUTTON * 2 + LAYER_LABEL_WIDTH + GAP * 2;
        if (layered && cursor + GAP * 2 + layersWidth + detailWidth <= x + mainWidth) {
            cursor += GAP * 2;
            cursor = button(graphics, Icon.LOWER, "layer.lower", cursor, controlsY, mouseX, mouseY,
                    () -> view.cycleLayer(-1));
            Component layer = view.soloLayer().isPresent()
                    ? Component.translatable(KEY + "layer.one",
                            view.soloLayer().getAsInt() - view.stage().minLayer() + 1)
                    : Component.translatable(KEY + "layer.all");
            graphics.centeredText(font, layer, cursor + LAYER_LABEL_WIDTH / 2,
                    controlsY + (BUTTON - font.lineHeight) / 2 + 1, theme.text());
            cursor += LAYER_LABEL_WIDTH + GAP;
            button(graphics, Icon.HIGHER, "layer.higher", cursor, controlsY, mouseX, mouseY,
                    () -> view.cycleLayer(1));
        }
        if (!hasDetail) {
            detailOpen = false;
            return;
        }
        Area area = new Area(x + mainWidth - detailWidth, controlsY, detailWidth, BUTTON);
        boolean hovered = area.contains(mouseX, mouseY);
        int face = 0;
        if (detailOpen) {
            face = theme.rowCurrent();
        } else if (hovered) {
            face = theme.rowHover();
        }
        graphics.fill(area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), face);
        graphics.outline(area.x(), area.y(), area.width(), area.height(), theme.frame());
        graphics.text(font, detailLabel, area.x() + ROW_PADDING, area.y() + (BUTTON - font.lineHeight) / 2 + 1,
                theme.text(), false /* shadow */);
        hits.add(new Hit(area, () -> {
            detailOpen = !detailOpen;
            detailScroll = 0;
        }));
    }

    private int button(GuiGraphicsExtractor graphics, Icon icon, String name, int left, int top, int mouseX,
                       int mouseY, Runnable action) {
        Area area = new Area(left, top, BUTTON, BUTTON);
        boolean hovered = area.contains(mouseX, mouseY);
        if (hovered) {
            graphics.fill(left, top, left + BUTTON, top + BUTTON, theme.rowHover());
            graphics.setTooltipForNextFrame(Component.translatable(KEY + name), mouseX, mouseY);
        }
        graphics.outline(left, top, BUTTON, BUTTON, theme.frame());
        icon(graphics, icon, left + (BUTTON - ICON) / 2, top + (BUTTON - ICON) / 2, theme.text());
        hits.add(new Hit(area, action));
        return left + BUTTON + GAP / 2;
    }

    private static void icon(GuiGraphicsExtractor graphics, Icon icon, int left, int top, int color) {
        // 图标用小方块拼，不靠字体里有没有这些符号。
        switch (icon) {
            case PLAY -> triangle(graphics, left + 1, top, true /* pointsRight */, color);
            case PAUSE -> {
                graphics.fill(left + 1, top, left + 3, top + ICON, color);
                graphics.fill(left + 5, top, left + 7, top + ICON, color);
            }
            case FORWARD -> {
                triangle(graphics, left, top, true /* pointsRight */, color);
                graphics.fill(left + 6, top, left + 8, top + ICON, color);
            }
            case BACK -> {
                graphics.fill(left, top, left + 2, top + ICON, color);
                triangle(graphics, left + 4, top, false /* pointsRight */, color);
            }
            case REPLAY -> {
                triangle(graphics, left, top, false /* pointsRight */, color);
                triangle(graphics, left + 4, top, false /* pointsRight */, color);
            }
            case LOWER -> {
                for (int row = 0; row < ICON / 2; row++) {
                    graphics.fill(left + row, top + 2 + row, left + ICON - row, top + 3 + row, color);
                }
            }
            case HIGHER -> {
                for (int row = 0; row < ICON / 2; row++) {
                    graphics.fill(left + row, top + 5 - row, left + ICON - row, top + 6 - row, color);
                }
            }
        }
    }

    private static void triangle(GuiGraphicsExtractor graphics, int left, int top, boolean pointsRight, int color) {
        // 四像素宽的小三角：一列比一列短。
        int columns = ICON / 2;
        for (int column = 0; column < columns; column++) {
            int inset = pointsRight ? column : columns - 1 - column;
            graphics.fill(left + column, top + inset, left + column + 1, top + ICON - inset, color);
        }
    }

    private void steps(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        // 一步一行，放不下的换行、那一行跟着变高；当前步垫色；换步时把当前步整行滚进可见范围。
        SceneTimeline timeline = view.timeline();
        List<Component> captions = view.script().captions();
        int textX = list.x() + ROW_PADDING + font.width(NUMBER_COLUMN);
        List<List<String>> rowLines = new ArrayList<>();
        int[] heights = new int[captions.size()];
        for (int index = 0; index < captions.size(); index++) {
            int textRight = list.x() + list.width() - ROW_PADDING;
            if (index == markedStep) {
                textRight -= font.width(markTag) + ROW_PADDING;
            }
            List<String> lines = lines(font, captions.get(index), textRight - textX);
            rowLines.add(lines);
            heights[index] = ROW_HEIGHT + (Math.max(1, lines.size()) - 1) * font.lineHeight;
        }
        // 滚到最底时最后一步刚好贴着列表下沿；一步比整个列表还高时让它顶着上沿。
        int maxScroll = captions.size();
        int tail = 0;
        while (maxScroll > 0 && tail + heights[maxScroll - 1] <= list.height()) {
            maxScroll--;
            tail += heights[maxScroll];
        }
        maxScroll = Math.min(maxScroll, captions.size() - 1);
        if (followedStep != timeline.step()) {
            followedStep = timeline.step();
            listScroll = Math.min(listScroll, followedStep);
            while (listScroll < followedStep && span(heights, listScroll, followedStep) > list.height()) {
                listScroll++;
            }
        }
        listScroll = Mth.clamp(listScroll, 0, maxScroll);
        graphics.enableScissor(list.x(), list.y(), list.x() + list.width(), list.y() + list.height());
        int rowY = list.y();
        for (int index = listScroll; index < captions.size() && rowY < list.y() + list.height(); index++) {
            Area row = new Area(list.x(), rowY, list.width(), heights[index]);
            rowY += heights[index];
            boolean current = index == timeline.step();
            if (current) {
                graphics.fill(row.x(), row.y(), row.x() + row.width(), row.y() + row.height(), theme.rowCurrent());
                graphics.fill(row.x(), row.y(), row.x() + 2, row.y() + row.height(), theme.accent());
            } else if (row.contains(mouseX, mouseY)) {
                graphics.fill(row.x(), row.y(), row.x() + row.width(), row.y() + row.height(), theme.rowHover());
            }
            int color = index <= timeline.step() ? theme.text() : theme.mutedText();
            int textY = row.y() + (ROW_HEIGHT - font.lineHeight) / 2 + 1;
            String number = (index + 1) + ".";
            graphics.text(font, number, row.x() + ROW_PADDING, textY, theme.mutedText(), false /* shadow */);
            if (index == markedStep) {
                // 真实进度到的那一步：行尾立一条线、写上那个词，字已经让出了地方。
                graphics.fill(row.x() + row.width() - MARK_WIDTH, row.y(), row.x() + row.width(),
                        row.y() + row.height(), theme.accent());
                graphics.text(font, markTag, row.x() + row.width() - ROW_PADDING - font.width(markTag)
                        - ROW_PADDING / 2, textY, theme.accent(), false /* shadow */);
            }
            for (String line : rowLines.get(index)) {
                graphics.text(font, line, textX, textY, color, false /* shadow */);
                textY += font.lineHeight;
            }
            if (row.y() + row.height() <= list.y() + list.height()) {
                stepRows.put(index, row);
            }
            int step = index;
            hits.add(new Hit(row, () -> timeline.jump(step)));
        }
        graphics.disableScissor();
    }

    private static int span(int[] heights, int first, int last) {
        // 从第 first 行排到第 last 行一共多高。
        int total = 0;
        for (int index = first; index <= last; index++) {
            total += heights[index];
        }
        return total;
    }

    private void detail(GuiGraphicsExtractor graphics, Font font) {
        // 长说明盖在场景上，从下沿往上长，不盖按键提示；比场景还高时用滚轮滚，右边立一根滚动条。
        ScreenRectangle scene = view.sceneArea();
        int step = view.timeline().step();
        if (detailStep != step) {
            detailStep = step;
            detailScroll = 0;
        }
        Component text = view.script().details().get(step);
        int textWidth = scene.width() - DETAIL_PADDING * 2 - SCROLLBAR_WIDTH;
        List<String> lines = lines(font, text, textWidth);
        int wanted = lines.size() * font.lineHeight + DETAIL_PADDING * 2;
        int panelHeight = Math.min(wanted, scene.height());
        int top = scene.bottom() - panelHeight;
        int maxScroll = wanted - panelHeight;
        detailOverflow = maxScroll;
        detailScroll = Mth.clamp(detailScroll, 0, maxScroll);
        detailPanel = new Area(scene.left(), top, scene.width(), panelHeight);
        graphics.fill(scene.left() + 1, top, scene.right() - 1, scene.bottom(), theme.panel());
        graphics.enableScissor(scene.left(), top, scene.right(), scene.bottom());
        int lineY = top + DETAIL_PADDING - detailScroll;
        for (String line : lines) {
            graphics.text(font, line, scene.left() + DETAIL_PADDING, lineY, theme.panelText(), false /* shadow */);
            lineY += font.lineHeight;
        }
        graphics.disableScissor();
        if (maxScroll > 0) {
            // 滑块的长短是看得见的那一截占全文的比例。
            int length = Math.max(SCROLLBAR_MIN_LENGTH, panelHeight * panelHeight / wanted);
            int travel = panelHeight - length;
            int thumbTop = top + Math.round(travel * (detailScroll / (float) maxScroll));
            int barX = scene.right() - 1 - SCROLLBAR_WIDTH;
            graphics.fill(barX, top, barX + SCROLLBAR_WIDTH, scene.bottom(), theme.frame());
            graphics.fill(barX, thumbTop, barX + SCROLLBAR_WIDTH, thumbTop + length, theme.accent());
        }
    }

    /** 「详细」展开着，而且长说明比场景还高、要用滚轮才看得全。 */
    public boolean detailScrollable() {
        return detailOpen && detailOverflow > 0;
    }

    /** 鼠标按下；点在面板里就算处理了。 */
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // 先看按钮、步骤、进度条；都不是而点在画面里：左键开始拖，中键回缺省机位。
        if (!new Area(x, y, width, height).contains(mouseX, mouseY)) {
            return false;
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (Hit hit : List.copyOf(hits)) {
                if (hit.area().contains(mouseX, mouseY)) {
                    hit.action().run();
                    AbstractWidget.playButtonClickSound(Minecraft.getInstance().getSoundManager());
                    return true;
                }
            }
        }
        if (stage.contains(mouseX, mouseY)) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
                view.resetCamera();
            } else {
                dragging = true;
            }
        }
        return true;
    }

    /** 鼠标拖动，参数是这一下挪了多少界面像素。 */
    public boolean mouseDragged(double dx, double dy) {
        if (dragging) {
            view.drag(dx, dy);
        }
        return dragging;
    }

    public boolean mouseReleased() {
        boolean handled = dragging;
        dragging = false;
        return handled;
    }

    /** 滚轮：在展开的「详细」上滚长说明，在画面上缩放，在步骤列表上滚列表。 */
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (detailPanel.contains(mouseX, mouseY)) {
            // 滚多了由下一帧画的时候收回范围里。
            detailScroll -= (int) Math.round(amount * DETAIL_SCROLL_STEP);
            return true;
        }
        if (stage.contains(mouseX, mouseY)) {
            view.zoom(amount);
            return true;
        }
        if (list.contains(mouseX, mouseY)) {
            listScroll -= (int) Math.signum(amount);
            return true;
        }
        return false;
    }

    /** 键盘：空格播放或暂停，左右方向键单步，R 从头播。 */
    public boolean keyPressed(int key) {
        SceneTimeline timeline = view.timeline();
        switch (key) {
            case GLFW.GLFW_KEY_SPACE -> timeline.toggle();
            case GLFW.GLFW_KEY_LEFT -> timeline.stepBack();
            case GLFW.GLFW_KEY_RIGHT -> timeline.stepForward();
            case GLFW.GLFW_KEY_R -> timeline.replay();
            default -> {
                return false;
            }
        }
        return true;
    }

    @Override
    public void close() {
        view.close();
    }
}
