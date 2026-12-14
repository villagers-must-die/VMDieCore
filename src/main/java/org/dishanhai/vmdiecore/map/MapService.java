package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 地图维度服务：建维度、贴地图、建索引、传送。 */
public final class MapService {
    private static final long DAY_TIME = 1000L;
    private static int nextId = 9000;

    private static DungeonLevel level;
    private static String currentMap;
    private static Map<WaypointKey, List<BlockPos>> index = Map.of();
    private static BlockPos transfer;

    public static String currentMap() {
        return currentMap;
    }

    public static boolean hasMap() {
        return level != null;
    }

    /** 只创建地图维度并贴图，不传送玩家。 */
    public static boolean create(ServerPlayer player, String mapName) {
        MapPackage pack;
        try {
            pack = MapStorage.loadImport(mapName);
        } catch (IOException exception) {
            VMDieCore.LOGGER.warn("读取地图 {} 失败", mapName, exception);
            return false;
        }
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

        StructureTemplate template = new StructureTemplate();
        template.load(player.server.registryAccess().lookupOrThrow(Registries.BLOCK), pack.structure());
        // 完全沿用导出时的绝对坐标：中转方块放回原坐标，结构在原坐标位置铺开。
        BlockPos pasteOrigin = pack.origin();
        if (pack.transfer() != null) {
            created.setBlockAndUpdate(pack.transfer(),
                    org.dishanhai.vmdiecore.registry.VMDRegistries.TRANSFER.get().defaultBlockState());
        }
        int minChunkX = pasteOrigin.getX() >> 4;
        int minChunkZ = pasteOrigin.getZ() >> 4;
        int maxChunkX = (pasteOrigin.getX() + pack.size().getX()) >> 4;
        int maxChunkZ = (pasteOrigin.getZ() + pack.size().getZ()) >> 4;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                created.setChunkForced(chunkX, chunkZ, true);
                created.getChunk(chunkX, chunkZ);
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
        return true;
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
        if (level == null) {
            return false;
        }
        return enter(player, MapConsoleData.read(player));
    }

    public static void destroy() {
        if (level == null) {
            return;
        }
        for (ServerPlayer player : List.copyOf(level.players())) {
            BaseAnchor.teleportHome(player);
        }
        ((ServerLevelsAccess) level.getServer()).getLevelsMap().remove(level.dimension());
        level = null;
        index = Map.of();
        transfer = null;
        currentMap = null;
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
