package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;

import java.io.IOException;
import java.util.List;

/** 把选区导出成 .mcmap（ZIP + manifest + 原生 region 文件）。 */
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
        long volume = (long) size.getX() * size.getY() * size.getZ();
        int minChunkX = origin.getX() >> 4;
        int minChunkZ = origin.getZ() >> 4;
        int chunkCount = ((origin.getX() + size.getX() - 1) >> 4) - minChunkX + 1;
        chunkCount *= (((origin.getZ() + size.getZ() - 1) >> 4) - minChunkZ + 1);
        int cap = org.dishanhai.vmdiecore.config.VMDConfig.mapMaxChunks();
        if (chunkCount > cap) {
            throw new IOException("选区覆盖 " + chunkCount + " 个区块，超过上限 " + cap + "，请缩小选区或调大 map.maxChunks");
        }
        long t0 = System.nanoTime();
        MapPackage.Collected collected = MapPackage.collect(level, origin, size);
        long t1 = System.nanoTime();
        McmapWriter.Result written = McmapWriter.write(level, origin, size, name,
                collected.points(), collected.transfer());
        long t2 = System.nanoTime();
        org.dishanhai.vmdiecore.VMDieCore.LOGGER.info(
                "[map] export {} size={}x{}x{} volume={} collect={}ms write={}ms chunks={} regions={} points={} transfer={} bytes={}",
                name, size.getX(), size.getY(), size.getZ(), volume,
                (t1 - t0) / 1_000_000L, (t2 - t1) / 1_000_000L, written.chunks(), written.regions(),
                collected.points().values().stream().mapToInt(List::size).sum(),
                collected.transfer() != null, written.bytes());
        return new Result(name, size, collected.points().size(),
                collected.points().values().stream().mapToInt(List::size).sum(),
                collected.transfer() != null);
    }

    private MapExporter() {
    }
}
