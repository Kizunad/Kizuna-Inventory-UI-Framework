package dev.kizuna.inventoryui.client.scene;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.navigation.ScreenRectangle;

/**
 * 验收用：看一张截图里示范画面那一块有没有画出东西。
 *
 * <p>画面的底是一层竖向渐变，同一行的底色处处相同；一行里和这一行最多的颜色差得明显的像素，就是画上去的
 * 方块、物品、实体或者高亮框。只在画面的底不透明时准（{@link SceneTheme} 的 stageTop、stageBottom 都不透明）。</p>
 */
public final class SceneProbe {
    /** 一个通道差到这么多才算「不是底色」，抗锯齿带来的细小差别不算。 */
    private static final int CHANNEL_TOLERANCE = 24;
    private static final int CHANNELS = 3;
    private static final int CHANNEL_BITS = 8;
    private static final int CHANNEL_MASK = 0xFF;
    /** 四边各让开这么多界面像素，不把画面的边框算进去。 */
    private static final int EDGE = 2;

    private SceneProbe() {
        // 只有静态入口。
    }

    /**
     * 截图文件里，画面这一块不是底色的像素占多少，0 到 1。
     *
     * @param area 画面在界面坐标里的位置，取 {@link ScenePane#stageArea()}
     * @param guiScale 一个界面像素合几个窗口像素
     */
    public static double drawnShare(Path screenshot, ScreenRectangle area, int guiScale) {
        try (InputStream input = Files.newInputStream(screenshot); NativeImage image = NativeImage.read(input)) {
            return drawnShare(image, area, guiScale);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** 同上，直接看一张还在内存里的截图。 */
    public static double drawnShare(NativeImage image, ScreenRectangle area, int guiScale) {
        int left = Math.max(0, (area.left() + EDGE) * guiScale);
        int right = Math.min(image.getWidth(), (area.right() - EDGE) * guiScale);
        int top = Math.max(0, (area.top() + EDGE) * guiScale);
        int bottom = Math.min(image.getHeight(), (area.bottom() - EDGE) * guiScale);
        long drawn = 0;
        long total = 0;
        for (int y = top; y < bottom; y++) {
            int backdrop = commonest(image, y, left, right);
            for (int x = left; x < right; x++) {
                total++;
                if (differs(image.getPixel(x, y), backdrop)) {
                    drawn++;
                }
            }
        }
        if (total == 0) {
            return 0;
        }
        return (double) drawn / total;
    }

    private static int commonest(NativeImage image, int y, int left, int right) {
        // 这一行里出现次数最多的颜色当作底色。
        Map<Integer, Integer> counts = new HashMap<>();
        int best = 0;
        int bestCount = 0;
        for (int x = left; x < right; x++) {
            int color = image.getPixel(x, y);
            int count = counts.merge(color, 1, Integer::sum);
            if (count > bestCount) {
                best = color;
                bestCount = count;
            }
        }
        return best;
    }

    private static boolean differs(int color, int backdrop) {
        for (int channel = 0; channel < CHANNELS; channel++) {
            int shift = channel * CHANNEL_BITS;
            int gap = (color >> shift & CHANNEL_MASK) - (backdrop >> shift & CHANNEL_MASK);
            if (Math.abs(gap) > CHANNEL_TOLERANCE) {
                return true;
            }
        }
        return false;
    }
}
