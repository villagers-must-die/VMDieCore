package org.dishanhai.vmdiecore.monster;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.dishanhai.vmdiecore.VMDieCore;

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
            VMDieCore.LOGGER.info("[frenzy] bypass death player={} bypass={} cure={} killCommand={}",
                    p.getGameProfile().getName(), p.getPersistentData().getBoolean(BYPASS),
                    p.getPersistentData().getBoolean(CURE_DEATH), p.getPersistentData().getBoolean(KILL_COMMAND));
            clear(p);
            return;
        }
        boolean zombie = Race.of(p) == Race.ZOMBIE;
        if (!zombie && !isActive(p)) return;
        boolean first = !isActive(p);
        if (first) {
            long until = now(p) + DURATION_TICKS;
            p.getPersistentData().putBoolean(ACTIVE, true);
            p.getPersistentData().putLong(UNTIL, until);
            VMDieCore.LOGGER.info("[frenzy] start player={} until={} dimension={}",
                    p.getGameProfile().getName(), until, p.level().dimension().location());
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
        // Healing does not lift the frenzy: the pending death is guaranteed once triggered.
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
        if (!player.isAlive() || player.isDeadOrDying()) {
            VMDieCore.LOGGER.info("[frenzy] cleared without timer death player={}", player.getGameProfile().getName());
            clear(player);
            return;
        }
        // Healing/revival does not cancel an active frenzy: once started the death is guaranteed.
        if (now(player) >= player.getPersistentData().getLong(UNTIL)) {
            finish(player);
        }
    }

    private static void finish(ServerPlayer player) {
        clear(player);
        var data = player.getPersistentData();
        data.putBoolean(BYPASS, true);
        player.invulnerableTime = 0;
        VMDieCore.LOGGER.info("[frenzy] final death player={} health={}", player.getGameProfile().getName(), player.getHealth());
        try {
            // Vanilla kill path: goes through hurt -> die -> LivingDeathEvent, so TechEvents and
            // Integration.tryRevive still run; the bypass marker stops this listener from intercepting.
            player.kill();
        } finally {
            data.remove(BYPASS);
        }
        VMDieCore.LOGGER.info("[frenzy] final death resolved player={} revived={}", player.getGameProfile().getName(), player.isAlive());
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
