package dev.kizuna.inventoryui.scene;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SceneTimelineTest {
    private static final double EXACT = 1e-9;
    private static final int FIRST_TICKS = 4;
    private static final int SECOND_TICKS = 6;

    private static SceneTimeline timeline() {
        return new SceneTimeline(List.of(step(FIRST_TICKS), step(SECOND_TICKS)));
    }

    private static SceneDocument.Step step(int ticks) {
        return new SceneDocument.Step("", "", "", ticks, List.of());
    }

    private static void run(SceneTimeline timeline, int ticks) {
        for (int tick = 0; tick < ticks; tick++) {
            timeline.tick();
        }
    }

    @Test
    void playsThroughEachStepAndStopsAtTheEnd() {
        // 一步走满自动换下一步；最后一步走满停住，不回头。
        SceneTimeline timeline = timeline();

        run(timeline, FIRST_TICKS - 1);
        assertEquals(0, timeline.step());
        run(timeline, 1);
        assertEquals(1, timeline.step());
        assertEquals(0, timeline.stepProgress(0), EXACT);
        run(timeline, SECOND_TICKS + 5);
        assertTrue(timeline.finished());
        assertFalse(timeline.playing());
        assertEquals(1, timeline.totalProgress(0), EXACT);
        assertEquals(FIRST_TICKS + SECOND_TICKS, timeline.clock(0), EXACT);
    }

    @Test
    void pauseFreezesAndToggleResumes() {
        SceneTimeline timeline = timeline();
        run(timeline, 2);

        timeline.toggle();
        run(timeline, 10);
        assertEquals(0, timeline.step());
        assertEquals(0.5, timeline.stepProgress(0.9f), EXACT);

        timeline.toggle();
        run(timeline, 2);
        assertEquals(1, timeline.step());
    }

    @Test
    void toggleAfterTheEndReplays() {
        SceneTimeline timeline = timeline();
        run(timeline, FIRST_TICKS + SECOND_TICKS);

        timeline.toggle();

        assertEquals(0, timeline.step());
        assertTrue(timeline.playing());
        assertEquals(0, timeline.clock(0), EXACT);
    }

    @Test
    void singleStepStopsAtTheEndOfEachStep() {
        // 单步前进停在这一步做完的样子，再按才到下一步；后退回到上一步做完的样子。
        SceneTimeline timeline = timeline();

        timeline.stepForward();
        assertEquals(0, timeline.step());
        assertEquals(1, timeline.stepProgress(0), EXACT);
        assertFalse(timeline.playing());

        timeline.stepForward();
        assertEquals(1, timeline.step());
        assertTrue(timeline.finished());

        timeline.stepBack();
        assertEquals(0, timeline.step());
        assertEquals(1, timeline.stepProgress(0), EXACT);

        timeline.stepBack();
        assertEquals(0, timeline.stepProgress(0), EXACT);
    }

    @Test
    void jumpStartsTheChosenStepAndClampsOutOfRange() {
        SceneTimeline timeline = timeline();

        timeline.jump(1);
        assertEquals(1, timeline.step());
        assertEquals(FIRST_TICKS, timeline.clock(0), EXACT);
        assertTrue(timeline.playing());

        timeline.jump(99);
        assertEquals(1, timeline.step());
        timeline.jump(-3);
        assertEquals(0, timeline.step());
    }

    @Test
    void partialTickInterpolatesOnlyWhilePlaying() {
        SceneTimeline timeline = timeline();
        run(timeline, 1);

        assertEquals(1.5 / FIRST_TICKS, timeline.stepProgress(0.5f), EXACT);
        timeline.pause();
        assertEquals(1.0 / FIRST_TICKS, timeline.stepProgress(0.5f), EXACT);
    }
}
