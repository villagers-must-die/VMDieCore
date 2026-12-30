package org.dishanhai.vmdiecore.monster.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.player.Player;
import org.dishanhai.vmdiecore.monster.client.ClientState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vesperis bat form suppresses the local camera's damage tilt (GameRenderer.bobHurt) while alive.
 * Hit flashes on the rendered body and the death camera roll are left untouched.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void mp$suppressBatHurtTilt(PoseStack poseStack, float partialTicks, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getCameraEntity() instanceof Player player && ClientState.isBatForm(player) && !player.isDeadOrDying()) {
            ci.cancel();
        }
    }
}
