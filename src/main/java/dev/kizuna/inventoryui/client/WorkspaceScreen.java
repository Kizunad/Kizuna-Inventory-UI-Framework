package dev.kizuna.inventoryui.client;

import static dev.kizuna.inventoryui.client.WorkspaceMetrics.*;
import static dev.kizuna.inventoryui.theme.ThemeTokens.*;


import dev.kizuna.inventoryui.hud.HudLayout;
import dev.kizuna.inventoryui.registry.FrameworkCatalog;
import dev.kizuna.inventoryui.window.UiWindowManager;
import dev.kizuna.inventoryui.workspace.UiVersion;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/** 工作台外壳：目录与外观是明确入口，业务窗口由注册目录生成。 */
public class WorkspaceScreen extends Screen implements VanillaHudHidden {
    // 菜单尺寸均为逻辑像素；坐标由尺寸和间距推导，不在绘制及输入中重复填写偏移。
    private static final int TOOLBAR_PADDING = 4;
    private static final int FEATURE_BUTTON_WIDTH = 44;
    private static final int HUD_BUTTON_WIDTH = 62;
    private static final int APPEARANCE_BUTTON_WIDTH = 44;
    private static final int BUTTON_HEIGHT = 20;
    private static final int MENU_WIDTH = 290;
    private static final int MENU_INSET = 8;
    private static final int MENU_ROW_GAP = 4;
    private static final int MENU_ROW_PITCH = BUTTON_HEIGHT + MENU_ROW_GAP;
    private static final int MENU_START_Y = TOOLBAR_HEIGHT + TOOLBAR_PADDING;
    private static final int SEARCH_RESULTS_GAP = 6;
    private static final int SEARCH_MAX_LENGTH = 128;
    private static final int PAGE_BUTTON_WIDTH = 86;
    private static final int PAGE_BUTTON_GAP = 6;
    private static final int PAGE_BOTTOM_GAP = 6;
    private static final int PAGE_TOP_GAP = 8;
    private static final int MENU_BOTTOM_GAP = 2;
    private static final int NOTICE_INSET = 6;
    private static final int NOTICE_BOTTOM_GAP = 12;

    // 底部只放最小化窗口，卡片与正常窗口共用标题栏样式；尺寸单位为逻辑像素。
    private static final int BAR_PADDING_X = 4;
    private static final int MINIMIZED_MIN_WIDTH = 128;
    private static final int MINIMIZED_MAX_WIDTH = 200;
    private static final int MINIMIZED_GAP = 8;
    private static final int MINIMIZED_ACTION_COUNT = 2;
    private static final int MINIMIZED_SCROLL_STEP = 36;

    // HUD 设置按钮的操作步长，与 HudLayout 接受的完整缩放范围区分开。
    private static final int HUD_MOVE_STEP = 16;
    private static final float HUD_SCALE_STEP = 0.25f;
    private static final float HUD_SCALE_CYCLE_MIN = 0.5f;
    private static final float HUD_SCALE_CYCLE_MAX = 2f;
    private static final int PERCENT_FACTOR = 100;

    private final ClientRuntime runtime;
    private WindowLayer layer;
    private Panel panel = Panel.NONE;
    private EditBox search;
    private String query = "";
    private int page;
    private int bottomOffset;
    private int bottomBarHeight;
    private int menuBottom;
    private String notice = "";
    private String draggingHud;
    private final Map<UiWindowManager.WindowKey, UiWindowManager.Rect> anchors =
            new LinkedHashMap<>();
    private UiWindowManager.WindowKey sizeTarget;
    private EditBox widthInput;
    private EditBox heightInput;
    private static final int SIZE_INPUT_WIDTH = 66;
    private static final int SIZE_INPUT_MAX_LENGTH = 10;
    private static final int SIZE_PANEL_HEIGHT = 100;

    public WorkspaceScreen(ClientRuntime runtime) {
        // 重开工作区时把最高层可见窗口作为键盘目标，保持程序打开的聚焦语义。
        super(Component.literal("Inventory Workspace"));
        this.runtime = runtime;
    }

    @Override
    protected void init() {
        // 主屏尺寸是逻辑像素；只为实际存在的底部入口预留布局空间。
        updateViewport();
        rebuildControls();
    }

    private void updateViewport() {
        // 绘制和输入共用本帧高度，避免底栏收起后仍有不可点击的空白区域。
        bottomBarHeight = runtime.bottomBarHeight();
        var viewport = new UiWindowManager.Rect(0, 0, width, Math.max(1, height - bottomBarHeight));
        layer = runtime.attach(this, viewport);
        layer.workspaceControls(anchors, this::openSizePanel, TOOLBAR_HEIGHT);
    }

    private void rebuildControls() {
        // 菜单控件随面板状态重建，业务窗口及其订阅仍由独立运行时持有。
        clearWidgets();
        search = null;
        int toolbarX = TOOLBAR_PADDING;
        toolbarX += toolbarButton("features", toolbarX, FEATURE_BUTTON_WIDTH, Panel.FEATURES);
        toolbarX += toolbarButton("hud", toolbarX, HUD_BUTTON_WIDTH, Panel.HUD);
        toolbarButton("appearance", toolbarX, APPEARANCE_BUTTON_WIDTH, Panel.APPEARANCE);
        if (sizeTarget != null) {
            buildSizeControls();
            return;
        }
        if (panel == Panel.NONE) {
            return;
        }
        int panelWidth = Math.min(width - 2 * TOOLBAR_PADDING, MENU_WIDTH);
        List<Row> rows = new ArrayList<>();
        if (panel == Panel.FEATURES) {
            search =
                    new EditBox(
                            font,
                            MENU_INSET,
                            MENU_START_Y,
                            panelWidth - 2 * MENU_INSET,
                            BUTTON_HEIGHT,
                            Component.literal(label("search")));
            search.setMaxLength(SEARCH_MAX_LENGTH);
            search.setValue(query);
            search.setResponder(
                    value -> {
                        query = value;
                        page = 0;
                        rebuildControls();
                        setFocused(search);
                    });
            addRenderableWidget(search);
            String needle = query.strip().toLowerCase(Locale.ROOT);
            for (var feature : runtime.workspace().features("")) {
                // 目录里登记的是中文原名；菜单和搜索都按当前语言显示的名字。
                String title = ClassicEdition.featureLabel(feature, "title", feature.title());
                String category = ClassicEdition.featureLabel(feature, "category", feature.category());
                if (!title.toLowerCase(Locale.ROOT).contains(needle)
                        && !category.toLowerCase(Locale.ROOT).contains(needle)) {
                    continue;
                }
                // 每个功能只提供打开入口；按对象分实例的功能仍需模块提供具体对象 ID。
                var policy = runtime.catalog().windows().get(feature.windowType()).instancePolicy();
                rows.add(
                        new Row(
                                category + " / " + title,
                                () -> {
                                    if (policy == FrameworkCatalog.InstancePolicy.BY_OBJECT) {
                                        notice = label("classic_requires_object");
                                        return;
                                    }
                                    runtime.open(feature.id(), null);
                                    panel = Panel.NONE;
                                    rebuildControls();
                                }));
            }
        } else if (panel == Panel.HUD) {
            for (var hud : runtime.catalog().huds().values()) {
                var placement = runtime.hudLayout().placement(hud.id());
                String name = Language.getInstance().getOrDefault("hud." + hud.id().replace(':', '.'), hud.title());
                rows.add(
                        new Row(
                                label(placement.visible() ? "hud_hide" : "hud_show", name),
                                () -> {
                                    runtime.hudLayout()
                                            .place(
                                                    hud.id(),
                                                    new HudLayout.Placement(
                                                            !placement.visible(),
                                                            placement.offsetX(),
                                                            placement.offsetY(),
                                                            placement.scale()));
                                    rebuildControls();
                                }));
                rows.add(
                        new Row(
                                label("hud_scale", name, Math.round(placement.scale() * PERCENT_FACTOR)),
                                () -> {
                                    float next =
                                            placement.scale() >= HUD_SCALE_CYCLE_MAX
                                                    ? HUD_SCALE_CYCLE_MIN
                                                    : placement.scale() + HUD_SCALE_STEP;
                                    runtime.hudLayout()
                                            .place(
                                                    hud.id(),
                                                    new HudLayout.Placement(
                                                            placement.visible(),
                                                            placement.offsetX(),
                                                            placement.offsetY(),
                                                            next));
                                    rebuildControls();
                                }));
                rows.add(
                        new Row(
                                label("hud_move", name, "←"),
                                () -> moveHud(hud.id(), -HUD_MOVE_STEP, 0)));
                rows.add(
                        new Row(
                                label("hud_move", name, "→"),
                                () -> moveHud(hud.id(), HUD_MOVE_STEP, 0)));
                rows.add(
                        new Row(
                                label("hud_move", name, "↑"),
                                () -> moveHud(hud.id(), 0, -HUD_MOVE_STEP)));
                rows.add(
                        new Row(
                                label("hud_move", name, "↓"),
                                () -> moveHud(hud.id(), 0, HUD_MOVE_STEP)));
                rows.add(
                        new Row(
                                label("hud_reset", name),
                                () -> {
                                    runtime.hudLayout().reset(hud.id());
                                    rebuildControls();
                                }));
            }
        } else if (panel == Panel.BACKGROUNDS) {
            runtime.catalog()
                    .backgrounds()
                    .keySet()
                    .forEach(id -> rows.add(new Row(id, () -> chooseBackground(id), id)));
            if (runtime.localBackgrounds() != null) {
                runtime.localBackgrounds()
                        .entries()
                        .forEach(
                                id ->
                                        rows.add(
                                                new Row(
                                                        id.substring("local:".length()),
                                                        () -> chooseBackground(id),
                                                        id)));
            }
        } else {
            rows.add(new Row(label("reset"), runtime::resetWindowLayout));
            rows.add(new Row(label("modern"), () -> runtime.uiVersion(UiVersion.MODERN)));
            rows.add(
                    new Row(
                            label(runtime.motion() ? "motion_on" : "motion_off"),
                            () -> {
                                runtime.motion(!runtime.motion());
                                rebuildControls();
                            }));
            runtime.catalog()
                    .themes()
                    .values()
                    .forEach(
                            theme ->
                                    rows.add(
                                            new Row(
                                                    label("theme", Language.getInstance().getOrDefault(
                                                            "theme." + theme.id().replace(':', '.'), theme.title())),
                                                    () -> runtime.theme(theme.id()),
                                                    null,
                                                    theme.id())));
            rows.add(new Row(label("background_default"), () -> runtime.background(null)));
            rows.add(new Row(label("backgrounds"), () -> toggle(Panel.BACKGROUNDS)));
            if (runtime.localBackgrounds() != null) {
                rows.add(
                        new Row(
                                label("open_folder"),
                                () ->
                                        net.minecraft.util.Util.getPlatform()
                                                .openFile(
                                                        runtime.localBackgrounds()
                                                                .directory()
                                                                .toFile())));
                rows.add(
                        new Row(
                                label("refresh"),
                                () -> {
                                    runtime.reloadBackgrounds();
                                    notice = runtime.localBackgrounds().error();
                                    rebuildControls();
                                }));
            }
        }
        int startY =
                panel == Panel.FEATURES
                        ? MENU_START_Y + BUTTON_HEIGHT + SEARCH_RESULTS_GAP
                        : MENU_START_Y;
        int pageButtonY = height - bottomBarHeight - PAGE_BOTTOM_GAP - BUTTON_HEIGHT;
        // 按可用高度分页，避免注册项较多时按钮伸入下方栏位。
        int rowHeight = panel == Panel.BACKGROUNDS ? BackgroundButton.HEIGHT : BUTTON_HEIGHT;
        int rowPitch = rowHeight + MENU_ROW_GAP;
        int count = Math.max(1, (pageButtonY - PAGE_TOP_GAP - startY) / rowPitch);
        int maxPage = Math.max(0, (rows.size() - 1) / count);
        page = Math.min(page, maxPage);
        int visibleRows = Math.min(count, rows.size() - page * count);
        // 菜单随内容收边；只有确实需要分页时才使用底部的翻页区域。
        menuBottom = startY + visibleRows * rowPitch + MENU_INSET;
        if (maxPage > 0) {
            menuBottom = pageButtonY + BUTTON_HEIGHT + MENU_INSET;
        }
        menuBottom = Math.min(menuBottom, height - bottomBarHeight - MENU_BOTTOM_GAP);
        for (int i = page * count; i < Math.min(rows.size(), (page + 1) * count); i++) {
            var row = rows.get(i);
            int rowY = startY + (i - page * count) * rowPitch;
            if (row.background != null) {
                addRenderableWidget(
                        new BackgroundButton(
                                runtime,
                                row.background,
                                row.label,
                                MENU_INSET,
                                rowY,
                                panelWidth - 2 * MENU_INSET,
                                row.action));
            } else if (row.theme != null) {
                var themeBounds = new UiWindowManager.Rect(
                        MENU_INSET, rowY, panelWidth - 2 * MENU_INSET, BUTTON_HEIGHT);
                addRenderableWidget(
                        new ThemeButton(
                                runtime,
                                row.theme,
                                row.label,
                                themeBounds,
                                row.action));
            } else {
                button(row.label, MENU_INSET, rowY, panelWidth - 2 * MENU_INSET, row.action);
            }
        }
        if (maxPage > 0) {
            button(
                    label("previous"),
                    MENU_INSET,
                    pageButtonY,
                    PAGE_BUTTON_WIDTH,
                    () -> {
                        page = Math.max(0, page - 1);
                        rebuildControls();
                    });
            button(
                    label("next"),
                    MENU_INSET + PAGE_BUTTON_WIDTH + PAGE_BUTTON_GAP,
                    pageButtonY,
                    PAGE_BUTTON_WIDTH,
                    () -> {
                        page = Math.min(maxPage, page + 1);
                        rebuildControls();
                    });
        }
    }

    private void chooseBackground(String id) {
        // 失败仍保持旧背景，并把原因显示在工作台提示区。
        try {
            runtime.background(id);
            runtime.savePreferences();
        } catch (IllegalArgumentException failure) {
            notice = failure.getMessage();
        }
    }

    private int toolbarButton(String name, int x, int minWidth, Panel target) {
        // 中文按原来的宽度；译文更长时按钮跟着加宽，不截字。返回下一个按钮要往右让多少。
        String text = label(name);
        int width = Math.max(minWidth, font.width(text) + 2 * ThemedButton.TEXT_INSET);
        button(text, x, TOOLBAR_PADDING, width, () -> toggle(target));
        return width + TOOLBAR_PADDING;
    }

    private static String label(String name, Object... args) {
        return I18n.get("kizuna_inventory_ui.workspace." + name, args);
    }

    private void button(String text, int x, int y, int w, Runnable action) {
        // 统一菜单按钮的高度和回调转接，调用点只提供布局与动作。
        addRenderableWidget(new ThemedButton(runtime, text, x, y, w, BUTTON_HEIGHT, action));
    }

    private void openSizePanel(UiWindowManager.WindowKey key) {
        sizeTarget = key;
        rebuildControls();
    }

    private void buildSizeControls() {
        // 文本尺寸与拖动缩放走同一个管理器；错误输入只标红，不改变当前窗口。
        var state =
                runtime.workspace().windowBar().stream()
                        .filter(value -> value.key().equals(sizeTarget))
                        .findFirst()
                        .orElse(null);
        if (state == null) {
            sizeTarget = null;
            return;
        }
        widthInput = sizeInput(MENU_INSET, label("size_width"), state.desiredBounds().width());
        heightInput =
                sizeInput(
                        MENU_INSET + SIZE_INPUT_WIDTH + MENU_ROW_GAP,
                        label("size_height"),
                        state.desiredBounds().height());
        button(
                label("size_apply"),
                MENU_INSET,
                MENU_START_Y + MENU_ROW_PITCH,
                PAGE_BUTTON_WIDTH,
                this::submitSize);
        button(
                label("size_cancel"),
                MENU_INSET + PAGE_BUTTON_WIDTH + PAGE_BUTTON_GAP,
                MENU_START_Y + MENU_ROW_PITCH,
                PAGE_BUTTON_WIDTH,
                () -> {
                    sizeTarget = null;
                    rebuildControls();
                });
        setFocused(widthInput);
    }

    private EditBox sizeInput(int x, String label, int value) {
        var input =
                new EditBox(
                        font,
                        x,
                        MENU_START_Y,
                        SIZE_INPUT_WIDTH,
                        BUTTON_HEIGHT,
                        Component.literal(label));
        input.setMaxLength(SIZE_INPUT_MAX_LENGTH);
        input.setValue(Integer.toString(value));
        input.setTextColor(runtime.color(TEXT));
        addRenderableWidget(input);
        return input;
    }

    private void submitSize() {
        // 管理器拒绝非法文本时保留草稿，用户可以继续编辑而不丢失输入。
        if (!runtime.workspace()
                .windows()
                .resize(sizeTarget, widthInput.getValue(), heightInput.getValue())) {
            widthInput.setTextColor(runtime.color(INPUT_ERROR));
            heightInput.setTextColor(runtime.color(INPUT_ERROR));
            return;
        }
        sizeTarget = null;
        runtime.savePreferences();
        rebuildControls();
    }

    private void moveHud(String id, int dx, int dy) {
        // 累加相对锚点的偏移，其余显示和缩放偏好保持原值。
        var placement = runtime.hudLayout().placement(id);
        runtime.hudLayout()
                .place(
                        id,
                        new HudLayout.Placement(
                                placement.visible(),
                                placement.offsetX() + dx,
                                placement.offsetY() + dy,
                                placement.scale()));
        rebuildControls();
    }

    private void toggle(Panel target) {
        // 切换菜单会中断窗口交互，防止遮罩后的旧拖动仍收到释放事件。
        sizeTarget = null;
        panel = panel == target ? Panel.NONE : target;
        page = 0;
        layer.cancelInput();
        rebuildControls();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // 游戏内直接透出已绘制的世界，不叠加原版模糊和暗幕，也不修改玩家视角；字幕仍按原版排在背景层。
        // 无世界的独立演示沿用原版菜单背景，避免透明区域没有底色。
        if (minecraft.level == null) {
            super.extractBackground(context, mouseX, mouseY, delta);
        } else {
            minecraft.gui.hud.extractDeferredSubtitles();
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // 窗口或固定入口增减后同步可用区域，底部不保留空行。
        if (bottomBarHeight != runtime.bottomBarHeight()) {
            updateViewport();
            rebuildControls();
        }
        extractBackdrop(context);
        var states = runtime.workspace().windowBar();
        layoutMinimizedWindows(states);
        layer.extractWindows(context, mouseX, mouseY, delta);
        // HUD 预览、底栏与菜单各自另起一层，整体压在所有窗口之上。
        context.nextStratum();
        if (panel == Panel.HUD) {
            runtime.renderHuds(context, width, height, delta);
            for (var hud : runtime.catalog().huds().values()) {
                if (runtime.hudLayout().placement(hud.id()).visible()) {
                    var bounds = runtime.hudLayout().bounds(hud.id(), width, height);
                    context.outline(
                            bounds.x(),
                            bounds.y(),
                            bounds.width(),
                            bounds.height(),
                            runtime.color(ACCENT));
                }
            }
        }
        context.nextStratum();
        drawMinimizedWindows(context, states, mouseX, mouseY);
        if (panel != Panel.NONE) {
            context.fill(
                    TOOLBAR_PADDING,
                    TOOLBAR_HEIGHT,
                    Math.min(width - TOOLBAR_PADDING, TOOLBAR_PADDING + MENU_WIDTH),
                    menuBottom,
                    runtime.color(MENU));
            context.outline(
                    TOOLBAR_PADDING,
                    TOOLBAR_HEIGHT,
                    Math.min(width - 2 * TOOLBAR_PADDING, MENU_WIDTH),
                    Math.max(1, menuBottom - TOOLBAR_HEIGHT),
                    runtime.color(MENU_BORDER));
        }
        if (sizeTarget != null) {
            context.fill(
                    TOOLBAR_PADDING,
                    TOOLBAR_HEIGHT,
                    MENU_WIDTH,
                    SIZE_PANEL_HEIGHT,
                    runtime.color(MENU));
        }
        super.extractRenderState(context, mouseX, mouseY, delta);
        layer.extractOverlay(context, mouseX, mouseY);
        if (!notice.isEmpty()) {
            context.text(
                    font,
                    font.plainSubstrByWidth(notice, width - 2 * NOTICE_INSET),
                    NOTICE_INSET,
                    height - bottomBarHeight - NOTICE_BOTTOM_GAP,
                    runtime.color(ACCENT));
        }
    }

    /** 整屏界面先铺主题底色和背景图；叠在背包上的子类底下已有背包和世界，不铺。 */
    void extractBackdrop(GuiGraphicsExtractor context) {
        context.fill(0, 0, width, height, runtime.color(BACKGROUND));
        runtime.renderBackground(context, width, height);
        if (runtime.background() != null) {
            context.fill(0, 0, width, height, runtime.color(BACKGROUND_OVERLAY));
        }
    }

    /**
     * 这一点是否落在工作台自己画的东西上：顶栏按钮、菜单和尺寸面板的底板与控件、HUD 预览、底栏卡片。
     * 叠在背包上时据此决定输入给工作台还是给背包；整屏打开时不用。
     */
    boolean coversPointer(double x, double y) {
        if (getChildAt(x, y).isPresent()) {
            return true;
        }
        if (panel != Panel.NONE) {
            int menuWidth = Math.min(width - 2 * TOOLBAR_PADDING, MENU_WIDTH);
            int menuHeight = menuBottom - TOOLBAR_HEIGHT;
            var menu = new UiWindowManager.Rect(TOOLBAR_PADDING, TOOLBAR_HEIGHT, menuWidth, menuHeight);
            if (menu.contains(x, y)) {
                return true;
            }
        }
        var sizePanel = new UiWindowManager.Rect(
                TOOLBAR_PADDING, TOOLBAR_HEIGHT, MENU_WIDTH - TOOLBAR_PADDING, SIZE_PANEL_HEIGHT - TOOLBAR_HEIGHT);
        if (sizeTarget != null && sizePanel.contains(x, y)) {
            return true;
        }
        if (panel == Panel.HUD) {
            for (var hud : runtime.catalog().huds().values()) {
                if (runtime.hudLayout().placement(hud.id()).visible()
                        && runtime.hudLayout().bounds(hud.id(), width, height).contains(x, y)) {
                    return true;
                }
            }
        }
        return anchors.values().stream().anyMatch(card -> card.contains(x, y));
    }

    private int minimizedWidth(UiWindowManager.WindowState state) {
        // 标题允许裁切，但始终为恢复、关闭两个独立按钮留下完整宽度。
        int controlsWidth = MINIMIZED_ACTION_COUNT * WINDOW_ACTION_WIDTH;
        int preferred =
                font.width(runtime.title(state))
                        + controlsWidth
                        + 2 * WINDOW_TITLE_PADDING_X;
        return Math.max(MINIMIZED_MIN_WIDTH, Math.min(MINIMIZED_MAX_WIDTH, preferred));
    }

    private void layoutMinimizedWindows(List<UiWindowManager.WindowState> states) {
        // 先约束滚动范围再计算矩形；动画目标、绘制及点击共用这一帧的位置。
        anchors.clear();
        var minimized = states.stream().filter(UiWindowManager.WindowState::minimized).toList();
        int contentWidth = 2 * BAR_PADDING_X;
        for (var state : minimized) {
            contentWidth += minimizedWidth(state) + MINIMIZED_GAP;
        }
        if (!minimized.isEmpty()) {
            contentWidth -= MINIMIZED_GAP;
        }
        bottomOffset = Math.min(bottomOffset, Math.max(0, contentWidth - width));
        int x = BAR_PADDING_X - bottomOffset;
        int y = height - BAR_PADDING_BOTTOM - WINDOW_HEADER_HEIGHT;
        for (var state : minimized) {
            int cardWidth = minimizedWidth(state);
            anchors.put(
                    state.key(), new UiWindowManager.Rect(x, y, cardWidth, WINDOW_HEADER_HEIGHT));
            x += cardWidth + MINIMIZED_GAP;
        }
    }

    private void drawMinimizedWindows(
            GuiGraphicsExtractor context, List<UiWindowManager.WindowState> states, int mouseX, int mouseY) {
        // 没有缩小窗口就不绘制底部内容；正常窗口不会同时出现第二个页签。
        if (anchors.isEmpty()) {
            return;
        }
        context.enableScissor(0, height - bottomBarHeight, width, height);
        try {
            for (var state : states) {
                var bounds = anchors.get(state.key());
                if (bounds != null) {
                    WindowChrome.render(context, runtime, state, bounds, true, mouseX, mouseY);
                }
            }
        } finally {
            context.disableScissor();
        }
    }

    private void clickMinimizedWindow(double x, double y) {
        // 卡片标题不触发操作，只有各自的恢复和关闭按钮接收左键。
        for (var state : runtime.workspace().windowBar()) {
            var bounds = anchors.get(state.key());
            if (!state.minimized() || bounds == null || !bounds.contains(x, y)) {
                continue;
            }
            var action = WindowChrome.hit(state, bounds, x, y);
            if (action == WindowChrome.Action.RESTORE) {
                layer.cancelInput();
                runtime.workspace().windows().restore(state.key());
                layer.focus(state.key());
            } else if (action == WindowChrome.Action.CLOSE) {
                layer.closeWindow(state.key());
            }
            return;
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        // 菜单打开时拦截底层交互，其余依次处理栏位、标题栏和窗口内容。
        double x = event.x();
        double y = event.y();
        int button = event.button();
        notice = "";
        if (layer.clickOverlay(event)) {
            return true;
        }
        if (panel == Panel.HUD
                && button == GLFW.GLFW_MOUSE_BUTTON_LEFT
                && x >= TOOLBAR_PADDING + MENU_WIDTH
                && y >= TOOLBAR_HEIGHT) {
            // 菜单外的 HUD 预览可直接拖动；按绘制逆序命中，重叠部件只选最上层。
            var huds = new ArrayList<>(runtime.catalog().huds().values());
            Collections.reverse(huds);
            for (var hud : huds) {
                if (runtime.hudLayout().placement(hud.id()).visible()
                        && runtime.hudLayout().bounds(hud.id(), width, height).contains(x, y)) {
                    draggingHud = hud.id();
                    return true;
                }
            }
        }
        if (y < TOOLBAR_HEIGHT || panel != Panel.NONE || sizeTarget != null) {
            return super.mouseClicked(event, doubleClick);
        }
        if (y >= height - bottomBarHeight) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                clickMinimizedWindow(x, y);
            }
            return true;
        }
        return layer.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (draggingHud != null) {
            moveHud(draggingHud, (int) dx, (int) dy);
            return true;
        }
        return layer.mouseDragged(event, dx, dy) || super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingHud != null) {
            draggingHud = null;
            runtime.savePreferences();
            return true;
        }
        // 宿主菜单和底栏盖住的区域只结束拖放，不向窗内发送物品。
        if (runtime.drag().current() != null && (panel != Panel.NONE || sizeTarget != null
                || event.y() < TOOLBAR_HEIGHT || event.y() >= height - bottomBarHeight)) {
            layer.cancelInput();
            return true;
        }
        return layer.mouseReleased(event) || super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        // 与旧版一致只按纵向滚动量处理；owo 适配器同样只把纵向量交给组件。
        if (layer.scrollOverlay(scrollY)) {
            return true;
        }
        // 只有最小化窗口溢出时才横向滚动；其余滚动交给鼠标所在的窗口内容。
        if (panel != Panel.NONE || sizeTarget != null) {
            return super.mouseScrolled(x, y, scrollX, scrollY);
        }
        if (y >= height - bottomBarHeight) {
            bottomOffset = Math.max(0, bottomOffset - (int) (scrollY * MINIMIZED_SCROLL_STEP));
            return true;
        }
        return layer.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // 模态控件与菜单先处理，业务窗口只接收工作台明确路由的剩余事件。
        int key = event.key();
        if (sizeTarget != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                sizeTarget = null;
                rebuildControls();
                return true;
            }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                submitSize();
                return true;
            }
            return super.keyPressed(event);
        }
        if (layer.keyOverlay(event)) {
            return true;
        }
        // Escape 先收起菜单；非退出按键优先交给聚焦窗口，例如库存的旋转操作。
        if (key == GLFW.GLFW_KEY_ESCAPE && panel != Panel.NONE) {
            panel = Panel.NONE;
            rebuildControls();
            return true;
        }
        return (panel == Panel.NONE && layer.keyInWindow(event)) || super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        return layer.keyReleased(event) || super.keyReleased(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (panel != Panel.NONE || sizeTarget != null) {
            return super.charTyped(event);
        }
        return layer.charTyped(event) || super.charTyped(event);
    }

    @Override
    public void removed() {
        // 只解绑这个屏幕；晚到的 removed 不能撤销新宿主的输入。
        if (layer != null) {
            layer.detach();
        }
        draggingHud = null;
        sizeTarget = null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private enum Panel {
        NONE,
        FEATURES,
        HUD,
        APPEARANCE,
        BACKGROUNDS
    }

    /** background、theme 至多一个非空，分别对应缩略图卡片与带色块的主题行。 */
    private record Row(String label, Runnable action, String background, String theme) {
        Row(String label, Runnable action) {
            this(label, action, null, null);
        }

        Row(String label, Runnable action, String background) {
            this(label, action, background, null);
        }
    }
}
