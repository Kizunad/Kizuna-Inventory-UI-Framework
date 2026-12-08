package dev.kizuna.inventoryui.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.kizuna.inventoryui.scene.SceneDocument.Build;
import dev.kizuna.inventoryui.scene.SceneDocument.Cell;
import dev.kizuna.inventoryui.scene.SceneDocument.Highlight;
import dev.kizuna.inventoryui.scene.SceneDocument.ItemFlight;
import dev.kizuna.inventoryui.scene.SceneDocument.KeyPrompt;
import dev.kizuna.inventoryui.scene.SceneDocument.Liquid;
import dev.kizuna.inventoryui.scene.SceneDocument.Point;
import dev.kizuna.inventoryui.scene.SceneDocument.Pose;
import dev.kizuna.inventoryui.scene.SceneDocument.Tone;
import dev.kizuna.inventoryui.scene.SceneParser.SceneFormatException;
import org.junit.jupiter.api.Test;

class SceneParserTest {
    private static final double EXACT = 1e-9;
    private static final String FULL = """
            {
              "title": "demo.title",
              "camera": {"yaw": 40, "pitch": 30, "zoom": 1.2, "focus": [1, 2, 3]},
              "structures": [{"id": "stove", "template": "example:stove", "at": [0, 1, 0]}],
              "blocks": [{"at": [0, 0, 0], "state": "minecraft:stone"}],
              "actors": [{"id": "hero", "at": [2, 1, 2], "yaw": 90, "main_hand": "minecraft:iron_sword"}],
              "steps": [
                {
                  "name": "build", "text": "demo.build", "detail": "demo.build.detail", "ticks": 60,
                  "actions": [
                    {"do": "build", "structure": "stove", "layers": [0, 2], "to": 0.5},
                    {"do": "highlight", "box": [0, 1, 0, 2, 1, 2], "tone": "wrong", "label": "demo.wrong",
                     "from": 0.5, "keep": true}
                  ]
                },
                {
                  "text": "demo.brew",
                  "actions": [
                    {"do": "item", "item": "minecraft:apple", "path": [[0, 3, 0], [1, 2, 1]], "arc": 2},
                    {"do": "liquid", "area": [1, 1, 1, 1, 1, 1], "levels": [0, 0.8], "color": "#AA5533"},
                    {"do": "pose", "actor": "hero", "driver": "example", "animation": "swing",
                     "progress": [0.1, 0.9]},
                    {"do": "key", "key": "key.attack", "label": "demo.press", "press_at": 0.3}
                  ]
                }
              ]
            }
            """;

    @Test
    void readsEveryPartOfAScene() {
        // 摆设、步骤和各种动作都要原样读出来，没写的项取缺省值。
        SceneDocument scene = SceneParser.parse(FULL);

        assertEquals("demo.title", scene.title());
        assertEquals(40f, scene.camera().yaw());
        assertEquals(new Point(1, 2, 3), scene.camera().focus().orElseThrow());
        assertEquals(new Cell(0, 1, 0), scene.structures().get(0).at());
        assertEquals("minecraft:stone", scene.blocks().get(0).state());
        assertEquals("player", scene.actors().get(0).type());
        assertEquals("minecraft:iron_sword", scene.actors().get(0).mainHand());
        assertEquals(2, scene.steps().size());

        SceneDocument.Step first = scene.steps().get(0);
        assertEquals("build", first.name());
        assertEquals(60, first.ticks());
        Build build = assertInstanceOf(Build.class, first.actions().get(0));
        assertEquals(2, build.toLayer());
        assertEquals(0.5, build.span().to(), EXACT);
        Highlight highlight = assertInstanceOf(Highlight.class, first.actions().get(1));
        assertEquals(Tone.WRONG, highlight.tone());
        assertTrue(highlight.keep());
        assertEquals(new Cell(2, 1, 2), highlight.box().max());

        SceneDocument.Step second = scene.steps().get(1);
        assertEquals(40, second.ticks());
        assertEquals("", second.detail());
        ItemFlight flight = assertInstanceOf(ItemFlight.class, second.actions().get(0));
        assertEquals(2, flight.arc(), EXACT);
        Liquid liquid = assertInstanceOf(Liquid.class, second.actions().get(1));
        assertEquals(0xAA5533, liquid.color().getAsInt());
        Pose pose = assertInstanceOf(Pose.class, second.actions().get(2));
        assertEquals(0.9, pose.toProgress(), EXACT);
        KeyPrompt prompt = assertInstanceOf(KeyPrompt.class, second.actions().get(3));
        assertEquals(0.3, prompt.pressAt(), EXACT);
    }

    @Test
    void findsStepsByName() {
        SceneDocument scene = SceneParser.parse(FULL);

        assertEquals("demo.build", scene.step("build").orElseThrow().text());
        assertTrue(scene.step("missing").isEmpty());
    }

    @Test
    void reportsWhereTheMistakeIs() {
        // 写错的地方要带上路径，改数据的人不用猜是哪一步哪个动作。
        SceneFormatException unknownStructure = assertThrows(SceneFormatException.class, () -> SceneParser.parse("""
                {"steps": [{"actions": [{"do": "build", "structure": "nowhere", "layers": [0, 1]}]}]}
                """));
        assertEquals("steps[0].actions[0].structure", unknownStructure.path());

        SceneFormatException unknownAction = assertThrows(SceneFormatException.class, () -> SceneParser.parse("""
                {"steps": [{"actions": []}, {"actions": [{"do": "dance"}]}]}
                """));
        assertEquals("steps[1].actions[0].do", unknownAction.path());

        SceneFormatException halfValue = assertThrows(SceneFormatException.class, () -> SceneParser.parse("""
                {"steps": [{"actions": [{"do": "value", "name": "air", "value": [1]}]}]}
                """));
        assertEquals("steps[0].actions[0].value", halfValue.path());
    }

    @Test
    void rejectsScenesThatCannotPlay() {
        assertThrows(SceneFormatException.class, () -> SceneParser.parse("{\"steps\": []}"));
        assertThrows(SceneFormatException.class, () -> SceneParser.parse("{\"steps\": [{\"ticks\": 0}]}"));
        assertThrows(SceneFormatException.class, () -> SceneParser.parse("""
                {"actors": [{"id": "a", "at": [0, 0, 0]}, {"id": "a", "at": [1, 0, 0]}], "steps": [{}]}
                """));
        assertThrows(SceneFormatException.class, () -> SceneParser.parse("""
                {"steps": [{"actions": [{"do": "pose", "actor": "ghost", "driver": "d", "animation": "a"}]}]}
                """));
    }
}
