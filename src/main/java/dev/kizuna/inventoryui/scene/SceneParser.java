package dev.kizuna.inventoryui.scene;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kizuna.inventoryui.scene.SceneDocument.Action;
import dev.kizuna.inventoryui.scene.SceneDocument.Actor;
import dev.kizuna.inventoryui.scene.SceneDocument.Block;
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
import dev.kizuna.inventoryui.scene.SceneDocument.Span;
import dev.kizuna.inventoryui.scene.SceneDocument.Step;
import dev.kizuna.inventoryui.scene.SceneDocument.Structure;
import dev.kizuna.inventoryui.scene.SceneDocument.Tone;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * 把示范的 JSON 读成 {@link SceneDocument}。写错的地方直接报错，报错里带着出错字段的路径，例如
 * {@code steps[2].actions[0].box}。
 *
 * <p>格式见仓库文档「Scene-Demos」。这里只核对数据本身讲不讲得通（数量、范围、引用的名字在不在），
 * 方块、物品、实体的资源名到游戏里才查。</p>
 */
public final class SceneParser {
    private static final double MAX_LIQUID_INSET = 0.5;
    private static final float DEFAULT_YAW = 35;
    private static final float DEFAULT_PITCH = 28;
    private static final float DEFAULT_ZOOM = 1;
    private static final int DEFAULT_STEP_TICKS = 40;
    private static final double DEFAULT_ARC = 1;
    private static final double DEFAULT_ITEM_SIZE = 1;
    private static final int DEFAULT_PARTICLES = 6;
    private static final double DEFAULT_PRESS_AT = 0.5;
    private static final int COORDINATES = 3;
    private static final int BOX_COORDINATES = 6;
    private static final int HEX = 16;
    private static final String PLAYER = "player";

    private SceneParser() {}

    public static SceneDocument parse(String json) {
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonObject()) {
            throw new SceneFormatException("", "整份示范要写成一个对象");
        }
        return parse(root.getAsJsonObject());
    }

    public static SceneDocument parse(JsonObject root) {
        // 先读摆设，步骤里引用结构和实体的名字要对得上。
        List<Structure> structures = new ArrayList<>();
        Set<String> structureIds = new HashSet<>();
        for (Entry entry : array(root, "structures", "")) {
            Structure structure = structure(entry);
            if (!structureIds.add(structure.id())) {
                throw new SceneFormatException(entry.path(), "结构名字重复：" + structure.id());
            }
            structures.add(structure);
        }
        List<Block> blocks = new ArrayList<>();
        for (Entry entry : array(root, "blocks", "")) {
            blocks.add(new Block(cell(entry.object(), "at", entry.path()),
                    text(entry.object(), "state", entry.path())));
        }
        List<Actor> actors = new ArrayList<>();
        Set<String> actorIds = new HashSet<>();
        for (Entry entry : array(root, "actors", "")) {
            Actor actor = actor(entry);
            if (!actorIds.add(actor.id())) {
                throw new SceneFormatException(entry.path(), "实体名字重复：" + actor.id());
            }
            actors.add(actor);
        }
        List<Step> steps = new ArrayList<>();
        for (Entry entry : array(root, "steps", "")) {
            steps.add(step(entry, structureIds, actorIds));
        }
        if (steps.isEmpty()) {
            throw new SceneFormatException("steps", "示范至少要有一步");
        }
        Camera camera = camera(root.has("camera") ? object(root, "camera", "") : new JsonObject(),
                "camera", DEFAULT_YAW, DEFAULT_PITCH, DEFAULT_ZOOM);
        return new SceneDocument(optionalText(root, "title"), camera, structures, blocks, actors, steps);
    }

    private static Structure structure(Entry entry) {
        JsonObject json = entry.object();
        Cell at = json.has("at") ? cell(json, "at", entry.path()) : new Cell(0, 0, 0);
        return new Structure(text(json, "id", entry.path()), text(json, "template", entry.path()), at);
    }

    private static Actor actor(Entry entry) {
        JsonObject json = entry.object();
        String type = json.has("type") ? text(json, "type", entry.path()) : PLAYER;
        return new Actor(text(json, "id", entry.path()), type, point(json, "at", entry.path()),
                (float) number(json, "yaw", 0), optionalText(json, "main_hand"),
                optionalText(json, "off_hand"));
    }

    private static Step step(Entry entry, Set<String> structures, Set<String> actors) {
        JsonObject json = entry.object();
        int ticks = (int) number(json, "ticks", DEFAULT_STEP_TICKS);
        if (ticks <= 0) {
            throw new SceneFormatException(entry.path() + ".ticks", "步骤时长要大于 0");
        }
        List<Action> actions = new ArrayList<>();
        for (Entry action : array(json, "actions", entry.path())) {
            actions.add(action(action, structures, actors));
        }
        return new Step(optionalText(json, "name"), optionalText(json, "text"), optionalText(json, "detail"), ticks,
                actions);
    }

    private static Action action(Entry entry, Set<String> structures, Set<String> actors) {
        JsonObject json = entry.object();
        String path = entry.path();
        Span span = span(json, path);
        String kind = text(json, "do", path);
        return switch (kind) {
            case "build" -> build(json, path, span, structures);
            case "block" -> new SetBlock(span, cell(json, "at", path), text(json, "state", path));
            case "highlight" -> new Highlight(span, box(json, "box", path), tone(json, path),
                    optionalText(json, "label"), flag(json, "keep"));
            case "item" -> item(json, path, span);
            case "liquid" -> liquid(json, path, span);
            case "particles" -> particles(json, path, span);
            case "pose" -> pose(json, path, span, actors);
            case "move" -> move(json, path, span, actors);
            case "hold" -> new Hold(span, actorId(json, path, actors), !"off".equals(optionalText(json, "hand")),
                    optionalText(json, "item"));
            case "key" -> key(json, path, span);
            case "value" -> gauge(json, path, span);
            case "camera" -> new CameraMove(span, camera(json, path, DEFAULT_YAW, DEFAULT_PITCH, DEFAULT_ZOOM));
            case "clear" -> new Clear(span);
            default -> throw new SceneFormatException(path + ".do", "不认识的动作：" + kind);
        };
    }

    private static Build build(JsonObject json, String path, Span span, Set<String> structures) {
        String structure = text(json, "structure", path);
        if (!structures.contains(structure)) {
            throw new SceneFormatException(path + ".structure", "没有这块结构：" + structure);
        }
        JsonArray layers = json.getAsJsonArray("layers");
        if (layers == null || layers.size() != 2) {
            throw new SceneFormatException(path + ".layers", "要写起止两层，例如 [0, 2]");
        }
        int from = layers.get(0).getAsInt();
        int to = layers.get(1).getAsInt();
        if (from < 0 || to < from) {
            throw new SceneFormatException(path + ".layers", "层号从 0 起，止层不能小于起层");
        }
        return new Build(span, structure, from, to);
    }

    private static ItemFlight item(JsonObject json, String path, Span span) {
        List<Point> points = new ArrayList<>();
        JsonArray array = json.getAsJsonArray("path");
        if (array == null || array.size() < 2) {
            throw new SceneFormatException(path + ".path", "飞行路线至少要两个点");
        }
        for (int index = 0; index < array.size(); index++) {
            points.add(point(array.get(index), path + ".path[" + index + "]"));
        }
        double size = number(json, "size", DEFAULT_ITEM_SIZE);
        if (size <= 0) {
            throw new SceneFormatException(path + ".size", "物品的大小要大于 0");
        }
        return new ItemFlight(span, text(json, "item", path), points, number(json, "arc", DEFAULT_ARC), size,
                flag(json, "keep"));
    }

    private static Liquid liquid(JsonObject json, String path, Span span) {
        JsonArray levels = json.getAsJsonArray("levels");
        if (levels == null || levels.size() != 2) {
            throw new SceneFormatException(path + ".levels", "要写起止两个液面高度，例如 [0, 0.8]");
        }
        OptionalInt color = OptionalInt.empty();
        if (json.has("color")) {
            color = OptionalInt.of(color(text(json, "color", path), path + ".color"));
        }
        double inset = number(json, "inset", 0);
        if (inset < 0 || inset >= MAX_LIQUID_INSET) {
            throw new SceneFormatException(path + ".inset", "液面往里收的格数要在 0 到 0.5 之间");
        }
        return new Liquid(span, box(json, "area", path), levels.get(0).getAsDouble(),
                levels.get(1).getAsDouble(), color, inset);
    }

    private static Particles particles(JsonObject json, String path, Span span) {
        String name = text(json, "kind", path);
        ParticleKind kind;
        try {
            kind = ParticleKind.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new SceneFormatException(path + ".kind", "不认识的粒子：" + name);
        }
        Point spread = json.has("spread") ? point(json, "spread", path) : new Point(0, 0, 0);
        int count = (int) number(json, "count", DEFAULT_PARTICLES);
        if (count <= 0) {
            throw new SceneFormatException(path + ".count", "粒子数要大于 0");
        }
        return new Particles(span, kind, point(json, "at", path), spread, count, flag(json, "keep"));
    }

    private static Pose pose(JsonObject json, String path, Span span, Set<String> actors) {
        double from = 0;
        double to = 1;
        JsonArray progress = json.getAsJsonArray("progress");
        if (progress != null) {
            if (progress.size() != 2) {
                throw new SceneFormatException(path + ".progress", "要写起止两个进度，例如 [0, 1]");
            }
            from = progress.get(0).getAsDouble();
            to = progress.get(1).getAsDouble();
        }
        if (from < 0 || from > 1 || to < 0 || to > 1) {
            throw new SceneFormatException(path + ".progress", "动画进度在 0 到 1 之间");
        }
        return new Pose(span, actorId(json, path, actors), text(json, "driver", path),
                text(json, "animation", path), from, to);
    }

    private static Move move(JsonObject json, String path, Span span, Set<String> actors) {
        JsonArray yaw = json.getAsJsonArray("yaw");
        if (yaw == null || yaw.size() != 2) {
            throw new SceneFormatException(path + ".yaw", "要写起止两个朝向，例如 [0, 90]");
        }
        // 起点和终点写在 path 里；from、to 两个名字已经用来写这个动作占这一步的哪一段。
        JsonArray walk = json.getAsJsonArray("path");
        if (walk == null || walk.size() != 2) {
            throw new SceneFormatException(path + ".path", "要写起点和终点两个位置");
        }
        return new Move(span, actorId(json, path, actors), point(walk.get(0), path + ".path[0]"),
                point(walk.get(1), path + ".path[1]"), yaw.get(0).getAsFloat(), yaw.get(1).getAsFloat());
    }

    private static Gauge gauge(JsonObject json, String path, Span span) {
        JsonArray value = json.getAsJsonArray("value");
        if (value == null || value.size() != 2) {
            throw new SceneFormatException(path + ".value", "要写起止两个数，例如 [0, 1]");
        }
        return new Gauge(span, text(json, "name", path), value.get(0).getAsDouble(), value.get(1).getAsDouble());
    }

    private static KeyPrompt key(JsonObject json, String path, Span span) {
        double pressAt = number(json, "press_at", DEFAULT_PRESS_AT);
        if (pressAt < 0 || pressAt > 1) {
            throw new SceneFormatException(path + ".press_at", "按下的时刻在 0 到 1 之间");
        }
        return new KeyPrompt(span, text(json, "key", path), optionalText(json, "label"), pressAt);
    }

    private static String actorId(JsonObject json, String path, Set<String> actors) {
        String actor = text(json, "actor", path);
        if (!actors.contains(actor)) {
            throw new SceneFormatException(path + ".actor", "没有这个实体：" + actor);
        }
        return actor;
    }

    private static Camera camera(JsonObject json, String path, float yaw, float pitch, float zoom) {
        Optional<Point> focus = Optional.empty();
        if (json.has("focus")) {
            focus = Optional.of(point(json, "focus", path));
        }
        float wantedZoom = (float) number(json, "zoom", zoom);
        if (wantedZoom <= 0) {
            throw new SceneFormatException(path + ".zoom", "缩放倍数要大于 0");
        }
        return new Camera((float) number(json, "yaw", yaw), (float) number(json, "pitch", pitch), wantedZoom,
                focus);
    }

    private static Span span(JsonObject json, String path) {
        double from = number(json, "from", 0);
        double to = number(json, "to", 1);
        if (from < 0 || to > 1 || to < from) {
            throw new SceneFormatException(path, "from、to 在 0 到 1 之间，to 不能小于 from");
        }
        return new Span(from, to);
    }

    private static Tone tone(JsonObject json, String path) {
        String name = json.has("tone") ? text(json, "tone", path) : "place";
        try {
            return Tone.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new SceneFormatException(path + ".tone", "不认识的高亮含义：" + name);
        }
    }

    private static int color(String text, String path) {
        try {
            return Integer.parseInt(text.replace("#", ""), HEX);
        } catch (NumberFormatException invalid) {
            throw new SceneFormatException(path, "颜色写成六位十六进制，例如 3F76E4");
        }
    }

    private static Box box(JsonObject json, String key, String path) {
        JsonArray array = json.getAsJsonArray(key);
        if (array == null || array.size() != BOX_COORDINATES) {
            throw new SceneFormatException(path + "." + key, "范围要写两个角的六个整数");
        }
        Cell first = new Cell(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
        Cell second = new Cell(array.get(3).getAsInt(), array.get(4).getAsInt(), array.get(5).getAsInt());
        Cell min = new Cell(Math.min(first.x(), second.x()), Math.min(first.y(), second.y()),
                Math.min(first.z(), second.z()));
        Cell max = new Cell(Math.max(first.x(), second.x()), Math.max(first.y(), second.y()),
                Math.max(first.z(), second.z()));
        return new Box(min, max);
    }

    private static Cell cell(JsonObject json, String key, String path) {
        JsonArray array = json.getAsJsonArray(key);
        if (array == null || array.size() != COORDINATES) {
            throw new SceneFormatException(path + "." + key, "格子坐标要写三个整数");
        }
        return new Cell(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
    }

    private static Point point(JsonObject json, String key, String path) {
        if (!json.has(key)) {
            throw new SceneFormatException(path + "." + key, "缺少坐标");
        }
        return point(json.get(key), path + "." + key);
    }

    private static Point point(JsonElement element, String path) {
        if (!element.isJsonArray() || element.getAsJsonArray().size() != COORDINATES) {
            throw new SceneFormatException(path, "坐标要写三个数");
        }
        JsonArray array = element.getAsJsonArray();
        return new Point(array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble());
    }

    private static String text(JsonObject json, String key, String path) {
        if (!json.has(key) || !json.get(key).isJsonPrimitive() || json.get(key).getAsString().isBlank()) {
            throw new SceneFormatException(path.isEmpty() ? key : path + "." + key, "缺少这一项");
        }
        return json.get(key).getAsString();
    }

    private static String optionalText(JsonObject json, String key) {
        return json.has(key) ? json.get(key).getAsString() : "";
    }

    private static double number(JsonObject json, String key, double fallback) {
        return json.has(key) ? json.get(key).getAsDouble() : fallback;
    }

    private static boolean flag(JsonObject json, String key) {
        return json.has(key) && json.get(key).getAsBoolean();
    }

    private static JsonObject object(JsonObject json, String key, String path) {
        if (!json.get(key).isJsonObject()) {
            throw new SceneFormatException(path.isEmpty() ? key : path + "." + key, "这一项要写成对象");
        }
        return json.getAsJsonObject(key);
    }

    private static List<Entry> array(JsonObject json, String key, String path) {
        // 没写就是空表；每一项连同自己的路径一起交出去，报错时指得到是第几项。
        List<Entry> entries = new ArrayList<>();
        if (!json.has(key)) {
            return entries;
        }
        String prefix = path.isEmpty() ? key : path + "." + key;
        if (!json.get(key).isJsonArray()) {
            throw new SceneFormatException(prefix, "这一项要写成数组");
        }
        JsonArray array = json.getAsJsonArray(key);
        for (int index = 0; index < array.size(); index++) {
            String entryPath = prefix + "[" + index + "]";
            if (!array.get(index).isJsonObject()) {
                throw new SceneFormatException(entryPath, "这一项要写成对象");
            }
            entries.add(new Entry(array.get(index).getAsJsonObject(), entryPath));
        }
        return entries;
    }

    private record Entry(JsonObject object, String path) {}

    /** 示范数据写错了；path 指向出错的字段。 */
    public static final class SceneFormatException extends IllegalArgumentException {
        private final String path;

        SceneFormatException(String path, String problem) {
            super(path.isEmpty() ? problem : path + "：" + problem);
            this.path = path;
        }

        public String path() {
            return path;
        }
    }
}
