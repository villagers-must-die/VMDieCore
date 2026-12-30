package org.dishanhai.vmdiecore.monster;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Vesperis race flight: the race itself grants creative-style flight, independent of bat form.
 * Only flight that this race granted is revoked when the player stops being Vesperis; creative,
 * spectator and other-mod flight permissions are left untouched.
 */
public final class VesperisFlight {
    private static final String GRANTED = "mp_vesperis_flight_granted";
    private static final String[] LEGACY_KEYS = {"mp_vesperis_bat_granted", "mp_vesperis_bat_old_mayfly",
            "mp_vesperis_bat_old_flying", "mp_vampire_bat_granted", "mp_vampire_bat_old_mayfly", "mp_vampire_bat_old_flying"};
    /** Persistent keys that must not survive a death respawn. */
    public static final String[] TRANSIENT_KEYS = {GRANTED};

    /** Converts the old bat-form flight grant marker into the new race-flight marker. */
    public static void migrateLegacy(Player player) {
        var data = player.getPersistentData();
        boolean legacyGranted = data.getBoolean("mp_vesperis_bat_granted") || data.getBoolean("mp_vampire_bat_granted");
        if (legacyGranted) data.putBoolean(GRANTED, true);
        for (String key : LEGACY_KEYS) data.remove(key);
    }

    /**
     * Called on login/respawn/race change/dimension change and every server tick.
     * Vesperis non-creative/non-spectator players keep {@code mayfly}; leaving the race revokes flight only
     * when this race granted it.
     */
    public static void ensure(ServerPlayer player) {
        migrateLegacy(player);
        var data = player.getPersistentData();
        var abilities = player.getAbilities();
        boolean natural = player.isCreative() || player.isSpectator();
        boolean granted = data.getBoolean(GRANTED);
        if (Race.of(player) == Race.VESPERIS) {
            if (natural) {
                // Creative/spectator owns flight itself; release our ownership marker.
                if (granted) data.remove(GRANTED);
                return;
            }
            if (!abilities.mayfly) {
                abilities.mayfly = true;
                data.putBoolean(GRANTED, true);
                player.onUpdateAbilities();
            }
            return;
        }
        if (granted) {
            if (!natural) {
                abilities.mayfly = false;
                abilities.flying = false;
            }
            data.remove(GRANTED);
            player.onUpdateAbilities();
        }
    }

    private VesperisFlight() {
    }
}
