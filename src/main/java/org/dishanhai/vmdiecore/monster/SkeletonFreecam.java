package org.dishanhai.vmdiecore.monster;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ExplosionKnockbackEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.dishanhai.vmdiecore.VMDieCore;

/**
 * Server-side protection for a skeleton player whose soul is out in Freecam.
 * Freecam is client-only, so the client reports its enabled state; the server validates that the
 * player is still a skeleton and keeps the body targetable while blocking damage and knockback.
 * The vanilla /kill command (mp_kill_command marker) remains available to operators.
 */
public final class SkeletonFreecam {
    private static final Set<UUID> PROTECTED = new HashSet<>();
    private static final String KILL_COMMAND = ZombieFrenzy.KILL_COMMAND;

    public static boolean isActive(Player player) {
        return PROTECTED.contains(player.getUUID());
    }

    /** Client-reported freecam state; invalid claims are rejected. */
    public static void setActive(ServerPlayer player, boolean active) {
        boolean valid = active && Race.of(player) == Race.SKELETON && player.isAlive() && !player.isSpectator();
        if (valid) {
            if (PROTECTED.add(player.getUUID())) {
                VMDieCore.LOGGER.info("[freecam] body protection on player={}", player.getGameProfile().getName());
            }
        } else {
            remove(player, active ? "invalid-state" : "client-off");
        }
    }

    public static void tick(ServerPlayer player) {
        if (!isActive(player)) return;
        if (Race.of(player) != Race.SKELETON || !player.isAlive() || player.isSpectator()) {
            remove(player, "state-invalidated");
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void incoming(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide() || !(event.getEntity() instanceof ServerPlayer p)) return;
        if (!isActive(p)) return;
        if (Race.of(p) != Race.SKELETON) {
            remove(p, "race-changed");
            return;
        }
        // Operators may still use /kill on the body; all other damage is blocked.
        if (p.getPersistentData().getBoolean(KILL_COMMAND)) return;
        event.setCanceled(true);
    }

    /** Cancels melee/attack knockback; the damage event alone would already stop most attacks. */
    @SubscribeEvent
    public void knockback(LivingKnockBackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        if (isActive(p)) event.setCanceled(true);
    }

    /** Explosion knockback is applied outside the damage event, so zero it explicitly. */
    @SubscribeEvent
    public void explosionKnockback(ExplosionKnockbackEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (event.getAffectedEntity() instanceof ServerPlayer p && isActive(p)) {
            event.setKnockbackVelocity(Vec3.ZERO);
        }
    }

    @SubscribeEvent
    public void death(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) remove(p, "death");
    }

    @SubscribeEvent
    public void clone(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer p) remove(p, "clone");
    }

    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) remove(p, "login-reset");
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) remove(p, "logout");
    }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) remove(p, "respawn");
    }

    @SubscribeEvent
    public void playerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer p && !p.level().isClientSide()) tick(p);
    }

    @SubscribeEvent
    public void serverStopped(ServerStoppedEvent event) {
        PROTECTED.clear();
    }

    private static void remove(Player player, String reason) {
        if (PROTECTED.remove(player.getUUID())) {
            String name = player instanceof ServerPlayer sp ? sp.getGameProfile().getName() : player.getName().getString();
            VMDieCore.LOGGER.info("[freecam] body protection off player={} reason={}", name, reason);
        }
    }
}
