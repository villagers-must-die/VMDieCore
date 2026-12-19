package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.dishanhai.vmdiecore.block.WaypointBlockEntity;
import org.dishanhai.vmdiecore.registry.VMDRegistries;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 导出包内存模型与采集。
 * 采集语义与 chunk_column 快照一致：选区覆盖到的每个完整区块柱内的点位方块与中转方块都会被收集。
 */
public record MapPackage(String name, CompoundTag structure, Vec3i size,
                         Map<WaypointKey, List<BlockPos>> points, BlockPos transfer, BlockPos origin) {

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
     * 导出时采集点位与中转方块。点位来自区块方块实体；中转方块按区块 section 扫描
     * （section.maybeHas 先过滤，避免逐格扫描空气）。只处理选区覆盖到的区块。
     */
    public static Collected collect(Level level, BlockPos origin, Vec3i size) {
        int[] bounds = McmapReader.chunkBounds(origin, size);
        Map<WaypointKey, List<BlockPos>> points = new LinkedHashMap<>();
        BlockPos nearestTransfer = null;
        double nearestDistance = Double.MAX_VALUE;
        int minY = level.getMinBuildHeight();
        for (int cx = bounds[0]; cx <= bounds[2]; cx++) {
            for (int cz = bounds[1]; cz <= bounds[3]; cz++) {
                LevelChunk chunk = level.getChunk(cx, cz);
                for (BlockEntity entity : chunk.getBlockEntities().values()) {
                    if (entity instanceof WaypointBlockEntity waypoint) {
                        points.computeIfAbsent(waypoint.key(), ignored -> new ArrayList<>())
                                .add(waypoint.getBlockPos().subtract(origin));
                    }
                }
                LevelChunkSection[] sections = chunk.getSections();
                for (int i = 0; i < sections.length; i++) {
                    LevelChunkSection section = sections[i];
                    if (section == null || !section.maybeHas(state -> state.is(VMDRegistries.TRANSFER.get()))) {
                        continue;
                    }
                    int baseY = minY + i * 16;
                    int baseX = chunk.getPos().getMinBlockX();
                    int baseZ = chunk.getPos().getMinBlockZ();
                    for (int y = 0; y < 16; y++) {
                        for (int x = 0; x < 16; x++) {
                            for (int z = 0; z < 16; z++) {
                                if (!section.getBlockState(x, y, z).is(VMDRegistries.TRANSFER.get())) {
                                    continue;
                                }
                                BlockPos pos = new BlockPos(baseX + x, baseY + y, baseZ + z);
                                double distance = pos.distSqr(origin);
                                if (distance < nearestDistance) {
                                    nearestDistance = distance;
                                    nearestTransfer = pos.immutable();
                                }
                            }
                        }
                    }
                }
            }
        }
        return new Collected(points, nearestTransfer);
    }
}
