package dev.aimhelper.mixin;

import dev.aimhelper.aim.AimEngine;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 每帧一次（Minecraft#runTick 在锁帧/渲染循环里每帧都会被调用）。
 * 放在 TAIL：此时玩家自己的输入已经转成视角，我们再叠加吸附那一步，
 * 视觉上就是"玩家转完、辅助再轻轻补一点"，不会互相打架。
 */
@Mixin(Minecraft.class)
public class MinecraftMixin {

    @Inject(method = "runTick(Z)V", at = @At("TAIL"))
    private void aimhelper$onFrame(boolean tickOnly, CallbackInfo ci) {
        AimEngine.onFrame((Minecraft) (Object) this);
    }
}
