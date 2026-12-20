package dev.kizuna.inventoryui.client.mixin;

import java.util.Deque;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 读裁剪栈里的各层；只用来数深度。 */
@Mixin(GuiGraphicsExtractor.ScissorStack.class)
public interface ScissorStackAccess {
    @Accessor("stack")
    Deque<ScreenRectangle> inventoryUi$entries();
}
