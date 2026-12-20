package dev.kizuna.inventoryui.client;

import java.util.HashSet;
import java.util.Set;
import java.util.function.BiConsumer;
import net.fabricmc.loader.api.FabricLoader;

/** 窗口内容由各模块绘制，画错时不能连累游戏：正式包收住错误交给调用方关窗，开发和测试环境照抛。 */
final class WindowDrawGuard {
    private final boolean strict;
    private final BiConsumer<String, RuntimeException> warning;
    private final Set<String> warned = new HashSet<>();

    WindowDrawGuard(boolean strict, BiConsumer<String, RuntimeException> warning) {
        this.strict = strict;
        this.warning = warning;
    }

    static WindowDrawGuard standard() {
        return new WindowDrawGuard(development(), (window, failure) -> System.getLogger(
                WindowDrawGuard.class.getName()).log(System.Logger.Level.WARNING, "Window closed: " + window, failure));
    }

    /** 执行成功返回 true；收住了错误返回 false。 */
    boolean run(String window, Runnable body) {
        try {
            body.run();
            return true;
        } catch (RuntimeException failure) {
            if (strict) {
                throw failure;
            }
            // 玩家可能反复打开同一个坏窗口，同一处错误只记一次日志。
            var trace = failure.getStackTrace();
            String origin = trace.length == 0 ? "" : trace[0].toString();
            if (warned.add(window + '|' + failure.getClass().getName() + '|' + origin)) {
                warning.accept(window, failure);
            }
            return false;
        }
    }

    private static boolean development() {
        try {
            return FabricLoader.getInstance().isDevelopmentEnvironment();
        } catch (RuntimeException | LinkageError noLoader) {
            // 单元测试没有加载器，按开发环境处理。
            return true;
        }
    }
}
