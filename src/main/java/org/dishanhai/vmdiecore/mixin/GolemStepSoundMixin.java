package org.dishanhai.vmdiecore.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.dishanhai.vmdiecore.compat.golems.GolemSounds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the block step sound with the material's step sound for flesh and bone golems. */
@Mixin(Entity.class)
public abstract class GolemStepSoundMixin {
    @Inject(method="playStepSound",at=@At("HEAD"),cancellable=true)
    private void vmdiecore$golemStep(BlockPos pos,BlockState state,CallbackInfo ci){
        SoundEvent sound=GolemSounds.forGolem(this,GolemSounds.STEP);
        if(sound==null)return;
        Entity self=(Entity)(Object)this;
        var blockSound=state.getSoundType();
        self.playSound(sound,blockSound.getVolume()*0.15F,blockSound.getPitch());
        ci.cancel();
    }
}
