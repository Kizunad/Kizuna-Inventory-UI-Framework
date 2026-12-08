package dev.kizuna.inventoryui.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.kizuna.inventoryui.scene.SceneDocument.Highlight;
import dev.kizuna.inventoryui.scene.SceneDocument.ItemFlight;
import dev.kizuna.inventoryui.scene.SceneDocument.KeyPrompt;
import dev.kizuna.inventoryui.scene.SceneDocument.Liquid;
import dev.kizuna.inventoryui.scene.SceneDocument.Move;
import dev.kizuna.inventoryui.scene.SceneDocument.Point;
import dev.kizuna.inventoryui.scene.SceneDocument.Step;
import dev.kizuna.inventoryui.scene.SceneParser.SceneFormatException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 按当场的情况拼步骤要用到的几样：带名字的步骤、占位名、清场、不写颜色的液面。 */
class SceneTemplateTest {
    private static final double EXACT = 1e-9;
    private static final int WATER = Liquid.WATER_COLOR;
    private static final int BROTH = 0x996633;
    private static final SceneDocument TEMPLATE = SceneParser.parse("""
            {
              "blocks": [{"at": [0, 0, 0], "state": "minecraft:stone"}],
              "actors": [{"id": "hero", "at": [0, 1, 0]}],
              "steps": [
                {
                  "name": "pour",
                  "ticks": 20,
                  "actions": [
                    {"do": "liquid", "area": [0, 1, 0, 0, 1, 0], "levels": [0, 0.8], "inset": 0.125},
                    {"do": "highlight", "box": [0, 1, 0, 0, 1, 0], "label": "$when", "keep": true},
                    {"do": "particles", "kind": "flame", "at": [0, 0, 0], "keep": true}
                  ]
                },
                {
                  "name": "add",
                  "ticks": 20,
                  "actions": [
                    {"do": "clear"},
                    {"do": "item", "item": "$item", "path": [[2, 2, 0], [0, 2, 0]]},
                    {"do": "liquid", "area": [0, 1, 0, 0, 1, 0], "levels": [0.8, 0.8], "color": "#996633"},
                    {"do": "key", "key": "$key", "label": "$when"},
                    {"do": "particles", "kind": "bubble", "at": [0, 1, 0], "keep": true}
                  ]
                },
                {
                  "name": "scoop",
                  "ticks": 20,
                  "actions": [
                    {"do": "liquid", "area": [0, 1, 0, 0, 1, 0], "levels": [0.8, 0.4]},
                    {"do": "move", "actor": "hero", "path": [[0, 1, 0], [2, 1, 0]], "yaw": [0, 90]}
                  ]
                }
              ]
            }
            """);

    @Test
    void stepsCanBePickedByNameAndRearranged() {
        // 模板里每种操作一步；宿主按自己的顺序挑出来重排，摆设跟着模板不变。
        Step add = TEMPLATE.step("add").orElseThrow();
        Step pour = TEMPLATE.step("pour").orElseThrow();
        SceneDocument arranged = TEMPLATE.withSteps(List.of(add, pour, add));

        assertEquals(List.of("add", "pour", "add"), arranged.steps().stream().map(Step::name).toList());
        assertEquals(TEMPLATE.blocks(), arranged.blocks());
        assertEquals(TEMPLATE.actors(), arranged.actors());
        assertTrue(TEMPLATE.step("missing").isEmpty());
    }

    @Test
    void placeholdersAreSwappedOnlyWhereTheyMatch() {
        // 占位名整项相等才换：标签、物品、按键各换各的，模板本身不变。
        Step bound = TEMPLATE.step("add").orElseThrow()
                .bound("$item", "$step3")
                .bound("$when", "第三步");

        ItemFlight flight = assertInstanceOf(ItemFlight.class, bound.actions().get(1));
        KeyPrompt prompt = assertInstanceOf(KeyPrompt.class, bound.actions().get(3));
        assertEquals("$step3", flight.item());
        assertEquals("第三步", prompt.label());
        assertEquals("$key", prompt.key());
        ItemFlight original = assertInstanceOf(ItemFlight.class, TEMPLATE.step("add").orElseThrow().actions().get(1));
        assertEquals("$item", original.item());
        Highlight mark = assertInstanceOf(Highlight.class,
                TEMPLATE.step("pour").orElseThrow().bound("$when", "先").actions().get(1));
        assertEquals("先", mark.label());
    }

    @Test
    void clearDropsWhatEarlierStepsKeptButNotWhatFollowsIt() {
        // 第一步留下的框和火苗到第二步开头被收掉；收掉以后同一步里再加的水泡还在。
        SceneFrame kept = SceneFrame.at(TEMPLATE, 0, 1, 20);
        assertEquals(1, kept.highlights().size());
        assertEquals(1, kept.emitters().size());

        SceneFrame cleared = SceneFrame.at(TEMPLATE, 1, 0.5, 30);
        assertTrue(cleared.highlights().isEmpty());
        assertEquals(1, cleared.emitters().size());
        assertEquals(SceneDocument.ParticleKind.BUBBLE, cleared.emitters().get(0).kind());
    }

    @Test
    void liquidKeepsItsColorUntilAStepNamesANewOne() {
        // 新液面没写颜色是水色；写了颜色的一步把它慢慢变过去；后面只改高度的一步不把颜色变回去。
        SceneFrame poured = SceneFrame.at(TEMPLATE, 0, 1, 20);
        assertEquals(WATER, poured.liquids().get(0).color());
        assertEquals(0.125, poured.liquids().get(0).inset(), EXACT);

        SceneFrame brewed = SceneFrame.at(TEMPLATE, 1, 1, 40);
        assertEquals(BROTH, brewed.liquids().get(0).color());

        SceneFrame scooped = SceneFrame.at(TEMPLATE, 2, 0.5, 50);
        assertEquals(BROTH, scooped.liquids().get(0).color());
        assertEquals(0.6, scooped.liquids().get(0).level(), EXACT);
    }

    @Test
    void moveReadsItsEndpointsFromPath() {
        // from、to 两个名字留给「占这一步的哪一段」，起点终点写在 path 里。
        Move move = assertInstanceOf(Move.class, TEMPLATE.step("scoop").orElseThrow().actions().get(1));
        assertEquals(new Point(0, 1, 0), move.from());
        assertEquals(new Point(2, 1, 0), move.to());

        SceneFrame halfway = SceneFrame.at(TEMPLATE, 2, 0.5, 50);
        assertEquals(new Point(1, 1, 0), halfway.actors().get("hero").at());
    }

    @Test
    void rejectsLiquidInsetThatWouldLeaveNothing() {
        SceneFormatException failure = assertThrows(SceneFormatException.class, () -> SceneParser.parse("""
                {"steps": [{"actions": [
                  {"do": "liquid", "area": [0, 0, 0, 0, 0, 0], "levels": [0, 1], "inset": 0.5}
                ]}]}
                """));
        assertTrue(failure.getMessage().contains("inset"), failure.getMessage());
    }
}
