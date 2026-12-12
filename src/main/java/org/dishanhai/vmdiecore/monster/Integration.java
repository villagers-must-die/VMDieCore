package org.dishanhai.vmdiecore.monster;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;

public final class Integration {
    public static void setup(FMLCommonSetupEvent e){
        e.enqueueWork(()->{if(ModList.get().isLoaded("curios"))CuriosBridge.register();});
    }
    public static Race materialTech(ItemStack s){return ModList.get().isLoaded("modulargolems")?GolemsBridge.materialTech(s):null;}
    public static boolean tryRevive(LivingDeathEvent e){return ModList.get().isLoaded("modulargolems") && GolemsBridge.revive(e);}
    /** A golem carrying the cursed material drags its non-player killer down when it dies. */
    public static boolean tryCurseKill(LivingDeathEvent e){return ModList.get().isLoaded("modulargolems") && GolemsBridge.curseKill(e);}
    /**
     * Golems retrieved into an item keep their zero health, and a freshly deployed zero health
     * entity never dies on its own, so it would sit in a dying state until the cooldown ran out.
     * Resolve it right away instead: revive when the cooldown allows it, otherwise let it die.
     */
    public static void golemTick(LivingEntity entity){if(ModList.get().isLoaded("modulargolems"))GolemsBridge.golemTick(entity);}
    /** True when the filled soul bottle is worn in any curio slot; drives the soul-speed particles. */
    public static boolean hasSoulCharm(Player p){
        return ModList.get().isLoaded("curios") && CuriosBridge.equipped(p);
    }

    private static final class GolemsBridge {
        static Race materialTech(ItemStack s){
            var mat=dev.xkmc.modulargolems.content.item.golem.GolemPart.getMaterial(s).orElse(null);
            return MonsterPerspective.id("flesh").equals(mat)?Race.ZOMBIE:MonsterPerspective.id("bone").equals(mat)?Race.SKELETON:null;
        }
        static boolean has(dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity<?,?> g,String material){
            return g.getMaterials().stream().anyMatch(m->m.id().equals(MonsterPerspective.id(material)));
        }
        static boolean curseKill(LivingDeathEvent e){            if(!(e.getEntity() instanceof dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity<?,?> golem))return false;
            if(!has(golem,"cursed"))return false;
            if(!(e.getSource().getEntity() instanceof LivingEntity killer))return false;
            if(killer instanceof Player || killer==golem || killer.isDeadOrDying())return false;
            killer.kill();
            return true;
        }
        static void golemTick(LivingEntity entity){
            if(!(entity instanceof dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity<?,?> golem))return;
            if(golem.level().isClientSide||golem.isRemoved())return;
            if(golem.tickCount>20||golem.getHealth()>0)return;
            if(!has(golem,"bone"))return;
            long now=golem.level().getGameTime();
            if(now>=golem.getPersistentData().getLong("mp_bone_after")){
                golem.setHealth(golem.getMaxHealth());golem.clearFire();golem.invulnerableTime=40;
                golem.getPersistentData().putLong("mp_bone_after",now+20L*MonsterPerspective.BONE_COOLDOWN.get());
            }else{
                golem.die(golem.damageSources().genericKill());
            }
        }
        static boolean revive(LivingDeathEvent e){
            LivingEntity entity=e.getEntity();long now=entity.level().getGameTime();
            if(entity instanceof dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity<?,?> g
                && has(g,"bone") && now>=g.getPersistentData().getLong("mp_bone_after")){
                e.setCanceled(true);g.setHealth(g.getMaxHealth());g.clearFire();g.invulnerableTime=40;
                g.getPersistentData().putLong("mp_bone_after",now+20L*MonsterPerspective.BONE_COOLDOWN.get());
                return true;
            }
            if(!(entity instanceof ServerPlayer p) || !Race.hasTech(p,Race.ZOMBIE) || p.getPersistentData().getBoolean("mp_cure_death"))return false;
            for(var level:p.getServer().getAllLevels()){
                for(var ent:level.getAllEntities()){
                    if(ent instanceof dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity<?,?> g
                        && g.isAlive() && p.getUUID().equals(g.getOwnerUUID()) && has(g,"flesh") && TechItem.safe(level,p,g.position(),g)){
                        var pos=g.position();g.discard();e.setCanceled(true);p.setHealth(p.getMaxHealth());p.clearFire();p.fallDistance=0;p.invulnerableTime=60;
                        p.teleportTo(level,pos.x,pos.y,pos.z,p.getYRot(),p.getXRot());RaceEvents.message(p,"monsterperspective.message.revive");return true;
                    }
                }
            }
            return false;
        }
    }
    public static final class CuriosBridge {
        static boolean equipped(Player p){
            return top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(p).map(inv->{
                var handler=inv.getEquippedCurios();
                for(int i=0;i<handler.getSlots();i++)
                    if(handler.getStackInSlot(i).is(MonsterPerspective.FULL_SOUL.get()))return true;
                return false;
            }).orElse(false);
        }
        static void register(){
            top.theillusivec4.curios.api.CuriosApi.registerCurio(MonsterPerspective.FULL_SOUL.get(),new top.theillusivec4.curios.api.type.capability.ICurioItem(){
                @Override public void curioTick(top.theillusivec4.curios.api.SlotContext context,ItemStack s){
                    if(context.entity() instanceof Player p && !p.level().isClientSide){
                        var a=p.getAttribute(Attributes.MOVEMENT_SPEED);var id=MonsterPerspective.id("soul_speed");
                        if(a!=null && !a.hasModifier(id))a.addTransientModifier(new AttributeModifier(id,0.5,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                    }
                }
                @Override public void onUnequip(top.theillusivec4.curios.api.SlotContext context,ItemStack next,ItemStack prev){
                    var a=context.entity().getAttribute(Attributes.MOVEMENT_SPEED);if(a!=null)a.removeModifier(MonsterPerspective.id("soul_speed"));
                }
            });
        }
    }
}
