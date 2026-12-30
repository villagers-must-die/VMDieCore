package org.dishanhai.vmdiecore.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.dishanhai.vmdiecore.compat.golems.GolemSounds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gives flesh and bone golems the hurt and death sounds of their material. */
@Mixin(LivingEntity.class)
public abstract class GolemHurtSoundMixin {
    @Inject(method="getHurtSound",at=@At("HEAD"),cancellable=true)
    private void vmdiecore$golemHurt(DamageSource source,CallbackInfoReturnable<SoundEvent> result){
        SoundEvent sound=GolemSounds.forGolem(this,GolemSounds.HURT);
        if(sound!=null)result.setReturnValue(sound);
    }
    @Inject(method="getDeathSound",at=@At("HEAD"),cancellable=true)
    private void vmdiecore$golemDeath(CallbackInfoReturnable<SoundEvent> result){
        SoundEvent sound=GolemSounds.forGolem(this,GolemSounds.DEATH);
        if(sound!=null)result.setReturnValue(sound);
    }
}
