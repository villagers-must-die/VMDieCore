package org.dishanhai.vmdiecore.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class VMDConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.IntValue MAX_DUNGEONS;
    public static final ModConfigSpec.BooleanValue CONSOLE_REQUIRE_OP;
    public static final ModConfigSpec.IntValue MAP_MAX_CHUNKS;
    public static final ModConfigSpec.IntValue MAP_MAX_ARCHIVE_ENTRIES;
    public static final ModConfigSpec.IntValue MAP_MAX_ARCHIVE_MEGABYTES;
    public static final ModConfigSpec.BooleanValue MAP_ALLOW_CHUNK_GENERATION;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.push("dungeon");
        MAX_DUNGEONS = builder
                .comment("同时存在的地牢数量上限，超出后淘汰最早创建的")
                .defineInRange("maxDungeons", 8, 1, 64);
        builder.pop();
        builder.push("console");
        CONSOLE_REQUIRE_OP = builder
                .comment("地牢控制台是否要求 OP 权限")
                .define("requireOp", true);
        builder.pop();
        builder.push("map");
        MAP_MAX_CHUNKS = builder
                .comment("单张地图允许覆盖的区块数量上限（.mcmap 按区块导出，不再按方块体积限制）")
                .defineInRange("maxChunks", 4096, 1, 65536);
        MAP_MAX_ARCHIVE_ENTRIES = builder
                .comment("导入 .mcmap 时允许的最大 ZIP 条目数")
                .defineInRange("maxArchiveEntries", 8192, 16, 65536);
        MAP_MAX_ARCHIVE_MEGABYTES = builder
                .comment("导入 .mcmap 时允许解压的总字节上限（MB）")
                .defineInRange("maxArchiveMegabytes", 512, 1, 16384);
        MAP_ALLOW_CHUNK_GENERATION = builder
                .comment("导出时是否允许加载/生成尚未生成的区块；默认 false，遇到未生成区块会报错并列出坐标")
                .define("allowChunkGeneration", false);
        builder.pop();
        SPEC = builder.build();
    }

    public static int maxDungeons() {
        return MAX_DUNGEONS.get();
    }

    public static boolean consoleRequireOp() {
        return CONSOLE_REQUIRE_OP.get();
    }

    public static int mapMaxChunks() {
        return MAP_MAX_CHUNKS.get();
    }

    public static int mapMaxArchiveEntries() {
        return MAP_MAX_ARCHIVE_ENTRIES.get();
    }

    public static int mapMaxArchiveMegabytes() {
        return MAP_MAX_ARCHIVE_MEGABYTES.get();
    }

    public static boolean mapAllowChunkGeneration() {
        return MAP_ALLOW_CHUNK_GENERATION.get();
    }

    private VMDConfig() {
    }
}
