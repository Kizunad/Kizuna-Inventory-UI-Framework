package dev.kizuna.inventoryui.scene;

import dev.kizuna.inventoryui.scene.SceneDocument.Action;
import dev.kizuna.inventoryui.scene.SceneDocument.Actor;
import dev.kizuna.inventoryui.scene.SceneDocument.Box;
import dev.kizuna.inventoryui.scene.SceneDocument.Build;
import dev.kizuna.inventoryui.scene.SceneDocument.Camera;
import dev.kizuna.inventoryui.scene.SceneDocument.CameraMove;
import dev.kizuna.inventoryui.scene.SceneDocument.Cell;
import dev.kizuna.inventoryui.scene.SceneDocument.Clear;
import dev.kizuna.inventoryui.scene.SceneDocument.Gauge;
import dev.kizuna.inventoryui.scene.SceneDocument.Highlight;
import dev.kizuna.inventoryui.scene.SceneDocument.Hold;
import dev.kizuna.inventoryui.scene.SceneDocument.ItemFlight;
import dev.kizuna.inventoryui.scene.SceneDocument.KeyPrompt;
import dev.kizuna.inventoryui.scene.SceneDocument.Liquid;
import dev.kizuna.inventoryui.scene.SceneDocument.Move;
import dev.kizuna.inventoryui.scene.SceneDocument.ParticleKind;
import dev.kizuna.inventoryui.scene.SceneDocument.Particles;
import dev.kizuna.inventoryui.scene.SceneDocument.Point;
import dev.kizuna.inventoryui.scene.SceneDocument.Pose;
import dev.kizuna.inventoryui.scene.SceneDocument.SetBlock;
import dev.kizuna.inventoryui.scene.SceneDocument.Step;
import dev.kizuna.inventoryui.scene.SceneDocument.Tone;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 示范在某一时刻的样子：哪些层搭出来了、哪些格被改过、有哪些高亮框、飞着的物品、液面、粒子、实体的位置和姿势、
 * 按键提示。只由「第几步、这一步走了多少」算出来，前后跳步得到的结果和顺着播到那里一样。
 *
 * @param reveals 各结构搭到哪了；没出现在这里的结构整块显示
 * @param blocks 被步骤改过的格子，值是方块状态的写法
 * @param camera 步骤指定的机位；没有步骤动过机位时为空
 * @param values 各个有名字的数现在是多少；还没有步骤动过的名字不在里面
 */
public record SceneFrame(
        Map<String, List<Reveal>> reveals,
        Map<Cell, String> blocks,
        List<Mark> highlights,
        List<Flying> items,
        List<Surface> liquids,
        List<Emitter> emitters,
        Map<String, Performer> actors,
        List<Prompt> prompts,
        Optional<Camera> camera,
        Map<String, Double> values) {

    /** 结构的第 fromLayer 到 toLayer 层搭了 fraction 这么多（0 到 1），按从下到上、逐格的顺序。 */
    public record Reveal(int fromLayer, int toLayer, double fraction) {}

    /** 一个高亮框。pulse 在框刚出现时从 0 涨到 1，画的时候用它做淡入。 */
    public record Mark(Box box, Tone tone, String label, double pulse) {}

    /** 一件飞在半空的物品。sway 是它左右摆到第几个来回（小数部分是这一个来回走到哪），size 是画多大（格）。 */
    public record Flying(String item, Point at, double sway, double size) {}

    /** 一片液面：铺满 area 的水平范围（四边各往里收 inset 格），比 area 的底面高 level 格。 */
    public record Surface(Box area, double level, int color, double inset) {}

    /** 一处粒子。age 是它已经冒了多少刻。 */
    public record Emitter(ParticleKind kind, Point at, Point spread, int count, double age) {}

    /** 实体此刻的位置、朝向、手里的东西和姿势。 */
    public record Performer(Point at, float yaw, String mainHand, String offHand, Optional<Stance> stance) {}

    /** 某个动画驱动里的一段动画，放到 progress（0 到 1）这一刻。 */
    public record Stance(String driver, String animation, double progress) {}

    /** 一条按键提示。progress 是时间条走到哪，pressAt 是该按下的位置，都在 0 到 1 之间。 */
    public record Prompt(String key, String label, double progress, double pressAt) {}

    /** 高亮框淡入占所在时间段的比例。 */
    private static final double PULSE_SHARE = 0.25;
    /** 物品每飞完一段路线转的圈数。 */
    private static final double SWAYS_PER_LEG = 1.5;
    private static final double ARC_SHAPE = 4;
    private static final int BYTE_MASK = 0xFF;

    /**
     * 只看第 layer 层时的样子：不在这一层的高亮框、液面、粒子、飞着的物品都去掉。
     * 方块由画的一方按层挑；实体、按键提示、机位和有名字的数照旧。
     */
    public SceneFrame onLayer(int layer) {
        return new SceneFrame(reveals, blocks,
                highlights.stream().filter(mark -> crosses(mark.box(), layer)).toList(),
                items.stream().filter(item -> within(item.at(), layer)).toList(),
                liquids.stream().filter(surface -> crosses(surface.area(), layer)).toList(),
                emitters.stream().filter(emitter -> within(emitter.at(), layer)).toList(),
                actors, prompts, camera, values);
    }

    private static boolean crosses(Box box, int layer) {
        return box.min().y() <= layer && box.max().y() >= layer;
    }

    private static boolean within(Point point, int layer) {
        return Math.floor(point.y()) == layer;
    }

    /**
     * 算出第 stepIndex 步走到 stepProgress（0 到 1）时的样子。
     *
     * @param clock 从示范开头算起过了多少刻，只用来给粒子计时
     */
    public static SceneFrame at(SceneDocument document, int stepIndex, double stepProgress, double clock) {
        // 之前各步都按演完算，当前这一步按进度算；后面的步骤还没发生。
        Builder builder = new Builder(document);
        double stepStart = 0;
        for (int index = 0; index <= stepIndex; index++) {
            Step step = document.steps().get(index);
            boolean current = index == stepIndex;
            double progress = current ? stepProgress : 1;
            for (Action action : step.actions()) {
                builder.apply(action, progress, current, clock - stepStart, step.ticks());
            }
            stepStart += step.ticks();
        }
        return builder.build();
    }

    private static final class Builder {
        private final Map<String, List<Reveal>> reveals = new LinkedHashMap<>();
        private final Map<Cell, String> blocks = new LinkedHashMap<>();
        private final List<Mark> highlights = new ArrayList<>();
        private final List<Flying> items = new ArrayList<>();
        private final Map<Box, Surface> liquids = new LinkedHashMap<>();
        private final List<Emitter> emitters = new ArrayList<>();
        private final Map<String, Performer> actors = new LinkedHashMap<>();
        private final List<Prompt> prompts = new ArrayList<>();
        private final Map<String, Double> values = new LinkedHashMap<>();
        private Optional<Camera> camera = Optional.empty();
        private Camera cameraBefore;

        Builder(SceneDocument document) {
            // 有步骤要搭的结构开场是空的；实体先站在各自的起始位置。
            cameraBefore = document.camera();
            for (Step step : document.steps()) {
                for (Action action : step.actions()) {
                    if (action instanceof Build build) {
                        reveals.computeIfAbsent(build.structure(), ignored -> new ArrayList<>());
                    }
                }
            }
            for (Actor actor : document.actors()) {
                actors.put(actor.id(), new Performer(actor.at(), actor.yaw(), actor.mainHand(),
                        actor.offHand(), Optional.empty()));
            }
        }

        void apply(Action action, double stepProgress, boolean current, double stepClock, int stepTicks) {
            // 还没轮到的动作不留痕迹；轮到以后，会留下结果的动作改场景，只在当场看得见的动作只在当前步骤里画。
            if (!action.span().started(stepProgress)) {
                return;
            }
            double progress = action.span().progress(stepProgress);
            boolean showing = current && action.span().active(stepProgress);
            switch (action) {
                case Build build -> reveals.get(build.structure())
                        .add(new Reveal(build.fromLayer(), build.toLayer(), progress));
                case SetBlock set -> blocks.put(set.at(), set.state());
                case Highlight highlight -> {
                    if (showing || highlight.keep()) {
                        double pulse = Math.min(1, progress / PULSE_SHARE);
                        highlights.add(new Mark(highlight.box(), highlight.tone(), highlight.label(), pulse));
                    }
                }
                case ItemFlight flight -> {
                    if (showing || flight.keep()) {
                        items.add(flying(flight, progress));
                    }
                }
                case Liquid liquid -> {
                    double level = liquid.fromLevel() + (liquid.toLevel() - liquid.fromLevel()) * progress;
                    Surface before = liquids.get(liquid.area());
                    liquids.put(liquid.area(), new Surface(liquid.area(), level, tint(liquid, before, progress),
                            liquid.inset()));
                }
                case Particles particles -> {
                    if (showing || particles.keep()) {
                        double age = stepClock - action.span().from() * stepTicks;
                        emitters.add(new Emitter(particles.kind(), particles.at(), particles.spread(),
                                particles.count(), Math.max(0, age)));
                    }
                }
                case Pose pose -> {
                    double at = pose.fromProgress() + (pose.toProgress() - pose.fromProgress()) * progress;
                    Performer before = actors.get(pose.actor());
                    Stance stance = new Stance(pose.driver(), pose.animation(), at);
                    actors.put(pose.actor(), new Performer(before.at(), before.yaw(), before.mainHand(),
                            before.offHand(), Optional.of(stance)));
                }
                case Move move -> {
                    Performer before = actors.get(move.actor());
                    Point at = move.from().lerp(move.to(), progress);
                    float yaw = (float) (move.fromYaw() + (move.toYaw() - move.fromYaw()) * progress);
                    actors.put(move.actor(), new Performer(at, yaw, before.mainHand(), before.offHand(),
                            before.stance()));
                }
                case Hold hold -> {
                    Performer before = actors.get(hold.actor());
                    String main = hold.mainHand() ? hold.item() : before.mainHand();
                    String off = hold.mainHand() ? before.offHand() : hold.item();
                    actors.put(hold.actor(), new Performer(before.at(), before.yaw(), main, off,
                            before.stance()));
                }
                case KeyPrompt prompt -> {
                    if (showing) {
                        prompts.add(new Prompt(prompt.key(), prompt.label(), progress, prompt.pressAt()));
                    }
                }
                case Gauge gauge -> values.put(gauge.name(),
                        gauge.fromValue() + (gauge.toValue() - gauge.fromValue()) * progress);
                case Clear clear -> {
                    highlights.clear();
                    items.clear();
                    emitters.clear();
                }
                case CameraMove move -> {
                    Camera target = move.target();
                    camera = Optional.of(blend(cameraBefore, target, progress));
                    if (progress >= 1) {
                        cameraBefore = target;
                    }
                }
            }
        }

        private static int tint(Liquid liquid, Surface before, double progress) {
            // 新液面没写颜色就是水色；已有的液面没写颜色就不变色，写了就从原来的颜色慢慢变过去，不一下子跳。
            if (before == null) {
                return liquid.color().orElse(Liquid.WATER_COLOR);
            }
            if (liquid.color().isEmpty()) {
                return before.color();
            }
            return mix(before.color(), liquid.color().getAsInt(), progress);
        }

        private static int mix(int from, int to, double amount) {
            int mixed = 0;
            for (int shift = 0; shift < Integer.SIZE; shift += Byte.SIZE) {
                int start = from >> shift & BYTE_MASK;
                int end = to >> shift & BYTE_MASK;
                mixed |= (int) Math.round(start + (end - start) * amount) << shift;
            }
            return mixed;
        }

        private static Flying flying(ItemFlight flight, double progress) {
            // 把进度摊到各段路线上，每段沿直线走，中间按抛物线抬高。
            int legs = flight.path().size() - 1;
            double scaled = Math.min(progress, 1) * legs;
            int leg = Math.min(legs - 1, (int) scaled);
            double within = scaled - leg;
            Point straight = flight.path().get(leg).lerp(flight.path().get(leg + 1), within);
            double lift = flight.arc() * ARC_SHAPE * within * (1 - within);
            Point at = new Point(straight.x(), straight.y() + lift, straight.z());
            return new Flying(flight.item(), at, scaled * SWAYS_PER_LEG, flight.size());
        }

        private static Camera blend(Camera from, Camera to, double amount) {
            float mix = (float) amount;
            Optional<Point> focus = to.focus();
            if (from.focus().isPresent() && to.focus().isPresent()) {
                focus = Optional.of(from.focus().get().lerp(to.focus().get(), amount));
            }
            return new Camera(from.yaw() + (to.yaw() - from.yaw()) * mix,
                    from.pitch() + (to.pitch() - from.pitch()) * mix,
                    from.zoom() + (to.zoom() - from.zoom()) * mix, focus);
        }

        SceneFrame build() {
            return new SceneFrame(reveals, blocks, List.copyOf(highlights), List.copyOf(items),
                    List.copyOf(liquids.values()), List.copyOf(emitters), actors, List.copyOf(prompts), camera,
                    Map.copyOf(values));
        }
    }
}
