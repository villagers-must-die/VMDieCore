package org.dishanhai.vmdiecore.compat.golems;

import dev.xkmc.modulargolems.content.item.golem.GolemHolder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import org.dishanhai.vmdiecore.monster.MonsterPerspective;

/**
 * A bone golem that dies while its revive is on cooldown is shelved as a zero health item. That
 * item cannot be deployed; instead the cooldown keeps running inside the inventory and, once it is
 * done, the revive is spent to restore the golem to full health.
 */
public final class GolemItemRevive {
    private static final String READY = "vmd_bone_item_ready";

    private GolemItemRevive() {
    }

    public static boolean hasBone(ItemStack stack) {
        for (var material : GolemHolder.getMaterial(stack))
            if (material.id().equals(MonsterPerspective.id("bone"))) return true;
        return false;
    }

    public static float health(ItemStack stack) {
        return GolemHolder.getHealth(stack);
    }

    /** Advances the shelved revive countdown and restores the item once the cooldown elapses. */
    public static void tick(ItemStack stack, Level level) {
        if (level.isClientSide || stack.isEmpty()) return;
        if (GolemHolder.getHealth(stack) > 0 || !hasBone(stack)) return;
        long now = level.getGameTime();
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        long ready = data.getLong(READY);
        if (ready <= 0) {
            data.putLong(READY, now + cooldownTicks());
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
            return;
        }
        if (now < ready) return;
        data.remove(READY);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        GolemHolder.setHealth(stack, GolemHolder.getMaxHealth(stack));
    }

    /** Seconds left before a shelved golem may be revived, for the deployment rejection message. */
    public static int secondsLeft(ItemStack stack, Level level) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        long ready = data.getLong(READY);
        if (ready <= 0) return Math.max(0, (int) (cooldownTicks() / 20L));
        return (int) Math.max(0, (ready - level.getGameTime() + 19) / 20);
    }

    private static long cooldownTicks() {
        return 20L * MonsterPerspective.BONE_COOLDOWN.get();
    }
}
