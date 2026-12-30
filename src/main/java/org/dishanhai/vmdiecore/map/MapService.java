package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.dishanhai.vmdiecore.VMDieCore;
import org.dishanhai.vmdiecore.api.DungeonProfile;
import org.dishanhai.vmdiecore.api.GeneratorSettings;
import org.dishanhai.vmdiecore.mixin.ServerLevelsAccess;
import org.dishanhai.vmdiecore.world.DungeonLevel;
import org.dishanhai.vmdiecore.world.DungeonLevelFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 地图维度服务。
 * 导入事务化：先完整校验地图包 → 解压并校验区块 → 创建并注册新维度 → 恢复 POI → 切换引用 →
 * 最后卸载旧维度。任一准备阶段失败都会清理新维度并保留旧地图。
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

    /** 只创建地图维度，不传送玩家。事务化：失败时保留旧地图。 */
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
            manifest = McmapReader.validate(file);
        } catch (IOException exception) {
            VMDieCore.LOGGER.warn("读取/校验地图包 {} 失败：{}", mapName, exception.getMessage());
            return false;
        }
        long validatedAt = System.nanoTime();
        busy = true;
        MinecraftServer server = player.server;
        int id = nextId++;
        ResourceKey<Level> key = DungeonLevelFactory.key(id);
        Path dimensionDir = ((ServerLevelsAccess) server).getStorageSource().getDimensionPath(key);
        DungeonLevel created = null;
        boolean registered = false;
        try {
            deleteRecursively(dimensionDir);
            McmapReader.extract(file, dimensionDir);
            McmapReader.verifyRegionChunks(dimensionDir, manifest);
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
            created = DungeonLevelFactory.revive(server, id, key, manifest.origin(), profile,
                    server.overworld().getRandom().nextLong());
            ((ServerLevelsAccess) server).getLevelsMap().put(created.dimension(), created);
            registered = true;
            server.markWorldsDirty();
            NeoForge.EVENT_BUS.post(new LevelEvent.Load(created));
            created.setDayTime(DAY_TIME);
            long levelAt = System.nanoTime();

            int poiCount = restorePois(created, file);
            long restoredAt = System.nanoTime();

            Map<WaypointKey, List<BlockPos>> absolute = new LinkedHashMap<>();
            manifest.points().forEach((waypoint, positions) -> {
                List<BlockPos> moved = new ArrayList<>();
                for (BlockPos rel : positions) {
                    moved.add(manifest.origin().offset(rel));
                }
                absolute.put(waypoint, moved);
            });

            DungeonLevel old = level;
            level = created;
            currentMap = mapName;
            index = absolute;
            transfer = manifest.transfer();
            if (old != null) {
                unload(old, false);
            }
            VMDieCore.LOGGER.info(
                    "[map] import name={} chunks={} regions={} points={} poi={} validateMs={} extractMs={} levelMs={} restoreMs={} totalMs={}",
                    mapName,
                    (manifest.maxChunkX() - manifest.minChunkX() + 1) * (manifest.maxChunkZ() - manifest.minChunkZ() + 1),
                    manifest.files().stream().filter(f -> f.path().startsWith("region/")).count(),
                    absolute.values().stream().mapToInt(List::size).sum(), poiCount,
                    (validatedAt - timerStart) / 1_000_000L, (extractedAt - validatedAt) / 1_000_000L,
                    (levelAt - extractedAt) / 1_000_000L, (restoredAt - levelAt) / 1_000_000L,
                    (System.nanoTime() - timerStart) / 1_000_000L);
            return true;
        } catch (Exception exception) {
            VMDieCore.LOGGER.warn("导入地图 {} 失败，旧地图保持不变", mapName, exception);
            if (created != null) {
                try {
                    if (registered) {
                        ((ServerLevelsAccess) server).getLevelsMap().remove(created.dimension());
                        server.markWorldsDirty();
                    }
                    created.close();
                } catch (Exception closeException) {
                    VMDieCore.LOGGER.warn("回滚新维度失败", closeException);
                }
            }
            deleteRecursively(dimensionDir);
            return false;
        } finally {
            busy = false;
        }
    }

    private static int restorePois(DungeonLevel level, Path file) throws IOException {
        List<McmapReader.PoiEntry> pois = McmapReader.readPois(file);
        if (pois.isEmpty()) {
            return 0;
        }
        PoiManager poiManager = level.getPoiManager();
        Set<ChunkPos> touched = new HashSet<>();
        int restored = 0;
        for (McmapReader.PoiEntry entry : pois) {
            var holder = BuiltInRegistries.POINT_OF_INTEREST_TYPE.getHolder(
                    ResourceKey.create(Registries.POINT_OF_INTEREST_TYPE, entry.type()));
            if (holder.isEmpty()) {
                continue;
            }
            ChunkPos chunkPos = new ChunkPos(entry.pos());
            if (touched.add(chunkPos)) {
                // 先让该区块的 POI section 完成加载，避免之后从磁盘读回时覆盖刚加入的记录
                poiManager.getInChunk(type -> true, chunkPos, PoiManager.Occupancy.ANY).count();
            }
            poiManager.add(entry.pos(), holder.get());
            restored++;
        }
        for (ChunkPos chunkPos : touched) {
            poiManager.flush(chunkPos);
        }
        return restored;
    }

    /** 进入地图维度：先落中转点，再二次传送到数据组点位。落点不安全时尝试附近/出生点，仍失败则遣返。 */
    public static boolean enter(ServerPlayer player, WaypointKey key) {
        if (level == null) {
            return false;
        }
        level.setDayTime(DAY_TIME);
        BlockPos drop = transfer == null ? level.getSharedSpawnPos().above() : transfer.above();
        BlockPos safeDrop = SafePos.find(level, drop);
        if (safeDrop == null) {
            player.displayClientMessage(Component.translatable("message.vmdiecore.map.no_safe_pos"), true);
            return false;
        }
        player.teleportTo(level, safeDrop.getX() + 0.5D, safeDrop.getY(), safeDrop.getZ() + 0.5D,
                player.getYRot(), player.getXRot());
        List<BlockPos> candidates = index.get(key);
        if (candidates == null || candidates.isEmpty()) {
            BaseAnchor.teleportHome(player);
            player.displayClientMessage(Component.translatable("message.vmdiecore.map.no_point", key.display()), true);
            return false;
        }
        for (BlockPos candidate : candidates) {
            BlockPos safe = SafePos.find(level, candidate.above());
            if (safe != null) {
                player.teleportTo(level, safe.getX() + 0.5D, safe.getY(), safe.getZ() + 0.5D,
                        player.getYRot(), player.getXRot());
                return true;
            }
        }
        BlockPos safeSpawn = SafePos.find(level, level.getSharedSpawnPos().above());
        if (safeSpawn != null) {
            player.teleportTo(level, safeSpawn.getX() + 0.5D, safeSpawn.getY(), safeSpawn.getZ() + 0.5D,
                    player.getYRot(), player.getXRot());
            player.displayClientMessage(Component.translatable("message.vmdiecore.map.fallback_spawn"), true);
            return true;
        }
        BaseAnchor.teleportHome(player);
        player.displayClientMessage(Component.translatable("message.vmdiecore.map.no_safe_pos"), true);
        return false;
    }

    /** 基地方块使用：有地图维度且该玩家有上次选择时进入。 */
    public static boolean tryEnter(ServerPlayer player) {
        if (level == null || busy) {
            return false;
        }
        return enter(player, MapConsoleData.read(player));
    }

    /** 服务器停止：同步释放当前地图维度。 */
    public static void shutdown() {
        if (level == null) {
            return;
        }
        DungeonLevel dying = level;
        clearReferences();
        unload(dying, true);
    }

    /** 控制台删除：异步释放当前地图维度。 */
    public static void destroy() {
        if (level == null) {
            return;
        }
        DungeonLevel dying = level;
        clearReferences();
        unload(dying, false);
    }

    private static void clearReferences() {
        level = null;
        index = Map.of();
        transfer = null;
        currentMap = null;
    }

    /** 统一卸载流程：送走玩家 → 移除维度 → 标记世界 → Unload → 关闭存储 → 删除目录。 */
    private static void unload(DungeonLevel dying, boolean syncClose) {
        MinecraftServer server = dying.getServer();
        for (ServerPlayer player : List.copyOf(dying.players())) {
            BaseAnchor.teleportHome(player);
        }
        ResourceKey<Level> key = dying.dimension();
        ((ServerLevelsAccess) server).getLevelsMap().remove(key);
        server.markWorldsDirty();
        NeoForge.EVENT_BUS.post(new LevelEvent.Unload(dying));
        if (syncClose || !server.isRunning()) {
            closeAndDelete(server, dying, key);
        } else {
            server.execute(() -> closeAndDelete(server, dying, key));
        }
    }

    private static void closeAndDelete(MinecraftServer server, DungeonLevel dying, ResourceKey<Level> key) {
        try {
            dying.close();
        } catch (IOException exception) {
            VMDieCore.LOGGER.warn("关闭地图维度 {} 失败", key.location(), exception);
        }
        deleteRecursively(((ServerLevelsAccess) server).getStorageSource().getDimensionPath(key));
    }

    private static void deleteRecursively(Path dir) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(dir)) {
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
