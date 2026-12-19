package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.dishanhai.vmdiecore.VMDieCore;
import org.dishanhai.vmdiecore.api.DungeonProfile;
import org.dishanhai.vmdiecore.api.GeneratorSettings;
import org.dishanhai.vmdiecore.config.VMDConfig;
import org.dishanhai.vmdiecore.mixin.ServerLevelsAccess;
import org.dishanhai.vmdiecore.world.DungeonLevel;
import org.dishanhai.vmdiecore.world.DungeonLevelFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 地图维度服务：读取 .mcmap，预置 region 文件后创建维度，建立点位索引并传送。
 */
public final class MapService {
    private static final long DAY_TIME = 1000L;
    private static int nextId = 9000;

    private static DungeonLevel level;
    private static String currentMap;
    private static Map<WaypointKey, List<BlockPos>> index = Map.of();
    private static BlockPos transfer;
    private static boolean busy;

    public static String currentMap() {
        return currentMap;
    }

    public static boolean hasMap() {
        return level != null;
    }

    public static boolean isBusy() {
        return busy;
    }

    /** 区块范围：最大区块用 size - 1 计算，避免边界多算一个区块。 */
    public static int[] chunkBounds(BlockPos origin, int sizeX, int sizeZ) {
        return new int[]{
                origin.getX() >> 4,
                origin.getZ() >> 4,
                (origin.getX() + sizeX - 1) >> 4,
                (origin.getZ() + sizeZ - 1) >> 4
        };
    }

    /** 只创建地图维度并铺入 region 文件，不传送玩家。 */
    public static boolean create(ServerPlayer player, String mapName) {
        long timerStart = System.nanoTime();
        if (busy) {
            return false;
        }
        if (!MapStorage.validName(mapName)) {
            VMDieCore.LOGGER.warn("拒绝非法地图名：{}", mapName);
            return false;
        }
        Path file;
        McmapManifest manifest;
        try {
            file = MapStorage.importPackage(mapName);
            manifest = McmapReader.readManifest(file);
        } catch (IOException exception) {
            VMDieCore.LOGGER.warn("读取地图包 {} 失败", mapName, exception);
            return false;
        }
        long volume = (long) manifest.size().getX() * manifest.size().getY() * manifest.size().getZ();
        int cap = VMDConfig.mapMaxChunks();
        int[] range = chunkBounds(manifest.origin(), manifest.size().getX(), manifest.size().getZ());
        int chunks = (range[2] - range[0] + 1) * (range[3] - range[1] + 1);
        if (manifest.size().getX() <= 0 || manifest.size().getY() <= 0 || manifest.size().getZ() <= 0 || chunks > cap) {
            VMDieCore.LOGGER.warn("地图 {} 尺寸非法或区块数超限：{} / 上限 {}", mapName, chunks, cap);
            return false;
        }
        long loadedAt = System.nanoTime();
        busy = true;
        try {
            destroy();
            int id = nextId++;
            ResourceKey<Level> key = DungeonLevelFactory.key(id);
            Path dimensionDir = ((ServerLevelsAccess) player.server).getStorageSource().getDimensionPath(key);
            int regions;
            try {
                regions = McmapReader.extractRegions(file, dimensionDir);
            } catch (IOException exception) {
                VMDieCore.LOGGER.warn("解压地图包 {} 失败", mapName, exception);
                return false;
            }
            long extractedAt = System.nanoTime();
            DungeonProfile profile = new DungeonProfile(
                    id("map_dimension"),
                    ResourceLocation.withDefaultNamespace("overworld"),
                    new GeneratorSettings.Empty(),
                    DAY_TIME,
                    new DungeonProfile.Anchor(32, -44, -26),
                    new DungeonProfile.Jigsaw(20, 8, false),
                    48,
                    new DungeonProfile.Landing(3, ResourceLocation.withDefaultNamespace("stone")));
            DungeonLevel created = DungeonLevelFactory.revive(player.server, id, key, manifest.origin(), profile,
                    player.server.overworld().getRandom().nextLong());
            ((ServerLevelsAccess) player.server).getLevelsMap().put(created.dimension(), created);
            player.server.markWorldsDirty();
            NeoForge.EVENT_BUS.post(new LevelEvent.Load(created));
            created.setDayTime(DAY_TIME);
            level = created;
            currentMap = mapName;
            long levelAt = System.nanoTime();

            Map<WaypointKey, List<BlockPos>> absolute = new LinkedHashMap<>();
            manifest.points().forEach((waypoint, positions) -> {
                List<BlockPos> moved = new ArrayList<>();
                for (BlockPos rel : positions) {
                    moved.add(manifest.origin().offset(rel));
                }
                absolute.put(waypoint, moved);
            });
            index = absolute;
            transfer = manifest.transfer();
            VMDieCore.LOGGER.info("[map] import {} volume={} regions={} read={}ms extract={}ms level={}ms points={}",
                    mapName, volume, regions, (loadedAt - timerStart) / 1_000_000L,
                    (extractedAt - loadedAt) / 1_000_000L, (levelAt - extractedAt) / 1_000_000L, pointCount());
            return true;
        } finally {
            busy = false;
        }
    }

    /** 进入地图维度：先落中转点，再二次传送到数据组点位。 */
    public static boolean enter(ServerPlayer player, WaypointKey key) {
        if (level == null) {
            return false;
        }
        level.setDayTime(DAY_TIME);
        BlockPos drop = transfer == null ? level.getSharedSpawnPos() : transfer;
        player.teleportTo(level, drop.getX() + 0.5D, drop.getY() + 1.0D, drop.getZ() + 0.5D,
                player.getYRot(), player.getXRot());
        List<BlockPos> candidates = index.get(key);
        if (candidates == null || candidates.isEmpty()) {
            BaseAnchor.teleportHome(player);
            player.displayClientMessage(
                    net.minecraft.network.chat.Component.translatable("message.vmdiecore.map.no_point", key.display()), true);
            return false;
        }
        BlockPos target = candidates.getFirst();
        player.teleportTo(level, target.getX() + 0.5D, target.getY() + 1.0D, target.getZ() + 0.5D,
                player.getYRot(), player.getXRot());
        return true;
    }

    /** 基地方块使用：有地图维度且该玩家有上次选择时进入。 */
    public static boolean tryEnter(ServerPlayer player) {
        if (level == null || busy) {
            return false;
        }
        return enter(player, MapConsoleData.read(player));
    }

    /** 服务器停止时清理临时地图维度，避免留下无人认领的维度目录。 */
    public static void shutdown() {
        if (level == null) {
            return;
        }
        DungeonLevel dying = level;
        MinecraftServer server = dying.getServer();
        ResourceKey<Level> key = dying.dimension();
        ((ServerLevelsAccess) server).getLevelsMap().remove(key);
        level = null;
        index = Map.of();
        transfer = null;
        currentMap = null;
        release(server, dying, key);
    }

    /** 与 DungeonPool 一致的安全卸载：送走玩家、移除维度、延迟关闭存储并删目录。 */
    public static void destroy() {
        if (level == null) {
            return;
        }
        DungeonLevel dying = level;
        MinecraftServer server = dying.getServer();
        for (ServerPlayer player : List.copyOf(dying.players())) {
            BaseAnchor.teleportHome(player);
        }
        ResourceKey<Level> key = dying.dimension();
        ((ServerLevelsAccess) server).getLevelsMap().remove(key);
        server.markWorldsDirty();
        NeoForge.EVENT_BUS.post(new LevelEvent.Unload(dying));
        level = null;
        index = Map.of();
        transfer = null;
        currentMap = null;
        if (server.isRunning()) {
            server.execute(() -> release(server, dying, key));
        } else {
            release(server, dying, key);
        }
    }

    private static void release(MinecraftServer server, DungeonLevel dying, ResourceKey<Level> key) {
        try {
            dying.close();
        } catch (IOException exception) {
            VMDieCore.LOGGER.warn("关闭地图维度 {} 失败", key.location(), exception);
        }
        Path dir = ((ServerLevelsAccess) server).getStorageSource().getDimensionPath(key);
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (var stream = Files.walk(dir)) {
            stream.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException exception) {
                    VMDieCore.LOGGER.warn("删除 {} 失败", path, exception);
                }
            });
        } catch (IOException exception) {
            VMDieCore.LOGGER.warn("清理地图维度目录 {} 失败", dir, exception);
        }
    }

    public static int pointCount() {
        return index.values().stream().mapToInt(List::size).sum();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(VMDieCore.MOD_ID, path);
    }

    private MapService() {
    }
}
