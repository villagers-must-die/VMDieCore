package org.dishanhai.vmdiecore.monster;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import static net.minecraft.commands.Commands.*;

public final class Commands {
    @SubscribeEvent public void register(RegisterCommandsEvent e){
        e.getDispatcher().register(literal("monster").executes(c->{var p=c.getSource().getPlayerOrException();
                if(!RaceEvents.mayEditRace(p)){c.getSource().sendFailure(Component.translatable("monsterperspective.message.no_permission"));return 0;}
                PacketDistributor.sendToPlayer(p,Network.packet(p,true));return 1;})
            .then(literal("status").executes(c->{
                var p=c.getSource().getPlayerOrException();var eyes=net.minecraft.core.BlockPos.containing(p.getX(),p.getEyeY(),p.getZ());var race=Race.of(p);
                var status=Component.translatable("monsterperspective.command.status",
                    race==null?Component.translatable("monsterperspective.command.unselected"):Component.translatable(race.title),
                    p.gameMode.getGameModeForPlayer().getName(),p.level().isDay(),p.level().canSeeSky(eyes),
                    p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).isEmpty(),RaceEvents.isExposedToSun(p),
                    p.getRemainingFireTicks(),p.mayFly(),p.getAbilities().flying);
                c.getSource().sendSuccess(()->status,false);return 1;
            }))
            .then(literal("race").requires(s->s.hasPermission(2)).then(argument("player",EntityArgument.player())
                .then(argument("race",StringArgumentType.word()).suggests((c,b)->{for(Race r:Race.values())b.suggest(r.commandId());b.suggest("reset");return b.buildFuture();})
                    .executes(c->{var p=EntityArgument.getPlayer(c,"player");String id=StringArgumentType.getString(c,"race");Race r=Race.parse(id);
                        if("reset".equals(id)){VesperisBatForm.exit(p);p.getPersistentData().putString("mp_race",Race.ZOMBIE.id());p.getPersistentData().putLong("mp_change_after",0L);RaceEvents.applyAttributes(p);p.setHealth(Math.min(p.getHealth(),p.getMaxHealth()));p.refreshDimensions();VesperisFlight.ensure(p);Network.sync(p);return 1;}
                        if(r==null){c.getSource().sendFailure(Component.translatable("monsterperspective.command.unknown_race"));return 0;}return RaceEvents.choose(p,r,true)?1:0;
                    })))));
        // Player-facing race change used by quest rewards: applies the race directly, no archive screen.
        e.getDispatcher().register(literal("vmdrace")
            .then(argument("race",StringArgumentType.word())
                .suggests((c,b)->{for(Race r:Race.values())b.suggest(r.commandId());return b.buildFuture();})
                .executes(c->changeRace(c,null))
                .then(argument("player",EntityArgument.player()).requires(s->s.hasPermission(2))
                    .executes(c->changeRace(c,EntityArgument.getPlayer(c,"player"))))));
    }
    private static int changeRace(CommandContext<CommandSourceStack> c,ServerPlayer target){
        Race race=Race.parse(StringArgumentType.getString(c,"race"));
        if(race==null){c.getSource().sendFailure(Component.translatable("monsterperspective.command.unknown_race"));return 0;}
        ServerPlayer player=target;
        if(player==null){
            if(c.getSource().getEntity() instanceof ServerPlayer self)player=self;
            else{c.getSource().sendFailure(Component.translatable("monsterperspective.command.player_only"));return 0;}
        }
        if(!RaceEvents.choose(player,race,true))return 0;
        if(target!=null){Component done=Component.translatable("monsterperspective.command.race_set",
                player.getGameProfile().getName(),Component.translatable(race.title));c.getSource().sendSuccess(()->done,false);}
        return 1;
    }
}
