package org.dishanhai.vmdiecore.monster;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Zombie death frenzy: a lethal hit is intercepted at LivingDeathEvent, the player stays at 1 HP and
 * is invulnerable for 100 ticks, then a real death is triggered through {@code Player#kill()} so the
 * normal death chain (including flesh-golem revival in TechEvents/Integration) runs at the end.
 */
public final class ZombieFrenzy {
    public static final int DURATION_TICKS = 100;
    private static final String ACTIVE = "mp_zombie_frenzy_active";
    private static final String UNTIL = "mp_zombie_frenzy_until";
    private static final String BYPASS = "mp_zombie_frenzy_bypass";
    /** Set by the /kill command hook around the vanilla kill call. */
    public static final String KILL_COMMAND = "mp_kill_command";
    private static final String CURE_DEATH = "mp_cure_death";
    /** Persistent keys that must not survive a death respawn. */
    public static final String[] TRANSIENT_KEYS = {ACTIVE, UNTIL, BYPASS, KILL_COMMAND};

    public static boolean isActive(Player player) {
        return player.getPersistentData().getBoolean(ACTIVE);
    }

    /** Internal final death, the golden-apple cure flow and vanilla /kill bypass the frenzy. */
    public static boolean isBypassed(Player player) {
        var data = player.getPersistentData();
        return data.getBoolean(BYPASS) || data.getBoolean(CURE_DEATH) || data.getBoolean(KILL_COMMAND);
    }

    private static long now(ServerPlayer player) {
        // Overworld game time is a stable clock across dimensions and logout/login.
        return player.server.overworld().getGameTime();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void death(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide() || !(event.getEntity() instanceof ServerPlayer p)) return;
        if (p.isSpectator()) return;
        if (isBypassed(p)) {
            clear(p);
            return;
        }
        boolean zombie = Race.of(p) == Race.ZOMBIE;
        if (!zombie && !isActive(p)) return;
        boolean first = !isActive(p);
        if (first) {
            p.getPersistentData().putBoolean(ACTIVE, true);
            p.getPersistentData().putLong(UNTIL, now(p) + DURATION_TICKS);
        }
        event.setCanceled(true);
        p.setHealth(1.0F);
        p.clearFire();
        p.invulnerableTime = Math.max(p.invulnerableTime, 20);
        if (first) {
            RaceEvents.message(p, "monsterperspective.message.frenzy_start");
        }
    }

    @SubscribeEvent
    public void incoming(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        if (!isActive(p) || isBypassed(p)) return;
        // Healed since activation: cancel the pending death; this hit may then start a fresh frenzy.
        if (p.getHealth() > 1.0F) {
            clear(p);
            return;
        }
        event.setCanceled(true);
    }

    @SubscribeEvent
    public void playerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer p && !p.level().isClientSide()) {
            tick(p);
        }
    }

    public static void tick(ServerPlayer player) {
        if (!isActive(player)) return;
        if (isBypassed(player)) {
            clear(player);
            return;
        }
        if (!player.isAlive() || player.isDeadOrDying()) {
            clear(player);
            return;
        }
        // Healed or revived by another mechanic: cancel the pending death instead of leaving a stale timer.
        if (player.getHealth() > 1.0F) {
            clear(player);
            RaceEvents.message(player, "monsterperspective.message.frenzy_cancel");
            return;
        }
        if (now(player) >= player.getPersistentData().getLong(UNTIL)) {
            finish(player);
        }
    }

    private static void finish(ServerPlayer player) {
        clear(player);
        var data = player.getPersistentData();
        data.putBoolean(BYPASS, true);
        player.invulnerableTime = 0;
        try {
            // Vanilla kill path: goes through hurt -> die -> LivingDeathEvent, so TechEvents and
            // Integration.tryRevive still run; the bypass marker stops this listener from intercepting.
            player.kill();
        } finally {
            data.remove(BYPASS);
        }
        clear(player);
    }

    /** Removes the timer state; bypass markers are managed by their callers. */
    public static void clear(Player player) {
        var data = player.getPersistentData();
        data.remove(ACTIVE);
        data.remove(UNTIL);
    }

    /** Full cleanup for death respawn. */
    public static void clearTransient(Player player) {
        var data = player.getPersistentData();
        data.remove(ACTIVE);
        data.remove(UNTIL);
        data.remove(BYPASS);
        data.remove(KILL_COMMAND);
    }
}
