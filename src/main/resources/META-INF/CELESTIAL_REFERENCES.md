CELESTIAL ANNIHILATION — implementation notes

All added Java, planet geometry and PNG textures are original work for Shenron Void.
Sound events are references to Minecraft's installed vanilla sounds; no audio is redistributed.

Design/source references inspected (no code or assets copied):
- L_Ender's Cataclysm: https://github.com/lender544/new1.20.1
  client/particle/RingParticle.java and Options/RingParticleOptions.java: bounded, parameterized ring effects.
- Mowzie's Mobs: https://github.com/BobMowzie/MowziesMobs-Public
  client/particle/ParticleRing.java and ParticleCloud.java: layered lifetime envelopes and fading optics.
- Bosses of Mass Destruction: https://github.com/barribob/bosses-of-mass-destruction
  GauntletEnergyRenderer.kt / GauntletLaserRenderer.kt: separate energy layers and staged boss presentation. Its LGPL license is not applied to this original implementation.
The original repositories retain their own licenses. No permission to redistribute their textures, models or sounds is assumed.

Timeline: portal 0–160 ticks, planet descent 160–240, one impact at 240, aftermath until 600.
Only the original Phase-5 boss below 10% HP can start it. World time drives all stages, including under skill 23.
Damage uses one vanilla physical damage event per enemy; armor and other entities' legitimate defenses still apply.

Terrain policy:
- Sphere radius 256; negative-destroy-speed blocks remain.
- Work is budgeted to approximately 4 milliseconds / 32768 examined cells per level tick.
- Whole vanilla sections are cleared in bulk only when entirely inside the sphere, breakable and without block entities.
- Boundary/modded sections are inspected per block. Containers are removed without loot spam.
- Biomes are retained; heightmaps and light are rebuilt, then a full chunk packet synchronizes viewers.
- No chunks are generated or force-loaded. Unloaded chunks are pending until they load.
- The 600-tick cinematic ends on time. Durable terrain work may continue after it to respect the server budget.
- SavedData stores remaining chunks/cursors, so deferred cleanup survives saves and restarts.
