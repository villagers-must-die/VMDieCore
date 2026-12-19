package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** 每个玩家「最后一个交互过的基地方块」记录，用于从地图维度回到基地。 */
public final class BaseAnchor {
    private static final String SET = "vmd_base_set";
    private static final String DIM = "vmd_base_dim";
    private static final String X = "vmd_base_x";
    private static final String Y = "vmd_base_y";
    private static final String Z = "vmd_base_z";

    public static void remember(Player player, ResourceKey<Level> dimension, BlockPos pos) {
        var data = player.getPersistentData();
        data.putBoolean(SET, true);
        data.putString(DIM, dimension.location().toString());
        data.putInt(X, pos.getX());
        data.putInt(Y, pos.getY());
        data.putInt(Z, pos.getZ());
    }

    public static boolean has(Player player) {
        return player.getPersistentData().getBoolean(SET);
    }

    /** 有记录就回基地方块（落点做安全校验），没有就回主世界出生点。 */
    public static boolean teleportHome(ServerPlayer player) {
        var data = player.getPersistentData();
        if (data.getBoolean(SET)) {
            ResourceLocation id = ResourceLocation.tryParse(data.getString(DIM));
            ServerLevel level = id == null ? null : player.server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
            if (level != null) {
                BlockPos pos = new BlockPos(data.getInt(X), data.getInt(Y), data.getInt(Z));
                BlockPos safe = SafePos.find(level, pos.above());
                if (safe != null) {
                    player.teleportTo(level, safe.getX() + 0.5D, safe.getY(), safe.getZ() + 0.5D,
                            player.getYRot(), player.getXRot());
                    return true;
                }
            }
        }
        ServerLevel overworld = player.server.overworld();
        BlockPos spawn = overworld.getSharedSpawnPos().above();
        BlockPos safe = SafePos.find(overworld, spawn);
        if (safe == null) {
            safe = spawn;
        }
        player.teleportTo(overworld, safe.getX() + 0.5D, safe.getY(), safe.getZ() + 0.5D,
                player.getYRot(), player.getXRot());
        return false;
    }

    private BaseAnchor() {
    }
}
