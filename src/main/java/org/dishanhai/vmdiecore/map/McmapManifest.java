package org.dishanhai.vmdiecore.map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import org.dishanhai.vmdiecore.VMDieCore;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * .mcmap 的 manifest（v2）。
 *
 * 顶层 origin/size 仍表示导出请求选区（与 v1 兼容）；snapshot 描述实际导出范围
 * （chunk_column 模式：X/Z 按覆盖到的完整区块柱，Y 为整个维度高度）。
 */
public record McmapManifest(
        int formatVersion,
        String format,
        String minecraftVersion,
        int dataVersion,
        BlockPos origin,
        Vec3i size,
        BlockPos selectionOrigin,
        Vec3i selectionSize,
        int minChunkX, int minChunkZ, int maxChunkX, int maxChunkZ,
        int minBlockY, int maxBlockYExclusive,
        Map<WaypointKey, List<BlockPos>> points,
        BlockPos transfer,
        List<FileEntry> files) {

    public static final String FORMAT = "mcmap";
    public static final int FORMAT_VERSION = 2;

    /** 支持导出的数据能力列表（必须与实际写入内容一致）。 */
    public static final List<String> FEATURES = List.of(
            "blocks", "block_entities", "biomes", "heightmaps", "light",
            "scheduled_ticks", "entities", "poi", "waypoints", "transfer");

    public record FileEntry(String path, long size, String sha256) {
    }

    public int pointCount() {
        return points.values().stream().mapToInt(List::size).sum();
    }

    public boolean legacy() {
        return formatVersion < FORMAT_VERSION;
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("format", format);
        json.addProperty("formatVersion", formatVersion);
        json.addProperty("minecraftVersion", minecraftVersion);
        json.addProperty("dataVersion", dataVersion);
        json.add("origin", array(origin));
        json.add("size", array(size));

        JsonObject selection = new JsonObject();
        selection.add("origin", array(selectionOrigin));
        selection.add("size", array(selectionSize));
        json.add("selection", selection);

        JsonObject snapshot = new JsonObject();
        snapshot.addProperty("mode", "chunk_column");
        snapshot.add("minChunk", array(minChunkX, minChunkZ));
        snapshot.add("maxChunk", array(maxChunkX, maxChunkZ));
        snapshot.add("minBlock", array(minChunkX * 16, minBlockY, minChunkZ * 16));
        snapshot.add("maxBlockExclusive", array((maxChunkX + 1) * 16, maxBlockYExclusive, (maxChunkZ + 1) * 16));
        json.add("snapshot", snapshot);

        JsonArray features = new JsonArray();
        for (String feature : FEATURES) {
            features.add(feature);
        }
        json.add("features", features);
        json.add("dependencies", new JsonArray());

        if (transfer != null) {
            json.add("transfer", array(transfer));
        }
        JsonArray list = new JsonArray();
        points.forEach((key, positions) -> {
            for (BlockPos pos : positions) {
                JsonObject point = new JsonObject();
                point.addProperty("a", key.groupA());
                point.addProperty("b", key.groupB());
                point.addProperty("tag", key.tag());
                point.add("rel", array(pos));
                list.add(point);
            }
        });
        json.add("points", list);

        JsonArray filesArray = new JsonArray();
        for (FileEntry entry : files) {
            JsonObject file = new JsonObject();
            file.addProperty("path", entry.path());
            file.addProperty("size", entry.size());
            file.addProperty("sha256", entry.sha256());
            filesArray.add(file);
        }
        json.add("files", filesArray);
        return json;
    }

    public static McmapManifest fromJson(JsonObject json) throws IOException {
        int formatVersion = json.has("formatVersion") ? json.get("formatVersion").getAsInt() : 1;
        String format = json.has("format") ? json.get("format").getAsString() : FORMAT;
        String minecraftVersion = json.has("minecraftVersion") ? json.get("minecraftVersion").getAsString() : "";
        int dataVersion = json.has("dataVersion") ? json.get("dataVersion").getAsInt() : 0;

        BlockPos origin = readPos(json.getAsJsonArray("origin"), "origin");
        Vec3i size = readVec(json.getAsJsonArray("size"), "size");

        BlockPos selectionOrigin = origin;
        Vec3i selectionSize = size;
        if (json.has("selection")) {
            JsonObject selection = json.getAsJsonObject("selection");
            selectionOrigin = readPos(selection.getAsJsonArray("origin"), "selection.origin");
            selectionSize = readVec(selection.getAsJsonArray("size"), "selection.size");
        }

        int minChunkX = origin.getX() >> 4;
        int minChunkZ = origin.getZ() >> 4;
        int maxChunkX = (origin.getX() + size.getX() - 1) >> 4;
        int maxChunkZ = (origin.getZ() + size.getZ() - 1) >> 4;
        int minBlockY = 0;
        int maxBlockYExclusive = 0;
        if (json.has("snapshot")) {
            JsonObject snapshot = json.getAsJsonObject("snapshot");
            if (snapshot.has("minChunk")) {
                JsonArray array = snapshot.getAsJsonArray("minChunk");
                minChunkX = array.get(0).getAsInt();
                minChunkZ = array.get(1).getAsInt();
            }
            if (snapshot.has("maxChunk")) {
                JsonArray array = snapshot.getAsJsonArray("maxChunk");
                maxChunkX = array.get(0).getAsInt();
                maxChunkZ = array.get(1).getAsInt();
            }
            if (snapshot.has("minBlock")) {
                minBlockY = snapshot.getAsJsonArray("minBlock").get(1).getAsInt();
            }
            if (snapshot.has("maxBlockExclusive")) {
                maxBlockYExclusive = snapshot.getAsJsonArray("maxBlockExclusive").get(1).getAsInt();
            }
        }

        BlockPos transfer = null;
        if (json.has("transfer") && !json.get("transfer").isJsonNull()) {
            transfer = readPos(json.getAsJsonArray("transfer"), "transfer");
        }
        Map<WaypointKey, List<BlockPos>> points = new LinkedHashMap<>();
        if (json.has("points")) {
            for (JsonElement element : json.getAsJsonArray("points")) {
                JsonObject point = element.getAsJsonObject();
                WaypointKey key = new WaypointKey(point.get("a").getAsInt(), point.get("b").getAsInt(),
                        point.get("tag").getAsString());
                if (!key.valid()) {
                    throw new IOException("manifest 包含非法点位数据组");
                }
                points.computeIfAbsent(key, ignored -> new ArrayList<>())
                        .add(readPos(point.getAsJsonArray("rel"), "points.rel"));
            }
        }
        List<FileEntry> files = new ArrayList<>();
        if (json.has("files")) {
            for (JsonElement element : json.getAsJsonArray("files")) {
                JsonObject file = element.getAsJsonObject();
                String path = file.get("path").getAsString();
                long sizeValue = file.has("size") ? file.get("size").getAsLong() : -1L;
                String sha256 = file.has("sha256") ? file.get("sha256").getAsString() : "";
                files.add(new FileEntry(path, sizeValue, sha256));
            }
        }
        return new McmapManifest(formatVersion, format, minecraftVersion, dataVersion,
                origin, size, selectionOrigin, selectionSize,
                minChunkX, minChunkZ, maxChunkX, maxChunkZ, minBlockY, maxBlockYExclusive,
                points, transfer, List.copyOf(files));
    }

    private static BlockPos readPos(JsonArray array, String field) throws IOException {
        Vec3i vec = readVec(array, field);
        return new BlockPos(vec.getX(), vec.getY(), vec.getZ());
    }

    private static Vec3i readVec(JsonArray array, String field) throws IOException {
        if (array == null || array.size() != 3) {
            throw new IOException("manifest 字段非法: " + field);
        }
        long x = array.get(0).getAsLong();
        long y = array.get(1).getAsLong();
        long z = array.get(2).getAsLong();
        if (Math.abs(x) > Integer.MAX_VALUE || Math.abs(y) > Integer.MAX_VALUE || Math.abs(z) > Integer.MAX_VALUE) {
            throw new IOException("manifest 坐标越界: " + field);
        }
        return new Vec3i((int) x, (int) y, (int) z);
    }

    private static JsonArray array(BlockPos pos) {
        return array(pos.getX(), pos.getY(), pos.getZ());
    }

    private static JsonArray array(Vec3i vec) {
        return array(vec.getX(), vec.getY(), vec.getZ());
    }

    private static JsonArray array(int a, int b) {
        JsonArray array = new JsonArray();
        array.add(a);
        array.add(b);
        return array;
    }

    private static JsonArray array(int x, int y, int z) {
        JsonArray array = new JsonArray();
        array.add(x);
        array.add(y);
        array.add(z);
        return array;
    }
}
