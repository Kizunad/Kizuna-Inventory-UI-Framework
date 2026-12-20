package dev.kizuna.inventoryui.client.mixin;

import org.joml.Matrix3x2fStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 读变换栈的深度；JOML 没有公开它。 */
@Mixin(value = Matrix3x2fStack.class, remap = false)
public interface PoseStackAccess {
    @Accessor("curr")
    int inventoryUi$depth();
}
