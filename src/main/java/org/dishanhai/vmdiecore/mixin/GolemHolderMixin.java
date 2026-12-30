package org.dishanhai.vmdiecore.mixin;

import dev.xkmc.modulargolems.content.item.golem.GolemHolder;
import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.dishanhai.vmdiecore.compat.golems.GolemItemRevive;
import org.dishanhai.vmdiecore.monster.RaceEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Zero health golem items cannot be deployed: the revive cooldown keeps running while the item
 * sits in an inventory, and completes the revive there instead of spawning a dying golem.
 */
@Mixin(targets="dev.xkmc.modulargolems.content.item.golem.GolemHolder",remap=false)
public abstract class GolemHolderMixin {
    @Inject(method="summon",at=@At("HEAD"),cancellable=true)
    private void vmdiecore$blockZeroHealth(ItemStack stack,Level level,Vec3 pos,Player player,
            Consumer<dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity<?,?>> consumer,
            CallbackInfoReturnable<Boolean> result){
        // getHealth returns -1 when the item carries no entity data at all; only an exact zero
        // means the shelved golem is dead, every other value must stay deployable.
        if(GolemHolder.getHealth(stack)!=0.0F)return;
        if(player!=null)RaceEvents.message(player,"monsterperspective.message.race_1",GolemItemRevive.secondsLeft(stack,level));
        result.setReturnValue(false);
    }
    @Inject(method="inventoryTick",at=@At("HEAD"))
    private void vmdiecore$inventoryRevive(ItemStack stack,Level level,Entity entity,int slot,boolean selected,CallbackInfo ci){
        GolemItemRevive.tick(stack,level);
    }
}
