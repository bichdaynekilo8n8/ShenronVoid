package com.bich.shenron.reborn;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;

public final class BEDConfig {
   public static final com.bich.shenron.reborn.monster.ai.Config INTELLIGENCE;
   private static final Builder B = new Builder();
   private static final String P = "betterenderdragon.configuration.";
   public static final BooleanValue DRAGON_ENABLED;
   public static final BooleanValue DRAGON_SPAWN_ANIMATION;
   public static final DoubleValue DRAGON_SKILL_COOLDOWN;
   public static final BooleanValue DRAGON_FIREBALL_SYNC;
   public static final BooleanValue DRAGON_CHARGE_BITE;
   public static final DoubleValue DRAGON_CHARGE_BITE_DAMAGE;
   public static final BooleanValue DRAGON_WING_BUFFET;
   public static final DoubleValue DRAGON_WING_BUFFET_DAMAGE;
   public static final DoubleValue DRAGON_WING_BUFFET_KNOCKBACK;
   public static final DoubleValue DRAGON_WING_BUFFET_COOLDOWN;
   public static final BooleanValue DRAGON_TAIL_SWEEP;
   public static final DoubleValue DRAGON_TAIL_SWEEP_DAMAGE;
   public static final DoubleValue DRAGON_TAIL_SWEEP_KNOCKBACK;
   public static final DoubleValue DRAGON_TAIL_SWEEP_COOLDOWN;
   public static final IntValue DRAGON_AIR_SKILL_CHANCE;
   public static final BooleanValue DRAGON_RAPT;
   public static final DoubleValue DRAGON_RAPT_DAMAGE;
   public static final DoubleValue DRAGON_RAPT_HEIGHT;
   public static final DoubleValue DRAGON_RAPT_COOLDOWN;
   public static final BooleanValue DRAGON_FRACAS;
   public static final DoubleValue DRAGON_FRACAS_DAMAGE;
   public static final DoubleValue DRAGON_FRACAS_MIN_DAMAGE;
   public static final DoubleValue DRAGON_FRACAS_RADIUS;
   public static final DoubleValue DRAGON_FRACAS_COOLDOWN;
   public static final BooleanValue DRAGON_WING_GALE;
   public static final DoubleValue DRAGON_WING_GALE_DAMAGE;
   public static final DoubleValue DRAGON_WING_GALE_PUSH;
   public static final DoubleValue DRAGON_WING_GALE_COOLDOWN;
   public static final BooleanValue DRAGON_CAMERA_SHAKE;
   public static final BooleanValue DRAGON_PLASMA;
   public static final BooleanValue DRAGON_SHOWCASE;
   public static final BooleanValue DRAGON_PHASE2;
   public static final IntValue DRAGON_PHASE2_THRESHOLD;
   public static final DoubleValue DRAGON_PHASE2_DAMAGE;
   public static final BooleanValue DRAGON_PHASE3;
   public static final IntValue DRAGON_PHASE3_THRESHOLD;
   public static final DoubleValue DRAGON_PHASE3_DAMAGE;
   public static final BooleanValue DRAGON_PHASE3_CRYSTALS;
   public static final BooleanValue ISLAND_TOWERS;
   public static final BooleanValue ISLAND_SHARDS;
   public static final BooleanValue ISLAND_ALTAR;
   public static final BooleanValue ISLAND_ALTAR_PROTECTED;
   public static final BooleanValue ISLAND_CHAINS;
   public static final BooleanValue ISLAND_ZIPLINE;
   public static final BooleanValue SCREEN_FX;
   public static final DoubleValue SCREEN_FX_STRENGTH;
   public static final BooleanValue NEBULA_SKY;
   public static final BooleanValue BOSS_MUSIC;
   public static final BooleanValue DRAGON_RAIN;
   public static final DoubleValue DRAGON_RAIN_RATE;
   public static final DoubleValue DRAGON_RAIN_WARNING;
   public static final DoubleValue DRAGON_RAIN_DAMAGE;
   public static final DoubleValue DRAGON_RAIN_RADIUS;
   public static final DoubleValue DRAGON_RAIN_AREA;
   public static final BooleanValue DRAGON_ORB;
   public static final DoubleValue DRAGON_ORB_HEALTH;
   public static final DoubleValue DRAGON_ORB_BEAM_INTERVAL;
   public static final DoubleValue DRAGON_ORB_BEAM_DAMAGE;
   public static final DoubleValue DRAGON_ORB_RESPAWN;
   public static final BooleanValue DRAGON_ORB_MULTI;
   public static final BooleanValue DRAGON_LASER;
   public static final DoubleValue DRAGON_LASER_DAMAGE;
   public static final DoubleValue DRAGON_LASER_COOLDOWN;
   public static final DoubleValue DRAGON_FRACAS_GROUND_TIME;
   public static final BooleanValue DRAGON_PLASMA_PIERCES;
   public static final BooleanValue DRAGON_PLASMA_CLOUD;
   public static final IntValue DRAGON_PLASMA_BOLTS;
   public static final DoubleValue DRAGON_PLASMA_DAMAGE;
   public static final DoubleValue DRAGON_PLASMA_SPLASH;
   public static final DoubleValue DRAGON_PLASMA_RADIUS;
   public static final BooleanValue DRAGON_PLASMA_BLOCK_DAMAGE;
   public static final DoubleValue DRAGON_PLASMA_COOLDOWN;
   public static final ModConfigSpec SPEC;

   static {
      B.push("ender_dragon");
      DRAGON_ENABLED = B.comment("false = the ender dragon is fully vanilla again (model, animations and behaviour).")
      .translation("betterenderdragon.configuration.enabled")
      .define("enabled", true);
      DRAGON_SPAWN_ANIMATION = B.comment(
         new String[]{"Play the original spawn clip during the last 60 ticks of ETERNITY.", "A dragon loaded with the world is not affected."}
      )
      .translation("betterenderdragon.configuration.ender_dragon.spawn_animation")
      .define("spawn_animation", true);
      DRAGON_FIREBALL_SYNC = B.comment(
         "The vanilla fireball leaves the mouth when the dragon spits in its animation. false = vanilla instant shot."
      )
      .translation("betterenderdragon.configuration.ender_dragon.fireball_sync")
      .define("fireball_on_animation", true);
      DRAGON_CAMERA_SHAKE = B.comment("Big impacts shake the camera of nearby players.")
      .translation("betterenderdragon.configuration.ender_dragon.camera_shake")
      .define("camera_shake", true);
      B.pop(1);
      B.push("ender_dragon.skills");
      DRAGON_SKILL_COOLDOWN = B.comment("Base heavy action recovery in seconds. All actions also share a short recovery.")
      .translation("betterenderdragon.configuration.ender_dragon.skill_cooldown")
      .defineInRange("global_cooldown", 10.0, 0.0, 600.0);
      DRAGON_AIR_SKILL_CHANCE = B.comment(
         new String[]{
            "Air skill initiative (0 disables special air skills, 20 is normal).",
            "Higher values reduce the extra wait between heavy actions."
         }
      )
      .translation("betterenderdragon.configuration.ender_dragon.air_skill_chance")
      .defineInRange("air_skill_chance", 20, 0, 100);
      DRAGON_SHOWCASE = B.comment(
         new String[]{
            "Test mode: the dragon uses only the new skills, one after the other in a loop, every global_cooldown seconds.",
            "Chances and each skill's own cooldown are ignored. For trying the skills out, not for a normal fight."
         }
      )
      .translation("betterenderdragon.configuration.ender_dragon.showcase")
      .define("showcase", false);
      B.pop(2);
      B.push("ender_dragon.charge_bite");
      DRAGON_CHARGE_BITE = toggle("false = never used: the attack and its animation never happen.");
      DRAGON_CHARGE_BITE_DAMAGE = damage("Damage of the bite", "ender_dragon.charge_bite_damage", 24.0, "base_damage");
      B.pop(2);
      B.push("ender_dragon.wing_buffet");
      DRAGON_WING_BUFFET = toggle("false = never used: the attack and its animation never happen.");
      DRAGON_WING_BUFFET_DAMAGE = damage("Damage", "ender_dragon.wing_buffet_damage", 18.0, "base_damage");
      DRAGON_WING_BUFFET_KNOCKBACK = B.comment("How hard players are thrown back (1 = about a normal hit).")
      .translation("betterenderdragon.configuration.ender_dragon.wing_buffet_knockback")
      .defineInRange("knockback", 2.0, 0.0, 10.0);
      DRAGON_WING_BUFFET_COOLDOWN = cooldown("ender_dragon.wing_buffet_cooldown", 8.0);
      B.pop(2);
      B.push("ender_dragon.tail_sweep");
      DRAGON_TAIL_SWEEP = toggle("false = never used: the attack and its animation never happen.");
      DRAGON_TAIL_SWEEP_DAMAGE = damage("Damage", "ender_dragon.tail_sweep_damage", 26.0, "base_damage");
      DRAGON_TAIL_SWEEP_KNOCKBACK = B.comment("How hard players are thrown sideways.")
      .translation("betterenderdragon.configuration.ender_dragon.tail_sweep_knockback")
      .defineInRange("knockback", 2.5, 0.0, 10.0);
      DRAGON_TAIL_SWEEP_COOLDOWN = cooldown("ender_dragon.tail_sweep_cooldown", 12.0);
      B.pop(2);
      B.push("ender_dragon.rapt");
      DRAGON_RAPT = toggle("false = never used: the attack and its animation never happen.");
      DRAGON_RAPT_DAMAGE = damage("Damage of the grab (the fall comes on top)", "ender_dragon.rapt_damage", 10.0, "base_damage");
      DRAGON_RAPT_HEIGHT = B.comment("Drop height above the ground (blocks). 14 = about 5.5 hearts of fall damage without armour.")
      .translation("betterenderdragon.configuration.ender_dragon.rapt_height")
      .defineInRange("height", 14.0, 3.0, 60.0);
      DRAGON_RAPT_COOLDOWN = cooldown("ender_dragon.rapt_cooldown", 40.0);
      B.pop(2);
      B.push("ender_dragon.fracas");
      DRAGON_FRACAS = toggle("false = never used: the attack and its animation never happen.");
      DRAGON_FRACAS_DAMAGE = damage("Shockwave damage at the centre", "ender_dragon.fracas_damage", 28.0, "base_damage");
      DRAGON_FRACAS_MIN_DAMAGE = damage("Shockwave damage at the edge", "ender_dragon.fracas_min_damage", 4.0, "min_damage");
      DRAGON_FRACAS_RADIUS = B.comment("Shockwave radius (blocks).")
      .translation("betterenderdragon.configuration.ender_dragon.fracas_radius")
      .defineInRange("radius", 7.0, 1.0, 32.0);
      DRAGON_FRACAS_COOLDOWN = cooldown("ender_dragon.fracas_cooldown", 45.0);
      DRAGON_FRACAS_GROUND_TIME = B.comment(
         "Seconds the dragon then stays on the ground, walking toward the nearest player, before it takes off."
      )
      .translation("betterenderdragon.configuration.ender_dragon.fracas_ground_time")
      .defineInRange("ground_time", 12.0, 0.0, 120.0);
      B.pop(2);
      B.push("ender_dragon.wing_gale");
      DRAGON_WING_GALE = toggle("false = never used: the attack and its animation never happen.");
      DRAGON_WING_GALE_DAMAGE = damage("Damage of each gust", "ender_dragon.wing_gale_damage", 4.0, "base_damage");
      DRAGON_WING_GALE_PUSH = B.comment(
         "How hard each gust pushes a player right in front (2.5 = about 20 blocks; a quarter of that at the far end)."
      )
      .translation("betterenderdragon.configuration.ender_dragon.wing_gale_push")
      .defineInRange("push", 2.5, 0.0, 10.0);
      DRAGON_WING_GALE_COOLDOWN = cooldown("ender_dragon.wing_gale_cooldown", 35.0);
      B.pop(2);
      B.push("ender_dragon.plasma_barrage");
      DRAGON_PLASMA = toggle("false = never used: the attack and its animation never happen.");
      DRAGON_PLASMA_PIERCES = B.comment(
         "Goes through armour (Protection enchantments still help). false = armour reduces it like an explosion."
      )
      .translation("betterenderdragon.configuration.ender_dragon.plasma_pierce")
      .define("pierces_armor", true);
      DRAGON_PLASMA_CLOUD = B.comment("The violet glow left on the ground for 5 s burns players standing in it.")
      .translation("betterenderdragon.configuration.ender_dragon.plasma_cloud")
      .define("burning_ground", true);
      DRAGON_PLASMA_BOLTS = B.comment("Bolts per barrage, fired in pairs. The last one is bigger (x1.5 damage and radius).")
      .translation("betterenderdragon.configuration.ender_dragon.plasma_bolts")
      .defineInRange("bolts", 9, 1, 9);
      DRAGON_PLASMA_DAMAGE = damage("Damage of a direct hit", "ender_dragon.plasma_damage", 20.0, "base_damage");
      DRAGON_PLASMA_SPLASH = damage(
      "Blast damage around the impact (less toward the edge)", "ender_dragon.plasma_splash", 14.0, "base_splash_damage"
   );
      DRAGON_PLASMA_RADIUS = B.comment("Blast radius (blocks).")
      .translation("betterenderdragon.configuration.ender_dragon.plasma_radius")
      .defineInRange("radius", 4.0, 0.5, 16.0);
      DRAGON_PLASMA_BLOCK_DAMAGE = B.comment("The bolts also break blocks (small explosion, follows the mobGriefing game rule).")
      .translation("betterenderdragon.configuration.ender_dragon.plasma_block_damage")
      .define("block_damage", false);
      DRAGON_PLASMA_COOLDOWN = cooldown("ender_dragon.plasma_cooldown", 50.0);
      B.pop(2);
      B.push("ender_dragon.phase2");
      DRAGON_PHASE2 = toggle("false = no phase 2 (no transition, no orb, no crystal laser, no phase 3).");
      DRAGON_PHASE2_THRESHOLD = B.comment("Health (% of its maximum) at which phase 2 starts. Once per dragon.")
      .translation("betterenderdragon.configuration.ender_dragon.phase2_threshold")
      .defineInRange("threshold", 50, 1, 99);
      DRAGON_PHASE2_DAMAGE = B.comment(
         new String[]{"Damage multiplier in phase 2: everything the dragon deals is multiplied by this.", "Phase 3 uses its own multiplier instead."}
      )
      .translation("betterenderdragon.configuration.ender_dragon.phase2_damage")
      .defineInRange("damage_multiplier", 1.5, 1.0, 10.0);
      B.pop(2);
      B.push("ender_dragon.phase3");
      DRAGON_PHASE3 = toggle("false = no phase 3 (no transition, no laser rain; the orb keeps a single target).");
      DRAGON_PHASE3_THRESHOLD = B.comment("Health (% of its maximum) at which phase 3 starts, after phase 2. Once per dragon.")
      .translation("betterenderdragon.configuration.ender_dragon.phase3_threshold")
      .defineInRange("threshold", 20, 1, 99);
      DRAGON_PHASE3_DAMAGE = B.comment("Damage multiplier in phase 3: everything the dragon deals is multiplied by this.")
      .translation("betterenderdragon.configuration.ender_dragon.phase3_damage")
      .defineInRange("damage_multiplier", 2.0, 1.0, 10.0);
      DRAGON_PHASE3_CRYSTALS = B.comment("The end crystals (and the iron cages) come back on every tower that lost its crystal.")
      .translation("betterenderdragon.configuration.ender_dragon.phase3_crystals")
      .define("respawn_crystals", true);
      B.pop(2);
      B.push("island");
      ISLAND_TOWERS = B.comment(
         new String[]{
            "true = the obsidian towers become \"dragon talon\" towers (claws around the crystal, glowing veins, purpur rings, stepped base).",
            "false = vanilla towers."
         }
      )
      .translation("betterenderdragon.configuration.island.towers")
      .define("towers", true);
      ISLAND_SHARDS = B.comment("true = obsidian shards float around the top of each tower.")
      .translation("betterenderdragon.configuration.island.shards")
      .define("floating_shards", true);
      ISLAND_ALTAR = B.comment(
         "true = an altar is built around the exit portal (it only changes air, natural end stone and its own kinds of blocks)."
      )
      .translation("betterenderdragon.configuration.island.altar")
      .define("altar", true);
      ISLAND_ALTAR_PROTECTED = B.comment(
         "true = explosions (sky beams, plasma, end crystals, TNT...) never break the altar's blocks."
      )
      .translation("betterenderdragon.configuration.island.altar_protected")
      .define("altar_explosion_proof", true);
      ISLAND_CHAINS = B.comment(
         new String[]{
            "true = a chain links each tower crystal to the altar; it snaps when the crystal is destroyed. Drawn only, no blocks", "(needs the altar)."
         }
      )
      .translation("betterenderdragon.configuration.island.chains")
      .define("chains", true);
      ISLAND_ZIPLINE = B.comment(
         new String[]{
            "true = right-click a chain near the altar or on the tower top to slide along it to the other end (needs the chains).",
            "Sneak to let go; letting go or a chain that snaps (crystal destroyed) gives a few seconds of slow falling."
         }
      )
      .translation("betterenderdragon.configuration.island.zipline")
      .define("zipline", true);
      B.pop(1);
      B.push("effects");
      SCREEN_FX = B.comment(
         new String[]{
            "true = the screen splits in red and cyan (\"3D glasses\"), stronger toward the edges, on every dragon sound but its",
            "wing beats and on every nearby explosion (sky beams, plasma, crash, end crystals, fireballs). Big nearby blasts also glitch for a moment",
            "(at most once every 3.5 s). The middle of the screen and the HUD stay clean."
         }
      )
      .translation("betterenderdragon.configuration.effects.screen_effect")
      .define("screen_effect", true);
      SCREEN_FX_STRENGTH = B.comment("Strength of that screen effect: 1.0 = as designed, 0.5 = half, 2.0 = double.")
      .translation("betterenderdragon.configuration.effects.screen_effect_strength")
      .defineInRange("screen_effect_strength", 1.0, 0.1, 2.0);
      NEBULA_SKY = B.comment(
         new String[]{
            "true = the End sky becomes a magenta and blue nebula with coloured stars that turns slowly. Turned off on its own",
            "when BetterEnd is installed (it has its own sky)."
         }
      )
      .translation("betterenderdragon.configuration.effects.nebula_sky")
      .define("nebula_sky", true);
      BOSS_MUSIC = B.comment(
         new String[]{
            "Play the awakened dragon battle theme.",
            "Uses the Jukebox/Note Blocks volume slider."
         }
      )
      .translation("betterenderdragon.configuration.effects.boss_music")
      .define("boss_music", true);
      B.pop(1);
      B.push("ender_dragon.laser_rain");
      DRAGON_RAIN = toggle("false = never used: the attack and its animation never happen.");
      DRAGON_RAIN_RATE = B.comment("Beams per second (they never stop while phase 3 lasts).")
      .translation("betterenderdragon.configuration.ender_dragon.rain_rate")
      .defineInRange("beams_per_second", 2.5, 0.2, 10.0);
      DRAGON_RAIN_WARNING = B.comment("Seconds between the warning ring and the strike.")
      .translation("betterenderdragon.configuration.ender_dragon.rain_warning")
      .defineInRange("warning", 1.5, 0.5, 5.0);
      DRAGON_RAIN_DAMAGE = damage(
      "Damage at the centre of a strike, less toward the edge (goes through armour, multiplied in phase 3)", "ender_dragon.rain_damage", 12.0, "base_damage"
   );
      DRAGON_RAIN_RADIUS = B.comment("Radius of a strike (blocks).")
      .translation("betterenderdragon.configuration.ender_dragon.rain_radius")
      .defineInRange("radius", 3.0, 1.0, 8.0);
      DRAGON_RAIN_AREA = B.comment("Beams fall within this distance of the exit portal (blocks).")
      .translation("betterenderdragon.configuration.ender_dragon.rain_area")
      .defineInRange("area", (double)com.bich.shenron.reborn.world.EternityArenaLayout.DEFAULT_RADIUS, 10.0, 120.0);
      B.pop(2);
      B.push("ender_dragon.orb");
      DRAGON_ORB = toggle("false = no orb.");
      DRAGON_ORB_HEALTH = B.comment("Health of the orb (20 = 10 hearts). Only players hurt it.")
      .translation("betterenderdragon.configuration.ender_dragon.orb_health")
      .defineInRange("health", 20.0, 1.0, 1000.0);
      DRAGON_ORB_BEAM_INTERVAL = B.comment("Seconds between two beams.")
      .translation("betterenderdragon.configuration.ender_dragon.orb_beam_interval")
      .defineInRange("beam_interval", 4.0, 1.0, 60.0);
      DRAGON_ORB_BEAM_DAMAGE = damage(
      "Damage of a beam (goes through armour, multiplied in phase 2 and 3)", "ender_dragon.orb_beam_damage", 8.0, "base_beam_damage"
   );
      DRAGON_ORB_RESPAWN = B.comment("Seconds before a new orb comes after one was destroyed.")
      .translation("betterenderdragon.configuration.ender_dragon.orb_respawn")
      .defineInRange("respawn", 30.0, 1.0, 600.0);
      DRAGON_ORB_MULTI = B.comment(
         "true = in phase 3 the orb aims at every player in range at once (one beam each). false = one tactical target."
      )
      .translation("betterenderdragon.configuration.ender_dragon.orb_multi")
      .define("multi_target_phase3", true);
      B.pop(2);
      B.push("ender_dragon.crystal_laser");
      DRAGON_LASER = toggle("false = never used: the attack and its animation never happen.");
      DRAGON_LASER_DAMAGE = damage("Damage every 0.5 s (multiplied in phase 2 and 3)", "ender_dragon.laser_damage", 7.0, "base_damage");
      DRAGON_LASER_COOLDOWN = cooldown("ender_dragon.laser_cooldown", 40.0);
      B.pop(2);
      INTELLIGENCE = new com.bich.shenron.reborn.monster.ai.Config(B);
      SPEC = B.build();
   }

   private BEDConfig() {
   }

   private static BooleanValue toggle(String comment) {
      return B.comment(comment).translation("betterenderdragon.configuration.attack_enabled").define("enabled", true);
   }

   private static DoubleValue damage(String what, String translation, double def) {
      return damage(what, translation, def, "damage");
   }

   private static DoubleValue damage(String what, String translation, double def, String path) {
      return B.comment(what + " (hit points, 2 = one heart).")
         .translation("betterenderdragon.configuration." + translation)
         .defineInRange(path, def, 0.0, 200.0);
   }

   private static DoubleValue cooldown(String translation, double def) {
      return B.comment("Seconds before the dragon can use it again.")
         .translation("betterenderdragon.configuration." + translation)
         .defineInRange("cooldown", def, 0.0, 600.0);
   }

   public static boolean on(BooleanValue value) {
      return SPEC.isLoaded() ? value.getAsBoolean() : (Boolean)value.getDefault();
   }

   public static double num(DoubleValue value) {
      return SPEC.isLoaded() ? value.getAsDouble() : (Double)value.getDefault();
   }

   public static int num(IntValue value) {
      return SPEC.isLoaded() ? value.getAsInt() : (Integer)value.getDefault();
   }

}
