package org.dishanhai.vmdiecore.map;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.dishanhai.vmdiecore.block.WaypointBlockEntity;

/** 点位方块配置界面的网络包。 */
public final class MapNetwork {

    public record OpenVisitPoint(BlockPos pos, int groupA, int groupB, String tag) implements CustomPacketPayload {
        public static final Type<OpenVisitPoint> TYPE = new Type<>(id("open_visit_point"));
        public static final StreamCodec<FriendlyByteBuf, OpenVisitPoint> CODEC = StreamCodec.of(
                (buffer, payload) -> {
                    buffer.writeBlockPos(payload.pos());
                    buffer.writeInt(payload.groupA());
                    buffer.writeInt(payload.groupB());
                    buffer.writeUtf(payload.tag(), 16);
                },
                buffer -> new OpenVisitPoint(buffer.readBlockPos(), buffer.readInt(), buffer.readInt(), buffer.readUtf(16)));

        @Override
        public Type<OpenVisitPoint> type() {
            return TYPE;
        }
    }

    public record SaveVisitPoint(BlockPos pos, int groupA, int groupB, String tag) implements CustomPacketPayload {
        public static final Type<SaveVisitPoint> TYPE = new Type<>(id("save_visit_point"));
        public static final StreamCodec<FriendlyByteBuf, SaveVisitPoint> CODEC = StreamCodec.of(
                (buffer, payload) -> {
                    buffer.writeBlockPos(payload.pos());
                    buffer.writeInt(payload.groupA());
                    buffer.writeInt(payload.groupB());
                    buffer.writeUtf(payload.tag(), 16);
                },
                buffer -> new SaveVisitPoint(buffer.readBlockPos(), buffer.readInt(), buffer.readInt(), buffer.readUtf(16)));

        @Override
        public Type<SaveVisitPoint> type() {
            return TYPE;
        }
    }

    public record OpenConsole(java.util.List<String> maps, String selected, int groupA, int groupB, String tag)
            implements CustomPacketPayload {
        public static final Type<OpenConsole> TYPE = new Type<>(id("open_console"));
        public static final StreamCodec<FriendlyByteBuf, OpenConsole> CODEC = StreamCodec.of(
                (buffer, payload) -> {
                    buffer.writeVarInt(payload.maps().size());
                    for (String map : payload.maps()) {
                        buffer.writeUtf(map, 64);
                    }
                    buffer.writeUtf(payload.selected(), 64);
                    buffer.writeInt(payload.groupA());
                    buffer.writeInt(payload.groupB());
                    buffer.writeUtf(payload.tag(), 16);
                },
                buffer -> {
                    int size = buffer.readVarInt();
                    if (size < 0 || size > 256) {
                        throw new io.netty.handler.codec.DecoderException("地图列表过大: " + size);
                    }
                    java.util.List<String> maps = new java.util.ArrayList<>(size);
                    for (int i = 0; i < size; i++) {
                        maps.add(buffer.readUtf(64));
                    }
                    return new OpenConsole(maps, buffer.readUtf(64), buffer.readInt(), buffer.readInt(), buffer.readUtf(16));
                });

        @Override
        public Type<OpenConsole> type() {
            return TYPE;
        }
    }

    public record ConfirmConsole(String map, int groupA, int groupB, String tag) implements CustomPacketPayload {
        public static final Type<ConfirmConsole> TYPE = new Type<>(id("confirm_console"));
        public static final StreamCodec<FriendlyByteBuf, ConfirmConsole> CODEC = StreamCodec.of(
                (buffer, payload) -> {
                    buffer.writeUtf(payload.map(), 64);
                    buffer.writeInt(payload.groupA());
                    buffer.writeInt(payload.groupB());
                    buffer.writeUtf(payload.tag(), 16);
                },
                buffer -> new ConfirmConsole(buffer.readUtf(64), buffer.readInt(), buffer.readInt(), buffer.readUtf(16)));

        @Override
        public Type<ConfirmConsole> type() {
            return TYPE;
        }
    }

    public record DeleteConsole() implements CustomPacketPayload {
        public static final Type<DeleteConsole> TYPE = new Type<>(id("delete_console"));
        public static final StreamCodec<FriendlyByteBuf, DeleteConsole> CODEC = StreamCodec.unit(new DeleteConsole());

        @Override
        public Type<DeleteConsole> type() {
            return TYPE;
        }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(OpenVisitPoint.TYPE, OpenVisitPoint.CODEC,
                (payload, context) -> org.dishanhai.vmdiecore.map.client.MapClientHandler.openVisitPoint(payload));
        registrar.playToClient(OpenConsole.TYPE, OpenConsole.CODEC,
                (payload, context) -> org.dishanhai.vmdiecore.map.client.MapClientHandler.openConsole(payload));
        registrar.playToServer(SaveVisitPoint.TYPE, SaveVisitPoint.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                save(player, payload);
            }
        });
        registrar.playToServer(ConfirmConsole.TYPE, ConfirmConsole.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                confirm(player, payload);
            }
        });
        registrar.playToServer(DeleteConsole.TYPE, DeleteConsole.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                MapService.destroy();
                player.displayClientMessage(Component.translatable("message.vmdiecore.console.deleted"), true);
            }
        });
    }

    public static void openConsole(ServerPlayer player) {
        WaypointKey last = MapConsoleData.read(player);
        PacketDistributor.sendToPlayer(player, new OpenConsole(MapStorage.listImport(), MapConsoleData.map(player),
                last.groupA(), last.groupB(), last.tag()));
    }

    private static void confirm(ServerPlayer player, ConfirmConsole payload) {
        if (!MapStorage.validName(payload.map())) {
            player.displayClientMessage(Component.translatable("message.vmdiecore.console.invalid_name"), true);
            return;
        }
        if (MapService.isBusy()) {
            player.displayClientMessage(Component.translatable("message.vmdiecore.console.busy"), true);
            return;
        }
        WaypointKey key = new WaypointKey(payload.groupA(), payload.groupB(), payload.tag());
        if (!key.valid()) {
            player.displayClientMessage(Component.translatable("message.vmdiecore.visit_point.invalid"), true);
            return;
        }
        if (payload.map().isEmpty()) {
            player.displayClientMessage(Component.translatable("message.vmdiecore.console.no_map"), true);
            return;
        }
        MapConsoleData.remember(player, payload.map(), key);
        if (MapService.create(player, payload.map())) {
            player.displayClientMessage(Component.translatable("message.vmdiecore.console.created", payload.map()), true);
        } else {
            player.displayClientMessage(Component.translatable("message.vmdiecore.console.failed", payload.map()), true);
        }
    }

    public static void open(ServerPlayer player, WaypointBlockEntity waypoint) {
        PacketDistributor.sendToPlayer(player, new OpenVisitPoint(waypoint.getBlockPos(),
                waypoint.key().groupA(), waypoint.key().groupB(), waypoint.tagValue()));
    }

    private static void save(ServerPlayer player, SaveVisitPoint payload) {
        if (!player.isCreative()) {
            return;
        }
        WaypointKey key = new WaypointKey(payload.groupA(), payload.groupB(), payload.tag());
        if (!key.valid()) {
            player.displayClientMessage(Component.translatable("message.vmdiecore.visit_point.invalid"), true);
            return;
        }
        if (!(player.level().getBlockEntity(payload.pos()) instanceof WaypointBlockEntity waypoint)) {
            return;
        }
        waypoint.setKey(key);
        player.displayClientMessage(Component.translatable("message.vmdiecore.visit_point.saved", key.display()), true);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("vmdiecore", path);
    }

    private MapNetwork() {
    }
}
