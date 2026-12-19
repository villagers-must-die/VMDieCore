package org.dishanhai.vmdiecore.map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.dishanhai.vmdiecore.VMDieCore;
import org.dishanhai.vmdiecore.config.VMDConfig;
import org.dishanhai.vmdiecore.mixin.ServerLevelsAccess;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 把选区写成 .mcmap v2：manifest.json + region + entities + poi。 */
public final class McmapWriter {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String MC_VERSION = "1.21.1";

    public record Result(int chunks, int regions, int entities, int pois, int skippedChunks,
                         long bytes, long uncompressedBytes) {
    }

    /**
     * 导出前探测：默认只导出已存在且状态为 full 的区块。缺失/未完成的区块不会被生成，
     * 而是汇总成列表抛出异常（除非 map.allowChunkGeneration 为 true）。
     */
    public static void ensureChunks(ServerLevel level, int minChunkX, int minChunkZ, int maxChunkX, int maxChunkZ)
            throws IOException {
        if (VMDConfig.mapAllowChunkGeneration()) {
            return;
        }
        RegionStorageInfo info = new RegionStorageInfo(level.getServer().getWorldData().getLevelName(),
                level.dimension(), "region");
        Path regionDir = sourceDimensionDir(level).resolve("region");
        Map<String, RegionFile> open = new HashMap<>();
        List<String> missing = new ArrayList<>();
        try {
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                    if (level.getChunkSource().getChunkNow(cx, cz) != null) {
                        continue;
                    }
                    ChunkPos pos = new ChunkPos(cx, cz);
                    String fileName = "r." + (cx >> 5) + "." + (cz >> 5) + ".mca";
                    Path file = regionDir.resolve(fileName);
                    if (!Files.isRegularFile(file)) {
                        missing.add(pos.x + "," + pos.z);
                        continue;
                    }
                    RegionFile region = open.get(fileName);
                    if (region == null) {
                        region = new RegionFile(info, file, regionDir, false);
                        open.put(fileName, region);
                    }
                    if (!region.doesChunkExist(pos)) {
                        missing.add(pos.x + "," + pos.z);
                        continue;
                    }
                    try (DataInputStream in = region.getChunkDataInputStream(pos)) {
                        if (in == null) {
                            missing.add(pos.x + "," + pos.z);
                            continue;
                        }
                        CompoundTag tag = NbtIo.read(in, NbtAccounter.unlimitedHeap());
                        if (!"minecraft:full".equals(tag.getString("Status"))) {
                            missing.add(pos.x + "," + pos.z);
                        }
                    }
                }
            }
        } finally {
            closeAll(open);
        }
        if (!missing.isEmpty()) {
            List<String> sample = missing.subList(0, Math.min(20, missing.size()));
            throw new IOException("选区包含 " + missing.size() + " 个未生成或不完整的区块："
                    + sample + (missing.size() > 20 ? " ..." : "")
                    + "；可将 config 中 map.allowChunkGeneration 设为 true 允许生成");
        }
    }

    public static Result write(ServerLevel level, BlockPos origin, Vec3i size, String name,
                               Map<WaypointKey, List<BlockPos>> points, BlockPos transfer) throws IOException {
        int[] bounds = McmapReader.chunkBounds(origin, size);
        int minChunkX = bounds[0];
        int minChunkZ = bounds[1];
        int maxChunkX = bounds[2];
        int maxChunkZ = bounds[3];
        ensureChunks(level, minChunkX, minChunkZ, maxChunkX, maxChunkZ);

        Path exportDir = MapStorage.exportDir();
        Files.createDirectories(exportDir);
        Path tempDir = exportDir.resolve(name + ".tmp");
        deleteRecursively(tempDir);
        Path regionDir = tempDir.resolve("region");
        Path entitiesDir = tempDir.resolve("entities");
        Path poiDir = tempDir.resolve("poi");
        Files.createDirectories(regionDir);
        Files.createDirectories(entitiesDir);
        Files.createDirectories(poiDir);

        String levelName = level.getServer().getWorldData().getLevelName();
        RegionStorageInfo regionInfo = new RegionStorageInfo(levelName, level.dimension(), "region");
        int chunks = 0;
        int regions = 0;
        int dataVersion = 0;
        Map<String, RegionFile> openRegions = new HashMap<>();
        try {
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                    ChunkPos pos = new ChunkPos(cx, cz);
                    CompoundTag tag = ChunkSerializer.write(level, level.getChunk(cx, cz));
                    if (chunks == 0) {
                        dataVersion = tag.getInt("DataVersion");
                    }
                    writeChunk(regionDir, regionInfo, pos, tag, openRegions);
                    chunks++;
                }
            }
            try (Stream<Path> list = Files.list(regionDir)) {
                regions = (int) list.count();
            }
        } finally {
            closeAll(openRegions);
        }

        // 实体：源维度 entities/ 区域文件（原生 {DataVersion, Position, Entities}）+ 已加载但未落盘的实体
        level.getChunkSource().save(true);
        Map<ChunkPos, List<Entity>> liveEntities = new HashMap<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof Player || entity.getVehicle() != null || entity.isRemoved()) {
                continue;
            }
            ChunkPos pos = entity.chunkPosition();
            if (pos.x >= minChunkX && pos.x <= maxChunkX && pos.z >= minChunkZ && pos.z <= maxChunkZ) {
                liveEntities.computeIfAbsent(pos, ignored -> new ArrayList<>()).add(entity);
            }
        }
        Path sourceEntitiesDir = sourceDimensionDir(level).resolve("entities");
        RegionStorageInfo entityInfo = new RegionStorageInfo(levelName, level.dimension(), "entities");
        Map<String, RegionFile> sourceEntityRegions = new HashMap<>();
        Map<String, RegionFile> targetEntityRegions = new HashMap<>();
        int entityCount = 0;
        try {
            for (int cx = minChunkX; cx <= maxChunkX; cx++) {
                for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                    ChunkPos pos = new ChunkPos(cx, cz);
                    ListTag merged = new ListTag();
                    Set<UUID> uuids = new HashSet<>();
                    if (Files.isRegularFile(sourceEntitiesDir.resolve("r." + (cx >> 5) + "." + (cz >> 5) + ".mca"))) {
                        RegionFile source = sourceEntityRegions.get("r." + (cx >> 5) + "." + (cz >> 5) + ".mca");
                        if (source == null) {
                            source = new RegionFile(entityInfo, sourceEntitiesDir.resolve(
                                    "r." + (cx >> 5) + "." + (cz >> 5) + ".mca"), sourceEntitiesDir, false);
                            sourceEntityRegions.put("r." + (cx >> 5) + "." + (cz >> 5) + ".mca", source);
                        }
                        if (source.doesChunkExist(pos)) {
                            try (DataInputStream in = source.getChunkDataInputStream(pos)) {
                                if (in != null) {
                                    CompoundTag disk = NbtIo.read(in, NbtAccounter.unlimitedHeap());
                                    ListTag entities = disk.getList("Entities", Tag.TAG_COMPOUND);
                                    merged = entities.copy();
                                    for (int i = 0; i < entities.size(); i++) {
                                        addUuid(uuids, entities.getCompound(i));
                                    }
                                }
                            }
                        }
                    }
                    List<Entity> live = liveEntities.get(pos);
                    if (live != null) {
                        for (Entity entity : live) {
                            if (uuids.contains(entity.getUUID())) {
                                continue;
                            }
                            CompoundTag tag = new CompoundTag();
                            try {
                                if (entity.save(tag)) {
                                    merged.add(tag);
                                    uuids.add(entity.getUUID());
                                }
                            } catch (RuntimeException exception) {
                                VMDieCore.LOGGER.warn("实体序列化失败: {}", entity, exception);
                            }
                        }
                    }
                    if (!merged.isEmpty()) {
                        CompoundTag out = NbtUtils.addCurrentDataVersion(new CompoundTag());
                        out.put("Position", new IntArrayTag(new int[]{cx, cz}));
                        out.put("Entities", merged);
                        writeChunk(entitiesDir, entityInfo, pos, out, targetEntityRegions);
                        entityCount += merged.size();
                    }
                }
            }
        } finally {
            closeAll(sourceEntityRegions);
            closeAll(targetEntityRegions);
        }

        // POI（poi/pois.nbt，导入时通过 PoiManager 记录恢复；占用状态/免费票据会重置）
        ListTag poiList = new ListTag();
        int poiCount = 0;
        PoiManager poiManager = level.getPoiManager();
        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                List<PoiRecord> records = poiManager.getInChunk(holder -> true, new ChunkPos(cx, cz),
                        PoiManager.Occupancy.ANY).toList();
                for (PoiRecord record : records) {
                    var key = record.getPoiType().unwrapKey();
                    if (key.isEmpty()) {
                        continue;
                    }
                    CompoundTag poi = new CompoundTag();
                    poi.putInt("X", record.getPos().getX());
                    poi.putInt("Y", record.getPos().getY());
                    poi.putInt("Z", record.getPos().getZ());
                    poi.putString("Type", key.get().location().toString());
                    poiList.add(poi);
                    poiCount++;
                }
            }
        }
        CompoundTag poiRoot = new CompoundTag();
        poiRoot.put("Pois", poiList);
        try (OutputStream out = Files.newOutputStream(poiDir.resolve("pois.nbt"))) {
            NbtIo.writeCompressed(poiRoot, out);
        }

        List<McmapManifest.FileEntry> fileEntries = new ArrayList<>();
        List<Path> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(tempDir)) {
            walk.filter(Files::isRegularFile).sorted().forEach(files::add);
        }
        long uncompressed = 0;
        for (Path path : files) {
            String relative = tempDir.relativize(path).toString().replace('\\', '/');
            long fileSize = Files.size(path);
            fileEntries.add(new McmapManifest.FileEntry(relative, fileSize, sha256(path)));
            uncompressed += fileSize;
        }

        int minBlockY = level.getMinBuildHeight();
        int maxBlockYExclusive = minBlockY + level.getHeight();
        McmapManifest manifest = new McmapManifest(McmapManifest.FORMAT_VERSION, McmapManifest.FORMAT, MC_VERSION,
                dataVersion, origin, size, origin, size, minChunkX, minChunkZ, maxChunkX, maxChunkZ,
                minBlockY, maxBlockYExclusive, points, transfer, List.copyOf(fileEntries));

        Path zipTemp = exportDir.resolve(name + ".mcmap.tmp");
        Path target = MapStorage.exportPackage(name);
        Files.deleteIfExists(zipTemp);
        try {
            long uncompressedFinal = uncompressed;
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipTemp))) {
                byte[] manifestBytes = GSON.toJson(manifest.toJson()).getBytes(StandardCharsets.UTF_8);
                zip.putNextEntry(new ZipEntry("manifest.json"));
                zip.write(manifestBytes);
                zip.closeEntry();
                uncompressedFinal += manifestBytes.length;
                for (Path path : files) {
                    String relative = tempDir.relativize(path).toString().replace('\\', '/');
                    zip.putNextEntry(new ZipEntry(relative));
                    Files.copy(path, zip);
                    zip.closeEntry();
                }
            }
            try {
                Files.move(zipTemp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException exception) {
                Files.move(zipTemp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            long zipBytes = Files.size(target);
            return new Result(chunks, regions, entityCount, poiCount, 0, zipBytes, uncompressedFinal);
        } catch (IOException exception) {
            Files.deleteIfExists(zipTemp);
            throw exception;
        } finally {
            deleteRecursively(tempDir);
        }
    }

    private static Path sourceDimensionDir(ServerLevel level) {
        return ((ServerLevelsAccess) level.getServer()).getStorageSource().getDimensionPath(level.dimension());
    }

    private static void addUuid(Set<UUID> set, CompoundTag tag) {
        int[] raw = tag.getIntArray("UUID");
        if (raw.length == 4) {
            try {
                set.add(UUIDUtil.uuidFromIntArray(raw));
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void writeChunk(Path dir, RegionStorageInfo info, ChunkPos pos, CompoundTag tag,
                                   Map<String, RegionFile> open) throws IOException {
        String fileName = "r." + (pos.x >> 5) + "." + (pos.z >> 5) + ".mca";
        RegionFile region = open.get(fileName);
        if (region == null) {
            region = new RegionFile(info, dir.resolve(fileName), dir, false);
            open.put(fileName, region);
        }
        try (DataOutputStream out = region.getChunkDataOutputStream(pos)) {
            NbtIo.write(tag, out);
        }
    }

    private static void closeAll(Map<String, RegionFile> open) {
        for (RegionFile region : open.values()) {
            try {
                region.close();
            } catch (IOException exception) {
                VMDieCore.LOGGER.warn("关闭区域文件失败", exception);
            }
        }
        open.clear();
    }

    private static String sha256(Path path) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(path)) {
                byte[] buffer = new byte[1 << 16];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
            return McmapReader.hex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException("SHA-256 不可用", exception);
        }
    }

    private static void deleteRecursively(Path path) {
        if (!Files.exists(path)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(path)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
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
