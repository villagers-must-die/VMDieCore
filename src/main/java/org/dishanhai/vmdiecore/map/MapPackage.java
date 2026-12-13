package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.nbt.CompoundTag;
import org.dishanhai.vmdiecore.block.WaypointBlockEntity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 导出包：结构 NBT + 相对坐标点位索引。 */
public record MapPackage(String name, CompoundTag structure, Vec3i size, Map<WaypointKey, List<BlockPos>> points) {

    public int pointCount() {
        return points.values().stream().mapToInt(List::size).sum();
    }

    public StructureTemplate template() {
        return new StructureTemplate();
    }

    /** 导出时逐块收集点位，避免运行期扫描。调用方保证区域已加载。 */
    public static Map<WaypointKey, List<BlockPos>> collect(net.minecraft.world.level.Level level, BlockPos origin, Vec3i size) {
        Map<WaypointKey, List<BlockPos>> points = new LinkedHashMap<>();
        int minX = origin.getX();
        int minZ = origin.getZ();
        int maxX = minX + size.getX() - 1;
        int maxZ = minZ + size.getZ() - 1;
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
                var chunk = level.getChunk(cx, cz);
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (!(entity instanceof WaypointBlockEntity waypoint)) continue;
                    BlockPos pos = waypoint.getBlockPos();
                    if (pos.getX() < minX || pos.getX() > maxX || pos.getZ() < minZ || pos.getZ() > maxZ) continue;
                    points.computeIfAbsent(waypoint.key(), ignored -> new ArrayList<>()).add(pos.subtract(origin));
                }
            }
        }
        return points;
    }
}
