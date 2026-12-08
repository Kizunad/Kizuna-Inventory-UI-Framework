package dev.kizuna.inventoryui.client.scene;

import dev.kizuna.inventoryui.scene.SceneDocument;
import dev.kizuna.inventoryui.scene.SceneDocument.Box;
import dev.kizuna.inventoryui.scene.SceneDocument.KeyPrompt;
import dev.kizuna.inventoryui.scene.SceneFrame;
import dev.kizuna.inventoryui.scene.SceneTimeline;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.block.model.BlockStateModelWrapper;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.Direction;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3x2f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 一段示范的画面：管时间轴和机位，每帧算出场景此刻的样子交给 {@link SceneRenderer}，再在上面画标签。
 * 示范里有按键提示时，给的那一块最下面切出一条专门放提示，场景画在它上面，提示不压在场景上。
 * 不含按钮和步骤列表，那些在 {@link ScenePane}。
 *
 * <p>时间跟着客户端的刻走，不用宿主界面喂；游戏暂停时照样播。用完要 {@link #close()}。</p>
 */
public final class SceneView implements AutoCloseable {
    /** 画面四周留的空，界面像素。 */
    private static final int MARGIN = 10;
    /** 压扁以后场景最深处离投影近远平面还有余量；正交投影的范围是正负一千。 */
    private static final float DEPTH_LIMIT = 800;
    /** 界面被挡住一阵再回来时最多补这么多刻，不一下子快进一大段。 */
    private static final int MAX_CATCH_UP_TICKS = 3;
    private static final float DRAG_DEGREES_PER_PIXEL = 0.6f;
    private static final float MIN_PITCH = -20;
    private static final float MAX_PITCH = 89;
    private static final float MIN_ZOOM = 0.4f;
    private static final float MAX_ZOOM = 5;
    private static final double ZOOM_PER_NOTCH = 1.12;
    private static final int LABEL_PADDING = 3;
    private static final int LABEL_LIFT = 6;
    private static final int PROMPT_BAR_HEIGHT = 3;
    private static final int PROMPT_KEY_PADDING = 5;
    private static final int PROMPT_GAP = 6;
    /** 键帽和它底下那根时间条之间留的空。 */
    private static final int PROMPT_BAR_GAP = 2;
    /** 提示条里一行提示的上下各留的空。 */
    private static final int PROMPT_ROW_GAP = 4;
    /** 同一行里两条提示之间留的空。 */
    private static final int PROMPT_CELL_GAP = 12;
    /** 时间条走过该按的位置以后，按键保持「按下」的样子这么久（占时间条的比例）。 */
    private static final double PRESS_HOLD = 0.22;
    private static final int PRESSED_TEXT = 0xFF10161E;

    private final SceneScript script;
    private final SceneTheme theme;
    private final SceneStage stage;
    private final SceneActors actors;
    private final SceneItems items;
    private final SceneTimeline timeline;
    private final BlockModelResolver blockModels;
    private final Map<SceneStage.Special, BlockModelRenderState> specialModels = new HashMap<>();
    private final Map<String, ItemStackRenderState> itemModels = new HashMap<>();
    private final Map<SceneStage.Special, ItemStackRenderState> standInModels = new HashMap<>();
    private int specialSignature;
    private long seenTick = SceneClock.ticks();
    private float yawOffset;
    private float pitchOffset;
    private float zoom = 1;
    private OptionalInt soloLayer = OptionalInt.empty();
    private SceneRenderer.Shot lastShot;
    private Optional<SceneBackdrop> backdrop = Optional.empty();
    private SceneFrame lastFrame;
    private ScreenRectangle sceneArea = new ScreenRectangle(0, 0, 0, 0);
    private ScreenRectangle promptArea = new ScreenRectangle(0, 0, 0, 0);

    /**
     * 一条按键提示排版以后占多大。
     *
     * @param key 键帽上的字
     * @param label 键帽旁的说明，没有时是空的
     * @param keyWidth 键帽宽，界面像素
     * @param labelWidth 说明宽，界面像素；没有说明时是 0
     */
    private record PromptCell(Component key, Component label, int keyWidth, int labelWidth) {
        int width() {
            return keyWidth + (labelWidth > 0 ? PROMPT_GAP * 2 + labelWidth : 0);
        }
    }

    public SceneView(SceneScript script, SceneTheme theme) {
        this.script = script;
        this.theme = theme;
        this.items = new SceneItems(script.items());
        this.stage = new SceneStage(script.document());
        this.actors = new SceneActors(script.document(), items);
        this.timeline = new SceneTimeline(script.document().steps());
        this.blockModels = new BlockModelResolver(Minecraft.getInstance().getModelManager());
    }

    public SceneScript script() {
        return script;
    }

    public SceneTimeline timeline() {
        return timeline;
    }

    public SceneStage stage() {
        return stage;
    }

    /** 场景里实际造出来的实体数；没有世界时是零。 */
    public int actorCount() {
        return actors.count();
    }

    /** 最近一次交给渲染器的画面；还没画过时为空。 */
    public Optional<SceneRenderer.Shot> lastShot() {
        return Optional.ofNullable(lastShot);
    }

    /**
     * 画面交给宿主自己画：给了以后不再画方块场景，拖动和滚轮也转给宿主；按键提示照旧由这里画在画面底部。
     * 场景数据里的方块、实体、高亮框这些这时都不画。
     */
    public void backdrop(SceneBackdrop painter) {
        backdrop = Optional.of(painter);
    }

    /**
     * 最近一次画的时候场景占的那一块，界面坐标：给的那一块去掉底下的按键提示条。还没画过时是空的一块。
     * 宿主要往场景上叠东西（例如几根数值条）时照这一块摆，就不会和按键提示撞上。
     */
    public ScreenRectangle sceneArea() {
        return sceneArea;
    }

    /** 最近一次画的时候场景底下那一条按键提示占的地方，界面坐标；示范里没有按键提示时高是 0。 */
    public ScreenRectangle promptArea() {
        return promptArea;
    }

    /** 最近一次画的那一刻；还没画过时为空。画面由宿主画时没有 {@link #lastShot()}，验收看这个。 */
    public Optional<SceneFrame> lastFrame() {
        return Optional.ofNullable(lastFrame);
    }

    /** 拖动转视角，参数是鼠标移动的界面像素。 */
    public void drag(double dx, double dy) {
        if (backdrop.isPresent()) {
            backdrop.get().drag(dx, dy);
            return;
        }
        yawOffset += (float) dx * DRAG_DEGREES_PER_PIXEL;
        pitchOffset += (float) dy * DRAG_DEGREES_PER_PIXEL;
    }

    /** 滚轮缩放，正数放大。 */
    public void zoom(double notches) {
        if (backdrop.isPresent()) {
            backdrop.get().zoom(notches);
            return;
        }
        zoom = Mth.clamp((float) (zoom * Math.pow(ZOOM_PER_NOTCH, notches)), MIN_ZOOM, MAX_ZOOM);
    }

    /** 回到示范数据给的机位。 */
    public void resetCamera() {
        yawOffset = 0;
        pitchOffset = 0;
        zoom = 1;
    }

    /** 只看哪一层；空的表示看全部。 */
    public OptionalInt soloLayer() {
        return soloLayer;
    }

    public void soloLayer(OptionalInt layer) {
        soloLayer = layer;
    }

    /** 往上或往下换一层看：全部、最低层……最高层，转着圈换。 */
    public void cycleLayer(int direction) {
        int layers = stage.maxLayer() - stage.minLayer() + 1;
        // 把「全部」当作第 0 档，各层是第 1 到 layers 档。
        int slot = soloLayer.isPresent() ? soloLayer.getAsInt() - stage.minLayer() + 1 : 0;
        int next = Math.floorMod(slot + direction, layers + 1);
        soloLayer = next == 0 ? OptionalInt.empty() : OptionalInt.of(stage.minLayer() + next - 1);
    }

    /** 画在界面的 (x, y) 起、宽 width 高 height 的一块里。 */
    public void extract(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        // 先把时间补到现在，再算这一帧；机位是数据给的角度加上玩家拖出来的偏移。
        // 底下先切出按键提示条，它的高矮整段示范不变；场景只用剩下的那一块取景。
        long now = SceneClock.ticks();
        long due = Math.min(now - seenTick, MAX_CATCH_UP_TICKS);
        for (long tick = 0; tick < due; tick++) {
            timeline.tick();
        }
        seenTick = now;
        float partialTick = SceneClock.partialTick();
        SceneDocument document = script.document();
        SceneFrame frame = SceneFrame.at(document, timeline.step(), timeline.stepProgress(partialTick),
                timeline.clock(partialTick));
        lastFrame = frame;
        Font font = Minecraft.getInstance().font;
        int band = promptBandHeight(font, width);
        int sceneHeight = Math.max(1, height - band);
        sceneArea = new ScreenRectangle(x, y, width, sceneHeight);
        promptArea = new ScreenRectangle(x, y + sceneHeight, width, height - sceneHeight);
        prompts(graphics, font, frame, promptArea);
        if (backdrop.isPresent()) {
            graphics.enableScissor(x, y, x + width, y + sceneHeight);
            backdrop.get().paint(graphics, sceneArea, frame);
            graphics.disableScissor();
            return;
        }
        SceneDocument.Camera camera = frame.camera().orElse(document.camera());
        float yaw = camera.yaw() + yawOffset;
        float pitch = Mth.clamp(camera.pitch() + pitchOffset, MIN_PITCH, MAX_PITCH);
        AABB bounds = stage.bounds();
        Vec3 focus = camera.focus()
                .map(point -> new Vec3(point.x(), point.y(), point.z()))
                .orElseGet(bounds::getCenter);
        float scale = fit(bounds, document.camera(), width, sceneHeight) * camera.zoom() * zoom;
        float radius = (float) (bounds.getSize() * Math.sqrt(3) / 2 + focus.distanceTo(bounds.getCenter()));
        int guiScale = Minecraft.getInstance().getWindow().getGuiScale();
        float depthScale = Math.min(1, DEPTH_LIMIT / (radius * scale * guiScale));
        SceneStage.Mesh mesh = stage.mesh(frame, soloLayer);
        // 只看一层时，别的层的框、液面、粒子和飞着的物品都不画：不然方块没了，水面和火苗还悬在半空。
        SceneFrame shown = soloLayer.isPresent() ? frame.onLayer(soloLayer.getAsInt()) : frame;
        lastShot = new SceneRenderer.Shot(shown, mesh, specials(mesh), standIns(mesh),
                actors.extract(shown, partialTick),
                flying(shown), shown.highlights(), yaw, pitch, focus, depthScale, timeline.clock(partialTick));
        graphics.guiRenderState.addPicturesInPictureState(SceneRenderer.State.of(lastShot, x, y, x + width,
                y + sceneHeight, scale, new Matrix3x2f(graphics.pose()), graphics.scissorStack.peek()));
        Projection projection = new Projection(lastShot.rotation(), focus, scale, x + width / 2f,
                y + sceneHeight / 2f);
        graphics.enableScissor(x, y, x + width, y + sceneHeight);
        labels(graphics, shown, projection, sceneArea);
        graphics.disableScissor();
    }

    private static float fit(AABB bounds, SceneDocument.Camera camera, int width, int height) {
        // 按数据给的机位把包围盒八个角投到屏幕上，取刚好放得下的比例；玩家转视角时不重算，画面不会忽大忽小。
        Quaternionf rotation = new Quaternionf()
                .rotateX((float) Math.toRadians(camera.pitch()))
                .rotateY((float) Math.toRadians(camera.yaw()));
        Vec3 center = bounds.getCenter();
        float reachX = 0;
        float reachY = 0;
        for (double cornerX : new double[] {bounds.minX, bounds.maxX}) {
            for (double cornerY : new double[] {bounds.minY, bounds.maxY}) {
                for (double cornerZ : new double[] {bounds.minZ, bounds.maxZ}) {
                    Vector3f seen = rotation.transform(new Vector3f((float) (cornerX - center.x),
                            (float) (cornerY - center.y), (float) (cornerZ - center.z)));
                    reachX = Math.max(reachX, Math.abs(seen.x));
                    reachY = Math.max(reachY, Math.abs(seen.y));
                }
            }
        }
        float roomX = Math.max(1, width / 2f - MARGIN);
        float roomY = Math.max(1, height / 2f - MARGIN);
        return Math.min(roomX / Math.max(reachX, 0.5f), roomY / Math.max(reachY, 0.5f));
    }

    private List<SceneRenderer.Shot.SpecialBlock> specials(SceneStage.Mesh mesh) {
        // 特殊方块的模型备一次就一直用；看得见的格子变了就重备。
        refreshSpecialModels(mesh);
        List<SceneRenderer.Shot.SpecialBlock> specials = new ArrayList<>();
        for (SceneStage.Special special : mesh.specials()) {
            BlockModelRenderState model = specialModel(special);
            if (!model.isEmpty()) {
                specials.add(new SceneRenderer.Shot.SpecialBlock(special.at(), model));
            }
        }
        return specials;
    }

    private List<SceneRenderer.Shot.StandIn> standIns(SceneStage.Mesh mesh) {
        // 有的方块在世界里全靠自己的方块实体画，方块模型没有面，也没有另写展示用的模型：改画它的物品。
        // 物品不带视角变换时占的正好是一格，样子当作这块方块朝北放；方块另有水平朝向的，渲染时再转过去。
        refreshSpecialModels(mesh);
        List<SceneRenderer.Shot.StandIn> standIns = new ArrayList<>();
        Minecraft client = Minecraft.getInstance();
        for (SceneStage.Special special : mesh.specials()) {
            BlockState block = special.state();
            // 排到这里的 MODEL 方块，方块状态模型都没有面。另写了展示定义的（箱子、床、牌子）照那个定义画；
            // 没写的，原版只是把那个没有面的模型原样包一层，画出来什么都没有，这种才拿物品顶替。
            if (block.getRenderShape() != RenderShape.MODEL || !wrapsStateModel(block)) {
                continue;
            }
            ItemStackRenderState model = standInModels.computeIfAbsent(special, key -> {
                ItemStackRenderState state = new ItemStackRenderState();
                client.getItemModelResolver().updateForTopItem(state, new ItemStack(key.state().getBlock()),
                        ItemDisplayContext.NONE, client.level, null /* owner */, 0 /* seed */);
                return state;
            });
            if (!model.isEmpty()) {
                standIns.add(new SceneRenderer.Shot.StandIn(special.at(), model, standInYaw(block)));
            }
        }
        return standIns;
    }

    private static boolean wrapsStateModel(BlockState block) {
        // 渲染状态自己看不出来：包了一层的也算「有模型」，不算空；只能问展示模型是哪一种。
        return Minecraft.getInstance().getModelManager().getBlockModelSet().get(block)
                instanceof BlockStateModelWrapper;
    }

    private static float standInYaw(BlockState block) {
        // 朝北不用转；朝别的方向时绕竖轴转过去，和原版方块朝向的角度是同一套。
        return block.getOptionalValue(BlockStateProperties.HORIZONTAL_FACING)
                .map(facing -> Direction.NORTH.toYRot() - facing.toYRot())
                .orElse(0f);
    }

    private void refreshSpecialModels(SceneStage.Mesh mesh) {
        if (specialSignature != mesh.signature()) {
            specialModels.clear();
            standInModels.clear();
            specialSignature = mesh.signature();
        }
    }

    private BlockModelRenderState specialModel(SceneStage.Special special) {
        return specialModels.computeIfAbsent(special, key -> {
            BlockModelRenderState state = new BlockModelRenderState();
            blockModels.update(state, key.state(), BlockDisplayContext.create());
            return state;
        });
    }

    private List<SceneRenderer.Shot.FlyingItem> flying(SceneFrame frame) {
        List<SceneRenderer.Shot.FlyingItem> flying = new ArrayList<>();
        Minecraft client = Minecraft.getInstance();
        for (SceneFrame.Flying item : frame.items()) {
            ItemStackRenderState model = itemModels.computeIfAbsent(item.item(), key -> {
                ItemStackRenderState state = new ItemStackRenderState();
                client.getItemModelResolver().updateForTopItem(state, items.stack(key), ItemDisplayContext.GUI,
                        client.level, null /* owner */, 0 /* seed */);
                return state;
            });
            flying.add(new SceneRenderer.Shot.FlyingItem(model, item.at(), item.sway(), item.size()));
        }
        return flying;
    }

    private void labels(GuiGraphicsExtractor graphics, SceneFrame frame, Projection projection,
                        ScreenRectangle area) {
        // 标签贴在框的顶面正上方，底下垫一块深色；框靠边时标签往里收，不出画面。
        Font font = Minecraft.getInstance().font;
        for (SceneFrame.Mark mark : frame.highlights()) {
            if (mark.label().isEmpty()) {
                continue;
            }
            Component text = worded(mark.label());
            Box box = mark.box();
            float anchorX = projection.x((box.min().x() + box.max().x() + 1) / 2.0, box.max().y() + 1,
                    (box.min().z() + box.max().z() + 1) / 2.0);
            float anchorY = projection.y((box.min().x() + box.max().x() + 1) / 2.0, box.max().y() + 1,
                    (box.min().z() + box.max().z() + 1) / 2.0);
            int width = font.width(text) + LABEL_PADDING * 2;
            int height = font.lineHeight + LABEL_PADDING * 2;
            int x = Mth.clamp(Math.round(anchorX) - width / 2, area.left(),
                    Math.max(area.left(), area.right() - width));
            int y = Mth.clamp(Math.round(anchorY) - LABEL_LIFT - height, area.top(),
                    Math.max(area.top(), area.bottom() - height));
            graphics.fill(x, y, x + width, y + height, theme.panel());
            graphics.text(font, text, x + LABEL_PADDING, y + LABEL_PADDING, theme.panelText(),
                    false /* shadow */);
        }
    }

    private int promptBandHeight(Font font, int width) {
        // 条的高矮照整段示范里同一刻提示最多、最占地方的那一回定；一条提示都没有的示范不切这一条。
        int rows = 0;
        for (SceneDocument.Step step : script.document().steps()) {
            List<KeyPrompt> prompts = new ArrayList<>();
            for (SceneDocument.Action action : step.actions()) {
                if (action instanceof KeyPrompt prompt) {
                    prompts.add(prompt);
                }
            }
            for (KeyPrompt anchor : prompts) {
                // 每条提示刚出现的那一刻，把同时亮着的都算上。
                List<PromptCell> together = new ArrayList<>();
                for (KeyPrompt other : prompts) {
                    if (other.span().from() <= anchor.span().from() && anchor.span().from() < other.span().to()) {
                        together.add(cell(font, other.key(), other.label()));
                    }
                }
                rows = Math.max(rows, promptRows(together, width).size());
            }
        }
        if (rows == 0) {
            return 0;
        }
        return rows * (promptRowHeight(font) + PROMPT_ROW_GAP) + PROMPT_ROW_GAP;
    }

    private static int promptRowHeight(Font font) {
        // 一行提示：键帽，底下一根时间条。
        return font.lineHeight + PROMPT_KEY_PADDING + PROMPT_BAR_GAP + PROMPT_BAR_HEIGHT;
    }

    private static PromptCell cell(Font font, String key, String label) {
        Component keyText = keyName(key);
        Component labelText = label.isEmpty() ? Component.empty() : worded(label);
        return new PromptCell(keyText, labelText, font.width(keyText) + PROMPT_KEY_PADDING * 2,
                font.width(labelText));
    }

    private static List<List<PromptCell>> promptRows(List<PromptCell> cells, int width) {
        // 几条提示从左到右排，一行排不下就另起一行；两边各留出画面四周那样宽的空。
        int room = Math.max(1, width - MARGIN * 2);
        List<List<PromptCell>> rows = new ArrayList<>();
        int used = 0;
        for (PromptCell cell : cells) {
            boolean fits = !rows.isEmpty() && used + PROMPT_CELL_GAP + cell.width() <= room;
            if (!fits) {
                rows.add(new ArrayList<>());
                used = cell.width();
            } else {
                used += PROMPT_CELL_GAP + cell.width();
            }
            rows.getLast().add(cell);
        }
        return rows;
    }

    private void prompts(GuiGraphicsExtractor graphics, Font font, SceneFrame frame, ScreenRectangle band) {
        // 提示条垫一块底色、上沿一条线，和上面的场景分开；这一刻没有提示时条空着，场景不跟着忽大忽小。
        if (band.height() <= 0) {
            return;
        }
        graphics.fill(band.left(), band.top(), band.right(), band.bottom(), theme.panel());
        graphics.fill(band.left(), band.top(), band.right(), band.top() + 1, theme.frame());
        List<PromptCell> cells = new ArrayList<>();
        for (SceneFrame.Prompt prompt : frame.prompts()) {
            cells.add(cell(font, prompt.key(), prompt.label()));
        }
        List<List<PromptCell>> rows = promptRows(cells, band.width());
        int rowHeight = promptRowHeight(font);
        int used = rows.size() * (rowHeight + PROMPT_ROW_GAP) + PROMPT_ROW_GAP;
        // 这一刻的提示比条矮时竖着居中。
        int rowTop = band.top() + Math.max(0, band.height() - used) / 2 + PROMPT_ROW_GAP;
        int index = 0;
        graphics.enableScissor(band.left(), band.top(), band.right(), band.bottom());
        for (List<PromptCell> row : rows) {
            int rowWidth = PROMPT_CELL_GAP * (row.size() - 1);
            for (PromptCell cell : row) {
                rowWidth += cell.width();
            }
            int cellX = band.left() + (band.width() - rowWidth) / 2;
            for (PromptCell cell : row) {
                prompt(graphics, font, cell, frame.prompts().get(index), cellX, rowTop);
                cellX += cell.width() + PROMPT_CELL_GAP;
                index++;
            }
            rowTop += rowHeight + PROMPT_ROW_GAP;
        }
        graphics.disableScissor();
    }

    private void prompt(GuiGraphicsExtractor graphics, Font font, PromptCell cell, SceneFrame.Prompt prompt,
                        int left, int top) {
        // 一条提示：键帽、紧挨着的说明，底下一根和它一样宽的时间条，条上的记号是该按下的时候。
        int keyHeight = font.lineHeight + PROMPT_KEY_PADDING;
        int textY = top + (keyHeight - font.lineHeight) / 2 + 1;
        boolean pressed = prompt.progress() >= prompt.pressAt()
                && prompt.progress() < prompt.pressAt() + PRESS_HOLD;
        graphics.fill(left, top, left + cell.keyWidth(), top + keyHeight, pressed ? theme.accent() : theme.panel());
        graphics.outline(left, top, cell.keyWidth(), keyHeight, pressed ? theme.accent() : theme.frame());
        graphics.text(font, cell.key(), left + PROMPT_KEY_PADDING, textY,
                pressed ? PRESSED_TEXT : theme.panelText(), false /* shadow */);
        if (cell.labelWidth() > 0) {
            graphics.text(font, cell.label(), left + cell.keyWidth() + PROMPT_GAP, textY, theme.panelText(),
                    false /* shadow */);
        }
        int barY = top + keyHeight + PROMPT_BAR_GAP;
        int barWidth = cell.width();
        graphics.fill(left, barY, left + barWidth, barY + PROMPT_BAR_HEIGHT, theme.frame());
        int filled = (int) Math.round(barWidth * prompt.progress());
        graphics.fill(left, barY, left + filled, barY + PROMPT_BAR_HEIGHT, theme.accent());
        int markX = left + (int) Math.round(barWidth * prompt.pressAt());
        graphics.fill(markX - 1, barY - 1, markX + 1, barY + PROMPT_BAR_HEIGHT + 1, theme.panelText());
    }

    private static Component worded(String text) {
        // 数据里写的是语言键就翻译；宿主当场拼的字不是语言键，原样显示，里面的百分号也不当格式符。
        return Language.getInstance().has(text) ? Component.translatable(text) : Component.literal(text);
    }

    private static Component keyName(String key) {
        // 写的是按键设置里的名字时，显示玩家现在绑的那个键；否则当语言键用。
        KeyMapping mapping = KeyMapping.get(key);
        return mapping != null ? mapping.getTranslatedKeyMessage() : worded(key);
    }

    @Override
    public void close() {
        actors.close();
    }

    /** 把场景里的点投到界面上。 */
    private record Projection(Quaternionf rotation, Vec3 focus, float scale, float centerX, float centerY) {
        private Vector3f seen(double x, double y, double z) {
            return rotation.transform(new Vector3f((float) (x - focus.x), (float) (y - focus.y),
                    (float) (z - focus.z)));
        }

        float x(double x, double y, double z) {
            return centerX + seen(x, y, z).x * scale;
        }

        float y(double x, double y, double z) {
            return centerY - seen(x, y, z).y * scale;
        }
    }
}
