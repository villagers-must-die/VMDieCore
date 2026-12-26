package org.dishanhai.vmdiecore.monster.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.dishanhai.vmdiecore.VMDieCore;
import org.dishanhai.vmdiecore.monster.Race;

import java.lang.reflect.Method;

/**
 * Soft integration with the Freecam mod (net.xolt.freecam.Freecam).
 * Freecam is client-only, so the race gate is enforced on the client: only the skeleton race may
 * keep freecam active. The class is loaded through reflection so the mod still works without Freecam.
 */
public final class FreecamCompat {
    private static final Method IS_ENABLED;
    private static final Method TOGGLE;
    private static boolean warned;

    static {
        Method enabled = null;
        Method toggle = null;
        if (net.neoforged.fml.ModList.get().isLoaded("freecam")) {
            try {
                Class<?> freecam = Class.forName("net.xolt.freecam.Freecam", false, FreecamCompat.class.getClassLoader());
                enabled = freecam.getMethod("isEnabled");
                toggle = freecam.getMethod("toggle");
            } catch (Throwable throwable) {
                VMDieCore.LOGGER.warn("无法接入 Freecam：{}", throwable.toString());
            }
        }
        IS_ENABLED = enabled;
        TOGGLE = toggle;
    }

    public static boolean available() {
        return IS_ENABLED != null && TOGGLE != null;
    }

    public static boolean allows(Race race) {
        return race != null && race.canUseFreecam();
    }

    public static boolean isEnabled() {
        if (!available()) return false;
        try {
            return Boolean.TRUE.equals(IS_ENABLED.invoke(null));
        } catch (Throwable throwable) {
            return false;
        }
    }

    /**
     * Called at the end of the client tick (LOWEST priority), after Freecam has processed its own
     * key bindings. Any race other than the skeleton is toggled back out immediately.
     */
    public static void enforce(Minecraft mc) {
        if (!available() || mc.player == null) return;
        if (allows(Race.of(mc.player))) return;
        if (!isEnabled()) return;
        try {
            TOGGLE.invoke(null);
            mc.player.displayClientMessage(Component.translatable("monsterperspective.message.freecam_only_skeleton"), true);
        } catch (Throwable throwable) {
            if (!warned) {
                warned = true;
                VMDieCore.LOGGER.warn("关闭 Freecam 失败：{}", throwable.toString());
            }
        }
    }

    private FreecamCompat() {
    }
}
