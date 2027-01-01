package com.bich.shenron.reborn.monster;

import com.bich.shenron.reborn.BetterEnderDragon;
import com.bich.shenron.reborn.entity.PlasmaBolt;
import com.bich.shenron.reborn.entity.SkyBeam;
import com.bich.shenron.reborn.entity.VoidOrb;
import com.bich.shenron.reborn.monster.ai.Action;
import com.bich.shenron.reborn.monster.ai.DomainAwareness;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.projectile.DragonFireball;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

public final class DragonEvents {
   public static void fireballContact(net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) {
      if (event.getProjectile() instanceof DragonFireball ball && DragonSkills.rebornFireball(ball)
            && ball.level() instanceof ServerLevel level && ball.getOwner() instanceof EnderDragon dragon) {
         var at = event.getRayTraceResult().getLocation();
         com.bich.shenron.world.fracture.GuardianImpact.send(level, dragon, 0,
               com.bich.shenron.world.fracture.GuardianImpact.Cue.DRAGON_PLASMA, at,
               ball.getDeltaMovement().normalize());
      }
   }

    private DragonEvents() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, DragonEvents::fireballContact);
        NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, DragonEvents::damage);
        NeoForge.EVENT_BUS.addListener(ExplosionEvent.Detonate.class, DragonEvents::blast);
        NeoForge.EVENT_BUS.addListener(EntityJoinLevelEvent.class, event -> {
            if (event.getLevel() instanceof ServerLevel && event.getEntity() instanceof AreaEffectCloud cloud
                    && cloud.getOwner() instanceof EnderDragon d && BetterEnderDragon.active(d))
                ServerData.intelligence(d).track(cloud);
        });
        NeoForge.EVENT_BUS.addListener(EntityLeaveLevelEvent.class, event -> {
            if (!(event.getLevel() instanceof ServerLevel)) return;
            if (event.getEntity() instanceof EnderDragon d) DragonSkills.cleanup(d);
            if (event.getEntity() instanceof ServerPlayer p) Holds.release(p);
        });
    }

    private static EnderDragon guardian(ServerLevel level) {
        var fight = level.getDragonFight();
        return fight != null && fight.getDragonUUID() != null
                && level.getEntity(fight.getDragonUUID()) instanceof EnderDragon d && BetterEnderDragon.active(d) ? d : null;
    }

    public static void crystal(ServerLevel level, EndCrystal crystal, DamageSource source) {
        EnderDragon d = guardian(level);
        if (d != null && source.getEntity() instanceof ServerPlayer p && DomainAwareness.valid(p,level))
            ServerData.intelligence(d).asset(p,crystal.position(),true,level.getGameTime());
    }

    private static void blast(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        EnderDragon d = guardian(level);
        if (d == null || event.getExplosion().getIndirectSourceEntity() == d) return;
        Vec3 at = event.getExplosion().center();
        if (d.position().distanceToSqr(at) <= 48*48
                && DomainAwareness.visible(d,d.head.position(),at.add(0,1,0)))
            ServerData.intelligence(d).explosion(at,level.getGameTime());
    }

    private static void damage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 || !(event.getEntity().level() instanceof ServerLevel level)) return;
        DamageSource source = event.getSource();
        long now = level.getGameTime();
        if (event.getEntity() instanceof EnderDragon d && BetterEnderDragon.active(d)) {
            var ai = ServerData.intelligence(d);
            if (source.getEntity() instanceof ServerPlayer p && DomainAwareness.valid(p,level))
                ai.damage(p,event.getNewDamage(),now);
            if (source.is(DamageTypeTags.IS_EXPLOSION) && source.getSourcePosition() != null)
                ai.explosion(source.getSourcePosition(),now);
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        var direct = source.getDirectEntity();
        var attacker = direct instanceof AreaEffectCloud cloud ? cloud.getOwner() : source.getEntity();
        if (!(attacker instanceof EnderDragon d) || !BetterEnderDragon.active(d)) return;
        Action kind = direct instanceof PlasmaBolt bolt ? bolt.castAction() : direct instanceof VoidOrb ? Action.ORB
                : direct instanceof SkyBeam ? Action.RAIN : direct instanceof DragonFireball || direct instanceof AreaEffectCloud
                ? Action.FIREBALL : null;
        var data = ServerData.of(d);
        if (kind != null) data.ai.confirmed(p,kind,now);
        else if (data.dragonSkill != null && data.dragonSkill.target == p) data.dragonSkill.hit = true;
    }
}
