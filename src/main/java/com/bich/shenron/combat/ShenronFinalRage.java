package com.bich.shenron.combat;

import com.bich.shenron.entity.ShenronBossEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import java.util.*;

/** Final rage advances once per real level tick, including under time-domain slowdowns. */
@EventBusSubscriber(modid="shenronvoid")
public final class ShenronFinalRage {
    private static final Map<ServerLevel,Set<UUID>> ACTIVE=new WeakHashMap<>();
    private ShenronFinalRage(){ }
    public static void track(ShenronBossEntity b){if(b.level() instanceof ServerLevel l)ACTIVE.computeIfAbsent(l,k->new HashSet<>()).add(b.getUUID());}
    @SubscribeEvent public static void tick(LevelTickEvent.Post e){
        if(!(e.getLevel() instanceof ServerLevel l))return;var ids=ACTIVE.get(l);if(ids==null)return;
        for(UUID id:List.copyOf(ids)){
            // Tracking can briefly stop without an unload (section/visibility changes).
            if (!(l.getEntity(id) instanceof ShenronBossEntity b)) continue;
            if (!b.isFinalRage()) { ids.remove(id); continue; }
            if (!l.isPositionEntityTicking(b.blockPosition())) continue;
            b.advanceFinalRage();
            if(l.getGameTime()%4==0&&b.isFinalRage())l.sendParticles(ParticleTypes.FLAME,b.getX(),b.getY()+1.3,b.getZ(),8,.75,1,.75,.035);
        }
    }
    @SubscribeEvent public static void join(EntityJoinLevelEvent e){if(e.getEntity() instanceof ShenronBossEntity b&&b.isFinalRage())track(b);}
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e){if(e.getEntity().isRemoved() && e.getLevel() instanceof ServerLevel l){var ids=ACTIVE.get(l);if(ids!=null)ids.remove(e.getEntity().getUUID());}}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){ACTIVE.remove(e.getLevel());}
}
