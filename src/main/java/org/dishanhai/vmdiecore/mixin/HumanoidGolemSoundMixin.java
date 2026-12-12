package org.dishanhai.vmdiecore.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import org.dishanhai.vmdiecore.compat.golems.GolemSounds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * HumanoidGolemEntity overrides the ambient, hurt and death sounds (sound packs), which shadows
 * injections made on the vanilla base classes, so the material sounds have to be applied here.
 */
@Mixin(targets="dev.xkmc.modulargolems.content.entity.humanoid.HumanoidGolemEntity",remap=false)
public abstract class HumanoidGolemSoundMixin {
    @Inject(method="getAmbientSound",at=@At("HEAD"),cancellable=true)
    private void vmdiecore$ambient(CallbackInfoReturnable<SoundEvent> result){
        SoundEvent sound=GolemSounds.forGolem(this,GolemSounds.AMBIENT);
        if(sound!=null)result.setReturnValue(sound);
    }
    @Inject(method="getHurtSound",at=@At("HEAD"),cancellable=true)
    private void vmdiecore$hurt(DamageSource source,CallbackInfoReturnable<SoundEvent> result){
        SoundEvent sound=GolemSounds.forGolem(this,GolemSounds.HURT);
        if(sound!=null)result.setReturnValue(sound);
    }
    @Inject(method="getDeathSound",at=@At("HEAD"),cancellable=true)
    private void vmdiecore$death(CallbackInfoReturnable<SoundEvent> result){
        SoundEvent sound=GolemSounds.forGolem(this,GolemSounds.DEATH);
        if(sound!=null)result.setReturnValue(sound);
    }
}
