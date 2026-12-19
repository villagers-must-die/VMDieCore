package org.dishanhai.vmdiecore.map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.neoforged.fml.loading.FMLPaths;
import org.dishanhai.vmdiecore.VMDieCore;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 地图文件读写。导出目录 {@code <版本目录>/local/vmd/map/export}，
 * 导入目录 {@code <版本目录>/local/vmd/map/import}。
 */
public final class MapStorage {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_-]{1,64}");

    /** 地图名白名单：只允许字母数字下划线短横，杜绝路径穿越。 */
    public static boolean validName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    private static Path resolve(String name) throws IOException {
        if (!validName(name)) {
            throw new IOException("非法地图名: " + name);
        }
        Path base = importDir().toAbsolutePath().normalize();
        Path dir = base.resolve(name).normalize();
        if (!dir.startsWith(base) || dir.equals(base) || !Files.isDirectory(dir)) {
            throw new IOException("地图不存在或越界: " + name);
        }
        return dir;
    }

    public static Path root() {
        return FMLPaths.GAMEDIR.get().resolve("local").resolve("vmd").resolve("map");
    }

    public static Path exportDir() {
        return root().resolve("export");
    }

    public static Path importDir() {
        return root().resolve("import");
    }

    /** 启动时就把两个目录建出来，避免「导出前不存在」的困惑；顺带清掉上次异常残留的临时目录。 */
    public static void ensureDirs() {
        try {
            Files.createDirectories(exportDir());
            Files.createDirectories(importDir());
            try (var stream = Files.list(exportDir())) {
                stream.filter(path -> path.getFileName().toString().endsWith(".tmp"))
                        .filter(Files::isDirectory)
                        .forEach(path -> {
                            try (var walk = Files.walk(path)) {
                                walk.sorted(java.util.Comparator.reverseOrder())
                                        .forEach(p -> {
                                            try {
                                                Files.deleteIfExists(p);
                                            } catch (IOException ignored) {
                                            }
                                        });
                            } catch (IOException ignored) {
                            }
                        });
            }
            VMDieCore.LOGGER.info("地图目录：{}", root().toAbsolutePath());
        } catch (IOException exception) {
            VMDieCore.LOGGER.warn("创建地图目录失败：{}", root().toAbsolutePath(), exception);
        }
    }

    public static void saveExport(String name, CompoundTag structure, BlockPos origin, Vec3i size,
                                  Map<WaypointKey, List<BlockPos>> points, BlockPos transfer) throws IOException {
        if (!validName(name)) {
            throw new IOException("非法地图名: " + name);
        }
        ensureDirs();
        Path dir = exportDir().resolve(name);
        Files.createDirectories(dir);
        try (OutputStream out = Files.newOutputStream(dir.resolve("structure.nbt"))) {
            NbtIo.writeCompressed(structure, out);
        }
        JsonObject json = new JsonObject();
        json.addProperty("name", name);
        json.add("origin", array(origin.getX(), origin.getY(), origin.getZ()));
        json.add("size", array(size.getX(), size.getY(), size.getZ()));
        if (transfer != null) {
            json.add("transfer", array(transfer.getX(), transfer.getY(), transfer.getZ()));
            json.add("transfer_offset", array(origin.getX() - transfer.getX(),
                    origin.getY() - transfer.getY(), origin.getZ() - transfer.getZ()));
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
        Files.writeString(dir.resolve("map.json"), GSON.toJson(json), StandardCharsets.UTF_8);
    }

    public static long exportBytes(String name) {
        try {
            return Files.size(exportDir().resolve(name).resolve("structure.nbt"));
        } catch (IOException exception) {
            return -1L;
        }
    }

    /** 列出导入目录下可用的地图名（.mcmap 文件，或旧版含 structure.nbt 的目录）。 */
    public static List<String> listImport() {
        ensureDirs();
        List<String> names = new ArrayList<>();
        Path dir = importDir();
        if (!Files.isDirectory(dir)) {
            return names;
        }
        try (var stream = Files.list(dir)) {
            stream.filter(path -> {
                String fileName = path.getFileName().toString();
                if (fileName.endsWith(".mcmap")) {
                    return validName(fileName.substring(0, fileName.length() - 6));
                }
                return Files.isDirectory(path) && validName(fileName)
                        && Files.isRegularFile(path.resolve("structure.nbt"));
            }).forEach(path -> {
                String fileName = path.getFileName().toString();
                names.add(fileName.endsWith(".mcmap") ? fileName.substring(0, fileName.length() - 6) : fileName);
            });
        } catch (IOException exception) {
            VMDieCore.LOGGER.warn("读取地图导入目录失败", exception);
        }
        names.sort(String::compareTo);
        return names;
    }

    public static Path exportPackage(String name) {
        return exportDir().resolve(name + ".mcmap");
    }

    public static Path importPackage(String name) throws IOException {
        if (!validName(name)) {
            throw new IOException("非法地图名: " + name);
        }
        Path file = importDir().toAbsolutePath().normalize().resolve(name + ".mcmap").normalize();
        if (!file.startsWith(importDir().toAbsolutePath().normalize()) || !Files.isRegularFile(file)) {
            throw new IOException("地图包不存在: " + name);
        }
        return file;
    }

    /** 旧版目录式地图包（structure.nbt + map.json）。 */
    public static Path importLegacyDir(String name) {
        return importDir().resolve(name);
    }

    public static boolean hasLegacy(String name) {
        return validName(name) && Files.isRegularFile(importLegacyDir(name).resolve("structure.nbt"));
    }

    /** 读取导入地图的结构与点位索引。索引坐标是相对导出原点的偏移。 */
    public static MapPackage loadImport(String name) throws IOException {
        Path dir = resolve(name);
        CompoundTag structure;
        try (InputStream in = Files.newInputStream(dir.resolve("structure.nbt"))) {
            structure = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
        }
        Map<WaypointKey, List<BlockPos>> points = new LinkedHashMap<>();
        Vec3i size = new Vec3i(0, 0, 0);
        BlockPos transfer = null;
        BlockPos origin = null;
        Path jsonPath = dir.resolve("map.json");
        if (Files.isRegularFile(jsonPath)) {
            JsonObject json = JsonParser.parseString(Files.readString(jsonPath, StandardCharsets.UTF_8)).getAsJsonObject();
            if (json.has("size")) {
                JsonArray array = json.getAsJsonArray("size");
                size = new Vec3i(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
            }
            if (json.has("origin")) {
                JsonArray array = json.getAsJsonArray("origin");
                origin = new BlockPos(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
            }
            if (json.has("transfer")) {
                JsonArray array = json.getAsJsonArray("transfer");
                transfer = new BlockPos(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt());
            }
            if (json.has("points")) {
                for (var element : json.getAsJsonArray("points")) {
                    JsonObject point = element.getAsJsonObject();
                    WaypointKey key = new WaypointKey(point.get("a").getAsInt(), point.get("b").getAsInt(), point.get("tag").getAsString());
                    JsonArray rel = point.getAsJsonArray("rel");
                    points.computeIfAbsent(key, ignored -> new ArrayList<>())
                            .add(new BlockPos(rel.get(0).getAsInt(), rel.get(1).getAsInt(), rel.get(2).getAsInt()));
                }
            }
        }
        return new MapPackage(name, structure, size, points, transfer,
                origin == null ? BlockPos.ZERO : origin);
    }

    private static JsonArray array(int x, int y, int z) {
        JsonArray array = new JsonArray();
        array.add(x);
        array.add(y);
        array.add(z);
        return array;
    }

    private MapStorage() {
    }
}
