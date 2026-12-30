package org.dishanhai.vmdiecore.monster.client;

import java.util.*;
import org.dishanhai.vmdiecore.monster.*;
import org.dishanhai.vmdiecore.monster.mixin.GuiHealthAccessor;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

public final class ClientState {
    public static final Map<UUID,String> RACES=new HashMap<>();
    public static final Map<UUID,Boolean> BATS=new HashMap<>();
    private static boolean pendingOpen;
    private static final int BAT_TRANSITION_TIMEOUT_TICKS=20;
    private static final float BAT_MAX_HEALTH=(float)VesperisBatForm.BAT_MAX_HEALTH;
    private static Player lastSyncedLocalPlayer;
    private static Player transitionPlayer;
    private static boolean transitionEntering;
    private static float transitionStartHealth;
    private static int transitionTicks;
    public static void accept(Network.Sync p){
        Boolean previousBat=BATS.get(p.player());
        RACES.put(p.player(),p.race());BATS.put(p.player(),p.bat());
        var mc=Minecraft.getInstance();
        if(mc.level!=null){Player player=mc.level.getPlayerByUUID(p.player());if(player!=null){
            player.getPersistentData().putString("mp_race",p.race());
            player.getPersistentData().putBoolean("mp_vesperis_bat_form",p.bat());
            player.refreshDimensions();
            if(player==mc.player){
                // A new local player object (login/respawn/dimension change) is a baseline, not an animation.
                boolean newLocalPlayer=player!=lastSyncedLocalPlayer;
                lastSyncedLocalPlayer=player;
                if(newLocalPlayer) cancelBatTransition();
                else if(previousBat!=null && previousBat!=p.bat()) startBatTransition(player,p.bat());
            }
        }}
        if(p.open())pendingOpen=true;
    }
    public static void tick(){
        var mc=Minecraft.getInstance();if(mc.level==null || mc.player==null){cancelBatTransition();return;}
        for(Player p:mc.level.players()){
            String id=RACES.get(p.getUUID());
            if(id!=null && !id.equals(p.getPersistentData().getString("mp_race"))){p.getPersistentData().putString("mp_race",id);p.refreshDimensions();}
            Boolean bat=BATS.get(p.getUUID());
            if(bat!=null && bat!=p.getPersistentData().getBoolean("mp_vesperis_bat_form")){p.getPersistentData().putBoolean("mp_vesperis_bat_form",bat);p.refreshDimensions();}
        }
        updateBatTransition(mc);
        if(pendingOpen && mc.screen==null){pendingOpen=false;mc.setScreen(new ArchiveScreen());}
    }
    private static void startBatTransition(Player player,boolean entering){
        transitionPlayer=player;
        transitionEntering=entering;
        transitionStartHealth=player.getHealth();
        transitionTicks=BAT_TRANSITION_TIMEOUT_TICKS;
    }
    private static void cancelBatTransition(){
        transitionPlayer=null;
        transitionTicks=0;
    }
    /** True only for the local player during the short window after a bat-form edge change. */
    public static boolean isBatFormTransitionSuppressed(Player p){
        return p!=null && p==transitionPlayer && transitionTicks>0;
    }
    private static void updateBatTransition(Minecraft mc){
        if(transitionPlayer==null || transitionTicks<=0)return;
        Player player=mc.player;
        if(player!=transitionPlayer){cancelBatTransition();return;}
        transitionTicks--;
        float max=player.getMaxHealth();
        boolean maxReady=transitionEntering ? max<=BAT_MAX_HEALTH+0.05F : max>BAT_MAX_HEALTH+0.05F;
        boolean healthChanged=Math.abs(player.getHealth()-transitionStartHealth)>1.0E-4F;
        boolean healthValid=player.getHealth()<=max+0.01F;
        if(maxReady && healthChanged && healthValid){
            resetHealthHud(mc,player);
            cancelBatTransition();
            return;
        }
        if(transitionTicks<=0){
            if(maxReady && healthValid) resetHealthHud(mc,player);
            cancelBatTransition();
        }
    }
    private static void resetHealthHud(Minecraft mc,Player player){
        if(mc.gui instanceof GuiHealthAccessor gui){
            int health=Mth.ceil(player.getHealth());
            gui.mp$setLastHealth(health);
            gui.mp$setDisplayHealth(health);
            gui.mp$setLastHealthTime(Util.getMillis());
            gui.mp$setHealthBlinkTime(0L);
        }
    }
    public static boolean isBatForm(Player p){return p!=null && p.getPersistentData().getBoolean("mp_vesperis_bat_form");}
    public static void clear(){RACES.clear();BATS.clear();lastSyncedLocalPlayer=null;cancelBatTransition();pendingOpen=false;ClientEvents.clear();}
}
