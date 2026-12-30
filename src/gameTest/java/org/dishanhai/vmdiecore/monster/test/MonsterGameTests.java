package org.dishanhai.vmdiecore.monster.test;

import org.dishanhai.vmdiecore.monster.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.*;
import java.util.List;

@GameTestHolder(MonsterPerspective.ID)
@PrefixGameTestTemplate(false)
public final class MonsterGameTests {
    @GameTest(template="empty") public static void migrationKeepsReleasedRegistryAndPlayerData(GameTestHelper h){
        h.assertTrue(net.neoforged.fml.ModList.get().isLoaded("vmdiecore"),"Core must own the migrated module");
        h.assertTrue(!net.neoforged.fml.ModList.get().isLoaded("monsterperspective"),"Standalone mod must not be loaded alongside core");
        h.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(MonsterPerspective.BONE.get()).equals(MonsterPerspective.id("bone_part")),"Released item namespace retained");
        h.assertTrue(!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(MonsterPerspective.id("flesh_part")),"Flesh part is no longer registered");
        h.assertTrue(!net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(MonsterPerspective.id("soul_glass")),"Soul glass is no longer registered");
        h.assertTrue(Network.Sync.TYPE.id().getNamespace().equals("vmd"),"Payload namespace follows the vmd resources");
        var original=serverPlayer(h,Race.SKELETON);original.getPersistentData().putLong("mp_change_after",12345);
        var clone=serverPlayer(h,Race.ZOMBIE);
        new RaceEvents().clone(new net.neoforged.neoforge.event.entity.player.PlayerEvent.Clone(clone,original,true));
        RaceEvents.applyAttributes(clone);
        h.assertTrue(Race.of(clone)==Race.SKELETON && Math.abs(clone.getMaxHealth()-16)<0.01,"Legacy player race survives cloning");
        h.assertTrue(clone.getPersistentData().getLong("mp_change_after")==12345,"Legacy reselection cooldown retained");h.succeed();
    }
    @GameTest(template="empty") public static void coreStackingRoundTripsMigratedTechnology(GameTestHelper h){
        var id=MonsterPerspective.id("bone_part");
        org.dishanhai.vmdiecore.item.StackLimits.setLimit(id,512);
        try{
            var stack=MonsterPerspective.BONE.toStack(300);
            h.assertTrue(stack.getMaxStackSize()==512,"Core stacking applies to migrated technology");
            var encoded=stack.save(h.getLevel().registryAccess());
            var decoded=ItemStack.parse(h.getLevel().registryAccess(),encoded).orElseThrow();
            h.assertTrue(decoded.is(MonsterPerspective.BONE) && decoded.getCount()==300,"Large legacy-namespace technology stack saves and loads");
            var p=serverPlayer(h,Race.ZOMBIE);p.getInventory().add(decoded);
            h.assertTrue(p.getInventory().countItem(MonsterPerspective.BONE.get())==300,"Inventory accepts the entire enlarged technology stack");
        }finally{org.dishanhai.vmdiecore.item.StackLimits.setLimit(id,64);}
        h.succeed();
    }
    @GameTest(template="empty") public static void coreTechnologyQueriesRespectAllRaces(GameTestHelper h){
        for(Race race:Race.values()){
            var p=serverPlayer(h,race);
            h.assertTrue(org.dishanhai.vmdiecore.compat.kubejs.TechnologyBinding.getRace(p).equals(race.id()),"Script query reads migrated race data");
            for(Race tech:List.of(Race.ZOMBIE,Race.SKELETON,Race.ENDERMAN,Race.ARTHROPOD)){
                h.assertTrue(org.dishanhai.vmdiecore.compat.kubejs.TechnologyBinding.hasTech(p,tech.id())==(race==tech||race==Race.VESPERIS),"Script technology gate: "+race+" -> "+tech);
            }
        }
        h.succeed();
    }
    @GameTest(template="empty") public static void newPlayersDefaultToZombie(GameTestHelper h){
        var p=serverPlayer(h,Race.ZOMBIE);p.getPersistentData().remove("mp_race");p.getPersistentData().remove("mp_change_after");
        new RaceEvents().login(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent(p));
        h.assertTrue(Race.of(p)==Race.ZOMBIE,"Players without a race default to zombie on login");
        p.getPersistentData().putString("mp_race",Race.SKELETON.id());
        new RaceEvents().login(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent(p));
        h.assertTrue(Race.of(p)==Race.SKELETON,"Existing race is not overwritten on login");h.succeed();
    }
    @GameTest(template="empty") public static void raceCommandNames(GameTestHelper h){
        h.assertTrue(Race.parse("zombie")==Race.ZOMBIE && Race.parse("skeleton")==Race.SKELETON && Race.parse("enderman")==Race.ENDERMAN,"Vanilla race command names resolve");
        h.assertTrue(Race.parse("spider")==Race.ARTHROPOD && Race.parse("arthropod")==Race.ARTHROPOD,"Spider aliases resolve");
        h.assertTrue(Race.parse("vesperis")==Race.VESPERIS && Race.parse("vampire")==Race.VESPERIS,"Vesperis aliases resolve");
        h.assertTrue(Race.ARTHROPOD.commandId().equals("spider") && Race.VESPERIS.id().equals("vesperis") && Race.VESPERIS.commandId().equals("vesperis"),"Vesperis is the canonical id and command id");
        h.assertTrue(Race.parse("dragon")==null,"Unknown race is rejected");h.succeed();
    }
    @GameTest(template="empty") public static void vesperisLegacySaveMigration(GameTestHelper h){
        var p=serverPlayer(h,Race.VESPERIS);
        p.getPersistentData().putString("mp_race","vampire");
        h.assertTrue(Race.of(p)==Race.VESPERIS,"Legacy vampire saves still read as Vesperis");
        new RaceEvents().login(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent(p));
        h.assertTrue("vesperis".equals(p.getPersistentData().getString("mp_race")),"Legacy vampire saves normalise to vesperis on login");
        var zombie=serverPlayer(h,Race.ZOMBIE);
        new RaceEvents().login(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent(zombie));
        h.assertTrue("zombie".equals(zombie.getPersistentData().getString("mp_race")),"Non-Vesperis saves are not rewritten");
        h.assertTrue(Race.of(serverPlayer(h,Race.VESPERIS))==Race.VESPERIS,"New Vesperis saves use the canonical id");
        var query=serverPlayer(h,Race.VESPERIS);
        h.assertTrue(org.dishanhai.vmdiecore.compat.kubejs.TechnologyBinding.getRace(query).equals("vesperis"),"KubeJS race query returns vesperis");
        h.assertTrue(Race.parse("vampire")==Race.VESPERIS,"Legacy vampire alias remains accepted");
        h.succeed();
    }
    @GameTest(template="empty") public static void vmdraceCommandSetsRace(GameTestHelper h){
        var p=serverPlayer(h,Race.ZOMBIE);
        var source=p.createCommandSourceStack();
        h.getLevel().getServer().getCommands().performPrefixedCommand(source,"vmdrace spider");
        h.assertTrue(Race.of(p)==Race.ARTHROPOD,"vmdrace sets the spider race directly");
        h.getLevel().getServer().getCommands().performPrefixedCommand(source,"vmdrace vesperis");
        h.assertTrue(Race.of(p)==Race.VESPERIS,"vmdrace accepts vesperis");
        h.getLevel().getServer().getCommands().performPrefixedCommand(source,"vmdrace dragon");
        h.assertTrue(Race.of(p)==Race.VESPERIS,"Unknown race leaves the race unchanged");h.succeed();
    }
    @GameTest(template="empty") public static void freecamOnlyForSkeleton(GameTestHelper h){
        h.assertTrue(Race.SKELETON.canUseFreecam(),"Skeleton may use freecam");
        for(Race race:List.of(Race.ZOMBIE,Race.ENDERMAN,Race.ARTHROPOD,Race.VESPERIS))
            h.assertTrue(!race.canUseFreecam(),race+" must not use freecam");
        h.succeed();
    }
    @GameTest(template="empty") public static void vesperisFlightEntersBatFormAndRestoresHealth(GameTestHelper h){
        var p=serverPlayer(h,Race.VESPERIS);
        p.getAbilities().mayfly=false;p.getAbilities().flying=false;p.setHealth(10.0F);
        VesperisFlight.ensure(p);
        h.assertTrue(p.getAbilities().mayfly,"Vesperis race grants flight in player form without bat form");
        p.getAbilities().flying=true;p.setHealth(10.0F);
        VesperisBatForm.tick(p);
        h.assertTrue(VesperisBatForm.isBat(p),"Flying Vesperis enters bat form automatically");
        h.assertTrue(Math.abs(p.getMaxHealth()-6.0F)<0.001F,"Bat form max health is 6");
        h.assertTrue(Math.abs(p.getHealth()-3.0F)<0.001F,"10/20 becomes 3/6");
        h.assertTrue(p.getAbilities().flying,"Entering bat form keeps the current flight");
        VesperisBatForm.tick(p);
        h.assertTrue(VesperisBatForm.isBat(p) && Math.abs(p.getHealth()-3.0F)<0.001F,"Already in bat form: no repeated conversion");
        p.setHealth(1.0F);
        VesperisBatForm.exit(p);
        h.assertTrue(!VesperisBatForm.isBat(p),"Bat form exited");
        h.assertTrue(Math.abs(p.getMaxHealth()-20.0F)<0.001F,"Max health restored to 20");
        h.assertTrue(Math.abs(p.getHealth()-(10.0F/3.0F))<0.001F,"1/6 restores to 10/3 of 20");
        h.assertTrue(p.getAbilities().mayfly && !p.getAbilities().flying,"Vesperis flight remains; current flight stops on landing");
        var nonVesperis=serverPlayer(h,Race.ZOMBIE);
        nonVesperis.getAbilities().mayfly=true;nonVesperis.getAbilities().flying=true;
        VesperisFlight.ensure(nonVesperis);
        VesperisBatForm.tick(nonVesperis);
        h.assertTrue(!VesperisBatForm.isBat(nonVesperis),"Non-Vesperis flight never enters bat form");
        h.assertTrue(!VesperisBatForm.enter(nonVesperis),"Non-Vesperis cannot enter bat form");
        h.succeed();
    }
    @GameTest(template="empty") public static void vesperisBatFormExitsOnRaceChange(GameTestHelper h){
        var p=serverPlayer(h,Race.VESPERIS);p.setHealth(20.0F);VesperisFlight.ensure(p);
        p.getAbilities().flying=true;
        h.assertTrue(VesperisBatForm.enter(p),"Vesperis enters bat form");
        RaceEvents.choose(p,Race.ZOMBIE,true);
        h.assertTrue(!VesperisBatForm.isBat(p),"Leaving the Vesperis race exits bat form");
        h.assertTrue(Math.abs(p.getMaxHealth()-20.0F)<0.001F,"Max health restored after race change");
        h.assertTrue(!p.getAbilities().mayfly && !p.getAbilities().flying,"Flight granted by the race is revoked when leaving Vesperis");
        h.succeed();
    }
    @GameTest(template="empty") public static void vesperisBatFormHitboxMatchesBat(GameTestHelper h){
        var p=serverPlayer(h,Race.VESPERIS);p.setHealth(20.0F);
        VesperisFlight.ensure(p);p.getAbilities().flying=true;
        VesperisBatForm.tick(p);
        h.assertTrue(VesperisBatForm.isBat(p),"Flying Vesperis enters bat form");
        h.assertTrue(Math.abs(p.getBbWidth()-0.5F)<0.001F,"Bat form width matches vanilla bat");
        h.assertTrue(Math.abs(p.getBbHeight()-0.9F)<0.001F,"Bat form height matches vanilla bat");
        h.assertTrue(Math.abs(p.getEyeHeight()-0.45F)<0.001F,"Bat form eye height matches vanilla bat");
        p.setOnGround(true);p.setShiftKeyDown(true);VesperisBatForm.tick(p);
        h.assertTrue(!VesperisBatForm.isBat(p),"Shift landing exits bat form");
        h.assertTrue(Math.abs(p.getBbWidth()-0.6F)<0.001F && Math.abs(p.getBbHeight()-1.8F)<0.001F,"Exit restores the player hitbox");
        h.succeed();
    }
    @GameTest(template="empty") public static void vesperisBatTransitionDoesNotSimulateDamage(GameTestHelper h){
        var p=serverPlayer(h,Race.VESPERIS);p.setHealth(10.0F);p.invulnerableTime=0;p.hurtTime=0;
        VesperisFlight.ensure(p);p.getAbilities().flying=true;
        VesperisBatForm.tick(p);
        h.assertTrue(VesperisBatForm.isBat(p),"Entering bat form succeeds");
        h.assertTrue(p.hurtTime==0 && p.invulnerableTime==0,"Entering bat form does not set hurt/invulnerability feedback state");
        h.assertTrue(Math.abs(p.getHealth()-3.0F)<0.001F,"Entering bat form preserves the health ratio 10/20 -> 3/6");
        p.setOnGround(true);p.setShiftKeyDown(true);VesperisBatForm.tick(p);
        h.assertTrue(!VesperisBatForm.isBat(p),"Leaving bat form succeeds");
        h.assertTrue(p.hurtTime==0 && p.invulnerableTime==0,"Leaving bat form does not set hurt/invulnerability feedback state");
        h.assertTrue(Math.abs(p.getHealth()-10.0F)<0.001F,"Leaving bat form preserves the health ratio 3/6 -> 10/20");
        h.succeed();
    }
    @GameTest(template="empty") public static void vesperisFlightRespectsCreativeFlight(GameTestHelper h){
        var p=serverPlayer(h,Race.VESPERIS);
        p.setGameMode(GameType.CREATIVE);
        VesperisFlight.ensure(p);
        h.assertTrue(p.getAbilities().mayfly && !p.getPersistentData().getBoolean("mp_vesperis_flight_granted"),"Creative flight is not claimed by the race");
        RaceEvents.choose(p,Race.ZOMBIE,true);
        h.assertTrue(p.getAbilities().mayfly,"Leaving Vesperis keeps creative flight");
        h.succeed();
    }
    @GameTest(template="empty") public static void vesperisBatFormClearsOnDeathClone(GameTestHelper h){
        var p=serverPlayer(h,Race.VESPERIS);p.setHealth(10.0F);
        h.assertTrue(VesperisBatForm.enter(p),"Vesperis enters bat form");
        var clone=serverPlayer(h,Race.VESPERIS);
        new RaceEvents().clone(new net.neoforged.neoforge.event.entity.player.PlayerEvent.Clone(clone,p,true));
        h.assertTrue(!VesperisBatForm.isBat(clone),"Death respawn clears bat form");
        h.assertTrue(Math.abs(clone.getMaxHealth()-20.0F)<0.001F,"Death respawn does not keep the bat health cap");
        h.succeed();
    }
    @GameTest(template="empty") public static void vesperisBatFormShiftLandingExits(GameTestHelper h){
        var p=serverPlayer(h,Race.VESPERIS);p.setHealth(20.0F);
        VesperisFlight.ensure(p);
        p.getAbilities().flying=true;
        h.assertTrue(VesperisBatForm.enter(p),"Vesperis enters bat form");
        p.setOnGround(false);p.setShiftKeyDown(true);VesperisBatForm.tick(p);
        h.assertTrue(VesperisBatForm.isBat(p),"Shift in the air does not exit bat form");
        p.setOnGround(true);VesperisBatForm.tick(p);
        h.assertTrue(!VesperisBatForm.isBat(p),"Shift while landed exits bat form");
        h.assertTrue(p.getAbilities().mayfly && !p.getAbilities().flying,"Vesperis flight remains available while the current flight stops");
        h.succeed();
    }
    @GameTest(template="empty") public static void vesperisBatFormRestoresOnLogin(GameTestHelper h){
        var p=serverPlayer(h,Race.VESPERIS);p.setHealth(10.0F);
        VesperisFlight.ensure(p);p.getAbilities().flying=true;
        h.assertTrue(VesperisBatForm.enter(p),"Vesperis enters bat form");
        var max=p.getAttribute(Attributes.MAX_HEALTH);if(max!=null)max.removeModifier(MonsterPerspective.id("vesperis_bat_health"));
        p.getAbilities().mayfly=false;p.getAbilities().flying=false;p.onUpdateAbilities();
        h.assertTrue(Math.abs(p.getMaxHealth()-20.0F)<0.01F,"Modifier removed to simulate a reconnect");
        VesperisBatForm.restoreOnLogin(p);
        h.assertTrue(Math.abs(p.getMaxHealth()-6.0F)<0.01F,"Bat health cap restored after reconnect");
        h.assertTrue(Math.abs(p.getHealth()-3.0F)<0.01F,"Saved bat health is kept");
        VesperisFlight.ensure(p);
        h.assertTrue(p.getAbilities().mayfly,"Vesperis flight restored after reconnect");
        h.succeed();
    }
    @GameTest(template="empty") public static void skeletonFreecamBodyBlocksDamageAndKnockback(GameTestHelper h){
        var p=serverPlayer(h,Race.SKELETON);p.setHealth(p.getMaxHealth());p.invulnerableTime=0;
        SkeletonFreecam.setActive(p,true);
        h.assertTrue(SkeletonFreecam.isActive(p),"Freecam protection is active for a skeleton");
        boolean damaged=p.hurt(p.damageSources().genericKill(),10000.0F);
        h.assertTrue(!damaged && p.isAlive() && Math.abs(p.getHealth()-p.getMaxHealth())<0.001F,"Protected body takes no damage even from invulnerability-bypassing damage");
        boolean normalDamaged=p.hurt(p.damageSources().generic(),10.0F);
        h.assertTrue(!normalDamaged && p.isAlive() && Math.abs(p.getHealth()-p.getMaxHealth())<0.001F,"Protected body takes no ordinary damage");
        var before=p.getDeltaMovement();
        p.knockback(1.0D,1.0D,0.0D);
        h.assertTrue(p.getDeltaMovement().distanceTo(before)<1.0E-6D,"Protected body is not knocked back");
        var zombie=new net.minecraft.world.entity.monster.Zombie(h.getLevel());
        zombie.setTarget(p);
        h.assertTrue(zombie.getTarget()==p,"Mobs can still target the protected body");
        boolean hit=zombie.doHurtTarget(p);
        h.assertTrue(!hit && zombie.getTarget()==p && Math.abs(p.getHealth()-p.getMaxHealth())<0.001F,"A mob can target and attack the body, but deals no damage");
        p.getPersistentData().putBoolean(ZombieFrenzy.KILL_COMMAND,true);
        try{p.invulnerableTime=0;p.hurt(p.damageSources().genericKill(),10000.0F);}finally{p.getPersistentData().remove(ZombieFrenzy.KILL_COMMAND);}
        h.assertTrue(p.isDeadOrDying(),"Admin /kill bypasses the freecam protection");
        h.assertTrue(!SkeletonFreecam.isActive(p),"Protection is cleared on death");
        h.succeed();
    }
    @GameTest(template="empty") public static void skeletonFreecamOnlyAppliesToSkeletons(GameTestHelper h){
        var skeleton=serverPlayer(h,Race.SKELETON);
        SkeletonFreecam.setActive(skeleton,true);
        SkeletonFreecam.setActive(skeleton,false);
        h.assertTrue(!SkeletonFreecam.isActive(skeleton),"Closing freecam turns protection off");
        SkeletonFreecam.setActive(skeleton,true);
        skeleton.getPersistentData().putString("mp_race",Race.ZOMBIE.id());
        SkeletonFreecam.tick(skeleton);
        h.assertTrue(!SkeletonFreecam.isActive(skeleton),"Leaving the skeleton race invalidates protection");
        var zombie=serverPlayer(h,Race.ZOMBIE);SkeletonFreecam.setActive(zombie,true);
        h.assertTrue(!SkeletonFreecam.isActive(zombie),"Non-skeleton players cannot claim freecam protection");
        var plain=serverPlayer(h,Race.SKELETON);plain.invulnerableTime=0;float hp=plain.getHealth();
        boolean hurt=plain.hurt(plain.damageSources().genericKill(),1.0F);
        h.assertTrue(hurt && plain.getHealth()<hp,"Skeleton outside freecam still takes normal damage");
        h.succeed();
    }
    @GameTest(template="empty") public static void zombieFrenzyDelaysDeath(GameTestHelper h){
        var p=serverPlayer(h,Race.ZOMBIE);p.setHealth(20.0F);p.invulnerableTime=0;
        p.hurt(p.damageSources().genericKill(),10000.0F);
        h.assertTrue(ZombieFrenzy.isActive(p),"Lethal damage starts death frenzy");
        h.assertTrue(p.isAlive() && Math.abs(p.getHealth()-1.0F)<0.001F,"Zombie survives at 1 HP");
        p.invulnerableTime=0;
        boolean damaged=p.hurt(p.damageSources().genericKill(),10000.0F);
        h.assertTrue(!damaged && ZombieFrenzy.isActive(p) && Math.abs(p.getHealth()-1.0F)<0.001F,"Frenzy blocks further damage");
        p.setHealth(20.0F);
        ZombieFrenzy.tick(p);
        h.assertTrue(ZombieFrenzy.isActive(p) && Math.abs(p.getHealth()-20.0F)<0.001F,"Healing does not cancel the death frenzy");
        p.invulnerableTime=0;
        boolean damagedAfterHeal=p.hurt(p.damageSources().genericKill(),10000.0F);
        h.assertTrue(!damagedAfterHeal && ZombieFrenzy.isActive(p) && Math.abs(p.getHealth()-20.0F)<0.001F,"Frenzy still blocks damage after healing");
        new RaceEvents().respawn(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerRespawnEvent(p,false));
        h.assertTrue(ZombieFrenzy.isActive(p),"A non-death respawn event does not cancel the pending frenzy");
        p.getPersistentData().putLong("mp_zombie_frenzy_until",p.server.overworld().getGameTime()-1);
        ZombieFrenzy.tick(p);
        h.assertTrue(p.isDeadOrDying(),"Timer expiry triggers death even after being healed to full health");
        h.assertTrue(!ZombieFrenzy.isActive(p),"Frenzy state is cleared after the final death");
        h.succeed();
    }
    @GameTest(template="empty") public static void zombieFrenzyCommandKillBypasses(GameTestHelper h){
        var p=serverPlayer(h,Race.ZOMBIE);p.setHealth(20.0F);p.invulnerableTime=0;
        p.hurt(p.damageSources().genericKill(),10000.0F);
        h.assertTrue(ZombieFrenzy.isActive(p),"Frenzy is active before /kill");
        try{
            var kill=net.minecraft.server.commands.KillCommand.class.getDeclaredMethod("kill",
                    net.minecraft.commands.CommandSourceStack.class,java.util.Collection.class);
            kill.setAccessible(true);
            kill.invoke(null,p.createCommandSourceStack(),java.util.List.of(p));
        }catch(ReflectiveOperationException ex){throw new RuntimeException(ex);}
        h.assertTrue(p.isDeadOrDying(),"Vanilla /kill bypasses the death frenzy");
        h.assertTrue(!ZombieFrenzy.isActive(p),"Frenzy state cleared after /kill");
        h.succeed();
    }
    @GameTest(template="empty") public static void zombieFrenzyCureDeathBypasses(GameTestHelper h){
        var p=serverPlayer(h,Race.ZOMBIE);p.setHealth(20.0F);p.invulnerableTime=0;
        p.hurt(p.damageSources().genericKill(),10000.0F);
        h.assertTrue(ZombieFrenzy.isActive(p),"Frenzy is active before the cure");
        p.getPersistentData().putBoolean("mp_cure_death",true);
        try{p.kill();}finally{p.getPersistentData().remove("mp_cure_death");}
        h.assertTrue(p.isDeadOrDying(),"Golden-apple cure death bypasses the frenzy");
        h.assertTrue(!ZombieFrenzy.isActive(p),"Frenzy state cleared after the cure death");
        h.succeed();
    }
    @GameTest(template="empty") public static void zombieFrenzyFleshGolemOnlyAtFinalDeath(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var p=serverPlayer(h,Race.ZOMBIE);p.setHealth(20.0F);p.invulnerableTime=0;
        var g=golem(h,"flesh",p);var location=g.position();
        p.hurt(p.damageSources().genericKill(),10000.0F);
        h.assertTrue(ZombieFrenzy.isActive(p),"Frenzy starts on lethal damage");
        h.assertTrue(g.isAlive() && !g.isRemoved(),"Flesh golem is not consumed before the final death");
        h.assertTrue(!p.isDeadOrDying(),"Player survives the first lethal hit");
        p.getPersistentData().putLong("mp_zombie_frenzy_until",p.server.overworld().getGameTime()-1);
        ZombieFrenzy.tick(p);
        h.assertTrue(g.isRemoved(),"Flesh golem is consumed at the final death");
        h.assertTrue(p.isAlive() && Math.abs(p.getHealth()-p.getMaxHealth())<0.001F,"Owner is revived at the final death");
        h.assertTrue(p.position().distanceTo(location)<0.1,"Owner is moved to the golem location");
        h.assertTrue(!ZombieFrenzy.isActive(p),"Frenzy state cleared after revival");
        h.succeed();
    }
    private static Player player(GameTestHelper h,Race race){
        Player p=h.makeMockPlayer(GameType.SURVIVAL);p.getPersistentData().putString("mp_race",race.id());RaceEvents.applyAttributes(p);p.refreshDimensions();p.setHealth(p.getMaxHealth());return p;
    }
    @GameTest(template="empty") public static void healthAndArmorDoNotStack(GameTestHelper h){
        Player p=player(h,Race.ZOMBIE);RaceEvents.applyAttributes(p);h.assertTrue(p.getArmorValue()==2,"Zombie armor must be exactly +2");
        p.getPersistentData().putString("mp_race","skeleton");RaceEvents.applyAttributes(p);RaceEvents.applyAttributes(p);
        h.assertTrue(Math.abs(p.getMaxHealth()-16)<0.01,"Skeleton health must be 16");h.assertTrue(p.getArmorValue()==0,"Previous armor removed");
        p.getPersistentData().putString("mp_race","enderman");RaceEvents.applyAttributes(p);h.assertTrue(p.getMaxHealth()==40,"Enderman health must be 40");h.succeed();
    }
    @GameTest(template="empty") public static void bodyAndEyeHeights(GameTestHelper h){
        Player p=player(h,Race.ENDERMAN);h.assertTrue(p.getDimensions(Pose.STANDING).height()==3,"Enderman 3 block body");
        h.assertTrue(p.getDimensions(Pose.CROUCHING).height()==3,"Enderman cannot bypass ceiling by crouching");
        h.assertTrue(p.getEyeHeight()>2.6,"Enderman eye level");
        p.getPersistentData().putString("mp_race","arthropod");p.refreshDimensions();h.assertTrue(p.getBbHeight()==1,"Spider 1 block body");h.assertTrue(p.getBbWidth()==1.4F,"Spider width");h.succeed();
    }
    @GameTest(template="empty") public static void undeadPotionsReverse(GameTestHelper h){
        Player p=player(h,Race.SKELETON);p.setHealth(10);
        MobEffects.HARM.value().applyInstantenousEffect(null,null,p,0,1);h.assertTrue(p.getHealth()>10,"Harming must heal undead");
        float before=p.getHealth();p.invulnerableTime=0;
        MobEffects.HEAL.value().applyInstantenousEffect(null,null,p,0,1);h.assertTrue(p.getHealth()<before,"Healing must damage undead");h.succeed();
    }
    @GameTest(template="empty") public static void skeletonCanEatWithoutHunger(GameTestHelper h){
        Player p=player(h,Race.SKELETON);p.getFoodData().setFoodLevel(20);h.assertTrue(p.canEat(false),"Skeleton can eat at full hidden food level");p.setSwimming(true);h.assertTrue(!p.isSwimming(),"Skeleton cannot swim");h.succeed();
    }
    @GameTest(template="empty") public static void wallClimbAndWaterSensitivity(GameTestHelper h){
        Player p=player(h,Race.ARTHROPOD);p.horizontalCollision=true;h.assertTrue(p.onClimbable(),"Spider can climb a wall");
        p.getPersistentData().putString("mp_race","enderman");h.assertTrue(p.isSensitiveToWater(),"Enderman reacts to water bottles");h.succeed();
    }
    @GameTest(template="empty") public static void vesperisBodyAndFallImmunity(GameTestHelper h){
        Player p=player(h,Race.VESPERIS);h.assertTrue(p.isInvisible(),"Naked Vesperis invisible");h.assertTrue(!p.hasEffect(MobEffects.INVISIBILITY),"No particle-emitting potion effect");
        p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.LEATHER_HELMET));h.assertTrue(!p.isInvisible(),"Equipment reveals Vesperis");
        p.hurt(p.damageSources().fall(),100);h.assertTrue(p.getHealth()==20,"Fall damage must be canceled");h.succeed();
    }
    @GameTest(template="empty") public static void vesperisSharesOnlyTechnology(GameTestHelper h){
        Player p=player(h,Race.VESPERIS);for(Race r:Race.values())h.assertTrue(Race.hasTech(p,r),"Vesperis must have every technology");
        h.assertTrue(!p.isInvertedHealAndHarm(),"Vesperis must not inherit zombie potion weakness");h.assertTrue(p.getBbHeight()==1.8F,"Vesperis keeps player body");h.succeed();
    }
    @GameTest(template="empty") public static void venomReplacesFermentedEye(GameTestHelper h){
        h.assertTrue(Ingredient.of(Items.FERMENTED_SPIDER_EYE).test(MonsterPerspective.VENOM.toStack()),"Venom must match fermented spider eye recipes");
        var shapeless=new ShapelessRecipe("venom_test",CraftingBookCategory.MISC,new ItemStack(Items.DIAMOND),net.minecraft.core.NonNullList.of(Ingredient.EMPTY,Ingredient.of(Items.FERMENTED_SPIDER_EYE),Ingredient.of(Items.PAPER)));
        h.assertTrue(shapeless.matches(CraftingInput.of(2,1,List.of(MonsterPerspective.VENOM.toStack(),new ItemStack(Items.PAPER))),h.getLevel()),"Optimized shapeless ingredient matching accepts venom");
        h.assertTrue(!Ingredient.of(Items.SPIDER_EYE).test(MonsterPerspective.VENOM.toStack()),"Venom must not replace raw eye");h.succeed();
    }
    @GameTest(template="empty") public static void silkPreservesAndRejectsConflicts(GameTestHelper h){
        SilkRecipe recipe=new SilkRecipe(CraftingBookCategory.EQUIPMENT);
        ItemStack pick=new ItemStack(Items.DIAMOND_PICKAXE);
        var lookup=h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        pick.enchant(lookup.getOrThrow(Enchantments.UNBREAKING),2);
        ItemStack silk=new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(MonsterPerspective.id("silk_fortune")));
        ItemStack result=recipe.assemble(CraftingInput.of(2,1,List.of(pick,silk)),h.getLevel().registryAccess());
        h.assertTrue(!result.isEmpty(),"Applicable silk must enchant");h.assertTrue(EnchantmentHelper.getItemEnchantmentLevel(lookup.getOrThrow(Enchantments.UNBREAKING),result)==2,"Existing enchantment retained");
        h.assertTrue(EnchantmentHelper.getItemEnchantmentLevel(lookup.getOrThrow(Enchantments.FORTUNE),result)==2,"Fortune II applied");
        pick.enchant(lookup.getOrThrow(Enchantments.SILK_TOUCH),1);
        h.assertTrue(recipe.assemble(CraftingInput.of(2,1,List.of(pick,silk)),h.getLevel().registryAccess()).isEmpty(),"Silk touch and fortune conflict rejected");h.succeed();
    }
    @GameTest(template="empty") public static void curseSilkAppliesToPlainWeapon(GameTestHelper h){
        SilkRecipe recipe=new SilkRecipe(CraftingBookCategory.EQUIPMENT);
        var silk=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(MonsterPerspective.id("silk_curse_of_binding"));
        ItemStack result=recipe.assemble(CraftingInput.of(2,1,java.util.List.of(new ItemStack(Items.IRON_SWORD),new ItemStack(silk))),h.getLevel().registryAccess());
        h.assertTrue(!result.isEmpty(),"Binding curse silk applies to a plain sword");
        h.assertTrue(EnchantmentHelper.getItemEnchantmentLevel(h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.BINDING_CURSE),result)==1,"Binding curse level one");
        var vanish=net.minecraft.core.registries.BuiltInRegistries.ITEM.get(MonsterPerspective.id("silk_curse_of_vanishing"));
        ItemStack vanished=recipe.assemble(CraftingInput.of(2,1,java.util.List.of(new ItemStack(Items.IRON_SWORD),new ItemStack(vanish))),h.getLevel().registryAccess());
        h.assertTrue(!vanished.isEmpty(),"Vanishing curse silk applies to a plain sword");h.succeed();
    }
    @GameTest(template="empty") public static void anvilSpellbookEnchantsWeapon(GameTestHelper h){
        var p=serverPlayer(h,Race.SKELETON);
        var book=new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(MonsterPerspective.id("enchanted_book_sharpness")));
        var sharp=p.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS);
        var plain=new net.neoforged.neoforge.event.AnvilUpdateEvent(new ItemStack(Items.IRON_SWORD),book,"",0L,p);
        new AnvilBookEvents().anvil(plain);
        h.assertTrue(!plain.getOutput().isEmpty(),"Anvil accepts a race spellbook");
        h.assertTrue(EnchantmentHelper.getEnchantmentsForCrafting(plain.getOutput()).getLevel(sharp)==3,"Sharpness III applied");
        h.assertTrue(plain.getMaterialCost()==1,"One spellbook is consumed");
        ItemStack stacked=new ItemStack(Items.IRON_SWORD);
        EnchantmentHelper.updateEnchantments(stacked,m->m.set(sharp,3));
        var merged=new net.neoforged.neoforge.event.AnvilUpdateEvent(stacked,book,"",0L,p);
        new AnvilBookEvents().anvil(merged);
        h.assertTrue(EnchantmentHelper.getEnchantmentsForCrafting(merged.getOutput()).getLevel(sharp)==4,"Equal level bumps by one");h.succeed();
    }
    @GameTest(template="empty") public static void spellbookCannotEnchantByCrafting(GameTestHelper h){
        SilkRecipe recipe=new SilkRecipe(CraftingBookCategory.EQUIPMENT);
        var book=new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(MonsterPerspective.id("enchanted_book_fortune")));
        var silk=new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(MonsterPerspective.id("silk_fortune")));
        h.assertTrue(recipe.assemble(CraftingInput.of(2,1,java.util.List.of(book,silk)),h.getLevel().registryAccess()).isEmpty(),"A spellbook is not a crafting catalyst");
        h.assertTrue(recipe.assemble(CraftingInput.of(2,1,java.util.List.of(silk,book)),h.getLevel().registryAccess()).isEmpty(),"A spellbook is not an enchantable target");h.succeed();
    }
    private static net.minecraft.server.level.ServerPlayer serverPlayer(GameTestHelper h,Race race){
        var profile=new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"ArchiveTest");
        var p=new net.minecraft.server.level.ServerPlayer(h.getLevel().getServer(),h.getLevel(),profile,net.minecraft.server.level.ClientInformation.createDefault());
        var connection=new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        p.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(h.getLevel().getServer(),connection,p,net.minecraft.server.network.CommonListenerCookie.createInitial(profile,false)){
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet){}
        };
        p.getPersistentData().putString("mp_race",race.id());RaceEvents.applyAttributes(p);p.setHealth(p.getMaxHealth());
        p.refreshDimensions();
        var pos=h.absolutePos(new net.minecraft.core.BlockPos(2,2,2));p.setPos(pos.getX()+0.5,pos.getY(),pos.getZ()+0.5);return p;
    }
    @GameTest(template="empty") public static void milkGivesGoldenAppleAndBones(GameTestHelper h){
        var p=serverPlayer(h,Race.SKELETON);p.getPersistentData().putBoolean("mp_milk_full",true);
        new RaceEvents().finish(new net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Finish(p,new ItemStack(Items.MILK_BUCKET),0,new ItemStack(Items.BUCKET)));
        h.assertTrue(p.hasEffect(MobEffects.REGENERATION)&&p.hasEffect(MobEffects.ABSORPTION),"Milk grants golden apple effects");
        h.assertTrue(p.getInventory().countItem(Items.BONE)==1,"Full health milk gives one bone");h.succeed();
    }
    @GameTest(template="empty") public static void smiteHurtsUndead(GameTestHelper h){
        Player attacker=player(h,Race.VESPERIS),target=player(h,Race.ZOMBIE);
        var enchant=h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SMITE);
        ItemStack sword=new ItemStack(Items.IRON_SWORD);sword.enchant(enchant,3);attacker.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sword);
        target.hurt(target.damageSources().playerAttack(attacker),2);h.assertTrue(target.getHealth()<13,"Smite III adds 7.5 damage before armor");h.succeed();
    }
    @GameTest(template="empty") public static void teleportScrollMarksAndReturns(GameTestHelper h){
        var p=serverPlayer(h,Race.ENDERMAN);var scroll=MonsterPerspective.SCROLL.toStack();p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,scroll);
        var origin=p.position();MonsterPerspective.SCROLL.get().use(h.getLevel(),p,net.minecraft.world.InteractionHand.MAIN_HAND);
        h.assertTrue(TechItem.data(scroll).contains("dimension"),"First use marks dimension and position");
        p.setPos(origin.add(2,0,0));p.getCooldowns().removeCooldown(scroll.getItem());
        MonsterPerspective.SCROLL.get().use(h.getLevel(),p,net.minecraft.world.InteractionHand.MAIN_HAND);
        h.assertTrue(p.position().distanceTo(origin)<0.1,"Second use returns to marked position");h.assertTrue(scroll.isEmpty(),"Scroll consumed after successful return");h.succeed();
    }
    @GameTest(template="empty") public static void boundPearlBreaksForMissingEntity(GameTestHelper h){
        var p=serverPlayer(h,Race.ENDERMAN);var pearl=MonsterPerspective.BOUND.toStack();var n=new net.minecraft.nbt.CompoundTag();n.putUUID("target",java.util.UUID.randomUUID());TechItem.data(pearl,n);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,pearl);MonsterPerspective.BOUND.get().use(h.getLevel(),p,net.minecraft.world.InteractionHand.MAIN_HAND);
        h.assertTrue(pearl.isEmpty(),"Missing/unloaded target breaks binding pearl");h.succeed();
    }
    private static dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity<?,?> golem(GameTestHelper h,String material,Player owner){
        var type=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("modulargolems","humanoid_golem"));
        var g=(dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity<?,?>)type.create(h.getLevel());
        var part=(dev.xkmc.modulargolems.content.item.golem.GolemPart<?,?>)net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("modulargolems","humanoid_golem_body"));
        var mat=part.parseMaterial(MonsterPerspective.id(material));
        g.onCreate(new java.util.ArrayList<>(List.of(mat,mat,mat)),dev.xkmc.modulargolems.content.item.data.GolemUpgrade.EMPTY,owner.getUUID());
        var pos=h.absolutePos(new net.minecraft.core.BlockPos(2,2,2));g.setPos(pos.getX()+0.5,pos.getY(),pos.getZ()+0.5);h.getLevel().addFreshEntity(g);return g;
    }
    @GameTest(template="empty") public static void boneGolemRevivesWithCooldown(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var p=serverPlayer(h,Race.SKELETON);var g=golem(h,"bone",p);g.setHealth(1);g.hurt(g.damageSources().genericKill(),10000);
        h.assertTrue(g.isAlive()&&g.getHealth()==g.getMaxHealth(),"Native bone golem survives lethal hit");
        h.assertTrue(g.getPersistentData().getLong("mp_bone_after")>h.getLevel().getGameTime(),"Revival starts cooldown");
        g.invulnerableTime=0;g.hurt(g.damageSources().genericKill(),10000);h.assertTrue(g.isDeadOrDying(),"Second lethal hit during cooldown kills golem");h.succeed();
    }
    @GameTest(template="empty") public static void soulCharmTicksAndUnequipsThroughCurios(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("curios")){h.succeed();return;}
        var p=serverPlayer(h,Race.SKELETON);p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.CARVED_PUMPKIN));
        var inventory=top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(p).orElseThrow();
        h.assertTrue(inventory.getStacksHandler("charm").isPresent(),"Migrated charm slot is assigned to players");
        double base=p.getAttributeValue(Attributes.MOVEMENT_SPEED);
        inventory.setEquippedCurio("charm",0,MonsterPerspective.FULL_SOUL.toStack());curioPlayerTick(p);
        h.assertTrue(Math.abs(p.getAttributeValue(Attributes.MOVEMENT_SPEED)-base*1.5)<0.00001,"Curios applies the registered soul speed modifier");
        h.assertTrue(Integration.hasSoulCharm(p),"Worn soul bottle is detected for the soul speed particles");
        inventory.setEquippedCurio("charm",0,ItemStack.EMPTY);curioPlayerTick(p);
        h.assertTrue(!Integration.hasSoulCharm(p),"Empty charm slot stops the particle source");
        h.assertTrue(Math.abs(p.getAttributeValue(Attributes.MOVEMENT_SPEED)-base)<0.00001,"Unequipping removes the speed modifier");h.succeed();
    }
    private static void curioPlayerTick(net.minecraft.server.level.ServerPlayer p){
        for(int i=0;i<2;i++){
            p.tickCount++;p.tick();p.doTick();
            // This unattached fixture has no ServerLevel.tickNonPassenger to dispatch the entity event.
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.EntityTickEvent.Post(p));
        }
    }
    @GameTest(template="empty") public static void coreLoadsNativeGolemMaterialsFromItsOwnModNamespace(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        try{
            var type=Class.forName("dev.xkmc.modulargolems.content.config.GolemMaterialConfig");
            var config=type.getMethod("get").invoke(null);
            var ingredient=type.getMethod("getCraftIngredient",net.minecraft.resources.ResourceLocation.class);
            h.assertTrue(((Ingredient)ingredient.invoke(config,MonsterPerspective.id("bone"))).test(MonsterPerspective.BONE.toStack()),"Soul bone ingredient must load through core's resource namespace");
            h.assertTrue(((Ingredient)ingredient.invoke(config,MonsterPerspective.id("flesh"))).test(new ItemStack(Items.BEEF)),"Flesh material now resolves through the meat tag");
        }catch(ReflectiveOperationException ex){throw new RuntimeException(ex);}
        h.succeed();
    }
    @GameTest(template="empty") public static void fleshGolemResurrectsOwner(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var p=serverPlayer(h,Race.ZOMBIE);var g=golem(h,"flesh",p);var location=g.position();p.getInventory().add(new ItemStack(Items.DIAMOND));
        p.hurt(p.damageSources().genericKill(),10000);
        h.assertTrue(ZombieFrenzy.isActive(p),"Lethal damage enters death frenzy");
        h.assertTrue(!g.isRemoved(),"Flesh golem is not consumed on the first lethal hit");
        p.getPersistentData().putLong("mp_zombie_frenzy_until",p.server.overworld().getGameTime()-1);
        ZombieFrenzy.tick(p);
        h.assertTrue(p.isAlive()&&p.getHealth()==p.getMaxHealth(),"Flesh golem resurrects owner");h.assertTrue(g.isRemoved(),"Flesh golem consumed");
        h.assertTrue(p.position().distanceTo(location)<0.1,"Owner returns at golem location");h.assertTrue(p.getInventory().countItem(Items.DIAMOND)==1,"Inventory retained");h.succeed();
    }
    @GameTest(template="empty") public static void soulCaptureFillsOneBottle(GameTestHelper h){
        var p=serverPlayer(h,Race.SKELETON);p.getInventory().add(MonsterPerspective.SOUL_BOTTLE.toStack(2));var pig=net.minecraft.world.entity.EntityType.PIG.create(h.getLevel());
        new TechEvents().kill(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(pig,p.damageSources().playerAttack(p)));
        h.assertTrue(p.getInventory().countItem(MonsterPerspective.FULL_SOUL.get())==1,"One soul filled");h.assertTrue(p.getInventory().countItem(MonsterPerspective.SOUL_BOTTLE.get())==1,"One empty bottle consumed");h.succeed();
    }
    @GameTest(template="empty") public static void boundPearlSwapsLoadedEntity(GameTestHelper h){
        var p=serverPlayer(h,Race.ENDERMAN);var pig=EntityType.PIG.create(h.getLevel());var origin=p.position();var target=origin.add(2,0,0);pig.setPos(target);h.getLevel().addFreshEntity(pig);
        var pearl=MonsterPerspective.BOUND.toStack();p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,pearl);
        MonsterPerspective.BOUND.get().interactLivingEntity(pearl,p,pig,net.minecraft.world.InteractionHand.MAIN_HAND);
        MonsterPerspective.BOUND.get().use(h.getLevel(),p,net.minecraft.world.InteractionHand.MAIN_HAND);
        h.assertTrue(p.position().distanceTo(target)<0.1,"Player moves to target");h.assertTrue(pig.position().distanceTo(origin)<0.1,"Target moves to player");h.assertTrue(!pearl.isEmpty(),"Successful exchange keeps bound pearl");h.succeed();
    }
    @GameTest(template="empty") public static void bindingPearlLocksItsTarget(GameTestHelper h){
        var p=serverPlayer(h,Race.ENDERMAN);
        // Creative mode is the path that used to lose the binding: Player#interactOn passes a copy.
        p.getAbilities().instabuild=true;
        var pig=EntityType.PIG.create(h.getLevel());pig.setPos(p.position().add(2,0,0));h.getLevel().addFreshEntity(pig);
        var cow=EntityType.COW.create(h.getLevel());cow.setPos(p.position().add(-2,0,0));h.getLevel().addFreshEntity(cow);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,MonsterPerspective.BOUND.toStack());
        p.interactOn(pig,net.minecraft.world.InteractionHand.MAIN_HAND);
        var held=p.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND);
        h.assertTrue(TechItem.data(held).hasUUID("target"),"Creative interaction stores the binding on the held stack");
        h.assertTrue(TechItem.data(held).getUUID("target").equals(pig.getUUID()),"Pearl binds to the first creature");
        p.interactOn(cow,net.minecraft.world.InteractionHand.MAIN_HAND);
        h.assertTrue(TechItem.data(p.getItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND)).getUUID("target").equals(pig.getUUID()),"Bound pearl cannot be retargeted");h.succeed();
    }
    @GameTest(template="empty") public static void grudgeSpiritDragsItsKillerDown(GameTestHelper h){
        var level=h.getLevel();var pos=h.absolutePos(new net.minecraft.core.BlockPos(2,2,2));
        var spirit=(org.dishanhai.vmdiecore.entity.GrudgeSpirit)org.dishanhai.vmdiecore.registry.VMDRegistries.GRUDGE_SPIRIT.get().create(level);
        var zombie=EntityType.ZOMBIE.create(level);
        spirit.setPos(pos.getX()+0.5,pos.getY(),pos.getZ()+0.5);level.addFreshEntity(spirit);
        zombie.setPos(pos.getX()+1.5,pos.getY(),pos.getZ()+0.5);level.addFreshEntity(zombie);
        spirit.hurt(level.damageSources().mobAttack(zombie),1000.0F);
        h.assertTrue(spirit.isDeadOrDying(),"Grudge spirit dies to the mob attack");
        h.assertTrue(zombie.isDeadOrDying(),"Its killer is dragged down with it");h.succeed();
    }
    @GameTest(template="empty") public static void grudgeSpiritBlamesProjectileOwner(GameTestHelper h){
        var level=h.getLevel();var pos=h.absolutePos(new net.minecraft.core.BlockPos(2,2,2));
        var spirit=(org.dishanhai.vmdiecore.entity.GrudgeSpirit)org.dishanhai.vmdiecore.registry.VMDRegistries.GRUDGE_SPIRIT.get().create(level);
        var skeleton=EntityType.SKELETON.create(level);var arrow=EntityType.ARROW.create(level);
        spirit.setPos(pos.getX()+0.5,pos.getY(),pos.getZ()+0.5);level.addFreshEntity(spirit);
        skeleton.setPos(pos.getX()+3.5,pos.getY(),pos.getZ()+0.5);level.addFreshEntity(skeleton);
        spirit.hurt(level.damageSources().mobProjectile(arrow,skeleton),1000.0F);
        h.assertTrue(skeleton.isDeadOrDying(),"Projectile owner is blamed, not the arrow");h.succeed();
    }
    @GameTest(template="empty") public static void grudgeSpiritSparesPlayers(GameTestHelper h){
        var level=h.getLevel();var pos=h.absolutePos(new net.minecraft.core.BlockPos(2,2,2));
        var p=serverPlayer(h,Race.ENDERMAN);
        var spirit=(org.dishanhai.vmdiecore.entity.GrudgeSpirit)org.dishanhai.vmdiecore.registry.VMDRegistries.GRUDGE_SPIRIT.get().create(level);
        spirit.setPos(pos.getX()+0.5,pos.getY(),pos.getZ()+0.5);level.addFreshEntity(spirit);
        spirit.hurt(level.damageSources().playerAttack(p),1000.0F);
        h.assertTrue(spirit.isDeadOrDying(),"Grudge spirit dies to the player");
        h.assertTrue(p.isAlive(),"Player killers are never retaliated against");h.succeed();
    }
    @GameTest(template="empty") public static void cursedGolemMaterialAndParts(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var cursed=MonsterPerspective.id("cursed");
        var metal=(dev.xkmc.modulargolems.content.item.golem.GolemPart<?,?>)net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("modulargolems","metal_golem_body"));
        var dog=(dev.xkmc.modulargolems.content.item.golem.GolemPart<?,?>)net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("modulargolems","dog_golem_body"));
        try{
            var cfg=Class.forName("dev.xkmc.modulargolems.content.config.GolemMaterialConfig");
            var may=cfg.getMethod("mayApply",dev.xkmc.modulargolems.content.item.golem.GolemPart.class,net.minecraft.resources.ResourceLocation.class);
            h.assertTrue((Boolean)may.invoke(null,metal,cursed),"Cursed applies to metal golem parts");
            h.assertTrue(!(Boolean)may.invoke(null,dog,cursed),"Cursed is limited to metal and humanoid parts");
            h.assertTrue(!(Boolean)may.invoke(null,dog,MonsterPerspective.id("flesh")),"Flesh no longer applies to dog parts");
        }catch(ReflectiveOperationException ex){throw new RuntimeException(ex);}
        h.succeed();
    }
    @GameTest(template="empty") public static void golemPartRecipesAreRemoved(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var rm=h.getLevel().getRecipeManager();
        for(String id:new String[]{"metal_golem_body_from_metal_golem_template_stonecutting","humanoid_golem_arms_from_metal_golem_template_stonecutting","dog_golem_legs_from_metal_golem_template_stonecutting"}){
            h.assertTrue(rm.byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("modulargolems",id)).isEmpty(),"Golem part recipe is disabled: "+id);
        }
        h.assertTrue(rm.byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("modulargolems","metal_golem_holder")).isPresent(),"Assembling parts into a golem still works");h.succeed();
    }
    @GameTest(template="empty") public static void cursedGolemDragsItsKillerDown(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var owner=serverPlayer(h,Race.ZOMBIE);
        var golem=golem(h,"cursed",owner);
        var zombie=EntityType.ZOMBIE.create(h.getLevel());
        zombie.setPos(golem.position().add(1,0,0));h.getLevel().addFreshEntity(zombie);
        golem.hurt(h.getLevel().damageSources().mobAttack(zombie),100000.0F);
        h.assertTrue(golem.isDeadOrDying(),"Cursed golem dies");
        h.assertTrue(zombie.isDeadOrDying(),"The cursed golem drags its killer down");h.succeed();
    }
    @GameTest(template="empty") public static void revivedCursedGolemStillPunishesItsKiller(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var level=h.getLevel();var owner=serverPlayer(h,Race.ZOMBIE);
        var type=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("modulargolems","humanoid_golem"));
        var golem=(dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity<?,?>)type.create(level);
        var part=(dev.xkmc.modulargolems.content.item.golem.GolemPart<?,?>)net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("modulargolems","humanoid_golem_body"));
        var bone=part.parseMaterial(MonsterPerspective.id("bone"));
        var cursed=part.parseMaterial(MonsterPerspective.id("cursed"));
        golem.onCreate(new java.util.ArrayList<>(List.of(bone,cursed,bone)),dev.xkmc.modulargolems.content.item.data.GolemUpgrade.EMPTY,owner.getUUID());
        var pos=h.absolutePos(new net.minecraft.core.BlockPos(2,2,2));
        golem.setPos(pos.getX()+0.5,pos.getY(),pos.getZ()+0.5);level.addFreshEntity(golem);
        var zombie=EntityType.ZOMBIE.create(level);zombie.setPos(pos.getX()+1.5,pos.getY(),pos.getZ()+0.5);level.addFreshEntity(zombie);
        golem.hurt(level.damageSources().mobAttack(zombie),100000.0F);
        h.assertTrue(!golem.isDeadOrDying(),"Bone parts revive the mixed golem");
        h.assertTrue(zombie.isDeadOrDying(),"Cursed parts still punish the killer even when revived");h.succeed();
    }
    @GameTest(template="empty") public static void boneReviveCooldownSurvivesRetrieval(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var level=h.getLevel();
        var golem=golem(h,"bone",serverPlayer(h,Race.ZOMBIE));
        golem.getPersistentData().putLong("mp_bone_after",777L);
        @SuppressWarnings({"rawtypes","unchecked"})
        var stack=(net.minecraft.world.item.ItemStack)dev.xkmc.modulargolems.content.item.golem.GolemHolder.setEntity((dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity)golem);
        var holder=(dev.xkmc.modulargolems.content.item.golem.GolemHolder<?,?>)stack.getItem();
        var dummy=holder.createDummy(stack,level);
        h.assertTrue(dummy.getPersistentData().getLong("mp_bone_after")==777L,"Revive cooldown survives retrieval into the item");h.succeed();
    }
    @GameTest(template="empty") public static void zeroHealthBoneGolemResolvesOnDeploy(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var golem=golem(h,"bone",serverPlayer(h,Race.ZOMBIE));
        golem.getPersistentData().putLong("mp_bone_after",0L);
        golem.setHealth(0.0F);
        h.runAfterDelay(3,()->{
            h.assertTrue(golem.getHealth()>0.0F,"A zero health bone golem revives to full when the cooldown is ready");
            h.assertTrue(golem.getPersistentData().getLong("mp_bone_after")>0L,"The revive starts a fresh cooldown");
            h.succeed();
        });
    }
    @GameTest(template="empty") public static void healthyGolemItemStillDeploys(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var level=h.getLevel();var owner=serverPlayer(h,Race.ZOMBIE);
        var golem=golem(h,"bone",owner);
        @SuppressWarnings({"rawtypes","unchecked"})
        var stack=(net.minecraft.world.item.ItemStack)dev.xkmc.modulargolems.content.item.golem.GolemHolder.setEntity((dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity)golem);
        golem.discard();
        var holder=(dev.xkmc.modulargolems.content.item.golem.GolemHolder<?,?>)stack.getItem();
        h.assertTrue(dev.xkmc.modulargolems.content.item.golem.GolemHolder.getHealth(stack)>0.0F,"A stored golem carries positive health");
        var pos=h.absolutePos(new net.minecraft.core.BlockPos(2,2,2));
        boolean deployed=holder.summon(stack,level,new net.minecraft.world.phys.Vec3(pos.getX()+0.5,pos.getY(),pos.getZ()+0.5),owner,c->{});
        h.assertTrue(deployed,"A healthy golem item is not blocked from deploying");h.succeed();
    }
    @GameTest(template="empty") public static void zeroHealthGolemItemCannotDeploy(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var level=h.getLevel();var owner=serverPlayer(h,Race.ZOMBIE);
        var golem=golem(h,"bone",owner);
        @SuppressWarnings({"rawtypes","unchecked"})
        var stack=(net.minecraft.world.item.ItemStack)dev.xkmc.modulargolems.content.item.golem.GolemHolder.setEntity((dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity)golem);
        golem.discard();
        dev.xkmc.modulargolems.content.item.golem.GolemHolder.setHealth(stack,0.0F);
        var holder=(dev.xkmc.modulargolems.content.item.golem.GolemHolder<?,?>)stack.getItem();
        var pos=h.absolutePos(new net.minecraft.core.BlockPos(2,2,2));
        boolean deployed=holder.summon(stack,level,new net.minecraft.world.phys.Vec3(pos.getX()+0.5,pos.getY(),pos.getZ()+0.5),owner,c->{});
        h.assertTrue(!deployed,"A zero health golem item refuses to deploy");h.succeed();
    }
    @GameTest(template="empty") public static void zeroHealthGolemItemRevivesInInventory(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var level=h.getLevel();var owner=serverPlayer(h,Race.ZOMBIE);
        var golem=golem(h,"bone",owner);
        golem.getPersistentData().putLong("mp_bone_after",level.getGameTime()+600L);
        @SuppressWarnings({"rawtypes","unchecked"})
        var stack=(net.minecraft.world.item.ItemStack)dev.xkmc.modulargolems.content.item.golem.GolemHolder.setEntity((dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity)golem);
        golem.discard();
        dev.xkmc.modulargolems.content.item.golem.GolemHolder.setHealth(stack,0.0F);
        var holder=(dev.xkmc.modulargolems.content.item.golem.GolemHolder<?,?>)stack.getItem();
        holder.inventoryTick(stack,level,owner,0,false);
        h.assertTrue(dev.xkmc.modulargolems.content.item.golem.GolemHolder.getHealth(stack)<=0.0F,"The shelved golem waits for its own cooldown");
        var shelved=(dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity<?,?>)holder.createDummy(stack,level);
        h.assertTrue(shelved.getPersistentData().getLong("mp_bone_after")==level.getGameTime()+600L,"The item keeps the golem's own revive timestamp");
        shelved.getPersistentData().putLong("mp_bone_after",level.getGameTime()-1L);
        @SuppressWarnings({"rawtypes","unchecked"})
        var refreshed=(net.minecraft.world.item.ItemStack)dev.xkmc.modulargolems.content.item.golem.GolemHolder.setEntity((dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity)shelved);
        stack.applyComponents(refreshed.getComponents());
        dev.xkmc.modulargolems.content.item.golem.GolemHolder.setHealth(stack,0.0F);
        holder.inventoryTick(stack,level,owner,0,false);
        h.assertTrue(dev.xkmc.modulargolems.content.item.golem.GolemHolder.getHealth(stack)>0.0F,"The shelved golem revives to full once its own cooldown ends");h.succeed();
    }
    @GameTest(template="empty") public static void meatTagStillResolves(GameTestHelper h){
        var tag=net.minecraft.core.registries.BuiltInRegistries.ITEM.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("vmd","meat")));
        h.assertTrue(tag.isPresent()&&tag.get().size()>0,"vmd:meat resolves to at least one item");h.succeed();
    }
    @GameTest(template="empty") public static void mapNameWhitelist(GameTestHelper h){
        h.assertTrue(org.dishanhai.vmdiecore.map.MapStorage.validName("temp"),"plain name accepted");
        h.assertTrue(org.dishanhai.vmdiecore.map.MapStorage.validName("map_1-A"),"underscore and dash accepted");
        h.assertTrue(!org.dishanhai.vmdiecore.map.MapStorage.validName("../evil"),"path traversal rejected");
        h.assertTrue(!org.dishanhai.vmdiecore.map.MapStorage.validName("a/b"),"slash rejected");
        h.assertTrue(!org.dishanhai.vmdiecore.map.MapStorage.validName(""),"empty rejected");
        h.assertTrue(!org.dishanhai.vmdiecore.map.MapStorage.validName("x".repeat(65)),"too long rejected");h.succeed();
    }
    @GameTest(template="empty") public static void mapChunkBoundsUseLastBlock(GameTestHelper h){
        int[] exact=org.dishanhai.vmdiecore.map.MapService.chunkBounds(new net.minecraft.core.BlockPos(0,64,0),16,16);
        h.assertTrue(exact[2]==0&&exact[3]==0,"16 wide from chunk origin stays in chunk 0");
        int[] cross=org.dishanhai.vmdiecore.map.MapService.chunkBounds(new net.minecraft.core.BlockPos(15,64,15),16,16);
        h.assertTrue(cross[2]==1&&cross[3]==1,"region crossing the boundary reaches chunk 1");h.succeed();
    }
    @GameTest(template="empty") public static void dayCycleRates(GameTestHelper h){
        var d=org.dishanhai.vmdiecore.day.DayCycle.class;
        h.assertTrue(org.dishanhai.vmdiecore.day.DayCycle.appliesTo(h.getLevel())==false,"Non vmd dimensions are not affected");
        double halfDay=org.dishanhai.vmdiecore.day.DayCycle.rateAt(1000,0.5);
        double halfNight=org.dishanhai.vmdiecore.day.DayCycle.rateAt(13000,0.5);
        h.assertTrue(Math.abs(halfDay-1.0)<1e-9&&Math.abs(halfNight-1.0)<1e-9,"0.5 equals vanilla rates");
        double day09=org.dishanhai.vmdiecore.day.DayCycle.rateAt(1000,0.9);
        double night09=org.dishanhai.vmdiecore.day.DayCycle.rateAt(13000,0.9);
        h.assertTrue(Math.abs(12000/day09-21600)<1e-6,"0.9 day lasts 21600 ticks");
        h.assertTrue(Math.abs(12000/night09-2400)<1e-6,"0.9 night lasts 2400 ticks");
        double day02=org.dishanhai.vmdiecore.day.DayCycle.rateAt(1000,0.2);
        double night02=org.dishanhai.vmdiecore.day.DayCycle.rateAt(13000,0.2);
        h.assertTrue(Math.abs(12000/day02-4800)<1e-6,"0.2 day lasts 4800 ticks");
        h.assertTrue(Math.abs(12000/night02-19200)<1e-6,"0.2 night lasts 19200 ticks");
        h.assertTrue(Math.abs(12000/day09+12000/night09-24000)<1e-6,"Full day stays 24000 ticks");h.succeed();
    }
    @GameTest(template="empty") public static void mapManifestRoundTrip(GameTestHelper h){
        var origin=new net.minecraft.core.BlockPos(0,64,0);
        var size=new net.minecraft.core.Vec3i(16,16,16);
        var points=new java.util.LinkedHashMap<org.dishanhai.vmdiecore.map.WaypointKey,java.util.List<net.minecraft.core.BlockPos>>();
        points.put(new org.dishanhai.vmdiecore.map.WaypointKey(1,2,"a"),java.util.List.of(new net.minecraft.core.BlockPos(3,4,5)));
        var manifest=new org.dishanhai.vmdiecore.map.McmapManifest(2,"mcmap","1.21.1",3955,origin,size,origin,size,
                0,0,0,0,-64,320,points,new net.minecraft.core.BlockPos(8,65,8),
                java.util.List.of(new org.dishanhai.vmdiecore.map.McmapManifest.FileEntry("region/r.0.0.mca",10L,"00")));
        try{
            var back=org.dishanhai.vmdiecore.map.McmapManifest.fromJson(manifest.toJson());
            h.assertTrue(back.formatVersion()==2,"format version kept");
            h.assertTrue(back.minBlockY()==-64&&back.maxBlockYExclusive()==320,"snapshot height kept");
            h.assertTrue(back.files().size()==1&&"00".equals(back.files().getFirst().sha256()),"files kept");
            h.assertTrue(back.points().size()==1&&back.pointCount()==1,"points kept");
            h.assertTrue(back.transfer()!=null&&back.transfer().getY()==65,"transfer kept");
            h.assertTrue(back.minChunkX()==0&&back.maxChunkZ()==0,"chunk bounds kept");
        }catch(Exception ex){throw new RuntimeException(ex);}
        h.succeed();
    }
    private static String testSha256(byte[] bytes) throws Exception {
        return org.dishanhai.vmdiecore.map.McmapReader.hex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    private static void testZip(java.nio.file.Path file,java.util.List<String> names,java.util.List<byte[]> contents) throws Exception {
        try(java.util.zip.ZipOutputStream zip=new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(file))){
            for(int i=0;i<names.size();i++){zip.putNextEntry(new java.util.zip.ZipEntry(names.get(i)));zip.write(contents.get(i));zip.closeEntry();}
        }
    }
    private static org.dishanhai.vmdiecore.map.McmapManifest testManifest(int version,byte[] region) throws Exception {
        var origin=new net.minecraft.core.BlockPos(0,64,0);
        var size=new net.minecraft.core.Vec3i(16,16,16);
        var files=version>=2?java.util.List.of(new org.dishanhai.vmdiecore.map.McmapManifest.FileEntry("region/r.0.0.mca",region.length,testSha256(region))):java.util.List.<org.dishanhai.vmdiecore.map.McmapManifest.FileEntry>of();
        return new org.dishanhai.vmdiecore.map.McmapManifest(version,"mcmap","1.21.1",3955,origin,size,origin,size,0,0,0,0,-64,320,java.util.Map.of(),null,files);
    }
    @GameTest(template="empty") public static void mapArchiveValidation(GameTestHelper h){
        java.nio.file.Path dir=null;
        try{
            dir=java.nio.file.Files.createTempDirectory("vmdmap-test");
            byte[] region=new byte[]{1,2,3,4,5};
            var manifest=testManifest(2,region);
            var gson=new com.google.gson.Gson();
            String manifestJson=gson.toJson(manifest.toJson());
            java.nio.file.Path good=dir.resolve("good.mcmap");
            testZip(good,java.util.List.of("manifest.json","region/r.0.0.mca"),java.util.List.of(manifestJson.getBytes(java.nio.charset.StandardCharsets.UTF_8),region));
            var validated=org.dishanhai.vmdiecore.map.McmapReader.validate(good);
            h.assertTrue(validated.formatVersion()==2,"valid mcmap validates");
            java.nio.file.Path bad=dir.resolve("bad.mcmap");
            testZip(bad,java.util.List.of("manifest.json","region/r.0.0.mca"),java.util.List.of(manifestJson.getBytes(java.nio.charset.StandardCharsets.UTF_8),new byte[]{1,2,3,4,6}));
            boolean rejected=false;
            try{org.dishanhai.vmdiecore.map.McmapReader.validate(bad);}catch(java.io.IOException ex){rejected=true;}
            h.assertTrue(rejected,"tampered region is rejected");
            java.nio.file.Path evil=dir.resolve("evil.mcmap");
            testZip(evil,java.util.List.of("manifest.json","../evil.mca"),java.util.List.of(manifestJson.getBytes(java.nio.charset.StandardCharsets.UTF_8),region));
            rejected=false;
            try{org.dishanhai.vmdiecore.map.McmapReader.validate(evil);}catch(java.io.IOException ex){rejected=true;}
            h.assertTrue(rejected,"path traversal entry rejected");
            var unknownManifest=testManifest(3,region);
            java.nio.file.Path unknown=dir.resolve("unknown.mcmap");
            testZip(unknown,java.util.List.of("manifest.json","region/r.0.0.mca"),java.util.List.of(gson.toJson(unknownManifest.toJson()).getBytes(java.nio.charset.StandardCharsets.UTF_8),region));
            rejected=false;
            try{org.dishanhai.vmdiecore.map.McmapReader.validate(unknown);}catch(java.io.IOException ex){rejected=true;}
            h.assertTrue(rejected,"unknown formatVersion rejected");
            java.nio.file.Path missing=dir.resolve("missing.mcmap");
            testZip(missing,java.util.List.of("manifest.json"),java.util.List.of(manifestJson.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            rejected=false;
            try{org.dishanhai.vmdiecore.map.McmapReader.validate(missing);}catch(java.io.IOException ex){rejected=true;}
            h.assertTrue(rejected,"missing region rejected");
            var legacy=testManifest(1,region);
            java.nio.file.Path legacyFile=dir.resolve("legacy.mcmap");
            testZip(legacyFile,java.util.List.of("manifest.json","region/r.0.0.mca"),java.util.List.of(gson.toJson(legacy.toJson()).getBytes(java.nio.charset.StandardCharsets.UTF_8),region));
            var legacyValidated=org.dishanhai.vmdiecore.map.McmapReader.validate(legacyFile);
            h.assertTrue(legacyValidated.legacy()&&legacyValidated.formatVersion()==1,"legacy v1 accepted");
        }catch(Exception ex){throw new RuntimeException(ex);}finally{
            if(dir!=null){try(var walk=java.nio.file.Files.walk(dir)){walk.sorted(java.util.Comparator.reverseOrder()).forEach(p->{try{java.nio.file.Files.deleteIfExists(p);}catch(Exception ignored){}});}catch(Exception ignored){}}
        }
        h.succeed();
    }
    @GameTest(template="empty") public static void golemDoesNotRefundMaterials(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var level=h.getLevel();var owner=serverPlayer(h,Race.ZOMBIE);
        var golem=golem(h,"flesh",owner);
        golem.hurt(level.damageSources().genericKill(),100000.0F);
        var items=level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,golem.getBoundingBox().inflate(4));
        h.assertTrue(items.isEmpty(),"Dead golem no longer refunds its part materials");h.succeed();
    }
    @GameTest(template="empty") public static void golemSoundsFollowMaterial(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("modulargolems")){h.succeed();return;}
        var owner=serverPlayer(h,Race.ZOMBIE);
        h.assertTrue(org.dishanhai.vmdiecore.compat.golems.GolemSounds.forGolem(golem(h,"flesh",owner),org.dishanhai.vmdiecore.compat.golems.GolemSounds.HURT)==net.minecraft.sounds.SoundEvents.ZOMBIE_HURT,"Flesh golem hurts like a zombie");
        h.assertTrue(org.dishanhai.vmdiecore.compat.golems.GolemSounds.forGolem(golem(h,"bone",owner),org.dishanhai.vmdiecore.compat.golems.GolemSounds.HURT)==net.minecraft.sounds.SoundEvents.SKELETON_HURT,"Bone golem hurts like a skeleton");
        var cursedGolem=golem(h,"cursed",owner);
        h.assertTrue(org.dishanhai.vmdiecore.compat.golems.GolemSounds.forGolem(cursedGolem,org.dishanhai.vmdiecore.compat.golems.GolemSounds.AMBIENT)==null,"Cursed golem keeps the default sounds");
        boolean applied=false;
        for(var method:cursedGolem.getClass().getDeclaredMethods())if(method.getName().contains("vmdiecore"))applied=true;
        h.assertTrue(applied,"Material sound mixin is applied to the golem entity class");h.succeed();
    }
    @GameTest(template="empty") public static void sunRespectsHelmet(GameTestHelper h){
        var p=player(h,Race.ZOMBIE);var pos=h.absolutePos(new net.minecraft.core.BlockPos(2,2,2));p.setPos(pos.getX(),pos.getY(),pos.getZ());p.tickCount=20;h.getLevel().setDayTime(6000);h.getLevel().setWeatherParameters(100,0,false,false);
        new RaceEvents().tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(p));h.assertTrue(p.isOnFire(),"Direct sunlight burns unprotected zombie");
        p.clearFire();p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.CARVED_PUMPKIN));new RaceEvents().tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(p));h.assertTrue(!p.isOnFire(),"Any head equipment prevents sunlight ignition");h.succeed();
    }
    @GameTest(template="empty") public static void technologyRecipeTableIsScriptDriven(GameTestHelper h){
        var id=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("minecraft","bone");
        h.assertTrue(org.dishanhai.vmdiecore.monster.TechRecipes.raceOf(id)==null,"Untouched recipe starts ungated");
        org.dishanhai.vmdiecore.compat.kubejs.TechnologyBinding.addRecipe("zombie",id.toString());
        h.assertTrue(org.dishanhai.vmdiecore.monster.TechRecipes.raceOf(id)==Race.ZOMBIE,"Script adds a recipe to a race");
        h.assertTrue(org.dishanhai.vmdiecore.compat.kubejs.TechnologyBinding.getRecipes("zombie").contains(id.toString()),"Script can list the table");
        h.assertTrue(org.dishanhai.vmdiecore.compat.kubejs.TechnologyBinding.removeRecipe("zombie",id.toString()),"Script removes a recipe");
        h.assertTrue(org.dishanhai.vmdiecore.monster.TechRecipes.raceOf(id)==null,"Removed recipe is ungated again");
        org.dishanhai.vmdiecore.compat.kubejs.TechnologyBinding.clearRecipes("zombie");
        h.succeed();
    }
    private static Player modePlayer(GameTestHelper h,Race race,GameType mode){
        var p=h.makeMockPlayer(mode);mode.updatePlayerAbilities(p.getAbilities());
        p.getPersistentData().putString("mp_race",race.id());RaceEvents.applyAttributes(p);p.refreshDimensions();p.setHealth(p.getMaxHealth());
        var pos=h.absolutePos(new net.minecraft.core.BlockPos(2,2,2));p.setPos(pos.getX()+0.5,pos.getY(),pos.getZ()+0.5);p.setNoGravity(true);
        return p;
    }
    private static void clearNoon(GameTestHelper h){
        h.getLevel().setDayTime(6000);h.getLevel().setWeatherParameters(1000,0,false,false);h.getLevel().setRainLevel(0);h.getLevel().setThunderLevel(0);h.getLevel().updateSkyBrightness();
        h.getLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_NATURAL_REGENERATION).set(false,h.getLevel().getServer());
        h.getLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_FIRE_DAMAGE).set(true,h.getLevel().getServer());
    }
    private static void tickPlayer(Player p,int ticks){
        // ServerLevel advances this counter before calling Entity.tick. The mock is not in its entity list.
        for(int i=0;i<ticks;i++){p.tickCount++;p.tick();}
    }
    @GameTest(template="empty") public static void sunlightBurnsThreeRacesThroughRealPlayerTicks(GameTestHelper h){
        clearNoon(h);
        for(Race race:List.of(Race.ZOMBIE,Race.SKELETON,Race.VESPERIS)){
            Player p=modePlayer(h,race,GameType.SURVIVAL);float before=p.getHealth();
            h.assertTrue(RaceEvents.isExposedToSun(p),"Fixture must be in direct sunlight");
            tickPlayer(p,65);
            h.assertTrue(p.isOnFire(),race+" must stay on fire through normal Player.tick event dispatch");
            h.assertTrue(p.getHealth()<before,race+" must take real survival fire damage");
            h.assertTrue(before-p.getHealth()<=5,race+" fire damage must use vanilla once-per-second cadence");
        }
        h.succeed();
    }
    @GameTest(template="empty") public static void creativeSunFireHasNetworkVisualWithoutDamage(GameTestHelper h){
        clearNoon(h);
        for(Race race:List.of(Race.ZOMBIE,Race.SKELETON,Race.VESPERIS)){
            Player p=modePlayer(h,race,GameType.CREATIVE);p.getAbilities().flying=true;
            tickPlayer(p,25);
            h.assertTrue(p.isOnFire(),race+" creative ignition must remain visible");
            var data=p.getEntityData().getNonDefaultValues();
            h.assertTrue(data!=null && data.stream().anyMatch(v->v.id()==0 && v.value() instanceof Byte flags && (flags&1)!=0),"Client shared fire flag must be present in synced entity data");
            h.assertTrue(p.getHealth()==p.getMaxHealth(),"Creative fire must retain damage immunity");
            h.assertTrue(p.getAbilities().flying,"Sunlight must not revoke flight");
        }
        h.succeed();
    }
    @GameTest(template="empty") public static void sunlightRespectsHeadAndNight(GameTestHelper h){
        clearNoon(h);
        for(Race race:List.of(Race.ZOMBIE,Race.SKELETON,Race.VESPERIS)){
            Player p=modePlayer(h,race,GameType.SURVIVAL);p.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.CARVED_PUMPKIN));p.tick();
            h.assertTrue(!p.isOnFire(),"Head equipment prevents solar ignition for "+race);
            p.setItemSlot(EquipmentSlot.HEAD,ItemStack.EMPTY);
            h.getLevel().setDayTime(18000);h.getLevel().updateSkyBrightness();p.tick();h.assertTrue(!p.isOnFire(),"Night must not ignite player");clearNoon(h);
        }
        Player other=modePlayer(h,Race.ENDERMAN,GameType.SURVIVAL);other.tick();h.assertTrue(!other.isOnFire(),"Enderman must not inherit solar weakness");
        Player spectator=modePlayer(h,Race.ZOMBIE,GameType.SPECTATOR);spectator.tick();h.assertTrue(!spectator.isOnFire(),"Spectator remains unaffected");
        h.succeed();
    }
    @GameTest(template="empty") public static void solidRoofPreventsSunlightAfterLightingUpdates(GameTestHelper h){
        clearNoon(h);h.setBlock(2,6,2,net.minecraft.world.level.block.Blocks.STONE);
        h.succeedWhen(()->{
            for(Race race:List.of(Race.ZOMBIE,Race.SKELETON,Race.VESPERIS)){
                Player p=modePlayer(h,race,GameType.SURVIVAL);
                h.assertTrue(!h.getLevel().canSeeSky(net.minecraft.core.BlockPos.containing(p.getX(),p.getEyeY(),p.getZ())),"Roof fixture must finish skylight updates");
                p.tick();h.assertTrue(!p.isOnFire(),"Solid roof prevents solar ignition for "+race);
            }
        });
    }
    @GameTest(template="empty") public static void sunlightDoesNotIgniteInWaterOrRain(GameTestHelper h){
        clearNoon(h);waterPool(h);Player wet=modePlayer(h,Race.ZOMBIE,GameType.SURVIVAL);wet.baseTick();
        h.assertTrue(wet.isInWater(),"Water fixture must update actual fluid state");wet.tick();h.assertTrue(!wet.isOnFire(),"Water prevents solar ignition");
        Player rain=modePlayer(h,Race.VESPERIS,GameType.SURVIVAL);rain.setPos(rain.getX()+8,rain.getY()+4,rain.getZ());
        h.getLevel().setWeatherParameters(0,1000,true,false);h.getLevel().setRainLevel(1);h.getLevel().updateSkyBrightness();rain.tick();
        h.assertTrue(!rain.isOnFire(),"Rain prevents solar ignition");clearNoon(h);h.succeed();
    }
    @GameTest(template="empty") public static void milkRequiresFullHealthAtStartForSkeletonAndVesperis(GameTestHelper h){
        for(Race race:List.of(Race.SKELETON,Race.VESPERIS))for(boolean full:List.of(false,true)){
            var p=serverPlayer(h,race);p.getInventory().clearContent();if(!full)p.setHealth(p.getMaxHealth()-2);
            var events=new RaceEvents();var milk=new ItemStack(Items.MILK_BUCKET);
            events.foodStart(new net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Start(p,milk,32));
            events.finish(new net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent.Finish(p,milk,0,new ItemStack(Items.BUCKET)));
            h.assertTrue(p.getInventory().countItem(Items.BONE)==(full?1:0),"Only starting milk at full health yields bone: "+race+" full="+full);
        }
        h.succeed();
    }
    private static void waterPool(GameTestHelper h){
        for(int x=1;x<=3;x++)for(int z=1;z<=3;z++)for(int y=1;y<=4;y++)h.setBlock(x,y,z,net.minecraft.world.level.block.Blocks.WATER);
    }
    @GameTest(template="empty") public static void buoyancyAffectsSurvivalButPreservesCreativeTakeoff(GameTestHelper h){
        waterPool(h);
        for(Race race:List.of(Race.ZOMBIE,Race.SKELETON)){
            Player survival=modePlayer(h,race,GameType.SURVIVAL);survival.baseTick();h.assertTrue(survival.isInWater(),"Fixture must be submerged");
            survival.setDeltaMovement(0.1,0.25,0.15);new RaceEvents().tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(survival));
            h.assertTrue(race==Race.ZOMBIE?survival.getDeltaMovement().y<0:survival.getDeltaMovement().y>0,"Race buoyancy applies in survival");
            for(boolean flying:List.of(false,true)){
                Player creative=modePlayer(h,race,GameType.CREATIVE);creative.getAbilities().flying=flying;creative.baseTick();h.assertTrue(creative.isInWater(),"Creative fixture must be submerged");
                var velocity=new net.minecraft.world.phys.Vec3(0.1,0.25,0.15);creative.setDeltaMovement(velocity);new RaceEvents().tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(creative));
                h.assertTrue(creative.getDeltaMovement().equals(velocity),"Creative takeoff and flying velocity must not be overwritten");h.assertTrue(creative.getAbilities().flying==flying,"Flight state must not change");
            }
        }
        h.succeed();
    }
    @GameTest(template="empty") public static void moddedFlightPermissionAlsoBypassesForcedSinking(GameTestHelper h){
        waterPool(h);Player p=modePlayer(h,Race.ZOMBIE,GameType.SURVIVAL);
        p.getAttribute(net.neoforged.neoforge.common.NeoForgeMod.CREATIVE_FLIGHT).setBaseValue(1);
        p.baseTick();h.assertTrue(p.isInWater()&&p.mayFly(),"Modded flight permission fixture");
        p.setDeltaMovement(0,0.3,0);new RaceEvents().tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(p));
        h.assertTrue(p.getDeltaMovement().y==0.3,"Other mods' creative flight must be preserved");h.succeed();
    }
    @GameTest(template="empty") public static void uselessModDoesNotExtinguishOrdinaryPlayers(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("useless_mod")){h.succeed();return;}
        clearNoon(h);
        var p=serverPlayer(h,Race.ZOMBIE);p.setGameMode(GameType.SURVIVAL);p.setNoGravity(true);
        // Exercise an ordinary vanilla player, without a solar weakness refreshing the timer.
        p.getPersistentData().remove("mp_race");RaceEvents.applyAttributes(p);
        // A real ServerPlayer has a 60-tick spawn protection; expire it before measuring fire damage.
        for(int i=0;i<65;i++){p.tickCount++;p.tick();p.doTick();}
        p.getFoodData().setFoodLevel(10);p.getFoodData().setSaturation(0);p.igniteForSeconds(8);float before=p.getHealth();
        try{
            var update=Class.forName("com.sorrowmist.useless.event.EventHandler").getMethod("updateBeefInvulnerability",Player.class,boolean.class);
            update.invoke(null,p,false);
        }catch(ReflectiveOperationException ex){throw new RuntimeException(ex);}
        h.assertTrue(p.getRemainingFireTicks()>0,"Useless Mod must not extinguish a player without an immunity item");
        for(int i=0;i<25;i++){p.tickCount++;p.tick();p.doTick();}
        h.assertTrue(p.getRemainingFireTicks()>0,"Ordinary fire must survive real Useless Mod ticks; remaining="+p.getRemainingFireTicks()+", water="+p.isInWaterOrBubble());
        h.assertTrue(p.getHealth()<before,"Ordinary fire must deal damage; health="+p.getHealth()+", before="+before+", fireDamage="+p.level().getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_FIRE_DAMAGE)+", immune="+p.isInvulnerableTo(p.damageSources().onFire())+", abilityInvulnerable="+p.getAbilities().invulnerable+", absorption="+p.getAbsorptionAmount());h.succeed();
    }
    @GameTest(template="empty") public static void uselessImmunityReleaseStillExtinguishesExactlyOnce(GameTestHelper h){
        if(!net.neoforged.fml.ModList.get().isLoaded("useless_mod")){h.succeed();return;}
        Player p=modePlayer(h,Race.ENDERMAN,GameType.SURVIVAL);
        try{
            Class<?> ownership=Class.forName("com.sorrowmist.useless.event.BeefInvulnerabilityOwnership");
            var get=ownership.getDeclaredMethod("getOrCreate",Player.class);get.setAccessible(true);Object tag=get.invoke(null,p);
            var migrated=ownership.getDeclaredMethod("markMigrationComplete",net.minecraft.nbt.CompoundTag.class);migrated.setAccessible(true);migrated.invoke(null,tag);
            var claim=ownership.getDeclaredMethod("claim",net.minecraft.nbt.CompoundTag.class,boolean.class);claim.setAccessible(true);claim.invoke(null,tag,false);
            p.setInvulnerable(true);p.igniteForSeconds(8);
            var update=Class.forName("com.sorrowmist.useless.event.EventHandler").getMethod("updateBeefInvulnerability",Player.class,boolean.class);
            update.invoke(null,p,false);
            h.assertTrue(p.getRemainingFireTicks()==0 && !p.isInvulnerable(),"Actually releasing owned immunity retains the original cleanup");
            p.igniteForSeconds(8);update.invoke(null,p,false);
            h.assertTrue(p.getRemainingFireTicks()>0,"Later ordinary fire must not be repeatedly extinguished");
        }catch(ReflectiveOperationException ex){throw new RuntimeException(ex);}
        h.succeed();
    }
}
