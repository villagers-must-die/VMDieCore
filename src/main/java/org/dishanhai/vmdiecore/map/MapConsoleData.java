package org.dishanhai.vmdiecore.map;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** 控制台最近一次选择：地图文件名 + 数据组，存在玩家持久数据里。 */
public final class MapConsoleData {
    private static final String MAP = "vmd_console_map";
    private static final String A = "vmd_console_a";
    private static final String B = "vmd_console_b";
    private static final String TAG = "vmd_console_tag";

    public static void remember(Player player, String map, WaypointKey key) {
        var data = player.getPersistentData();
        data.putString(MAP, map);
        data.putInt(A, key.groupA());
        data.putInt(B, key.groupB());
        data.putString(TAG, key.tag());
    }

    public static String map(Player player) {
        return player.getPersistentData().getString(MAP);
    }

    public static WaypointKey read(Player player) {
        var data = player.getPersistentData();
        return new WaypointKey(data.getInt(A), data.getInt(B), data.getString(TAG));
    }

    public static boolean has(ServerPlayer player) {
        return !map(player).isEmpty();
    }

    private MapConsoleData() {
    }
}
