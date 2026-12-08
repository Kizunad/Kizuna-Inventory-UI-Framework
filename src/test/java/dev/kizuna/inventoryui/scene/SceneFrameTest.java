package dev.kizuna.inventoryui.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.kizuna.inventoryui.scene.SceneDocument.Cell;
import dev.kizuna.inventoryui.scene.SceneDocument.Point;
import dev.kizuna.inventoryui.scene.SceneFrame.Reveal;
import java.util.List;
import org.junit.jupiter.api.Test;

class SceneFrameTest {
    private static final double EXACT = 1e-9;
    private static final SceneDocument SCENE = SceneParser.parse("""
            {
              "structures": [
                {"id": "stove", "template": "example:stove"},
                {"id": "floor", "template": "example:floor"}
              ],
              "actors": [{"id": "hero", "at": [0, 0, 0]}],
              "steps": [
                {
                  "ticks": 20,
                  "actions": [
                    {"do": "build", "structure": "stove", "layers": [0, 1]},
                    {"do": "highlight", "box": [0, 0, 0, 0, 0, 0], "label": "gone"},
                    {"do": "highlight", "box": [1, 0, 0, 1, 0, 0], "label": "kept", "keep": true},
                    {"do": "particles", "kind": "flame", "at": [0, 0, 0], "from": 0.5}
                  ]
                },
                {
                  "ticks": 40,
                  "actions": [
                    {"do": "block", "at": [3, 0, 0], "state": "minecraft:stone", "from": 0.5},
                    {"do": "liquid", "area": [0, 1, 0, 0, 1, 0], "levels": [0, 0.8]},
                    {"do": "item", "item": "minecraft:apple", "path": [[0, 2, 0], [2, 2, 0]], "to": 0.5},
                    {"do": "move", "actor": "hero", "path": [[0, 0, 0], [4, 0, 0]], "yaw": [0, 90]},
                    {"do": "hold", "actor": "hero", "item": "minecraft:stick"},
                    {"do": "pose", "actor": "hero", "driver": "d", "animation": "a"},
                    {"do": "key", "key": "k", "press_at": 0.4},
                    {"do": "camera", "yaw": 135, "pitch": 28}
                  ]
                }
              ]
            }
            """);

    @Test
    void structuresBuiltByStepsStartHiddenAndOthersStayWhole() {
        // 有步骤要搭的结构开场是空的；没人搭的结构不在表里，画的时候整块显示。
        SceneFrame start = SceneFrame.at(SCENE, 0, 0, 0);

        assertEquals(List.of(new Reveal(0, 1, 0)), start.reveals().get("stove"));
        assertFalse(start.reveals().containsKey("floor"));

        SceneFrame half = SceneFrame.at(SCENE, 0, 0.5, 10);
        assertEquals(0.5, half.reveals().get("stove").get(0).fraction(), EXACT);
    }

    @Test
    void earlierStepsCountAsFinished() {
        // 跳到第二步时，第一步搭的东西是搭完的；第一步里只在当场看得见的框和粒子不再画，要留的留着。
        SceneFrame frame = SceneFrame.at(SCENE, 1, 0, 20);

        assertEquals(1, frame.reveals().get("stove").get(0).fraction(), EXACT);
        assertEquals(1, frame.highlights().size());
        assertEquals("kept", frame.highlights().get(0).label());
        assertTrue(frame.emitters().isEmpty());
    }

    @Test
    void actionsWaitForTheirSpanAndInterpolateInsideIt() {
        SceneFrame early = SceneFrame.at(SCENE, 1, 0.25, 30);
        assertFalse(early.blocks().containsKey(new Cell(3, 0, 0)));
        assertEquals(0.2, early.liquids().get(0).level(), EXACT);
        assertEquals(new Point(1, 2, 0), new Point(early.items().get(0).at().x(), 2, early.items().get(0).at().z()));
        assertTrue(early.items().get(0).at().y() > 2);
        assertEquals(new Point(1, 0, 0), early.actors().get("hero").at());
        assertEquals(22.5f, early.actors().get("hero").yaw());
        assertEquals("minecraft:stick", early.actors().get("hero").mainHand());
        assertEquals(0.25, early.actors().get("hero").stance().orElseThrow().progress(), EXACT);
        assertEquals(0.25, early.prompts().get(0).progress(), EXACT);

        SceneFrame late = SceneFrame.at(SCENE, 1, 0.75, 50);
        assertEquals("minecraft:stone", late.blocks().get(new Cell(3, 0, 0)));
        assertTrue(late.items().isEmpty());
    }

    @Test
    void particlesAgeFromTheMomentTheyStart() {
        // 粒子从第一步过半开始冒，那一刻它的年龄是零。
        SceneFrame frame = SceneFrame.at(SCENE, 0, 0.75, 15);

        assertEquals(1, frame.emitters().size());
        assertEquals(5, frame.emitters().get(0).age(), EXACT);
    }

    @Test
    void soloLayerKeepsOnlyWhatSitsOnThatLayer() {
        // 第二步走到三成：留下的框在第 0 层，液面在第 1 层，飞着的苹果在第 2 层；只看哪一层就只剩哪一层的。
        SceneFrame frame = SceneFrame.at(SCENE, 1, 0.3, 32);
        assertEquals(1, frame.highlights().size());
        assertEquals(1, frame.liquids().size());
        assertEquals(1, frame.items().size());

        SceneFrame ground = frame.onLayer(0);
        assertEquals(1, ground.highlights().size());
        assertTrue(ground.liquids().isEmpty());
        assertTrue(ground.items().isEmpty());

        SceneFrame middle = frame.onLayer(1);
        assertTrue(middle.highlights().isEmpty());
        assertEquals(1, middle.liquids().size());
        assertEquals(1, frame.onLayer(2).items().size());

        // 粒子照冒出来的那一点在哪一层算。
        SceneFrame burning = SceneFrame.at(SCENE, 0, 0.75, 15);
        assertEquals(1, burning.onLayer(0).emitters().size());
        assertTrue(burning.onLayer(1).emitters().isEmpty());

        // 实体和按键提示不跟着层走。
        assertEquals(frame.actors(), ground.actors());
        assertEquals(frame.prompts(), ground.prompts());
    }

    @Test
    void cameraBlendsFromTheSceneDefault() {
        assertTrue(SceneFrame.at(SCENE, 0, 1, 20).camera().isEmpty());

        SceneDocument.Camera halfway = SceneFrame.at(SCENE, 1, 0.5, 40).camera().orElseThrow();
        assertEquals((SCENE.camera().yaw() + 135) / 2, halfway.yaw());
    }

    @Test
    void namedValuesMoveAcrossTheirSpanAndThenStay() {
        // 宿主自己画的画面靠这些数带动：没动过的名字不在表里，走到一半是中间值，过了这一步停在终点。
        SceneDocument scene = SceneParser.parse("""
                {
                  "steps": [
                    {"ticks": 20, "actions": [{"do": "value", "name": "air", "value": [0.2, 1], "from": 0.5}]},
                    {"ticks": 20, "actions": [{"do": "value", "name": "flow", "value": [-1, -1]}]}
                  ]
                }
                """);

        assertFalse(SceneFrame.at(scene, 0, 0.25, 5).values().containsKey("air"));
        assertEquals(0.6, SceneFrame.at(scene, 0, 0.75, 15).values().get("air"), EXACT);

        SceneFrame later = SceneFrame.at(scene, 1, 0.5, 30);
        assertEquals(1, later.values().get("air"), EXACT);
        assertEquals(-1, later.values().get("flow"), EXACT);
    }

    @Test
    void sameMomentGivesTheSameFrameWhicheverWayItWasReached() {
        assertEquals(SceneFrame.at(SCENE, 1, 0.6, 44), SceneFrame.at(SCENE, 1, 0.6, 44));
    }
}
