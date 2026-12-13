package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** 把选区导出成「结构 NBT + 点位索引」地图包。 */
public final class MapExporter {
    public record Result(String name, Vec3i size, int groups, int points, boolean hasTransfer) {
    }

    public static Result export(ServerLevel level, BlockPos first, BlockPos second, String name) throws IOException {
        int minX = Math.min(first.getX(), second.getX());
        int minY = Math.min(first.getY(), second.getY());
        int minZ = Math.min(first.getZ(), second.getZ());
        int maxX = Math.max(first.getX(), second.getX());
        int maxY = Math.max(first.getY(), second.getY());
        int maxZ = Math.max(first.getZ(), second.getZ());
        BlockPos origin = new BlockPos(minX, minY, minZ);
        Vec3i size = new Vec3i(maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1);
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, origin, size, true, null);
        CompoundTag structure = template.save(new CompoundTag());
        MapPackage.Collected collected = MapPackage.collect(level, origin, size);
        MapStorage.saveExport(name, structure, origin, size, collected.points(), collected.transfer());
        return new Result(name, size, collected.points().size(),
                collected.points().values().stream().mapToInt(List::size).sum(),
                collected.transfer() != null);
    }

    private MapExporter() {
    }
}
