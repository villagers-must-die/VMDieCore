package org.dishanhai.vmdiecore.monster;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * Vesperis bat form: a temporary, server-authoritative state entered automatically when a Vesperis
 * player starts flying. The player entity stays a Player; only the client proxy and max health change.
 * Leaving the form (Shift + landing) restores the player model and health cap while keeping the race's
 * flight ability.
 */
public final class VesperisBatForm {
    public static final double BAT_MAX_HEALTH = 6.0D;
    /** Vanilla bat hitbox and eye height from EntityType.BAT. */
    public static final float BAT_WIDTH = 0.5F;
    public static final float BAT_HEIGHT = 0.9F;
    public static final float BAT_EYE_HEIGHT = 0.45F;
    private static final ResourceLocation HEALTH_MODIFIER = MonsterPerspective.id("vesperis_bat_health");
    private static final String BAT_FORM = "mp_vesperis_bat_form";
    private static final String[] LEGACY_KEYS = {"mp_vampire_bat_form", "mp_vampire_bat_granted", "mp_vampire_bat_old_mayfly",
            "mp_vampire_bat_old_flying", "mp_vesperis_bat_granted", "mp_vesperis_bat_old_mayfly", "mp_vesperis_bat_old_flying"};
    /** Persistent keys that must not survive a death respawn. */
    public static final String[] TRANSIENT_KEYS = {BAT_FORM};

    public static boolean isBat(Player player) {
        return player.getPersistentData().getBoolean(BAT_FORM);
    }

    public static boolean canEnter(Player player) {
        return Race.of(player) == Race.VESPERIS && player.isAlive() && !player.isSpectator()
                && !player.isPassenger() && !player.isSleeping() && !isBat(player);
    }

    /** Server-side entry: called when a flying Vesperis player is not yet in bat form. */
    public static boolean enter(ServerPlayer player) {
        if (!canEnter(player)) return false;
        float fraction = player.getHealth() / Math.max(0.01F, player.getMaxHealth());
        player.getPersistentData().putBoolean(BAT_FORM, true);
        player.refreshDimensions();
        applyHealthModifier(player);
        float newMax = player.getMaxHealth();
        if (player.isAlive()) {
            player.setHealth(Mth.clamp(newMax * fraction, 0.01F, newMax));
        }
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

    /** Leaving bat form (Shift + landing): restore player model and health cap; keep Vesperis flight. */
    public static void exit(ServerPlayer player) {
        if (!isBat(player)) return;
        float fraction = player.getHealth() / Math.max(0.01F, player.getMaxHealth());
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.removeModifier(HEALTH_MODIFIER);
        clearKeys(player);
        player.refreshDimensions();
        if (player.isAlive()) {
            float newMax = player.getMaxHealth();
            player.setHealth(Mth.clamp(newMax * fraction, 0.01F, newMax));
        }
        // Landing ends the current flight so the player model does not immediately turn into a bat again.
        if (player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        Network.sync(player);
        RaceEvents.message(player, "monsterperspective.message.bat_form_exit");
    }

    /** Server tick: flying Vesperis enters bat form; bat form exits on Shift + landing. */
    public static void tick(ServerPlayer player) {
        if (!isBat(player)) {
            if (Race.of(player) == Race.VESPERIS && player.isAlive() && !player.isSpectator()
                    && player.getAbilities().flying) {
                enter(player);
            }
            return;
        }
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
        if (player.isShiftKeyDown() && player.onGround() && !player.isPassenger() && !player.isSpectator()) {
            exit(player);
        }
    }

    /** Login/end-portal restore: reapply the health modifier after attributes were rebuilt. */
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
        player.refreshDimensions();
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
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.removeModifier(HEALTH_MODIFIER);
        clearKeys(player);
        player.refreshDimensions();
    }

    /** Clears transient state on death/respawn; also strips the health modifier. */
    public static void clearTransient(Player player) {
        AttributeInstance maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.removeModifier(HEALTH_MODIFIER);
        clearKeys(player);
        player.refreshDimensions();
    }

    /** Moves pre-change bat-form keys to the current mp_vesperis_bat_form key and drops obsolete flight keys. */
    public static void migrateLegacy(Player player) {
        VesperisFlight.migrateLegacy(player);
        var data = player.getPersistentData();
        if (!data.contains(BAT_FORM) && data.contains("mp_vampire_bat_form")) {
            data.putBoolean(BAT_FORM, data.getBoolean("mp_vampire_bat_form"));
        }
        for (String key : LEGACY_KEYS) data.remove(key);
    }

    private static void clearKeys(Player player) {
        var data = player.getPersistentData();
        data.remove(BAT_FORM);
        for (String key : LEGACY_KEYS) data.remove(key);
    }

    private VesperisBatForm() {
    }
}
