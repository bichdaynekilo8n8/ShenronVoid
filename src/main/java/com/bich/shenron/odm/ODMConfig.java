package com.bich.shenron.odm;

import net.neoforged.neoforge.common.ModConfigSpec;

public class ODMConfig {
   public static final ModConfigSpec SPEC;
   public static final ModConfigSpec PRESENTATION;
   static final ModConfigSpec.BooleanValue REDUCED_MOTION, CAMERA_FOV, CAMERA_ROLL, CAMERA_IMPACTS, PARTICLES, FLIGHT_AUDIO;
   static final ModConfigSpec.BooleanValue ALLOWED, REALISTIC, GRASS, WEATHER, KINETIC, CHARGED, TORPEDO_SKILL,
         LEGACY_TORPEDO, LEGACY_REEL, LEGACY_CONTROLS, REALISTIC_RESOURCES;
   private static final ModConfigSpec.LongValue DUAL_HOOK_EASE_TIME;
   private static final ModConfigSpec.IntValue GAS_TICK_INTERVAL;
   private static final ModConfigSpec.IntValue GAS_CONSUMPTION_NORMAL;
   private static final ModConfigSpec.IntValue GAS_CONSUMPTION_BOOST;
   private static final ModConfigSpec.DoubleValue BASE_PULL_SPEED;
   private static final ModConfigSpec.DoubleValue DUAL_HOOK_PULL_MULTIPLIER;
   private static final ModConfigSpec.DoubleValue DUAL_HOOK_BOOST_PULL_MULTIPLIER;
   private static final ModConfigSpec.DoubleValue ORBIT_PULL_MULTIPLIER;
   private static final ModConfigSpec.DoubleValue BASE_ORBIT_SPEED;
   private static final ModConfigSpec.DoubleValue DUAL_HOOK_ORBIT_MULTIPLIER;
   private static final ModConfigSpec.DoubleValue UPWARD_LIFT;
   private static final ModConfigSpec.DoubleValue BOOST_PULL_MULTIPLIER;
   private static final ModConfigSpec.DoubleValue BOOST_ORBIT_MULTIPLIER;
   private static final ModConfigSpec.DoubleValue BOOST_RAMP_RATE;
   private static final ModConfigSpec.DoubleValue BOOST_DECAY_RATE;
   private static final ModConfigSpec.DoubleValue MAX_HOOK_DISTANCE;
   private static final ModConfigSpec.LongValue MOMENTUM_PRESERVE_TIME;
   private static final ModConfigSpec.DoubleValue FLIGHT_SOUND_THRESHOLD;
   static {
      var builder = new ModConfigSpec.Builder();
      ALLOWED = builder.define("enabled", true);
      REALISTIC = builder.define("realisticFlight", false);
      GRASS = builder.define("hookGrass", true);
      WEATHER = builder.define("weatherAffectsFlight", false);
      KINETIC = builder.define("kineticDamage", false);
      CHARGED = builder.define("chargedAttacks", false);
      TORPEDO_SKILL = builder.define("torpedoSkill", true);
      LEGACY_TORPEDO = builder.define("legacyTorpedoKey", false);
      LEGACY_REEL = builder.define("legacyWireReel", false);
      LEGACY_CONTROLS = builder.define("legacyReleaseGuardCharge", false);
      REALISTIC_RESOURCES = builder.define("realisticResourceUse", false);
      DUAL_HOOK_EASE_TIME = builder.defineInRange("dualHookEaseTime", 2000L, 0L, 60000L);
      GAS_TICK_INTERVAL = builder.defineInRange("gasTickInterval", 10, 1, 100);
      GAS_CONSUMPTION_NORMAL = builder.defineInRange("gasConsumptionNormal", 1, 0, 20);
      GAS_CONSUMPTION_BOOST = builder.defineInRange("gasConsumptionBoost", 3, 0, 20);
      BASE_PULL_SPEED = builder.defineInRange("basePullSpeed", 0.12, 0.01, 2.0);
      DUAL_HOOK_PULL_MULTIPLIER = builder.defineInRange("dualHookPullMultiplier", 2.4, 0.1, 6.0);
      DUAL_HOOK_BOOST_PULL_MULTIPLIER = builder.defineInRange("dualHookBoostPullMultiplier", 1.5, 0.1, 6.0);
      ORBIT_PULL_MULTIPLIER = builder.defineInRange("orbitPullMultiplier", 1.8, 0.1, 6.0);
      BASE_ORBIT_SPEED = builder.defineInRange("baseOrbitSpeed", 0.08, 0.01, 2.0);
      DUAL_HOOK_ORBIT_MULTIPLIER = builder.defineInRange("dualHookOrbitMultiplier", 0.4, 0.1, 6.0);
      UPWARD_LIFT = builder.defineInRange("upwardLift", 0.05, 0.0, 1.0);
      BOOST_PULL_MULTIPLIER = builder.defineInRange("boostPullMultiplier", 1.0, 0.1, 6.0);
      BOOST_ORBIT_MULTIPLIER = builder.defineInRange("boostOrbitMultiplier", 2.5, 0.1, 6.0);
      BOOST_RAMP_RATE = builder.defineInRange("boostRampRate", 0.0588, 0.0001, 1.0);
      BOOST_DECAY_RATE = builder.defineInRange("boostDecayRate", 0.0125, 0.0001, 1.0);
      MAX_HOOK_DISTANCE = builder.defineInRange("maxHookDistance", 250.0, 10.0, 500.0);
      MOMENTUM_PRESERVE_TIME = builder.defineInRange("momentumPreserveTime", 4500L, 0L, 60000L);
      FLIGHT_SOUND_THRESHOLD = builder.defineInRange("flightSoundVelocityThreshold", 0.3, 0.0, 10.0);
      SPEC = builder.build();
      var client = new ModConfigSpec.Builder();
      REDUCED_MOTION = client.define("reducedMotion", false);
      CAMERA_FOV = client.define("flightFov", true);
      CAMERA_ROLL = client.define("flightRoll", true);
      CAMERA_IMPACTS = client.define("impactMotion", true);
      PARTICLES = client.define("flightParticles", true);
      FLIGHT_AUDIO = client.define("flightAudio", true);
      PRESENTATION = client.build();
   }
   private ODMConfig() {}

   static double flightSoundThreshold() { return FLIGHT_SOUND_THRESHOLD.get(); }

   // This SERVER spec is also loaded on the client by NeoForge before the play phase.
   record Tuning(
         long dualHookEaseTime,
         int gasTickInterval,
         int gasConsumptionNormal,
         int gasConsumptionBoost,
         double basePullSpeed,
         double dualHookPullMultiplier,
         double dualHookBoostPullMultiplier,
         double orbitPullMultiplier,
         double baseOrbitSpeed,
         double dualHookOrbitMultiplier,
         double upwardLift,
         double boostPullMultiplier,
         double boostOrbitMultiplier,
         double boostRampRate,
         double boostDecayRate,
         long momentumPreserveTime
   ) {}

   static Tuning get() {
      return new Tuning(
            DUAL_HOOK_EASE_TIME.get(),
            GAS_TICK_INTERVAL.get(),
            GAS_CONSUMPTION_NORMAL.get(),
            GAS_CONSUMPTION_BOOST.get(),
            BASE_PULL_SPEED.get(),
            DUAL_HOOK_PULL_MULTIPLIER.get(),
            DUAL_HOOK_BOOST_PULL_MULTIPLIER.get(),
            ORBIT_PULL_MULTIPLIER.get(),
            BASE_ORBIT_SPEED.get(),
            DUAL_HOOK_ORBIT_MULTIPLIER.get(),
            UPWARD_LIFT.get(),
            BOOST_PULL_MULTIPLIER.get(),
            BOOST_ORBIT_MULTIPLIER.get(),
            BOOST_RAMP_RATE.get(),
            BOOST_DECAY_RATE.get(),
            MOMENTUM_PRESERVE_TIME.get());
   }

   static double hookRange(boolean trainingRig) {
      double range = MAX_HOOK_DISTANCE.get();
      return trainingRig ? Math.min(range, 24.0) : range;
   }
}
