package dev.kizuna.inventoryui.client;

import dev.kizuna.inventoryui.window.UiWindowManager.WindowState;
import io.wispforest.owo.ui.base.BaseUIComponent;
import io.wispforest.owo.ui.core.OwoUIGraphics;
import io.wispforest.owo.ui.core.Sizing;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2f;

/** 冒烟专用：让一个窗口画到一半出错，再看同一帧里后画的窗口有没有跟着错位。放在本包里才换得到绘制兜底。 */
public final class DrawFaultProbe {
    private static final int SIZE = 8;
    private static final int SHIFT = 300;
    private final List<String> warnings = new ArrayList<>();
    private final ClientRuntime runtime;
    private final WindowDrawGuard original;
    private boolean armed;
    /** 出错那一帧的变换栈；每帧新建一个，拿它认是不是同一帧。 */
    private Object faultFrame;
    private Matrix3x2f before;
    private Matrix3x2f after;

    /** 换成正式包的行为；用完必须 {@link #restore()}。 */
    public DrawFaultProbe(ClientRuntime runtime) {
        this.runtime = runtime;
        original = runtime.drawGuard(new WindowDrawGuard(false /* strict */,
                (window, failure) -> warnings.add(window + ": " + failure.getMessage())));
    }

    public void restore() {
        runtime.drawGuard(original);
    }

    /** 放在窗口内容最前面，不会被内容挤到裁剪区外。 */
    public void breakWindow(WindowState state) {
        runtime.view(state.key()).adapter.rootComponent.child(0, new Fault());
    }

    public void watch(WindowState state) {
        runtime.view(state.key()).adapter.rootComponent.child(0, new Witness());
    }

    public void arm() {
        armed = true;
    }

    /** 变换和裁剪都压着没还原就抛错；小窗摘要直接调这里。 */
    public void leak(GuiGraphicsExtractor graphics) {
        faultFrame = graphics.pose();
        graphics.pose().pushMatrix();
        graphics.pose().translate(SHIFT, SHIFT);
        graphics.pose().pushMatrix();
        graphics.enableScissor(0, 0, 1, 1);
        throw new IllegalStateException("draw fault probe");
    }

    public List<String> warnings() {
        return List.copyOf(warnings);
    }

    /** 出错那一帧，后画的窗口画出来了，而且变换和平时一样。 */
    public boolean laterWindowIntact() {
        return before != null && before.equals(after);
    }

    private abstract static class Marker extends BaseUIComponent {
        Marker() {
            sizing(Sizing.fixed(SIZE), Sizing.fixed(SIZE));
        }
    }

    private final class Fault extends Marker {
        @Override
        public void draw(OwoUIGraphics graphics, int mouseX, int mouseY, float partialTicks, float delta) {
            if (armed) {
                leak(graphics);
            }
        }
    }

    private final class Witness extends Marker {
        @Override
        public void draw(OwoUIGraphics graphics, int mouseX, int mouseY, float partialTicks, float delta) {
            // 裁剪漏出来时 owo 那一帧不会画到这里，after 就是空的；下一帧照常画，不能算数。
            if (faultFrame == null) {
                before = new Matrix3x2f(graphics.pose());
            } else if (faultFrame == graphics.pose()) {
                after = new Matrix3x2f(graphics.pose());
            }
        }
    }
}
