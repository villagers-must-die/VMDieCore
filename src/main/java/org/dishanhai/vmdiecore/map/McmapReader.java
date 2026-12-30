package org.dishanhai.vmdiecore.map;

import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import org.dishanhai.vmdiecore.VMDieCore;
import org.dishanhai.vmdiecore.config.VMDConfig;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 读取并校验 .mcmap：manifest v2（manifest + region + entities + poi），兼容 v1（仅 region）。 */
public final class McmapReader {
    private static final long MAX_MANIFEST_BYTES = 1L << 20;
    private static final Pattern CONTENT_ENTRY = Pattern.compile(
            "region/r\\.-?\\d+\\.-?\\d+\\.mca|entities/r\\.-?\\d+\\.-?\\d+\\.mca|poi/pois\\.nbt");
    private static final int MAX_COORD = 30_000_000;
    private static final int MAX_Y = 2048;

    public record PoiEntry(BlockPos pos, ResourceLocation type) {
    }

    /** 完整校验：ZIP 结构、manifest、版本、坐标、区块数、文件哈希、region 覆盖范围。 */
    public static McmapManifest validate(Path file) throws IOException {
        int maxEntries = VMDConfig.mapMaxArchiveEntries();
        long maxTotal = (long) VMDConfig.mapMaxArchiveMegabytes() * 1024L * 1024L;
        try (ZipFile zip = new ZipFile(file.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            Set<String> names = new LinkedHashSet<>();
            int count = 0;
            long total = 0;
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (++count > maxEntries) {
                    throw new IOException("ZIP 条目数超过上限 " + maxEntries);
                }
                if (entry.isDirectory()) {
                    throw new IOException("ZIP 不允许目录条目: " + name);
                }
                if (!names.add(name)) {
                    throw new IOException("ZIP 存在重复条目: " + name);
                }
                if (name.equals("manifest.json")) {
                    if (entry.getSize() > MAX_MANIFEST_BYTES) {
                        throw new IOException("manifest.json 过大");
                    }
                    continue;
                }
                if (!CONTENT_ENTRY.matcher(name).matches()) {
                    throw new IOException("ZIP 包含不允许的条目: " + name);
                }
                long declared = entry.getSize();
                if (declared < 0 || declared > maxTotal) {
                    throw new IOException("ZIP 条目大小非法: " + name);
                }
                total += declared;
                if (total > maxTotal) {
                    throw new IOException("ZIP 解压总大小超过上限 " + maxTotal + " 字节");
                }
            }
            if (!names.contains("manifest.json")) {
                throw new IOException(".mcmap 缺少 manifest.json");
            }
            McmapManifest manifest = readManifest(zip);
            validateManifest(manifest);
            if (manifest.formatVersion() >= 2) {
                validateFiles(zip, manifest, names);
            }
            validateRegionEntries(manifest, names);
            return manifest;
        }
    }

    private static McmapManifest readManifest(ZipFile zip) throws IOException {
        ZipEntry entry = zip.getEntry("manifest.json");
        if (entry == null) {
            throw new IOException(".mcmap 缺少 manifest.json");
        }
        try (InputStream in = zip.getInputStream(entry)) {
            byte[] bytes = in.readNBytes((int) MAX_MANIFEST_BYTES + 1);
            if (bytes.length > MAX_MANIFEST_BYTES) {
                throw new IOException("manifest.json 过大");
            }
            return McmapManifest.fromJson(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (RuntimeException exception) {
            throw new IOException("manifest.json 解析失败: " + exception.getMessage(), exception);
        }
    }

    private static void validateManifest(McmapManifest m) throws IOException {
        if (!McmapManifest.FORMAT.equals(m.format())) {
            throw new IOException("未知地图格式: " + m.format());
        }
        if (m.formatVersion() != 1 && m.formatVersion() != McmapManifest.FORMAT_VERSION) {
            throw new IOException("不支持的 formatVersion: " + m.formatVersion());
        }
        if (m.formatVersion() >= 2) {
            if (!"1.21.1".equals(m.minecraftVersion())) {
                throw new IOException("不支持的 minecraftVersion: " + m.minecraftVersion());
            }
            if (m.minBlockY() >= m.maxBlockYExclusive() || m.minBlockY() < -MAX_Y || m.maxBlockYExclusive() > MAX_Y) {
                throw new IOException("快照高度范围非法");
            }
        }
        validateBox(m.origin(), m.size(), "origin/size");
        validateBox(m.selectionOrigin(), m.selectionSize(), "selection");
        int[] bounds = chunkBounds(m.origin(), m.size());
        if (m.formatVersion() >= 2 && (m.minChunkX() != bounds[0] || m.minChunkZ() != bounds[1]
                || m.maxChunkX() != bounds[2] || m.maxChunkZ() != bounds[3])) {
            throw new IOException("snapshot 区块范围与 origin/size 不一致");
        }
        long chunks = (long) (m.maxChunkX() - m.minChunkX() + 1) * (m.maxChunkZ() - m.minChunkZ() + 1);
        if (chunks <= 0 || chunks > VMDConfig.mapMaxChunks()) {
            throw new IOException("地图区块数 " + chunks + " 超过上限 " + VMDConfig.mapMaxChunks());
        }
    }

    private static void validateBox(BlockPos origin, Vec3i size, String field) throws IOException {
        if (size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) {
            throw new IOException(field + " 尺寸非法");
        }
        long minX = origin.getX();
        long minY = origin.getY();
        long minZ = origin.getZ();
        long maxX = minX + size.getX() - 1L;
        long maxY = minY + size.getY() - 1L;
        long maxZ = minZ + size.getZ() - 1L;
        if (Math.abs(minX) > MAX_COORD || Math.abs(maxX) > MAX_COORD
                || Math.abs(minZ) > MAX_COORD || Math.abs(maxZ) > MAX_COORD
                || Math.abs(minY) > MAX_Y || Math.abs(maxY) > MAX_Y) {
            throw new IOException(field + " 坐标越界");
        }
        if ((long) origin.getX() + size.getX() - 1 != maxX) {
            throw new IOException(field + " 坐标溢出");
        }
    }

    private static void validateFiles(ZipFile zip, McmapManifest manifest, Set<String> names) throws IOException {
        Set<String> listed = new HashSet<>();
        for (McmapManifest.FileEntry file : manifest.files()) {
            String path = file.path();
            if (!listed.add(path)) {
                throw new IOException("manifest.files 重复条目: " + path);
            }
            if (!CONTENT_ENTRY.matcher(path).matches()) {
                throw new IOException("manifest.files 不允许的路径: " + path);
            }
            ZipEntry entry = zip.getEntry(path);
            if (entry == null) {
                throw new IOException("manifest 声明的文件缺失: " + path);
            }
            if (file.size() != entry.getSize()) {
                throw new IOException("文件大小与 manifest 不一致: " + path);
            }
            DigestResult digest = digest(zip.getInputStream(entry));
            if (digest.bytes != file.size() || !digest.sha256.equalsIgnoreCase(file.sha256())) {
                throw new IOException("SHA-256 校验失败: " + path);
            }
        }
        for (String name : names) {
            if (!name.equals("manifest.json") && !listed.contains(name)) {
                throw new IOException("ZIP 包含未在 manifest.files 声明的条目: " + name);
            }
        }
    }

    private static void validateRegionEntries(McmapManifest manifest, Set<String> names) throws IOException {
        Set<String> expected = new HashSet<>();
        for (int cx = manifest.minChunkX(); cx <= manifest.maxChunkX(); cx++) {
            for (int cz = manifest.minChunkZ(); cz <= manifest.maxChunkZ(); cz++) {
                expected.add("region/r." + (cx >> 5) + "." + (cz >> 5) + ".mca");
            }
        }
        Set<String> actual = new HashSet<>();
        for (String name : names) {
            if (name.startsWith("region/")) {
                actual.add(name);
            }
        }
        if (!actual.equals(expected)) {
            throw new IOException("region 文件清单与快照区块范围不一致（缺少/多出 region）");
        }
    }

    private record DigestResult(long bytes, String sha256) {
    }

    private static DigestResult digest(InputStream in) throws IOException {
        try (in) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[1 << 16];
            long bytes = 0;
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
                bytes += read;
            }
            return new DigestResult(bytes, hex(digest.digest()));
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException("SHA-256 不可用", exception);
        }
    }

    public static String hex(byte[] bytes) {
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            builder.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return builder.toString();
    }

    /** 把 region/ 与 entities/ 解压到目标维度目录（manifest 与 poi 不落盘到维度目录）。 */
    public static void extract(Path file, Path dimensionDir) throws IOException {
        Path base = dimensionDir.toAbsolutePath().normalize();
        Files.createDirectories(base);
        try (ZipFile zip = new ZipFile(file.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.startsWith("region/") && !name.startsWith("entities/")) {
                    continue;
                }
                if (!CONTENT_ENTRY.matcher(name).matches()) {
                    throw new IOException("非法条目: " + name);
                }
                Path out = base.resolve(name).normalize();
                if (!out.startsWith(base)) {
                    throw new IOException("非法路径: " + name);
                }
                Files.createDirectories(out.getParent());
                try (InputStream in = zip.getInputStream(entry)) {
                    Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    /** 解压后逐区块确认 region 可读、坐标匹配、快照区块无缺失。 */
    public static void verifyRegionChunks(Path dimensionDir, McmapManifest manifest) throws IOException {
        Path regionDir = dimensionDir.resolve("region");
        RegionStorageInfo info = new RegionStorageInfo("mcmap", Level.OVERWORLD, "region");
        Map<String, RegionFile> open = new HashMap<>();
        List<String> missing = new ArrayList<>();
        try {
            for (int cx = manifest.minChunkX(); cx <= manifest.maxChunkX(); cx++) {
                for (int cz = manifest.minChunkZ(); cz <= manifest.maxChunkZ(); cz++) {
                    String fileName = "r." + (cx >> 5) + "." + (cz >> 5) + ".mca";
                    RegionFile region = open.computeIfAbsent(fileName, name -> {
                        try {
                            return new RegionFile(info, regionDir.resolve(name), regionDir, false);
                        } catch (IOException exception) {
                            throw new UncheckedIOException(exception);
                        }
                    });
                    ChunkPos pos = new ChunkPos(cx, cz);
                    if (!region.doesChunkExist(pos)) {
                        missing.add(pos.x + "," + pos.z);
                        continue;
                    }
                    try (DataInputStream in = region.getChunkDataInputStream(pos)) {
                        if (in == null) {
                            missing.add(pos.x + "," + pos.z);
                            continue;
                        }
                        CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
                        if (tag.getInt("xPos") != cx || tag.getInt("zPos") != cz) {
                            throw new IOException("区块位置不匹配: " + pos);
                        }
                    }
                }
            }
        } catch (UncheckedIOException exception) {
            throw exception.getCause();
        } finally {
            for (RegionFile region : open.values()) {
                try {
                    region.close();
                } catch (IOException ignored) {
                }
            }
        }
        if (!missing.isEmpty()) {
            List<String> sample = missing.subList(0, Math.min(20, missing.size()));
            throw new IOException("region 缺少 " + missing.size() + " 个快照区块: " + sample
                    + (missing.size() > 20 ? " ..." : ""));
        }
    }

    /** 读取 poi/pois.nbt（自定义列表格式）；文件不存在返回空。 */
    public static List<PoiEntry> readPois(Path file) throws IOException {
        List<PoiEntry> result = new ArrayList<>();
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry entry = zip.getEntry("poi/pois.nbt");
            if (entry == null) {
                return result;
            }
            try (InputStream in = zip.getInputStream(entry)) {
                CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
                ListTag list = tag.getList("Pois", Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag poi = list.getCompound(i);
                    ResourceLocation type = ResourceLocation.tryParse(poi.getString("Type"));
                    if (type == null) {
                        continue;
                    }
                    result.add(new PoiEntry(new BlockPos(poi.getInt("X"), poi.getInt("Y"), poi.getInt("Z")), type));
                }
            }
        }
        return result;
    }

    public static long bytes(Path file) {
        try {
            return Files.size(file);
        } catch (IOException exception) {
            return -1L;
        }
    }

    public static int[] chunkBounds(BlockPos origin, Vec3i size) {
        return new int[]{
                origin.getX() >> 4,
                origin.getZ() >> 4,
                (origin.getX() + size.getX() - 1) >> 4,
                (origin.getZ() + size.getZ() - 1) >> 4
        };
    }

    private McmapReader() {
    }
}
