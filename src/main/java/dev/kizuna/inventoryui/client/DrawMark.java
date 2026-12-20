package dev.kizuna.inventoryui.client;

import dev.kizuna.inventoryui.client.mixin.GuiExtractorAccess;
import dev.kizuna.inventoryui.client.mixin.PoseStackAccess;
import dev.kizuna.inventoryui.client.mixin.ScissorStackAccess;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2f;

/** 记下绘制前的变换和裁剪；画到一半出错时退回这里，后面的窗口才不会跟着错位或被裁掉。 */
record DrawMark(GuiGraphicsExtractor context, int poseDepth, Matrix3x2f pose, int scissorDepth) {
    static DrawMark of(GuiGraphicsExtractor context) {
        return new DrawMark(context, poseDepth(context), new Matrix3x2f(context.pose()), scissorDepth(context));
    }

    void rewind() {
        while (poseDepth(context) > poseDepth) {
            context.pose().popMatrix();
        }
        context.pose().set(pose);
        while (scissorDepth(context) > scissorDepth) {
            context.disableScissor();
        }
    }

    private static int poseDepth(GuiGraphicsExtractor context) {
        return ((PoseStackAccess) context.pose()).inventoryUi$depth();
    }

    private static int scissorDepth(GuiGraphicsExtractor context) {
        Object scissors = ((GuiExtractorAccess) context).inventoryUi$scissorStack();
        return ((ScissorStackAccess) scissors).inventoryUi$entries().size();
    }
}
