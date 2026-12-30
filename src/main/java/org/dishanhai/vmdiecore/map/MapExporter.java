package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;

import java.io.IOException;
import java.util.List;

/** 把选区导出成 .mcmap v2（ZIP + manifest + region + entities + poi）。 */
public final class MapExporter {
    private static final int MAX_COORD = 30_000_000;

    public record Result(String name, BlockPos origin, Vec3i size, int groups, int points, boolean hasTransfer,
                         int chunks, int regions, int entities, int pois) {
    }

    /**
     * 按 X/Z 平面选区导出：忽略 Y 轴，导出两个平面坐标覆盖到的所有区块柱（该维度整个高度）。
     * 参数为两角的方块 X/Z 坐标（顺序任意）。
     */
    public static Result export(ServerLevel level, int x1, int z1, int x2, int z2, String name) throws IOException {
        if (Math.abs(x1) > MAX_COORD || Math.abs(x2) > MAX_COORD || Math.abs(z1) > MAX_COORD || Math.abs(z2) > MAX_COORD) {
            throw new IOException("坐标超出允许范围（±" + MAX_COORD + "）");
        }
        int minX = Math.min(x1, x2);
        int maxX = Math.max(x1, x2);
        int minZ = Math.min(z1, z2);
        int maxZ = Math.max(z1, z2);
        int minY = level.getMinBuildHeight();
        int height = level.getHeight();
        BlockPos origin = new BlockPos(minX, minY, minZ);
        Vec3i size = new Vec3i(maxX - minX + 1, height, maxZ - minZ + 1);
        int[] bounds = McmapReader.chunkBounds(origin, size);
        long chunkCount = (long) (bounds[2] - bounds[0] + 1) * (bounds[3] - bounds[1] + 1);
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
                "[map] export name={} xz={}..{} y={}..{} size={}x{}x{} chunks={} regions={} entities={} poi={} points={} transfer={} collectMs={} writeMs={} totalMs={} compressedBytes={} uncompressedBytes={}",
                name, minX + "," + minZ, maxX + "," + maxZ, minY, minY + height - 1,
                size.getX(), size.getY(), size.getZ(), written.chunks(), written.regions(),
                written.entities(), written.pois(), points, collected.transfer() != null,
                (t1 - t0) / 1_000_000L, (t2 - t1) / 1_000_000L, (t2 - t0) / 1_000_000L,
                written.bytes(), written.uncompressedBytes());
        return new Result(name, origin, size, collected.points().size(), points, collected.transfer() != null,
                written.chunks(), written.regions(), written.entities(), written.pois());
    }

    private MapExporter() {
    }
}
