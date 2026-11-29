package dev.kizuna.inventoryui.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.kizuna.inventoryui.client.BackpackWindows;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 背包上挂着窗口层时，指针落在窗口、入口列或菜单上的那一点不算背包的格子，也不算背包外面：
 * 被盖住的格子不高亮、不出说明、按键不作用到它；拿着物品在这里松开不会被当成丢到界面外。
 */
@Mixin(AbstractContainerScreen.class)
abstract class ContainerPointerMixin {
    @Inject(method = "getHoveredSlot", at = @At("HEAD"), cancellable = true)
    private void inventoryUi$coveredSlot(double x, double y, CallbackInfoReturnable<Slot> callback) {
        if (BackpackWindows.blocksPointer((Screen) (Object) this, x, y)) {
            callback.setReturnValue(null);
        }
    }

    @WrapOperation(method = "mouseReleased", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;hasClickedOutside(DDII)Z"))
    private boolean inventoryUi$releasedOnWindows(AbstractContainerScreen<?> screen, double x, double y,
            int left, int top, Operation<Boolean> original) {
        // 从格子拖着物品松在窗口上：既没落进格子也不丢出去，物品留在指针上。
        if (BackpackWindows.blocksPointer(screen, x, y)) {
            return false;
        }
        return original.call(screen, x, y, left, top);
    }
}
