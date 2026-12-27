package org.dishanhai.vmdiecore.monster;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * Vesperis bat form: a temporary, server-authoritative state.
 * The player entity stays a Player; only the client proxy, max health and flight ability change.
 * State is stored in persistent data so it can be restored/reconciled after login or crashes.
 */
public final class VesperisBatForm {
    public static final double BAT_MAX_HEALTH = 6.0D;
    private static final ResourceLocation HEALTH_MODIFIER = MonsterPerspective.id("vesperis_bat_health");
    private static final String BAT_FORM = "mp_vesperis_bat_form";
    private static final String GRANTED = "mp_vesperis_bat_granted";
    private static final String OLD_MAYFLY = "mp_vesperis_bat_old_mayfly";
    private static final String OLD_FLYING = "mp_vesperis_bat_old_flying";
    private static final String[] LEGACY_KEYS = {"mp_vampire_bat_form", "mp_vampire_bat_granted", "mp_vampire_bat_old_mayfly", "mp_vampire_bat_old_flying"};
    /** Persistent keys that must not survive a death respawn. */
    public static final String[] TRANSIENT_KEYS = {BAT_FORM, GRANTED, OLD_MAYFLY, OLD_FLYING};

    /** Moves pre-rename bat-form keys (mp_vampire_bat_*) to the current mp_vesperis_bat_* names. */
    public static void migrateLegacy(Player player) {
        var data = player.getPersistentData();
        if (!data.contains(BAT_FORM) && data.contains(LEGACY_KEYS[0])) {
            data.putBoolean(BAT_FORM, data.getBoolean(LEGACY_KEYS[0]));
            if (data.contains(LEGACY_KEYS[1])) data.putBoolean(GRANTED, data.getBoolean(LEGACY_KEYS[1]));
            if (data.contains(LEGACY_KEYS[2])) data.putBoolean(OLD_MAYFLY, data.getBoolean(LEGACY_KEYS[2]));
            if (data.contains(LEGACY_KEYS[3])) data.putBoolean(OLD_FLYING, data.getBoolean(LEGACY_KEYS[3]));
        }
        for (String key : LEGACY_KEYS) data.remove(key);
    }

    public static boolean isBat(Player player) {
        return player.getPersistentData().getBoolean(BAT_FORM);
    }

    public static boolean canEnter(Player player) {
        return Race.of(player) == Race.VESPERIS && player.isAlive() && !player.isSpectator()
                && !player.isPassenger() && !player.isSleeping() && !isBat(player);
    }

    /** Server-side request handler: validates and enters bat form. */
    public static boolean request(ServerPlayer player) {
        return enter(player);
    }

    public static boolean enter(ServerPlayer player) {
        if (!canEnter(player)) return false;
        float fraction = player.getHealth() / Math.max(0.01F, player.getMaxHealth());
        var data = player.getPersistentData();
        boolean oldMayfly = player.getAbilities().mayfly;
        boolean oldFlying = player.getAbilities().flying;
        data.putBoolean(GRANTED, !oldMayfly);
        data.putBoolean(OLD_MAYFLY, oldMayfly);
        data.putBoolean(OLD_FLYING, oldFlying);
        data.putBoolean(BAT_FORM, true);
        applyHealthModifier(player);
        float newMax = player.getMaxHealth();
        if (player.isAlive()) {
            player.setHealth(Mth.clamp(newMax * fraction, 0.01F, newMax));
        }
        player.getAbilities().mayfly = true;
        player.onUpdateAbilities();
        Network.sync(player);
        RaceEvents.message(player, "monsterperspective.message.bat_form_enter");
        return true;
    }

    private static void applyHealthModifier(Player player) {
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth == null) return;
        maxHealth.removeModifier(HEALTH_MODIFIER);
        float current = (float) maxHealth.getValue();
        if (current <= 0.01F) current = 20.0F;
        double amount = BAT_MAX_HEALTH / current - 1.0D;
        maxHealth.addTransientModifier(new AttributeModifier(HEALTH_MODIFIER, amount,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    public static void exit(ServerPlayer player) {
        if (!isBat(player)) return;
        var data = player.getPersistentData();
        float fraction = player.getHealth() / Math.max(0.01F, player.getMaxHealth());
        boolean granted = data.getBoolean(GRANTED);
        boolean oldMayfly = data.getBoolean(OLD_MAYFLY);
        boolean oldFlying = data.getBoolean(OLD_FLYING);
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.removeModifier(HEALTH_MODIFIER);
        clearKeys(player);
        if (player.isAlive()) {
            float newMax = player.getMaxHealth();
            player.setHealth(Mth.clamp(newMax * fraction, 0.01F, newMax));
        }
        // Only revert flight that this form granted; never touch creative/spectator or other-mod flight.
        if (granted && !player.isCreative() && !player.isSpectator()) {
            player.getAbilities().mayfly = oldMayfly;
            player.getAbilities().flying = oldFlying;
        }
        player.onUpdateAbilities();
        Network.sync(player);
        RaceEvents.message(player, "monsterperspective.message.bat_form_exit");
    }

    /** Server tick for bat form: shift + landing exits; re-establishes the granted flight ability. */
    public static void tick(ServerPlayer player) {
        if (!isBat(player)) return;
        if (!player.isAlive()) {
            clearTransient(player);
            return;
        }
        if (Race.of(player) != Race.VESPERIS) {
            exit(player);
            return;
        }
        // Keep the final cap at 6 even if another mod changes max-health modifiers while in bat form.
        if (Math.abs(player.getMaxHealth() - (float) BAT_MAX_HEALTH) > 0.05F) {
            applyHealthModifier(player);
            if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
        }
        if (player.getPersistentData().getBoolean(GRANTED)
                && !player.isCreative() && !player.isSpectator()
                && !player.getAbilities().mayfly) {
            player.getAbilities().mayfly = true;
            player.onUpdateAbilities();
        }
        if (player.isShiftKeyDown() && player.onGround() && !player.isPassenger() && !player.isSpectator()) {
            exit(player);
        }
    }

    /** Login/end-portal restore: reapply the modifier and flight after attributes/abilities were rebuilt. */
    public static void restoreOnLogin(ServerPlayer player) {
        migrateLegacy(player);
        if (!isBat(player)) {
            clearTransient(player);
            return;
        }
        if (Race.of(player) != Race.VESPERIS || !player.isAlive() || player.isSpectator()) {
            revertOrClear(player);
            return;
        }
        applyHealthModifier(player);
        if (player.isAlive()) {
            player.setHealth(Math.min(player.getHealth(), player.getMaxHealth()));
        }
        player.getAbilities().mayfly = true;
        player.onUpdateAbilities();
    }

    public static void onLogout(ServerPlayer player) {
        if (isBat(player)) exit(player);
    }

    public static void onDimensionChange(ServerPlayer player) {
        if (!isBat(player)) return;
        restoreOnLogin(player);
    }

    /** Called before a race change: a non-Vesperis may not keep the bat form state. */
    public static void onRaceChange(ServerPlayer player, Race newRace) {
        if (isBat(player) && newRace != Race.VESPERIS) exit(player);
    }

    private static void revertOrClear(ServerPlayer player) {
        var data = player.getPersistentData();
        boolean granted = data.getBoolean(GRANTED);
        boolean oldMayfly = data.getBoolean(OLD_MAYFLY);
        boolean oldFlying = data.getBoolean(OLD_FLYING);
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.removeModifier(HEALTH_MODIFIER);
        clearKeys(player);
        if (granted && !player.isCreative() && !player.isSpectator()) {
            player.getAbilities().mayfly = oldMayfly;
            player.getAbilities().flying = oldFlying;
        }
        player.onUpdateAbilities();
    }

    /** Clears transient state on death/respawn; also strips the health modifier. */
    public static void clearTransient(Player player) {
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.removeModifier(HEALTH_MODIFIER);
        clearKeys(player);
    }

    private static void clearKeys(Player player) {
        var data = player.getPersistentData();
        data.remove(BAT_FORM);
        data.remove(GRANTED);
        data.remove(OLD_MAYFLY);
        data.remove(OLD_FLYING);
        for (String key : LEGACY_KEYS) data.remove(key);
    }

    private VesperisBatForm() {
    }
}
