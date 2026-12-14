package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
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
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 地图维度服务：建维度、贴地图、建索引、传送。 */
public final class MapService {
    private static final long DAY_TIME = 1000L;
    /** 单次导入的方块体积上限，防止误操作把主线程拖死。 */
    private static final long MAX_VOLUME = 8_000_000L;
    private static int nextId = 9000;

    private static DungeonLevel level;
    private static String currentMap;
    private static Map<WaypointKey, List<BlockPos>> index = Map.of();
    private static BlockPos transfer;
    private static final Set<ChunkPos> FORCED = new HashSet<>();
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

    /** 只创建地图维度并贴图，不传送玩家。 */
    public static boolean create(ServerPlayer player, String mapName) {
        long timerStart = System.nanoTime();
        if (busy) {
            return false;
        }
        if (!MapStorage.validName(mapName)) {
            VMDieCore.LOGGER.warn("拒绝非法地图名：{}", mapName);
            return false;
        }
        MapPackage pack;
        try {
            pack = MapStorage.loadImport(mapName);
        } catch (IOException exception) {
            VMDieCore.LOGGER.warn("读取地图 {} 失败", mapName, exception);
            return false;
        }
        long volume = (long) pack.size().getX() * pack.size().getY() * pack.size().getZ();
        int cap = org.dishanhai.vmdiecore.config.VMDConfig.mapMaxVolume();
        if (pack.size().getX() <= 0 || pack.size().getY() <= 0 || pack.size().getZ() <= 0 || volume > cap) {
            VMDieCore.LOGGER.warn("地图 {} 尺寸非法或过大：{} / 上限 {}", mapName, volume, cap);
            return false;
        }
        long loadedAt = System.nanoTime();
        busy = true;
        try {
            destroy();
            DungeonProfile profile = new DungeonProfile(
                    id("map_dimension"),
                    ResourceLocation.withDefaultNamespace("overworld"),
                    new GeneratorSettings.Empty(),
                    DAY_TIME,
                    new DungeonProfile.Anchor(32, -44, -26),
                    new DungeonProfile.Jigsaw(20, 8, false),
                    48,
                    new DungeonProfile.Landing(3, ResourceLocation.withDefaultNamespace("stone")));
            DungeonLevel created = DungeonLevelFactory.create(player.server, nextId++, profile);
            ((ServerLevelsAccess) player.server).getLevelsMap().put(created.dimension(), created);
            player.server.markWorldsDirty();
            NeoForge.EVENT_BUS.post(new LevelEvent.Load(created));
            created.setDayTime(DAY_TIME);
            level = created;
            currentMap = mapName;
            long levelAt = System.nanoTime();

            StructureTemplate template = new StructureTemplate();
            template.load(player.server.registryAccess().lookupOrThrow(Registries.BLOCK), pack.structure());
            // 完全沿用导出时的绝对坐标：中转方块放回原坐标，结构在原坐标位置铺开。
            BlockPos pasteOrigin = pack.origin();
            if (pack.transfer() != null) {
                created.setBlockAndUpdate(pack.transfer(),
                        org.dishanhai.vmdiecore.registry.VMDRegistries.TRANSFER.get().defaultBlockState());
            }
            int[] bounds = chunkBounds(pasteOrigin, pack.size().getX(), pack.size().getZ());
            for (int chunkX = bounds[0]; chunkX <= bounds[2]; chunkX++) {
                for (int chunkZ = bounds[1]; chunkZ <= bounds[3]; chunkZ++) {
                    created.setChunkForced(chunkX, chunkZ, true);
                    created.getChunk(chunkX, chunkZ);
                    FORCED.add(new ChunkPos(chunkX, chunkZ));
                }
            }
            StructurePlaceSettings settings = new StructurePlaceSettings()
                    .setMirror(Mirror.NONE)
                    .setRotation(Rotation.NONE)
                    .setIgnoreEntities(false);
            template.placeInWorld(created, pasteOrigin, pasteOrigin, settings, created.getRandom(), 2);

            Map<WaypointKey, List<BlockPos>> absolute = new LinkedHashMap<>();
            pack.points().forEach((waypoint, positions) -> {
                List<BlockPos> moved = new ArrayList<>();
                for (BlockPos rel : positions) {
                    moved.add(pasteOrigin.offset(rel));
                }
                absolute.put(waypoint, moved);
            });
            index = absolute;
            transfer = pack.transfer();
            VMDieCore.LOGGER.info("[map] import {} volume={} load={}ms level={}ms paste={}ms chunks={} points={}",
                    mapName, volume, (loadedAt - timerStart) / 1_000_000L, (levelAt - loadedAt) / 1_000_000L,
                    (System.nanoTime() - levelAt) / 1_000_000L, FORCED.size(), pointCount());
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

    /** 与 DungeonPool 一致的安全卸载：送走玩家、解除强制加载、移除维度、延迟关闭存储并删目录。 */
    public static void destroy() {
        if (level == null) {
            return;
        }
        DungeonLevel dying = level;
        MinecraftServer server = dying.getServer();
        for (ServerPlayer player : List.copyOf(dying.players())) {
            BaseAnchor.teleportHome(player);
        }
        for (ChunkPos pos : FORCED) {
            dying.setChunkForced(pos.x, pos.z, false);
        }
        FORCED.clear();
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
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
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
