package org.dishanhai.vmdiecore.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Mob;
import org.dishanhai.vmdiecore.compat.golems.GolemSounds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gives flesh and bone golems the ambient sounds of their material. */
@Mixin(Mob.class)
public abstract class GolemAmbientSoundMixin {
    @Inject(method="getAmbientSound",at=@At("HEAD"),cancellable=true)
    private void vmdiecore$golemAmbient(CallbackInfoReturnable<SoundEvent> result){
        SoundEvent sound=GolemSounds.forGolem(this,GolemSounds.AMBIENT);
        if(sound!=null)result.setReturnValue(sound);
    }
}
