package dev.kizuna.inventoryui.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 读当前的裁剪栈；窗口画错时按它的深度退回。 */
@Mixin(GuiGraphicsExtractor.class)
public interface GuiExtractorAccess {
    @Accessor("scissorStack")
    GuiGraphicsExtractor.ScissorStack inventoryUi$scissorStack();
}
