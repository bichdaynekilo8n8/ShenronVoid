# Stage 7 — lifecycle/ownership verification in Minecraft

The following checks are **not yet run**; the uploaded archive contains `src` only.

1. Spawn two Shenron (and a Lindver), each with a different target. Cast Tornado Field: count exactly four visual tornadoes per owner; attempt a second cast during the active 600-tick field and verify no extra tornadoes are spawned.
2. Repeat Black Hole before 140 ticks expire: no second concurrent hole for the same caster. Another caster must still be able to launch its own hole.
3. Unload the owner chunk while one tornado visual remains in a different chunk. Reload visual first, then owner: the unowned visual should discard on its first server tick. Freshly cast tornadoes must not disappear.
4. Restart world or change dimensions while Skill 22 wave/charge and Phase-1 slashes are active. Confirm no abandoned hazard or old-world strong reference, no continuing damage and no extra summon on reload.
5. Profile same world/graphics before and after: packets/s, TPS/MSPT p95, heap/GC, loaded entity count, and client FPS. Test 2 and 4 players, two bosses, and overlap of Skills 23/30.

Headless checks: `ShenronStage7LifecycleRegression` (602 assertions), `ShenronStage7PerformanceRegression` (4,325 assertions), and the two Stage-7 Python source contracts. The latter are static inspections, not NeoForge runtime proofs.
