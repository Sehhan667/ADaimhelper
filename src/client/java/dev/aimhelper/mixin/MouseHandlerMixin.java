package dev.aimhelper.mixin;

import dev.aimhelper.aim.AimEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 阻尼（减速）就发生在这一层：鼠标/触摸累积的像素位移在真正交给视角之前先缩放一下。
 * 只改像素量，不改灵敏度设置，所以玩家自己的设置不会被污染。
 */
@Mixin(MouseHandler.class)
public class MouseHandlerMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    private double accumulatedDX;

    @Shadow
    private double accumulatedDY;

    @Inject(method = "handleAccumulatedMovement", at = @At("HEAD"))
    private void aimhelper$dampInput(CallbackInfo ci) {
        AimEngine.beforeInput(minecraft, accumulatedDX, accumulatedDY);
        accumulatedDX = AimEngine.outDX;
        accumulatedDY = AimEngine.outDY;
    }
}
