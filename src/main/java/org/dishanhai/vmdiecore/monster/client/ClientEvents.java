package org.dishanhai.vmdiecore.monster.client;

import java.util.*;
import org.dishanhai.vmdiecore.monster.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;

public final class ClientEvents {
    private static final Map<UUID,LivingEntity> PROXIES=new HashMap<>();
    private static final Map<UUID,Bat> BAT_PROXIES=new HashMap<>();
    private static Player lastFreecamPlayer;
    private static boolean lastFreecamSent;
    private static final EquipmentSlot[] SPIDER_SLOTS={EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET,EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND};
    private static final float[][] SPIDER_EQUIPMENT_POSITIONS={{0,1.02F,-0.48F},{0,1.0F,0.05F},{-0.30F,0.75F,0.42F},{0.30F,0.75F,0.42F},{-0.72F,0.55F,-0.35F},{0.72F,0.55F,-0.35F}};
    public static void clear(){PROXIES.clear();BAT_PROXIES.clear();}
    private static LivingEntity proxy(Player p,Race r){
        LivingEntity proxy=PROXIES.get(p.getUUID());
        if(proxy==null || proxy.getType()!=r.model || proxy.level()!=p.level()){
            proxy=r.model.create(p.level());if(proxy!=null)PROXIES.put(p.getUUID(),proxy);
        }
        return proxy;
    }
    @SubscribeEvent(priority = EventPriority.LOWEST) public void tick(ClientTickEvent.Post e){
        var mc=Minecraft.getInstance();ClientState.tick();
        // Runs after Freecam's own ClientTickEvent.Post listener: non-skeleton races are toggled out at once.
        FreecamCompat.enforce(mc);
        syncFreecamState(mc);
        // Opening the archive is decided by the server: it needs operator rights (cheats) to be enabled.
        while(ClientEntrypoint.ARCHIVE.consumeClick())if(mc.player!=null)net.neoforged.neoforge.network.PacketDistributor.sendToServer(new Network.Open());
        soulSpeedParticles(mc);
    }
    /**
     * Mirrors the vanilla soul speed enchantment visuals: while the soul charm is worn, moving on a
     * soul-speed block emits one SOUL mote every five ticks, just above the feet and drifting opposite
     * to the walk direction.
     */
    private static void soulSpeedParticles(Minecraft mc){
        var p=mc.player;var level=mc.level;
        if(p==null || level==null || p.isSpectator() || p.getAbilities().flying || !p.onGround())return;
        if(p.tickCount%5!=0)return;
        var movement=p.getDeltaMovement();
        if(movement.horizontalDistanceSqr()<1.0E-5D)return;
        if(!Integration.hasSoulCharm(p))return;
        var random=p.getRandom();double width=p.getBbWidth();
        level.addParticle(net.minecraft.core.particles.ParticleTypes.SOUL,
            p.getX()+(random.nextDouble()-0.5D)*width,
            p.getY()+0.1D,
            p.getZ()+(random.nextDouble()-0.5D)*width,
            -movement.x*0.2D,0.1D,-movement.z*0.2D);
    }
    /**
     * Reports the local freecam state to the server. Sent on every transition, once when the local
     * player object changes and refreshed every second while active so a server-side state reset
     * (respawn/clone) cannot leave the body unprotected if Freecam stays on.
     */
    private static void syncFreecamState(Minecraft mc){
        var p=mc.player;
        if(p==null || mc.level==null){lastFreecamPlayer=null;lastFreecamSent=false;return;}
        boolean active=FreecamCompat.isEnabled() && FreecamCompat.allows(Race.of(p)) && !p.isSpectator();
        if(p!=lastFreecamPlayer){lastFreecamPlayer=p;lastFreecamSent=false;}
        if(active && (!lastFreecamSent || p.tickCount%20==0)){
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new Network.FreecamState(true));
        }else if(!active && lastFreecamSent){
            net.neoforged.neoforge.network.PacketDistributor.sendToServer(new Network.FreecamState(false));
        }
        lastFreecamSent=active;
    }
    @SubscribeEvent public void logout(ClientPlayerNetworkEvent.LoggingOut e){ClientState.clear();lastFreecamPlayer=null;lastFreecamSent=false;}
    @SubscribeEvent public void playerRender(RenderPlayerEvent.Pre e){
        Player p=e.getEntity();
        if(ClientState.isBatForm(p) && !p.getPersistentData().getBoolean("mp_preview")){renderBat(p,e);return;}
        Race r=Race.of(p);if(r==null || r.model==null || p.isSpectator() || p.getPersistentData().getBoolean("mp_preview"))return;
        var mc=Minecraft.getInstance();
        LivingEntity proxy=proxy(p,r);if(proxy==null)return;
        float partial=e.getPartialTick();
        proxy.tickCount=p.tickCount;proxy.setPos(p.position());proxy.xo=p.xo;proxy.yo=p.yo;proxy.zo=p.zo;
        proxy.setYRot(p.getYRot());proxy.yRotO=p.yRotO;proxy.setXRot(p.getXRot());proxy.xRotO=p.xRotO;
        proxy.yBodyRot=p.yBodyRot;proxy.yBodyRotO=p.yBodyRotO;proxy.yHeadRot=p.yHeadRot;proxy.yHeadRotO=p.yHeadRotO;
        proxy.attackAnim=p.attackAnim;proxy.oAttackAnim=p.oAttackAnim;proxy.hurtTime=ClientState.isBatFormTransitionSuppressed(p)?0:p.hurtTime;proxy.deathTime=p.deathTime;
        proxy.setInvisible(p.isInvisible());proxy.setPose(p.getPose());proxy.setOnGround(p.onGround());
        proxy.setSharedFlagOnFire(p.isOnFire());
        proxy.setShiftKeyDown(p.isShiftKeyDown());if(proxy instanceof Mob mob)mob.setAggressive(p.isUsingItem());
        proxy.setDeltaMovement(p.getDeltaMovement());proxy.walkAnimation.setSpeed(p.walkAnimation.speed());
        ((org.dishanhai.vmdiecore.monster.mixin.WalkAnimationAccessor)proxy.walkAnimation).mp$oldSpeed(p.walkAnimation.speed(0));
        ((org.dishanhai.vmdiecore.monster.mixin.WalkAnimationAccessor)proxy.walkAnimation).mp$position(p.walkAnimation.position());
        proxy.swinging=p.swinging;proxy.swingingArm=p.swingingArm;
        for(EquipmentSlot slot:EquipmentSlot.values())if(slot.getType()!=EquipmentSlot.Type.ANIMAL_ARMOR)proxy.setItemSlot(slot,p.getItemBySlot(slot));
        if(p.isUsingItem())proxy.startUsingItem(p.getUsedItemHand());else proxy.stopUsingItem();
        e.setCanceled(true);
        @SuppressWarnings("unchecked") EntityRenderer<LivingEntity> renderer=(EntityRenderer<LivingEntity>)(EntityRenderer<?>)mc.getEntityRenderDispatcher().getRenderer(proxy);
        renderer.render(proxy,e.getEntity().getYRot(),partial,e.getPoseStack(),e.getMultiBufferSource(),e.getPackedLight());
        if(r==Race.ARTHROPOD)renderSpiderEquipment(p,e);
        var names=(org.dishanhai.vmdiecore.monster.mixin.EntityRendererInvoker)e.getRenderer();
        if(names.mp$showName(p))names.mp$nameTag(p,p.getDisplayName(),e.getPoseStack(),e.getMultiBufferSource(),e.getPackedLight(),partial);
    }
    /** Client-side bat proxy: the player entity stays a Player; only this proxy is rendered. */
    private static void renderBat(Player p,RenderPlayerEvent.Pre e){
        var mc=Minecraft.getInstance();
        Bat bat=BAT_PROXIES.get(p.getUUID());
        if(bat==null || bat.level()!=p.level()){
            bat=EntityType.BAT.create(p.level());
            if(bat==null)return;
            bat.setResting(false);
            BAT_PROXIES.put(p.getUUID(),bat);
        }
        float partial=e.getPartialTick();
        bat.tickCount=p.tickCount;
        bat.setPos(p.getX(),p.getY(),p.getZ());
        bat.xo=p.xo;bat.yo=p.yo;bat.zo=p.zo;
        bat.setYRot(p.getYRot());bat.yRotO=p.yRotO;bat.setXRot(p.getXRot());bat.xRotO=p.xRotO;
        bat.yBodyRot=p.yBodyRot;bat.yBodyRotO=p.yBodyRotO;bat.yHeadRot=p.yHeadRot;bat.yHeadRotO=p.yHeadRotO;
        bat.hurtTime=ClientState.isBatFormTransitionSuppressed(p)?0:p.hurtTime;bat.deathTime=p.deathTime;
        bat.setInvisible(p.isInvisible());bat.setOnGround(p.onGround());bat.setSharedFlagOnFire(p.isOnFire());
        bat.setDeltaMovement(p.getDeltaMovement());
        bat.setResting(false);
        bat.flyAnimationState.startIfStopped(p.tickCount);bat.restAnimationState.stop();
        e.setCanceled(true);
        @SuppressWarnings("unchecked") EntityRenderer<Bat> renderer=(EntityRenderer<Bat>)(EntityRenderer<?>)mc.getEntityRenderDispatcher().getRenderer(bat);
        renderer.render(bat,p.getYRot(),partial,e.getPoseStack(),e.getMultiBufferSource(),e.getPackedLight());
        var names=(org.dishanhai.vmdiecore.monster.mixin.EntityRendererInvoker)e.getRenderer();
        if(names.mp$showName(p))names.mp$nameTag(p,p.getDisplayName(),e.getPoseStack(),e.getMultiBufferSource(),e.getPackedLight(),partial);
    }
    // SpiderRenderer has no humanoid armor or held-item layers. Show the actual
    // equipped item models on its body so other players can identify each slot.
    private static void renderSpiderEquipment(Player player,RenderPlayerEvent.Pre event){
        var pose=event.getPoseStack();
        pose.pushPose();
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180-net.minecraft.util.Mth.rotLerp(event.getPartialTick(),player.yBodyRotO,player.yBodyRot)));
        for(int i=0;i<SPIDER_SLOTS.length;i++){
            var stack=player.getItemBySlot(SPIDER_SLOTS[i]);if(stack.isEmpty())continue;
            pose.pushPose();pose.translate(SPIDER_EQUIPMENT_POSITIONS[i][0],SPIDER_EQUIPMENT_POSITIONS[i][1],SPIDER_EQUIPMENT_POSITIONS[i][2]);pose.scale(0.55F,0.55F,0.55F);
            Minecraft.getInstance().getItemRenderer().renderStatic(player,stack,net.minecraft.world.item.ItemDisplayContext.FIXED,false,pose,
                event.getMultiBufferSource(),player.level(),event.getPackedLight(),
                net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY,player.getId()+i);
            pose.popPose();
        }
        pose.popPose();
    }
    @SubscribeEvent public void hunger(RenderGuiLayerEvent.Pre e){
        if(e.getName().equals(net.minecraft.resources.ResourceLocation.withDefaultNamespace("food_level")) && Minecraft.getInstance().player!=null && Race.of(Minecraft.getInstance().player)==Race.SKELETON)e.setCanceled(true);
    }
    @SubscribeEvent public void arm(RenderArmEvent e){
        if(ClientState.isBatForm(e.getPlayer())){e.setCanceled(true);return;}
        Race race=Race.of(e.getPlayer());if(race==null || race.model==null)return;
        if(race==Race.ARTHROPOD){e.setCanceled(true);return;}
        var mc=Minecraft.getInstance();var proxy=proxy(e.getPlayer(),race);if(proxy==null)return;
        var renderer=mc.getEntityRenderDispatcher().getRenderer(proxy);
        if(renderer instanceof net.minecraft.client.renderer.entity.LivingEntityRenderer<?,?> living && living.getModel() instanceof net.minecraft.client.model.HumanoidModel<?> model){
            var part=e.getArm()==HumanoidArm.RIGHT?model.rightArm:model.leftArm;
            var saved=part.storePose();part.xRot=0;part.yRot=0;part.zRot=0;
            e.getPoseStack().pushPose();if(race==Race.ENDERMAN)e.getPoseStack().translate(0,0.875,0);
            var buffer=e.getMultiBufferSource().getBuffer(net.minecraft.client.renderer.RenderType.entitySolid(texture(race)));
            part.render(e.getPoseStack(),buffer,e.getPackedLight(),net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
            e.getPoseStack().popPose();part.loadPose(saved);e.setCanceled(true);
        }
    }
    private static net.minecraft.resources.ResourceLocation texture(Race r){
        return net.minecraft.resources.ResourceLocation.withDefaultNamespace("textures/entity/"+switch(r){case ZOMBIE->"zombie/zombie.png";case SKELETON->"skeleton/skeleton.png";default->"enderman/enderman.png";});
    }
}
