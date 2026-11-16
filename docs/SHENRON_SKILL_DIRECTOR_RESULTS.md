# Shenron director — verification results

2026-11-16. Source was edited directly. Existing unrelated workspace changes were preserved.

These measurements describe the diversity baseline. For the later request to increase casting frequency while preserving this AI, see [Continuous casting follow-up](CONTINUOUS_CASTING_VALIDATION.md).

## Acceptance

* Production `compileJava test`: PASS, 124 JUnit tests, zero failures/errors.
* Natural coverage GameTests: PASS, 17/17 for seed offsets 0 and 29, separate test worlds. These use the normal selectors and native casts; no ForceSkillTest privilege grants natural coverage.
* Existing Phase regressions: PASS, P1 2/2, P2 3/3, P3 4/4, P4 5/5, P5 7/7. Total: 55 passing GameTest executions across coverage and Phase suites.
* Actual reachable catalogs observed: P1 5/5 across stationary/heal/teleport cases; P2 11/11; P3 21/21; P4 14/14 plus basic melee; P5 35/35 across the long fight and separate online-subject case. ID #4 stays absent in P5.

## Before / after

The original HEAD policy and current policy were compiled side by side and exercised for 32 seeds ×4096 decisions, with 35 hard-eligible skills and a 100000:1 dominant weight. This is a **policy simulation**, not an in-game damage/cast benchmark.

| Metric | Original | Director |
|---|---:|---:|
| Distinct skills over whole simulation | 35 | 35 |
| Distinct skills in second half, minimum across seeds | 1 | 35 |
| Minimum uses per skill | 1 | 116 |
| Longest repeat streak | 4058 | 2 |

The first stationary P1 runtime diagnostic, before fixing locomotion integration, observed Slash 21 / Strike 22 / Pulse 0. The corrected stationary harness repeatedly casts all three, while separate tests cover natural Heal and Teleport. Earlier failing experimental runs are retained in local build artifacts but are not acceptance evidence.

## Native metrics

Counts below come from the final headless server runs. `completed` is cast/channel completion, not the end of every detached projectile/field. `failedStarts` includes deferred native effects that rejected spawning after windup; they do **not** increment cast counts. Longest repeat counts catalog casts. P4 distinct=15 includes basic MELEE; its numbered catalog has 14 skills. P5 distinct=34 here excludes Absolute Command, which commits in a separate real online-subject scenario.

Seed offset 0 :

* DIRECTOR_METRICS_P2 distinct=11 casts=68 completed=68 failedStarts=0 longestRepeat=1
* DIRECTOR_METRICS_P3 distinct=21 casts=119 completed=119 failedStarts=0 longestRepeat=1
* DIRECTOR_METRICS_P5 distinct=34 casts=146 completed=146 failedStarts=7 longestRepeat=1
* DIRECTOR_METRICS_P4 distinct=15 casts=45 completed=39 failedStarts=1 longestRepeat=1

Seed offset 29 :

* DIRECTOR_METRICS_P2 distinct=11 casts=67 completed=67 failedStarts=0 longestRepeat=1
* DIRECTOR_METRICS_P3 distinct=21 casts=113 completed=113 failedStarts=1 longestRepeat=1
* DIRECTOR_METRICS_P5 distinct=34 casts=147 completed=147 failedStarts=7 longestRepeat=1
* DIRECTOR_METRICS_P4 distinct=15 casts=46 completed=38 failedStarts=0 longestRepeat=1

## Coverage for all 36 stable IDs

Numbers are successful natural native commitments in the P5 long fight; #34 uses the registered-online-player case. Full phase/selector/gate/planner/lifecycle mapping is in [the audit](SHENRON_SKILL_DIRECTOR_AUDIT.md).

| ID | Runtime skill | Seed 0 casts | Seed 29 casts | Result |
|---:|---|---:|---:|---|
| 1 | INHERITED_SLASH | 5 | 5 | PASS |
| 2 | INHERITED_HEAL | 6 | 6 | PASS |
| 3 | SKY_LASERS | 9 | 8 | PASS |
| 4 | Unmapped in P5 (P2 SHADOW_CLONES remains supported) | — | — | Intentionally excluded |
| 5 | GIANT_SWORD | 1 | 1 | PASS |
| 6 | AREA_CURSE | 2 | 1 | PASS |
| 7 | THROAT_GRAB | 1 | 1 | PASS |
| 8 | PHASE3_CLONES | 4 | 4 | PASS |
| 9 | TORNADO_FIELD | 2 | 2 | PASS |
| 10 | BLACK_HOLE | 2 | 2 | PASS |
| 11 | AIR_SLASH_BARRAGE | 9 | 9 | PASS |
| 12 | GIANT_ARROW | 1 | 2 | PASS |
| 13 | RADIAL_SLASH | 4 | 5 | PASS |
| 14 | REFLECT_SHIELD | 9 | 10 | PASS |
| 15 | PHASE3_BEAM | 7 | 8 | PASS |
| 16 | ABSORPTION_PUNISH | 13 | 13 | PASS |
| 17 | VOID_ORB | 3 | 3 | PASS |
| 18 | INJURY_PUNCH | 3 | 3 | PASS |
| 19 | LINDVER_SHADOW | 3 | 5 | PASS |
| 20 | GIANT_SHADOW | 5 | 5 | PASS |
| 21 | LINDVER_SHADOW_ULTIMATE | 2 | 2 | PASS |
| 22 | ABSOLUTE_ANNIHILATION | 8 | 7 | PASS |
| 23 | TEMPORAL_DOMINION | 4 | 5 | PASS |
| 24 | THUNDERSTORM | 6 | 5 | PASS |
| 25 | PHASE5_MIRROR | 3 | 3 | PASS |
| 26 | METEOR_SHOWER | 2 | 2 | PASS |
| 27 | SHIELD_RESTORATION | 10 | 10 | PASS |
| 28 | RANDOM_TELEPORT | 3 | 2 | PASS |
| 29 | ORBITAL_SHIELDS | 1 | 1 | PASS |
| 30 | TEMPORAL_DOMAIN | 2 | 1 | PASS |
| 31 | WARDEN_SUMMON | 3 | 3 | PASS |
| 32 | ABYSS_SCYTHE | 7 | 8 | PASS |
| 33 | CELESTIAL_ANNIHILATION | 1 | 1 | PASS |
| 34 | ABSOLUTE_COMMAND | 1 | 1 | PASS |
| 35 | ABYSS_VORTEX | 2 | 2 | PASS |
| 36 | REALITY_INVERSION | 3 | 2 | PASS |

## Root-cause references

* One-shot coverage and deterministic dominance: `combat/SkillCoverage.java:87`, `entity/ai/ShenronPhase2CombatGoal.java:833`. Original one-shot predicate is visible at `HEAD:combat/SkillCoverage.java:34`.
* Rejected group claim left an ownerless basic queue: `entity/ShenronBossEntity.java:1892`.
* Body facing overrode retreat; flight ignored the desired range: `entity/ShenronBossEntity.java:2531` and `:1146`; ground plan integration in `entity/ai/ShenronMeleeAttackGoal.java`.
* Deferred native starts conflicted with their own pose: `combat/ShenronPhase5Mirror.java:159`.
* Lease renewal prevented resource/control openings: `entity/ai/ShenronPhase2CombatGoal.java:1081`; clone coordination at `entity/ShenronBossEntity.java:653`.

## Changed files

All Java paths below are relative to `src/main/java/com/bich/shenron/`:

* Director/state: `combat/SkillCoverage.java`, `combat/SkillCoverageData.java`, new `combat/TacticalOpportunityPlan.java`.
* Shenron integration: `entity/ShenronBossEntity.java`, `entity/ai/ShenronPhase1TacticalRules.java`, `entity/ai/ShenronTacticalRules.java`, `entity/ai/ShenronPhase2CombatGoal.java`, `entity/ai/ShenronMeleeAttackGoal.java`, `combat/ShenronPhase5Mirror.java`.
* Lindver selection/movement: `combat/LindverCombatController.java`, `combat/LindverSkillSelectionRules.java`, `combat/LindverTacticalAI.java`.
* Existing native outcome callbacks: `combat/LindverUltimateLaserSystem.java`, `combat/LindverAerialAssaultSystem.java`, `combat/LindverImpaleSystem.java`, `combat/LindverEnderDragonShadowSystem.java`.
* Tests: `src/coverageTest/java/com/bich/shenron/combat/SkillCoverageGameTests.java`, `src/test/java/com/bich/shenron/combat/SkillCoverageTest.java`, `src/test/java/com/bich/shenron/entity/ai/Phase1BehaviorTest.java`, `src/test/coverage.gradle`.
* Documentation: this results file and `docs/SHENRON_SKILL_DIRECTOR_AUDIT.md`.

## Reproduction / artifacts

```powershell
$env:GRADLE_USER_HOME='C:\Users\ASUS\.gradle'
.\gradlew.bat -I src/test/coverage.gradle -PdirectorSeed=0 test runGameTestServer --console=plain
.\gradlew.bat -I src/test/coverage.gradle -PdirectorSeed=29 test runGameTestServer --console=plain
foreach ($phase in 1..5) {
    .\gradlew.bat -I "src/test/phase$phase.gradle" runGameTestServer --console=plain
}
.\gradlew.bat compileJava test --console=plain
```

Logs: `build/coverage-director-seed0.log`, `build/coverage-director-seed29.log`, `build/director-phase1-regression.log` through `build/director-phase5-regression.log`, and `build/director-final-unit.log`. JUnit results: `build/test-results/test/`. Reproducible before/after policy harness: `build/director-simulation/`.

## Conditions and limits

No tested reachable skill remains uncast in either accepted coverage seed. This does not remove objective conditions: actual incoming ranged pressure for Reflect/Counter; target absorption for Absorption Punish; online subjects and no pending order for Absolute Command; low boss HP for Claw/ultimates; exactly 100 native Rage for Lindver Ultimate; missing HP/Shield; geometry, legal escape lanes, summon caps, shared leases, cooldown, cinematic and Phase locks. #4 is intentionally unavailable in P5.

Entity-owned, phase-separated NBT stores usage, eligible offers, attempts, commitment time/decision, misses, failures/backoff, completion/interruption, exposed hit flags and repeat history. Copied shadows and command/ForceSkillTest casts cannot claim the primary boss's natural coverage. Transient plans are cancelled on target loss/reset/interrupt and are not replayed from a save.

Hit counters use the existing confirmed-hit flags where exposed; they are not a complete damage ledger for all detached summons/fields. Headless tests cover native lifecycle and existing damage contracts, multiplayer registration/disconnect, reload, target swap, interruption, warnings/dodges, temporal clocks and cinematic exclusion. Human-client visual/playability validation and a production multiplayer TPS profile were not run. Static work remains bounded by the fixed skill catalog and existing context/world sampling; no new world scanner, listener or scheduler was added.
