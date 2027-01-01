package com.bich.shenron.reborn.monster;

import com.bich.shenron.reborn.entity.VoidOrb;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.bich.shenron.reborn.BEDConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import java.util.Map;
import com.bich.shenron.reborn.monster.ai.Controller;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.feature.SpikeFeature.EndSpike;
import org.jetbrains.annotations.Nullable;

public final class ServerData {
   final Map<String, Long> readyAt = new HashMap<>();
   DragonSkills.@Nullable Skill dragonSkill;
   Controller ai = new Controller(readyAt);
   long takeoffUntil;
   boolean ultimateUsed;
   long exhaustedUntil;

   public static Controller intelligence(EnderDragon dragon) {
      return of(dragon).ai;
   }

   public static boolean holdsSupport(EnderDragon dragon, long now) {
      var data = of(dragon);
      return now < data.exhaustedUntil
            || data.dragonSkill != null && data.dragonSkill.kind == com.bich.shenron.reborn.monster.ai.Action.FALL_OF_ETERNITY
                  && data.dragonSkill.start >= 0;
   }

   final ChargeBite bite = new ChargeBite();
   int showcaseIndex;
   long groundUntil = -1L;
   @Nullable VoidOrb orb;
   long orbLaunchAt;
   final List<EndSpike> crystalQueue = new ArrayList<>();
   long crystalNextAt;
   long restoreUntil;
   double rainCredit;
   boolean rainStarted;

   // Entity references and in-flight hits are not replayed after an unload.
   static final Codec<ServerData> CODEC = RecordCodecBuilder.create(i -> i.group(
         Codec.unboundedMap(Codec.STRING, Codec.LONG).fieldOf("cooldowns").forGetter(d -> d.readyAt),
         Codec.LONG.fieldOf("orb_launch").forGetter(d -> d.orbLaunchAt),
         Codec.LONG.fieldOf("ground_until").forGetter(d -> d.groundUntil),
         Codec.LONG.fieldOf("crystal_next").forGetter(d -> d.crystalNextAt),
         Codec.DOUBLE.fieldOf("rain_credit").forGetter(d -> d.rainCredit),
         Codec.BOOL.fieldOf("casting").forGetter(d -> d.dragonSkill != null),
         Codec.BOOL.optionalFieldOf("eternity_ultimate",false).forGetter(d -> d.ultimateUsed),
         Codec.LONG.optionalFieldOf("eternity_exhausted",0L).forGetter(d -> d.exhaustedUntil)
   ).apply(i, (cooldowns, orb, ground, crystal, rain, casting, ultimate, exhaustion) -> {
      ServerData state = new ServerData();
      state.readyAt.putAll(cooldowns);
      state.orbLaunchAt = orb;
      state.groundUntil = ground;
      state.crystalNextAt = crystal;
      state.rainCredit = rain;
      state.interrupted = casting;
      state.ultimateUsed=ultimate;
      state.exhaustedUntil=exhaustion;
      return state;
   }));

   private boolean interrupted;

   public static void resume(EnderDragon dragon, ServerLevel level) {
      long now = level.getGameTime();
      var data = of(dragon);
      data.ai = new Controller(data.readyAt);
      data.takeoffUntil = 0;
      data.bite.reset();
      if (data.interrupted || data.readyAt.getOrDefault("dragon_skill",0L) > now + 36000) {
         // Earlier versions reserved the global timer for an hour during approach.
         data.groundUntil = -1;
         MonsterStates.play(dragon, "", now);
         dragon.setData(BEDAttachments.LASER, Laser.NONE);
         dragon.setData(BEDAttachments.CAST,DragonCast.NONE);
         data.readyAt.put("dragon_skill", Math.max(now + 4, data.exhaustedUntil));
         data.interrupted = false;
      }
      if (data.groundUntil < now || data.groundUntil > now + 2400 && !BEDConfig.on(BEDConfig.DRAGON_SHOWCASE))
         data.groundUntil = -1;
      var phase = DragonPhase2.state(dragon);
      if (phase.phase3() && BEDConfig.on(BEDConfig.DRAGON_PHASE3_CRYSTALS) && level.getDragonFight() != null) {
         var arena = com.bich.shenron.reborn.world.EternityArena.get(level);
         data.crystalQueue.clear();
         data.crystalQueue.addAll(arena.pending(level));
         data.restoreUntil = arena.restoreUntil();
         data.crystalNextAt = Math.max(now, data.crystalNextAt);
      }
      long end = phase.phase3End() != 0 ? phase.phase3End() : phase.transitionEnd();
      if (end == 0) return;
      int half = phase.phase3() ? 40 : 30;
      if (end > now) MonsterStates.play(dragon, "roar", now < end - half ? end - 2L * half : end - half);
   }

   static ServerData of(Mob mob) {
      return (ServerData)mob.getData(BEDAttachments.SERVER);
   }

   boolean ready(String action, long now) {
      return now >= this.readyAt.getOrDefault(action, Long.MIN_VALUE);
   }

   void cooldown(String action, long now, double seconds) {
      this.readyAt.put(action, now + Math.round(seconds * 20.0));
   }
}
