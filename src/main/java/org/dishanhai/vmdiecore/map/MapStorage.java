package org.dishanhai.vmdiecore.map;

import org.dishanhai.vmdiecore.VMDieCore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 地图文件目录与路径校验。
 * 导出目录 {@code <版本目录>/local/vmd/map/export}，导入目录 {@code <版本目录>/local/vmd/map/import}。
 * 现行格式只有 .mcmap（旧版 structure.nbt 目录不再可导入，也不在列表中显示）。
 */
public final class MapStorage {
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    /** 地图名白名单：只允许字母数字下划线短横，杜绝路径穿越。 */
    public static boolean validName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    public static Path root() {
        return net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("local").resolve("vmd").resolve("map");
    }

    public static Path exportDir() {
        return root().resolve("export");
    }

    public static Path importDir() {
        return root().resolve("import");
    }

    /** 启动时创建两个目录，并清理上次异常中断留下的导出临时目录。 */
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

    /** 导出目标（.mcmap，正式文件）。 */
    public static Path exportPackage(String name) {
        return exportDir().resolve(name + ".mcmap");
    }

    /** 按名字解析导入目录中的 .mcmap；名字非法、越界或文件不存在时抛出异常。 */
    public static Path importPackage(String name) throws IOException {
        if (!validName(name)) {
            throw new IOException("非法地图名: " + name);
        }
        Path base = importDir().toAbsolutePath().normalize();
        Path file = base.resolve(name + ".mcmap").normalize();
        if (!file.startsWith(base) || !Files.isRegularFile(file)) {
            throw new IOException("地图包不存在: " + name);
        }
        return file;
    }

    /** 列出导入目录中可导入的 .mcmap 名称。 */
    public static List<String> listImport() {
        ensureDirs();
        List<String> names = new ArrayList<>();
        Path dir = importDir();
        if (!Files.isDirectory(dir)) {
            return names;
        }
        try (var stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                    .forEach(path -> {
                        String fileName = path.getFileName().toString();
                        if (fileName.endsWith(".mcmap")) {
                            String base = fileName.substring(0, fileName.length() - 6);
                            if (validName(base)) {
                                names.add(base);
                            }
                        }
                    });
        } catch (IOException exception) {
            VMDieCore.LOGGER.warn("读取地图导入目录失败", exception);
        }
        names.sort(String::compareTo);
        return names;
    }

    private MapStorage() {
    }
}
