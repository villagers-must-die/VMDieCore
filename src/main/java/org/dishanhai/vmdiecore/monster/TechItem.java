package org.dishanhai.vmdiecore.monster;

import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class TechItem extends Item {
    public final String kind;
    public TechItem(Properties p,String kind){super(p);this.kind=kind;}
    public static CompoundTag data(ItemStack s){return s.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();}
    public static void data(ItemStack s,CompoundTag n){s.set(DataComponents.CUSTOM_DATA,CustomData.of(n));}
    @Override public InteractionResultHolder<ItemStack> use(Level level,Player user,InteractionHand hand){
        ItemStack s=user.getItemInHand(hand);
        // Technology only gates crafting; using the crafted item is unrestricted.
        if(!(user instanceof ServerPlayer p))return InteractionResultHolder.success(s);
        if(p.getCooldowns().isOnCooldown(this))return InteractionResultHolder.fail(s);
        CompoundTag n=data(s);
        if(kind.equals("scroll")){
            if(!n.contains("dimension")){
                n.putString("dimension",p.level().dimension().location().toString());n.putDouble("x",p.getX());n.putDouble("y",p.getY());n.putDouble("z",p.getZ());n.putFloat("yaw",p.getYRot());n.putFloat("pitch",p.getXRot());data(s,n);
                p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.ENCHANTMENT_TABLE_USE,
                        net.minecraft.sounds.SoundSource.PLAYERS,1.0F,1.0F);
                RaceEvents.message(p,"monsterperspective.message.teleport_1");
            }else{
                ResourceLocation id=ResourceLocation.tryParse(n.getString("dimension"));
                ServerLevel target=id==null?null:p.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,id));
                if(target==null){RaceEvents.message(p,"monsterperspective.message.teleport_2");return InteractionResultHolder.fail(s);}
                Vec3 pos=new Vec3(n.getDouble("x"),n.getDouble("y"),n.getDouble("z"));
                target.getChunkAt(net.minecraft.core.BlockPos.containing(pos));
                if(!safe(target,p,pos)){RaceEvents.message(p,"monsterperspective.message.teleport_3");return InteractionResultHolder.fail(s);}
                p.teleportTo(target,pos.x,pos.y,pos.z,n.getFloat("yaw"),n.getFloat("pitch"));s.shrink(1);sound(p);
            }
        }else if(kind.equals("binding")){
            if(!n.hasUUID("target")){RaceEvents.message(p,"monsterperspective.message.teleport_4");return InteractionResultHolder.fail(s);}
            LivingEntity target=null;
            // getEntity(UUID) only inspects loaded entities, and never force-loads an untrusted target chunk.
            for(ServerLevel world:p.getServer().getAllLevels())if(world.getEntity(n.getUUID("target")) instanceof LivingEntity t){target=t;break;}
            if(target==null || !target.isAlive() || target.isRemoved()){
                s.shrink(1);RaceEvents.message(p,"monsterperspective.message.teleport_5");return InteractionResultHolder.consume(s);
            }
            ServerLevel a=p.serverLevel(),b=(ServerLevel)target.level();Vec3 from=p.position(),to=target.position();
            if(target.isPassenger() || target.isVehicle() || p.isPassenger() || !safe(b,p,to,target) || !safe(a,target,from,p)){
                RaceEvents.message(p,"monsterperspective.message.teleport_6");return InteractionResultHolder.fail(s);
            }
            float yaw=p.getYRot(),pitch=p.getXRot();
            // Move the non-player first; a denied dimension transfer must not move the player.
            if(a!=b){
                Entity moved=target.changeDimension(new net.minecraft.world.level.portal.DimensionTransition(a,from,target.getDeltaMovement(),target.getYRot(),target.getXRot(),net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING));
                if(moved==null){RaceEvents.message(p,"monsterperspective.message.teleport_7");return InteractionResultHolder.fail(s);}
            }else target.teleportTo(from.x,from.y,from.z);
            p.teleportTo(b,to.x,to.y,to.z,yaw,pitch);sound(p);
        }else{
            ThrownEnderpearl pearl=new ThrownEnderpearl(level,p);pearl.setItem(new ItemStack(Items.ENDER_PEARL));
            pearl.shootFromRotation(p,p.getXRot(),p.getYRot(),0,1.5F,1);level.addFreshEntity(pearl);
            level.playSound(null,p.blockPosition(),SoundEvents.ENDER_PEARL_THROW,SoundSource.PLAYERS,0.5F,1);
        }
        p.getCooldowns().addCooldown(this,20);return InteractionResultHolder.consume(s);
    }
    @Override public InteractionResult interactLivingEntity(ItemStack s,Player p,LivingEntity target,InteractionHand hand){
        if(!kind.equals("binding"))return InteractionResult.PASS;
        if(target==p)return InteractionResult.FAIL;
        // Vanilla hands creative-mode interactions a throwaway copy of the stack
        // (Player#interactOn swaps in itemstack1), so every read and write has to go
        // through the stack the player is actually holding, never through the argument.
        ItemStack held=p.getItemInHand(hand);
        // A binding is permanent: the pearl is never pointed at a second creature, so the bind
        // flow (and its prompt) must not run again once a target is stored.
        if(data(held).hasUUID("target"))return InteractionResult.sidedSuccess(p.level().isClientSide);
        if(!p.level().isClientSide){
            CompoundTag n=data(held);n.putUUID("target",target.getUUID());n.putString("target_name",target.getName().getString());data(held,n);
            // The stack was mutated in place; push it so the client tooltip follows immediately.
            p.containerMenu.broadcastChanges();
            p.level().playSound(null,p.blockPosition(),net.minecraft.sounds.SoundEvents.ENCHANTMENT_TABLE_USE,
                    net.minecraft.sounds.SoundSource.PLAYERS,1.0F,1.0F);
            RaceEvents.message(p,"monsterperspective.message.bound",target.getName());
        }
        return InteractionResult.sidedSuccess(p.level().isClientSide);
    }
    public static boolean safe(ServerLevel l,LivingEntity e,Vec3 pos){
        return safe(l,e,pos,e);
    }
    public static boolean safe(ServerLevel l,LivingEntity e,Vec3 pos,Entity occupant){
        var box=e.getDimensions(e.getPose()).makeBoundingBox(pos).deflate(0.01);
        return pos.y>=l.getMinBuildHeight() && pos.y+e.getBbHeight()<l.getMaxBuildHeight() && l.getWorldBorder().isWithinBounds(net.minecraft.core.BlockPos.containing(pos))
            && l.noBlockCollision(e,box) && l.getEntityCollisions(occupant,box).isEmpty();
    }
    private static void sound(Player p){p.level().playSound(null,p.blockPosition(),SoundEvents.ENDERMAN_TELEPORT,SoundSource.PLAYERS,1,1);}
    @Override public void appendHoverText(ItemStack s,TooltipContext c,List<Component> lines,TooltipFlag flags){
        lines.add(Component.translatable("monsterperspective.tooltip.0").withColor(0xBD9AEF));CompoundTag n=data(s);
        if(kind.equals("scroll"))lines.add((n.contains("dimension")?Component.translatable("monsterperspective.tooltip.1",n.getString("dimension"),(int)n.getDouble("x"),(int)n.getDouble("y"),(int)n.getDouble("z")):Component.translatable("monsterperspective.tooltip.2")).withColor(0xAAB4C8));
        if(kind.equals("binding"))lines.add((n.hasUUID("target")?Component.translatable("monsterperspective.tooltip.3",n.getString("target_name")):Component.translatable("monsterperspective.tooltip.4")).withColor(0xAAB4C8));
        if(kind.equals("infinite"))lines.add(Component.translatable("monsterperspective.tooltip.5").withColor(0xAAB4C8));
    }
}
