package org.dishanhai.vmdiecore.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.dishanhai.vmdiecore.compat.golems.GolemSounds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * MetalGolemEntity overrides the hurt, death and step sounds, which shadows any injection made on
 * the vanilla base classes, so the material sounds have to be applied here directly.
 */
@Mixin(targets="dev.xkmc.modulargolems.content.entity.metalgolem.MetalGolemEntity",remap=false)
public abstract class MetalGolemSoundMixin {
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
    @Inject(method="playStepSound",at=@At("HEAD"),cancellable=true)
    private void vmdiecore$step(BlockPos pos,BlockState state,CallbackInfo ci){
        SoundEvent sound=GolemSounds.forGolem(this,GolemSounds.STEP);
        if(sound==null)return;
        var blockSound=state.getSoundType();
        ((Entity)(Object)this).playSound(sound,blockSound.getVolume()*0.15F,blockSound.getPitch());
        ci.cancel();
    }
}
