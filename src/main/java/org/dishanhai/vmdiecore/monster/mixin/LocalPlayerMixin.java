package org.dishanhai.vmdiecore.monster.mixin;

import net.minecraft.client.player.LocalPlayer;
import org.dishanhai.vmdiecore.monster.client.ClientState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla LocalPlayer.hurtTo() treats every server health decrease as damage: it sets hurtTime,
 * invulnerableTime and lastHurt, which makes the model flash red and the HUD blink. The Vesperis
 * bat-form health rescale is not damage, so during the short bat transition window the health value
 * is applied silently. Real damage is still signalled separately by ClientboundDamageEventPacket
 * (LivingEntity.handleDamageEvent), so genuine hurt feedback is preserved.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Shadow
    private boolean flashOnSetHealth;

    @Inject(method = "hurtTo", at = @At("HEAD"), cancellable = true)
    private void mp$silentHealthChangeDuringBatTransition(float health, CallbackInfo ci) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        if (ClientState.isBatFormTransitionSuppressed(self)) {
            self.setHealth(health);
            this.flashOnSetHealth = true;
            ci.cancel();
        }
    }
}
