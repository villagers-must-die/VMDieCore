package org.dishanhai.vmdiecore.compat.golems;

import dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.dishanhai.vmdiecore.monster.MonsterPerspective;

/**
 * Per-material golem sounds. Flesh golems borrow the zombie set, bone golems the skeleton set;
 * every other material keeps whatever the base golem would have used.
 */
public final class GolemSounds {
    public static final int AMBIENT = 0;
    public static final int HURT = 1;
    public static final int DEATH = 2;
    public static final int STEP = 3;

    private GolemSounds() {
    }

    /** Returns null when this entity is not a golem or its material has no sound override. */
    public static SoundEvent forGolem(Object entity, int kind) {
        if (!(entity instanceof AbstractGolemEntity<?, ?> golem)) return null;
        boolean flesh = false;
        boolean bone = false;
        for (var material : golem.getMaterials()) {
            var id = material.id();
            if (id.equals(MonsterPerspective.id("flesh"))) flesh = true;
            else if (id.equals(MonsterPerspective.id("bone"))) bone = true;
        }
        if (flesh) return switch (kind) {
            case AMBIENT -> SoundEvents.ZOMBIE_AMBIENT;
            case HURT -> SoundEvents.ZOMBIE_HURT;
            case DEATH -> SoundEvents.ZOMBIE_DEATH;
            default -> SoundEvents.ZOMBIE_STEP;
        };
        if (bone) return switch (kind) {
            case AMBIENT -> SoundEvents.SKELETON_AMBIENT;
            case HURT -> SoundEvents.SKELETON_HURT;
            case DEATH -> SoundEvents.SKELETON_DEATH;
            default -> SoundEvents.SKELETON_STEP;
        };
        return null;
    }
}
