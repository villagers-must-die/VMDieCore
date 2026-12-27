package org.dishanhai.vmdiecore.monster.mixin;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.commands.KillCommand;
import net.minecraft.world.entity.Entity;
import org.dishanhai.vmdiecore.monster.ZombieFrenzy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;

/** Marks players targeted by /kill so the zombie death frenzy does not intercept command kills. */
@Mixin(KillCommand.class)
public abstract class KillCommandMixin {
    @Inject(method = "kill", at = @At("HEAD"))
    private static void mp$markKillCommand(CommandSourceStack source, Collection<? extends Entity> targets, CallbackInfoReturnable<Integer> cir) {
        for (Entity entity : targets) {
            if (entity instanceof ServerPlayer player) {
                player.getPersistentData().putBoolean(ZombieFrenzy.KILL_COMMAND, true);
            }
        }
    }

    @Inject(method = "kill", at = @At("RETURN"))
    private static void mp$clearKillCommand(CommandSourceStack source, Collection<? extends Entity> targets,
                                            CallbackInfoReturnable<Integer> cir) {
        for (Entity entity : targets) {
            if (entity instanceof ServerPlayer player) {
                player.getPersistentData().remove(ZombieFrenzy.KILL_COMMAND);
            }
        }
    }
}
