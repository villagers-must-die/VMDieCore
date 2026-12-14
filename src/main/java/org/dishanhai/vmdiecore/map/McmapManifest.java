package org.dishanhai.vmdiecore.map;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** .mcmap 的 manifest：原点、尺寸、点位、中转方块。 */
public record McmapManifest(int formatVersion, BlockPos origin, Vec3i size,
                            Map<WaypointKey, List<BlockPos>> points, BlockPos transfer) {
    public static final int FORMAT_VERSION = 1;

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("format", "mcmap");
        json.addProperty("formatVersion", formatVersion);
        json.addProperty("minecraftVersion", "1.21.1");
        json.add("origin", array(origin.getX(), origin.getY(), origin.getZ()));
        json.add("size", array(size.getX(), size.getY(), size.getZ()));
        if (transfer != null) {
            json.add("transfer", array(transfer.getX(), transfer.getY(), transfer.getZ()));
        }
        JsonArray list = new JsonArray();
        points.forEach((key, positions) -> {
            for (BlockPos pos : positions) {
                JsonObject point = new JsonObject();
                point.addProperty("a", key.groupA());
                point.addProperty("b", key.groupB());
                point.addProperty("tag", key.tag());
                point.add("rel", array(pos.getX(), pos.getY(), pos.getZ()));
                list.add(point);
            }
        });
        json.add("points", list);
        return json;
    }

    public static McmapManifest fromJson(JsonObject json) {
        JsonArray originArray = json.getAsJsonArray("origin");
        BlockPos origin = new BlockPos(originArray.get(0).getAsInt(), originArray.get(1).getAsInt(), originArray.get(2).getAsInt());
        JsonArray sizeArray = json.getAsJsonArray("size");
        Vec3i size = new Vec3i(sizeArray.get(0).getAsInt(), sizeArray.get(1).getAsInt(), sizeArray.get(2).getAsInt());
        BlockPos transfer = null;
        if (json.has("transfer")) {
            JsonArray array = json.getAsJsonArray("transfer");
            transfer = new BlockPos(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
        }
        Map<WaypointKey, List<BlockPos>> points = new LinkedHashMap<>();
        if (json.has("points")) {
            for (var element : json.getAsJsonArray("points")) {
                JsonObject point = element.getAsJsonObject();
                WaypointKey key = new WaypointKey(point.get("a").getAsInt(), point.get("b").getAsInt(),
                        point.get("tag").getAsString());
                JsonArray rel = point.getAsJsonArray("rel");
                points.computeIfAbsent(key, ignored -> new ArrayList<>())
                        .add(new BlockPos(rel.get(0).getAsInt(), rel.get(1).getAsInt(), rel.get(2).getAsInt()));
            }
        }
        int version = json.has("formatVersion") ? json.get("formatVersion").getAsInt() : 1;
        return new McmapManifest(version, origin, size, points, transfer);
    }

    private static JsonArray array(int x, int y, int z) {
        JsonArray array = new JsonArray();
        array.add(x);
        array.add(y);
        array.add(z);
        return array;
    }
}
