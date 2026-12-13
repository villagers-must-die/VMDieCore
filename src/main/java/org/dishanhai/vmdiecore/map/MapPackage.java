package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.dishanhai.vmdiecore.block.WaypointBlockEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 导出包：结构 NBT + 相对坐标点位索引 + 唯一中转点。 */
public record MapPackage(String name, CompoundTag structure, Vec3i size,
                         Map<WaypointKey, List<BlockPos>> points, BlockPos transfer, BlockPos transferOffset) {

    public int pointCount() {
        return points.values().stream().mapToInt(List::size).sum();
    }

    public StructureTemplate template() {
        return new StructureTemplate();
    }

    /** 导出时的采集结果。 */
    public record Collected(Map<WaypointKey, List<BlockPos>> points, BlockPos transfer) {
    }

    /**
     * 导出时逐块收集点位与中转方块。中转方块只保留离原点最近的一个，
     * 其余在加载后不参与判定。
     */
    public static Collected collect(net.minecraft.world.level.Level level, BlockPos origin, Vec3i size) {
        Map<WaypointKey, List<BlockPos>> points = new LinkedHashMap<>();
        BlockPos nearestTransfer = null;
        double nearestDistance = Double.MAX_VALUE;
        int minX = origin.getX();
        int minY = origin.getY();
        int minZ = origin.getZ();
        int maxX = minX + size.getX() - 1;
        int maxY = minY + size.getY() - 1;
        int maxZ = minZ + size.getZ() - 1;
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                var chunk = level.getChunk(cx, cz);
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (!(entity instanceof WaypointBlockEntity waypoint)) continue;
                    BlockPos pos = waypoint.getBlockPos();
                    if (!inside(pos, minX, minY, minZ, maxX, maxY, maxZ)) continue;
                    points.computeIfAbsent(waypoint.key(), ignored -> new ArrayList<>()).add(pos.subtract(origin));
                }
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
            if (!level.getBlockState(pos).is(org.dishanhai.vmdiecore.registry.VMDRegistries.TRANSFER.get())) continue;
            double distance = pos.distSqr(origin);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearestTransfer = pos.subtract(origin);
            }
        }
        return new Collected(points, nearestTransfer);
    }

    private static boolean inside(BlockPos pos, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        return pos.getX() >= minX && pos.getX() <= maxX
                && pos.getY() >= minY && pos.getY() <= maxY
                && pos.getZ() >= minZ && pos.getZ() <= maxZ;
    }
}
