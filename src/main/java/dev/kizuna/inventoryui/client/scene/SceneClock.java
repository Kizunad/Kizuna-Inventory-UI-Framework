package dev.kizuna.inventoryui.client.scene;

/** 示范共用的钟：数客户端过了多少刻，并按真实时间算这一刻走到了哪。游戏暂停时照走。 */
public final class SceneClock {
    private static final double NANOS_PER_TICK = 50_000_000.0;
    private static long ticks;
    private static long tickStartedNanos = System.nanoTime();

    private SceneClock() {}

    /** 每个客户端刻调一次；由本模组的客户端入口登记，别处不用调。 */
    public static void tick() {
        ticks++;
        tickStartedNanos = System.nanoTime();
    }

    static long ticks() {
        return ticks;
    }

    static float partialTick() {
        return (float) Math.min(1, (System.nanoTime() - tickStartedNanos) / NANOS_PER_TICK);
    }
}
