package dev.kizuna.inventoryui.scene;

import java.util.List;

/**
 * 示范的播放游标：停在第几步、这一步走了多少刻、在不在播。
 *
 * <p>只在本机走，每个客户端刻调一次 {@link #tick()}。一步演完自动进下一步，最后一步演完停住；
 * 再按播放等于重播。跳步、单步都把那一步从头放起。</p>
 */
public final class SceneTimeline {
    private final int[] stepTicks;
    private int step;
    private int elapsed;
    private boolean playing = true;

    public SceneTimeline(List<SceneDocument.Step> steps) {
        if (steps.isEmpty()) {
            throw new IllegalArgumentException("示范至少要有一步");
        }
        stepTicks = steps.stream().mapToInt(SceneDocument.Step::ticks).toArray();
    }

    public void tick() {
        // 暂停时不动；一步走满换下一步，最后一步走满就停在末尾。
        if (!playing) {
            return;
        }
        elapsed++;
        if (elapsed < stepTicks[step]) {
            return;
        }
        if (step == stepTicks.length - 1) {
            elapsed = stepTicks[step];
            playing = false;
            return;
        }
        step++;
        elapsed = 0;
    }

    /** 播放和暂停来回切；已经演完时再按就从头重播。 */
    public void toggle() {
        if (playing) {
            playing = false;
        } else if (finished()) {
            replay();
        } else {
            playing = true;
        }
    }

    public void pause() {
        playing = false;
    }

    public void replay() {
        step = 0;
        elapsed = 0;
        playing = true;
    }

    /** 跳到某一步并从头播放；越界的步号夹回首尾。 */
    public void jump(int wanted) {
        step = Math.max(0, Math.min(stepTicks.length - 1, wanted));
        elapsed = 0;
        playing = true;
    }

    /** 单步：停在下一步的末尾，看清这一步做完是什么样；已在最后一步时停在它的末尾。 */
    public void stepForward() {
        if (elapsed >= stepTicks[step] && step < stepTicks.length - 1) {
            step++;
        }
        elapsed = stepTicks[step];
        playing = false;
    }

    /** 单步后退：回到上一步的末尾；已在第一步时回到开头。 */
    public void stepBack() {
        playing = false;
        if (step == 0) {
            elapsed = 0;
            return;
        }
        step--;
        elapsed = stepTicks[step];
    }

    public int step() {
        return step;
    }

    public int stepCount() {
        return stepTicks.length;
    }

    public boolean playing() {
        return playing;
    }

    public boolean finished() {
        return step == stepTicks.length - 1 && elapsed >= stepTicks[step];
    }

    /** 当前这一步的进度，0 到 1；partialTick 是两刻之间的插值，暂停时不加。 */
    public double stepProgress(float partialTick) {
        double ticks = elapsed + (playing ? partialTick : 0);
        return Math.max(0, Math.min(1, ticks / stepTicks[step]));
    }

    /** 整段示范走了多少，0 到 1。 */
    public double totalProgress(float partialTick) {
        int total = 0;
        int done = 0;
        for (int index = 0; index < stepTicks.length; index++) {
            total += stepTicks[index];
            if (index < step) {
                done += stepTicks[index];
            }
        }
        return (done + stepProgress(partialTick) * stepTicks[step]) / total;
    }

    /** 从示范开头算起过了多少刻，粒子等连续效果按它取样。 */
    public double clock(float partialTick) {
        double ticks = 0;
        for (int index = 0; index < step; index++) {
            ticks += stepTicks[index];
        }
        return ticks + stepProgress(partialTick) * stepTicks[step];
    }
}
