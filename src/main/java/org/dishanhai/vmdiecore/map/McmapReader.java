package org.dishanhai.vmdiecore.map;

import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 读取 .mcmap：manifest.json + region/*.mca。 */
public final class McmapReader {

    public static McmapManifest readManifest(Path file) throws IOException {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            ZipEntry entry = zip.getEntry("manifest.json");
            if (entry == null) {
                throw new IOException("缺少 manifest.json: " + file.getFileName());
            }
            try (InputStream in = zip.getInputStream(entry)) {
                return McmapManifest.fromJson(JsonParser.parseString(
                        new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject());
            }
        }
    }

    /** 把 region/*.mca 解压到目标维度目录，返回文件数。 */
    public static int extractRegions(Path file, Path dimensionDir) throws IOException {
        Path base = dimensionDir.toAbsolutePath().normalize();
        Files.createDirectories(base.resolve("region"));
        int count = 0;
        try (ZipFile zip = new ZipFile(file.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();
                if (!name.startsWith("region/") || !name.endsWith(".mca")) {
                    continue;
                }
                Path out = base.resolve(name).normalize();
                if (!out.startsWith(base)) {
                    throw new IOException("非法压缩条目: " + name);
                }
                Files.createDirectories(out.getParent());
                try (InputStream in = zip.getInputStream(entry)) {
                    Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                }
                count++;
            }
        }
        return count;
    }

    public static long bytes(Path file) {
        try {
            return Files.size(file);
        } catch (IOException exception) {
            return -1L;
        }
    }

    private McmapReader() {
    }
}
