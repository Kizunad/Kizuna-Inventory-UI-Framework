package dev.kizuna.inventoryui.scene;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * 一段示范的全部数据：场景里摆什么，分几步演，每步做哪些动作。
 *
 * <p>坐标都是场景自己的方块坐标（一格为 1，Y 向上），和游戏世界的位置无关。时间以客户端刻计，每秒 20 刻。
 * 文字字段都是语言键，界面按当前语言取词。</p>
 *
 * @param title 示范的标题
 * @param camera 缺省机位
 * @param structures 整块读进来的结构模板
 * @param blocks 逐格写的方块，盖在结构模板之上
 * @param actors 场景里的实体
 * @param steps 按顺序播放的步骤，至少一步
 */
public record SceneDocument(
        String title,
        Camera camera,
        List<Structure> structures,
        List<Block> blocks,
        List<Actor> actors,
        List<Step> steps) {

    /** 一格方块的整数坐标。 */
    public record Cell(int x, int y, int z) {}

    /** 场景里的一个点，单位格，可以落在格子中间。 */
    public record Point(double x, double y, double z) {
        public Point lerp(Point other, double amount) {
            return new Point(
                    x + (other.x - x) * amount, y + (other.y - y) * amount, z + (other.z - z) * amount);
        }
    }

    /** 一个长方体范围，两端的格子都算在内。 */
    public record Box(Cell min, Cell max) {}

    /**
     * 机位。
     *
     * @param yaw 绕竖轴的角度，度
     * @param pitch 俯仰角，度，正数为俯视
     * @param zoom 缩放倍数，1 为整个场景刚好放进画面
     * @param focus 镜头对准的点；没写时对准场景中心
     */
    public record Camera(float yaw, float pitch, float zoom, Optional<Point> focus) {}

    /**
     * 一块结构模板。
     *
     * @param id 步骤里引用它的名字
     * @param template 模板的资源名，例如 {@code example:workshop}，对应 {@code data/example/structure/workshop.nbt}
     * @param at 模板西北底角放在场景的哪一格
     */
    public record Structure(String id, String template, Cell at) {}

    /**
     * 逐格写的一个方块。
     *
     * @param at 放在哪一格
     * @param state 方块状态的写法，和 {@code /setblock} 相同，例如 {@code minecraft:campfire[lit=false]}
     */
    public record Block(Cell at, String state) {}

    /**
     * 场景里的一个实体。
     *
     * @param id 步骤里引用它的名字
     * @param type {@code player} 是玩家模型，其余写实体类型的资源名
     * @param at 脚底所在的点
     * @param yaw 朝向，度，0 朝南（+Z）
     * @param mainHand 主手物品的资源名，空串是空手
     * @param offHand 副手物品的资源名，空串是空手
     */
    public record Actor(String id, String type, Point at, float yaw, String mainHand, String offHand) {}

    /**
     * 一步。
     *
     * @param name 这一步的名字，空串表示没起名；宿主按名字从模板里挑步骤时用
     * @param text 这一步的一行短字
     * @param detail 收在「详细」里的长说明，空串表示没有
     * @param ticks 这一步演多久
     * @param actions 这一步里的动作，各自占这一步的一段时间
     */
    public record Step(String name, String text, String detail, int ticks, List<Action> actions) {
        public Step {
            actions = List.copyOf(actions);
        }

        /** 同一步换一行字和长说明，动作不变。 */
        public Step captioned(String newText, String newDetail) {
            return new Step(name, newText, newDetail, ticks, actions);
        }

        /**
         * 把这一步里写作 placeholder 的物品名、标签、按键名都换成 replacement，别的不动。宿主拿模板里的一步
         * 套上当场的东西时用，例如把 {@code $item} 换成这一步要投的那味药的占位名。
         */
        public Step bound(String placeholder, String replacement) {
            List<Action> swapped = new ArrayList<>();
            for (Action action : actions) {
                swapped.add(switch (action) {
                    case Highlight mark -> new Highlight(mark.span(), mark.box(), mark.tone(),
                            swap(mark.label(), placeholder, replacement), mark.keep());
                    case ItemFlight flight -> new ItemFlight(flight.span(),
                            swap(flight.item(), placeholder, replacement), flight.path(), flight.arc(),
                            flight.size(), flight.keep());
                    case Hold hold -> new Hold(hold.span(), hold.actor(), hold.mainHand(),
                            swap(hold.item(), placeholder, replacement));
                    case KeyPrompt prompt -> new KeyPrompt(prompt.span(),
                            swap(prompt.key(), placeholder, replacement),
                            swap(prompt.label(), placeholder, replacement), prompt.pressAt());
                    default -> action;
                });
            }
            return new Step(name, text, detail, ticks, swapped);
        }

        private static String swap(String value, String placeholder, String replacement) {
            return value.equals(placeholder) ? replacement : value;
        }
    }

    /** 动作在所属步骤里占的一段，两端都是 0 到 1 之间的比例。 */
    public record Span(double from, double to) {
        public static final Span WHOLE = new Span(0, 1);

        /** 步骤进度落在这一段里的比例：没到是 0，过了是 1。 */
        public double progress(double stepProgress) {
            if (stepProgress <= from) {
                return 0;
            }
            if (stepProgress >= to) {
                return 1;
            }
            return (stepProgress - from) / (to - from);
        }

        public boolean started(double stepProgress) {
            return stepProgress >= from;
        }

        public boolean active(double stepProgress) {
            return stepProgress >= from && stepProgress <= to;
        }
    }

    /** 高亮框的含义，界面按含义选颜色。 */
    public enum Tone {
        /** 往这里放。 */
        PLACE,
        /** 这一格不对。 */
        WRONG,
        /** 留意这里。 */
        NOTE
    }

    /** 粒子的样子。 */
    public enum ParticleKind {
        FLAME,
        SMOKE,
        BUBBLE,
        SPLASH,
        SPARK
    }

    /** 步骤里的一个动作。 */
    public sealed interface Action {
        Span span();
    }

    /**
     * 把一块结构的若干层逐格搭出来。场景里只要有一步搭某块结构，它开场就是空的。
     *
     * @param structure 结构的名字
     * @param fromLayer 从模板的第几层搭起，底层是 0
     * @param toLayer 搭到第几层为止，含这一层
     */
    public record Build(Span span, String structure, int fromLayer, int toLayer) implements Action {}

    /** 在这一段开始时把一格换成另一种方块，以后一直保持；写空气即拆掉。 */
    public record SetBlock(Span span, Cell at, String state) implements Action {}

    /**
     * 高亮框。
     *
     * @param label 框旁边的一行字，空串表示不写
     * @param keep 这一步演完以后是否留着
     */
    public record Highlight(Span span, Box box, Tone tone, String label, boolean keep) implements Action {}

    /**
     * 一件物品沿折线飞过去，每一段都走一条抛物线。
     *
     * @param item 物品的资源名
     * @param path 依次经过的点，至少两个
     * @param arc 每段抛物线最高处比直线高出多少格
     * @param size 画多大，格：平面物品的边长；场景大、物品显得小时调大
     * @param keep 飞到以后是否留在终点
     */
    public record ItemFlight(Span span, String item, List<Point> path, double arc, double size, boolean keep)
            implements Action {}

    /**
     * 一片液面。
     *
     * @param area 液面铺满的水平范围，取它的底层高度作锅底
     * @param fromLevel 这一段开始时液面比锅底高多少格
     * @param toLevel 这一段结束时液面比锅底高多少格，以后保持
     * @param color 液体颜色，RGB；不写就沿用这片液面原来的颜色，原来没有液面时是水的颜色
     * @param inset 液面四边各往里收多少格；锅壁比一格薄时用它让液面不伸出锅外
     */
    public record Liquid(Span span, Box area, double fromLevel, double toLevel, OptionalInt color, double inset)
            implements Action {
        /** 没写颜色的新液面用的水色，RGB。 */
        public static final int WATER_COLOR = 0x3F76E4;
    }

    /**
     * 一处冒粒子的地方。
     *
     * @param at 中心
     * @param spread 以中心为准向各方向散开的半径，格
     * @param count 同时在场的粒子数
     * @param keep 这一步演完以后是否继续冒
     */
    public record Particles(
            Span span, ParticleKind kind, Point at, Point spread, int count, boolean keep)
            implements Action {}

    /**
     * 让一个实体摆出某段动画里的姿势，随这一段从 fromProgress 走到 toProgress。
     *
     * @param driver 由谁来摆姿势，对应登记过的动画驱动的名字
     * @param animation 动画在该驱动里的名字
     */
    public record Pose(
            Span span,
            String actor,
            String driver,
            String animation,
            double fromProgress,
            double toProgress)
            implements Action {}

    /** 实体沿直线挪动并转向，以后停在终点。 */
    public record Move(Span span, String actor, Point from, Point to, float fromYaw, float toYaw)
            implements Action {}

    /** 在这一段开始时换手里的物品，以后一直拿着；空串是空手。 */
    public record Hold(Span span, String actor, boolean mainHand, String item) implements Action {}

    /**
     * 按键提示：画一个键帽和一条时间条，时间条走到 pressAt 时该按下。
     *
     * @param key 按键绑定的名字（例如 {@code key.attack}）或直接显示的语言键
     * @param label 键帽旁的一行字，空串表示不写
     * @param pressAt 该按下的时刻在这一段里的比例
     */
    public record KeyPrompt(Span span, String key, String label, double pressAt) implements Action {}

    /**
     * 一个有名字的数，随这一段从 fromValue 走到 toValue，以后停在 toValue。框架自己不画它：画面由宿主自己画的
     * 示范（见 {@code SceneBackdrop}）用它来带动自己的画面，例如「肺里有多少气」。
     */
    public record Gauge(Span span, String name, double fromValue, double toValue) implements Action {}

    /** 把机位平滑移到新的角度；玩家拖出来的偏移照旧叠在上面。 */
    public record CameraMove(Span span, Camera target) implements Action {}

    /** 把前面各步留下来的高亮框、物品和粒子都收掉（例如撤火以后不再冒火苗）；方块、液面和实体不动。 */
    public record Clear(Span span) implements Action {}

    /** 摆设不变，换一套步骤。 */
    public SceneDocument withSteps(List<Step> replacement) {
        return new SceneDocument(title, camera, structures, blocks, actors, replacement);
    }

    /** 按名字找一步；没有这个名字时为空。 */
    public Optional<Step> step(String name) {
        return steps.stream().filter(step -> step.name().equals(name)).findFirst();
    }

    public SceneDocument {
        structures = List.copyOf(structures);
        blocks = List.copyOf(blocks);
        actors = List.copyOf(actors);
        steps = List.copyOf(steps);
        if (steps.isEmpty()) {
            throw new IllegalArgumentException("示范至少要有一步");
        }
    }
}
