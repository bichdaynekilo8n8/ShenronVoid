# Command system validation

## Reproduce

- Release checks: `gradlew.bat clean build --offline`.
- Dedicated-server integration: `gradlew.bat -I command-tests.init.gradle runGameTestServer --offline`.
- The opt-in init script adds only src/commandTest sources/resources and copies existing AttributeFix/Bookshelf/Prickle runtime jars from run/mods into the disposable build/command-gametest directory. It adds no dependency to the release.
- Check the server log for **All 4 required tests passed**. A Gradle exit code alone is insufficient: the mod loader can exit successfully before running any tests.

## Verified on NeoForge 21.1.264 / Java 21

- 4 dedicated-server GameTests passed; 48 regular regression tests passed.
- One /sv root, legacy /shenronvoid root absent, OP 2 requirement; 28 command syntax samples including legacy /sv paths.
- Numbered Shenron IDs 1-36: all 35 registered implementations begin the matching real cast. Reserved ID 4 returns failure without activating another skill. Lindver IDs 1-14 all begin, including Rage-0 Ultimate.
- Skill 33 starts a real Celestial scene from Phase 1, full health, no target and occupied cooldowns. Replacement of an active cast is verified.
- Full skill-33 lifecycle: actual impact at tick 240, continued cinematic, natural completion, scene/dummy cleanup, original phase/AI restoration.
- Temporary context saves retain the original phase and entity type. Explicit immortal state survives context restoration.
- Immortal ON/OFF: Shenron, Lindver, vanilla mob and a server FakePlayer with its built-in invulnerability disabled for the test. Lethal, magic, projectile and raw Lindver Void damage are exercised; raw damage still reports a successful hit.
- Release JAR checked to exclude CommandGameTests and the empty test structure.

## Design limits and unverified cases

- The normal hurt pipeline retains its amount, reactions and events; the final health write is clamped before loss. Terminal-death protection is a backup, not cancellation of incoming damage. Existing native Final Rage/death cinematics retain their authored lifecycle.
- Existing direct-health custom attacks still use their original raw path, which does not emit the complete NeoForge hurt-event sequence. Their damage is recorded and health loss is prevented without changing their default reducers/caps.
- All numbered cast starts were checked; every complete timeline and every terrain/obstacle combination was not. Skill 33 received a full lifecycle test.
- Real connected multiplayer clients, client rendering/audio, latency, and all phase-4 linked-owner interruption combinations require manual verification.

## Usage

`/sv help`, `/sv skill list`, `/sv skill 33 [boss]`, `/sv skill lindver 14 [boss]`.

`/sv immortal on|off [entity]`, `/sv immortal lindver on|off [entity]`, `/sv immortal player on|off [entity]`, `/sv immortal status [entity]`.

## Implementation files

- src/main/java/com/bich/shenron/combat/CelestialAnnihilation.java
- src/main/java/com/bich/shenron/combat/LindverAerialAssaultSystem.java
- src/main/java/com/bich/shenron/combat/LindverClawFrenzySystem.java
- src/main/java/com/bich/shenron/combat/LindverCombatController.java
- src/main/java/com/bich/shenron/combat/LindverDiveSlamSystem.java
- src/main/java/com/bich/shenron/combat/LindverEnderDragonShadowSystem.java
- src/main/java/com/bich/shenron/combat/LindverFallingSwordSystem.java
- src/main/java/com/bich/shenron/combat/LindverHomingBarrageSystem.java
- src/main/java/com/bich/shenron/combat/LindverImpaleSystem.java
- src/main/java/com/bich/shenron/combat/LindverPowerBuffSystem.java
- src/main/java/com/bich/shenron/combat/LindverShadowChainSystem.java
- src/main/java/com/bich/shenron/combat/LindverShadowTrapSystem.java
- src/main/java/com/bich/shenron/combat/LindverSwordStormSystem.java
- src/main/java/com/bich/shenron/combat/LindverTacticalAI.java
- src/main/java/com/bich/shenron/combat/LindverUltimateLaserSystem.java
- src/main/java/com/bich/shenron/combat/RealityInversion.java
- src/main/java/com/bich/shenron/combat/ShenronAbsoluteCommand.java
- src/main/java/com/bich/shenron/combat/ShenronAbyssVortex.java
- src/main/java/com/bich/shenron/combat/ShenronCombatDamage.java
- src/main/java/com/bich/shenron/combat/ShenronOrbitalShields.java
- src/main/java/com/bich/shenron/combat/ShenronPhase3SkillSystem.java
- src/main/java/com/bich/shenron/combat/ShenronPhase4Controller.java
- src/main/java/com/bich/shenron/combat/ShenronPhase5AbsoluteAnnihilation.java
- src/main/java/com/bich/shenron/combat/ShenronPhase5GiantShadow.java
- src/main/java/com/bich/shenron/combat/ShenronPhase5LindverShadow.java
- src/main/java/com/bich/shenron/combat/ShenronPhase5LindverUltimateShadow.java
- src/main/java/com/bich/shenron/combat/ShenronPhase5MeteorShower.java
- src/main/java/com/bich/shenron/combat/ShenronPhase5Mirror.java
- src/main/java/com/bich/shenron/combat/ShenronPhase5RandomTeleport.java
- src/main/java/com/bich/shenron/combat/ShenronShieldDamageHandler.java
- src/main/java/com/bich/shenron/combat/ShenronSwordDamage.java
- src/main/java/com/bich/shenron/combat/ShenronWardenSummon.java
- src/main/java/com/bich/shenron/command/CommandImmortality.java
- src/main/java/com/bich/shenron/command/ForceSkillTest.java
- src/main/java/com/bich/shenron/command/ShenronVoidCommands.java
- src/main/java/com/bich/shenron/entity/ShenronBossEntity.java
- src/main/java/com/bich/shenron/entity/ShenronGiantSwordEntity.java
- src/main/java/com/bich/shenron/entity/ai/ShenronPhase2CombatGoal.java
- src/main/java/com/bich/shenron/mixin/CommandImmortalHealthMixin.java
- src/main/java/com/bich/shenron/mixin/CommandTestSaveMixin.java
- src/main/java/com/bich/shenron/temporal/TemporalDomain.java
- src/main/java/com/bich/shenron/temporal/TemporalDominion.java
- src/main/resources/shenronvoid.mixins.json
- src/commandTest/java/com/bich/shenron/command/CommandGameTests.java
- src/commandTest/resources/data/shenronvoid/structure/empty.nbt
- command-tests.init.gradle
