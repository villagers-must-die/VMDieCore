package org.dishanhai.vmdiecore.compat.golems;

import dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity;
import dev.xkmc.modulargolems.content.item.golem.GolemHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.dishanhai.vmdiecore.monster.MonsterPerspective;

/**
 * A bone golem that dies while its revive is on cooldown is shelved as a zero health item. That
 * item cannot be deployed, but the golem's own revive timestamp ({@code mp_bone_after}, absolute
 * game time) is stored inside the item and keeps running, so the countdown continues while shelved.
 * Once it elapses the revive is spent and the item is restored to full health.
 */
public final class GolemItemRevive {
    private GolemItemRevive() {
    }

    public static boolean hasBone(ItemStack stack) {
        for (var material : GolemHolder.getMaterial(stack))
            if (material.id().equals(MonsterPerspective.id("bone"))) return true;
        return false;
    }

    /** Reads the golem inside the item so its own persistent revive timestamp can be used. */
    private static AbstractGolemEntity<?,?> entity(ItemStack stack,Level level){
        return ((GolemHolder<?,?>)stack.getItem()).createDummy(stack,level);
    }

    /** Spends the revive once the golem's own cooldown has elapsed while shelved. */
    public static void tick(ItemStack stack, Level level) {
        if (level.isClientSide || stack.isEmpty()) return;
        // getHealth returns -1 when the item has no entity data; only an exact zero is a dead golem.
        if (GolemHolder.getHealth(stack) != 0.0F || !hasBone(stack)) return;
        long now = level.getGameTime();
        var golem = entity(stack, level);
        if (now < golem.getPersistentData().getLong("mp_bone_after")) return;
        golem.getPersistentData().putLong("mp_bone_after", now + 20L * MonsterPerspective.BONE_COOLDOWN.get());
        golem.setHealth(golem.getMaxHealth());
        @SuppressWarnings({"rawtypes","unchecked"})
        var healed = (ItemStack) GolemHolder.setEntity((AbstractGolemEntity) golem);
        stack.applyComponents(healed.getComponents());
        GolemHolder.setHealth(stack, GolemHolder.getMaxHealth(stack));
    }

    /** Seconds left on the golem's own revive cooldown, for the deployment rejection message. */
    public static int secondsLeft(ItemStack stack, Level level) {
        long after = entity(stack, level).getPersistentData().getLong("mp_bone_after");
        long left = after - level.getGameTime();
        return left <= 0 ? 0 : (int) ((left + 19) / 20);
    }
}
