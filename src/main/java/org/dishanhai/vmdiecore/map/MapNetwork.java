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

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(OpenVisitPoint.TYPE, OpenVisitPoint.CODEC,
                (payload, context) -> org.dishanhai.vmdiecore.map.client.MapClientHandler.openVisitPoint(payload));
        registrar.playToServer(SaveVisitPoint.TYPE, SaveVisitPoint.CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                save(player, payload);
            }
        });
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
