package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** 传送落点安全检查：脚下方块可站立、两格空间可通过、无液体/火焰/岩浆，且在世界边界内。 */
public final class SafePos {

    public static boolean isSafe(ServerLevel level, BlockPos pos) {
        if (pos.getY() <= level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight() - 1) {
            return false;
        }
        if (!level.isInWorldBounds(pos)) {
            return false;
        }
        BlockPos belowPos = pos.below();
        BlockState below = level.getBlockState(belowPos);
        if (below.isAir() || below.is(Blocks.MAGMA_BLOCK) || below.is(BlockTags.FIRE)) {
            return false;
        }
        if (!below.getFluidState().isEmpty()) {
            return false;
        }
        if (!below.isFaceSturdy(level, belowPos, Direction.UP)) {
            return false;
        }
        BlockState feet = level.getBlockState(pos);
        BlockState head = level.getBlockState(pos.above());
        if (!feet.getFluidState().isEmpty() || !head.getFluidState().isEmpty()) {
            return false;
        }
        if (feet.is(BlockTags.FIRE) || head.is(BlockTags.FIRE)) {
            return false;
        }
        AABB feetBox = AABB.ofSize(net.minecraft.world.phys.Vec3.atCenterOf(pos), 0.6, 1.0, 0.6);
        if (!level.noCollision(feetBox)) {
            return false;
        }
        AABB headBox = AABB.ofSize(net.minecraft.world.phys.Vec3.atCenterOf(pos.above()), 0.6, 1.0, 0.6);
        return level.noCollision(headBox);
    }

    /** 在目标附近寻找安全落点（先目标本身，再上下 ±3 与水平 ±3 扫描）；找不到返回 null。 */
    public static BlockPos find(ServerLevel level, BlockPos target) {
        int cx = target.getX() >> 4;
        int cz = target.getZ() >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.getChunk(cx + dx, cz + dz);
            }
        }
        if (isSafe(level, target)) {
            return target;
        }
        int minY = Math.max(level.getMinBuildHeight() + 1, target.getY() - 3);
        int maxY = Math.min(level.getMaxBuildHeight() - 2, target.getY() + 4);
        for (int r = 1; r <= 3; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) != r && Math.abs(dz) != r) {
                        continue;
                    }
                    for (int y = minY; y <= maxY; y++) {
                        BlockPos candidate = new BlockPos(target.getX() + dx, y, target.getZ() + dz);
                        if (isSafe(level, candidate)) {
                            return candidate;
                        }
                    }
                }
            }
        }
        return null;
    }

    private SafePos() {
    }
}
