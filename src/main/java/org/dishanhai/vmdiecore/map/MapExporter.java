package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;

import java.io.IOException;
import java.util.List;

/** 把选区导出成 .mcmap v2（ZIP + manifest + region + entities + poi）。 */
public final class MapExporter {
    public record Result(String name, BlockPos origin, Vec3i size, int groups, int points, boolean hasTransfer,
                         int chunks, int regions, int entities, int pois) {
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
        int[] bounds = McmapReader.chunkBounds(origin, size);
        int chunkCount = (bounds[2] - bounds[0] + 1) * (bounds[3] - bounds[1] + 1);
        int cap = org.dishanhai.vmdiecore.config.VMDConfig.mapMaxChunks();
        if (chunkCount > cap) {
            throw new IOException("选区覆盖 " + chunkCount + " 个区块，超过上限 " + cap + "，请缩小选区或调大 map.maxChunks");
        }
        long volume = (long) size.getX() * size.getY() * size.getZ();
        long t0 = System.nanoTime();
        McmapWriter.ensureChunks(level, bounds[0], bounds[1], bounds[2], bounds[3]);
        MapPackage.Collected collected = MapPackage.collect(level, origin, size);
        long t1 = System.nanoTime();
        McmapWriter.Result written = McmapWriter.write(level, origin, size, name,
                collected.points(), collected.transfer());
        long t2 = System.nanoTime();
        int points = collected.points().values().stream().mapToInt(List::size).sum();
        org.dishanhai.vmdiecore.VMDieCore.LOGGER.info(
                "[map] export name={} size={}x{}x{} volume={} chunks={} regions={} entities={} poi={} points={} transfer={} collectMs={} writeMs={} totalMs={} compressedBytes={} uncompressedBytes={}",
                name, size.getX(), size.getY(), size.getZ(), volume, written.chunks(), written.regions(),
                written.entities(), written.pois(), points, collected.transfer() != null,
                (t1 - t0) / 1_000_000L, (t2 - t1) / 1_000_000L, (t2 - t0) / 1_000_000L,
                written.bytes(), written.uncompressedBytes());
        return new Result(name, origin, size, collected.points().size(), points, collected.transfer() != null,
                written.chunks(), written.regions(), written.entities(), written.pois());
    }

    private MapExporter() {
    }
}
