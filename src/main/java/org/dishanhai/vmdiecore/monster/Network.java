package org.dishanhai.vmdiecore.monster;

import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class Network {
    public record Sync(UUID player, String race, boolean open, boolean bat) implements CustomPacketPayload {
        public static final Type<Sync> TYPE=new Type<>(MonsterPerspective.id("sync"));
        public static final StreamCodec<FriendlyByteBuf,Sync> CODEC=StreamCodec.of(
            (b,p)->{b.writeUUID(p.player);b.writeUtf(p.race,32);b.writeBoolean(p.open);b.writeBoolean(p.bat);},
            b->new Sync(b.readUUID(),b.readUtf(32),b.readBoolean(),b.readBoolean()));
        public Type<Sync> type(){return TYPE;}
    }
    public record Choose(String race) implements CustomPacketPayload {
        public static final Type<Choose> TYPE=new Type<>(MonsterPerspective.id("choose"));
        public static final StreamCodec<FriendlyByteBuf,Choose> CODEC=StreamCodec.of((b,p)->b.writeUtf(p.race,32),b->new Choose(b.readUtf(32)));
        public Type<Choose> type(){return TYPE;}
    }
    /** Client reports whether its soul is currently out in Freecam; only skeleton players are accepted. */
    public record FreecamState(boolean active) implements CustomPacketPayload {
        public static final Type<FreecamState> TYPE=new Type<>(MonsterPerspective.id("freecam_state"));
        public static final StreamCodec<FriendlyByteBuf,FreecamState> CODEC=StreamCodec.of(
            (b,p)->b.writeBoolean(p.active),b->new FreecamState(b.readBoolean()));
        public Type<FreecamState> type(){return TYPE;}
    }
    /** Client asks the server to open the archive; the server decides whether the player may see it. */
    public record Open() implements CustomPacketPayload {
        public static final Type<Open> TYPE=new Type<>(MonsterPerspective.id("open"));
        public static final StreamCodec<FriendlyByteBuf,Open> CODEC=StreamCodec.unit(new Open());
        public Type<Open> type(){return TYPE;}
    }
    public static void register(RegisterPayloadHandlersEvent e) {
        var r=e.registrar("1");
        r.playToClient(Sync.TYPE,Sync.CODEC,(p,c)->org.dishanhai.vmdiecore.monster.client.ClientState.accept(p));
        r.playToServer(Choose.TYPE,Choose.CODEC,(p,c)->{
            if(c.player() instanceof ServerPlayer sp && Race.parse(p.race())!=null && RaceEvents.mayEditRace(sp))
                RaceEvents.choose(sp,Race.parse(p.race()),false);
        });
        r.playToServer(Open.TYPE,Open.CODEC,(p,c)->{
            if(c.player() instanceof ServerPlayer sp) RaceEvents.requestOpen(sp);
        });
        r.playToServer(FreecamState.TYPE,FreecamState.CODEC,(p,c)->{
            if(c.player() instanceof ServerPlayer sp) SkeletonFreecam.setActive(sp,p.active());
        });
    }
    public static Sync packet(ServerPlayer p,boolean open){
        String stored=p.getPersistentData().getString("mp_race");
        Race parsed=Race.parse(stored);
        return new Sync(p.getUUID(),parsed==null?stored:parsed.id(),open,VesperisBatForm.isBat(p));
    }
    public static void sync(ServerPlayer p){PacketDistributor.sendToAllPlayers(packet(p,false));}
}
