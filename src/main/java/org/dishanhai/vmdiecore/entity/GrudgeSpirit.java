package org.dishanhai.vmdiecore.entity;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * 怨魂：被非玩家生物击杀时，把击杀者一并拖入死亡。
 *
 * 反噬只认「伤害来源能归因到的生物」——骷髅射的箭、女巫丢的药水、恶魂喷的火球都会算到施放者头上。
 * 玩家、自己、以及已经处于死亡过程的生物不会被反噬，后者同时保证了同类互杀不会无限递归。
 */
public class GrudgeSpirit extends Monster {
    public GrudgeSpirit(EntityType<? extends GrudgeSpirit> type,Level level){super(type,level);}

    public static AttributeSupplier.Builder createAttributes(){
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH,20.0D)
                .add(Attributes.MOVEMENT_SPEED,0.23D)
                .add(Attributes.ATTACK_DAMAGE,3.0D)
                .add(Attributes.FOLLOW_RANGE,16.0D);
    }

    @Override protected void registerGoals(){
        goalSelector.addGoal(1,new FloatGoal(this));
        goalSelector.addGoal(2,new MeleeAttackGoal(this,1.0D,false));
        goalSelector.addGoal(7,new WaterAvoidingRandomStrollGoal(this,1.0D));
        goalSelector.addGoal(8,new LookAtPlayerGoal(this,Player.class,8.0F));
        goalSelector.addGoal(9,new RandomLookAroundGoal(this));
        targetSelector.addGoal(1,new HurtByTargetGoal(this));
    }

    @Override public void die(DamageSource source){
        super.die(source);
        if(level().isClientSide)return;
        if(!(source.getEntity() instanceof LivingEntity killer))return;
        if(killer instanceof Player || killer==this || killer.isDeadOrDying())return;
        killer.kill();
    }
}
