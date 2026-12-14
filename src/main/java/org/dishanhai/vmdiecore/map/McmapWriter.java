package org.dishanhai.vmdiecore.map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.dishanhai.vmdiecore.VMDieCore;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 把选区写成 .mcmap：ZIP(manifest.json + region/*.mca)。 */
public final class McmapWriter {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public record Result(int chunks, int regions, long bytes) {
    }

    public static Result write(ServerLevel level, BlockPos origin, Vec3i size, String name,
                               Map<WaypointKey, List<BlockPos>> points, BlockPos transfer) throws IOException {
        Path out = MapStorage.exportDir().resolve(name + ".mcmap");
        Files.createDirectories(MapStorage.exportDir());
        Path temp = MapStorage.exportDir().resolve(name + ".tmp");
        deleteRecursively(temp);
        Path regionDir = temp.resolve("region");
        Files.createDirectories(regionDir);
        RegionStorageInfo info = new RegionStorageInfo(level.getServer().getWorldData().getLevelName(),
                level.dimension(), "region");

        int chunks = 0;
        TreeMap<Long, RegionFile> open = new TreeMap<>();
        try {
            int minChunkX = origin.getX() >> 4;
            int minChunkZ = origin.getZ() >> 4;
            int maxChunkX = (origin.getX() + size.getX() - 1) >> 4;
            int maxChunkZ = (origin.getZ() + size.getZ() - 1) >> 4;
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
                for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                    ChunkPos pos = new ChunkPos(chunkX, chunkZ);
                    CompoundTag tag = ChunkSerializer.write(level, level.getChunk(chunkX, chunkZ));
                    String fileName = regionName(chunkX, chunkZ);
                    Path filePath = regionDir.resolve(fileName);
                    RegionFile region = open.computeIfAbsent(regionKey(chunkX, chunkZ), key -> {
                        try {
                            return new RegionFile(info, filePath, regionDir, false);
                        } catch (IOException exception) {
                            throw new RuntimeException(exception);
                        }
                    });
                    try (DataOutputStream stream = region.getChunkDataOutputStream(pos)) {
                        NbtIo.write(tag, stream);
                    }
                    chunks++;
                }
            }
        } finally {
            for (RegionFile region : open.values()) {
                try {
                    region.close();
                } catch (IOException exception) {
                    VMDieCore.LOGGER.warn("关闭区域文件失败", exception);
                }
            }
        }

        McmapManifest manifest = new McmapManifest(McmapManifest.FORMAT_VERSION, origin, size, points, transfer);
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(out))) {
            zip.putNextEntry(new ZipEntry("manifest.json"));
            zip.write(GSON.toJson(manifest.toJson()).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            try (var stream = Files.list(regionDir)) {
                for (Path regionPath : stream.toList()) {
                    zip.putNextEntry(new ZipEntry("region/" + regionPath.getFileName()));
                    Files.copy(regionPath, zip);
                    zip.closeEntry();
                }
            }
        }
        long bytes = Files.size(out);
        deleteRecursively(temp);
        int regions = 0;
        try (var stream = Files.list(MapStorage.exportDir())) {
            regions = (int) stream.filter(path -> path.getFileName().toString().startsWith(name + ".mcmap")).count();
        }
        return new Result(chunks, regions, bytes);
    }

    private static long regionKey(int chunkX, int chunkZ) {
        return ((long) (chunkX >> 5) << 32) | ((chunkZ >> 5) & 0xFFFFFFFFL);
    }

    private static String regionName(int chunkX, int chunkZ) {
        return "r." + (chunkX >> 5) + "." + (chunkZ >> 5) + ".mca";
    }

    private static void deleteRecursively(Path path) {
        if (!Files.exists(path)) {
            return;
        }
        try (var stream = Files.walk(path)) {
            stream.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private McmapWriter() {
    }
}
