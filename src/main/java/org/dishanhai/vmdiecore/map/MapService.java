package org.dishanhai.vmdiecore.map;

import net.minecraft.server.level.ServerPlayer;

/**
 * 地图维度服务。当前阶段先提供进入入口，维度创建与点位索引在下一阶段接入。
 */
public final class MapService {

    /** 尝试把玩家送进当前地图维度；没有可用地图时返回 false。 */
    public static boolean tryEnter(ServerPlayer player) {
        return false;
    }

    private MapService() {
    }
}
