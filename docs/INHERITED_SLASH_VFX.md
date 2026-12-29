# Skill 01 - Inherited Slash

The shared slash is used by Phase 1 Abyss Strike and the inherited skill in Phases 2, 3 and 5. Final Rage and Temporal Dominion use the same release pose and collision path.

| Finding | Change |
| --- | --- |
| The hand effect and launch sampled different sockets or animation ages | Both use the right palm on the shared GeckoLib rig. Phase 1 keeps work step 14 and the inherited cast keeps step 12. Both map to the authored release pose at animation tick 12. The server publishes the range of completed cast work steps once per world tick. |
| The old presentation flattened aim pitch and volley roll | The original straight volley aims from the right palm. Its trail, OBJ and swept collision use the same travel axis and roll. Casts with a committed target point face that bearing. |
| The centerline block ray could miss a wall at either tip | The server sweeps sections approximating the crescent against block collision shapes and victim bounds. A hard collision ends travel at the first contact. The cast retains piercing against eligible victims and its bounded soft-block destruction. |
| Impact was inferred from a delayed flight particle or drawn at the victim center | The packet carries accepted travel and contact fractions. Client movement ends at the last confirmed point. A wall hit or a confirmed damage event triggers Photon impact there. Expiry, cancellation and arena clipping send a terminal update. |
| The inherited renderer built Java meshes, including the legacy particle path | Photon loads an original textured OBJ, an eight-frame emissive edge atlas, hand and flight trails, and separate impact flash and shard textures. The legacy particle ID routes to the same model. The existing silver mark damage pulses now use a Photon flash when applied by this slash. Photon is optional for the mod and is required on the client to display this skill's VFX. |

Volley count, speed, maximum life, damage, target selection, cooldowns and the existing projectile temporal clock all use their original values. Phase 4 does not have the inherited cast in its skill set.

This revision was reviewed statically. No build, automated test or in-game run was performed.
