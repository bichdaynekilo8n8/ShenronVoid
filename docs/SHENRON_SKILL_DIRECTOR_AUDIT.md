# Shenron skill director audit

Scope: server combat P1–P3, standalone/linked Lindver P4, Sovereign P5. Numbers below are the stable `ShenronPhase5Rules.NUMBERED` IDs, not enum ordinals. P4 has its own independent 1–14 catalog. P1 has Slash, Strike, Pulse, Heal and Teleport; their runtime names differ from inherited attacks.

## Confirmed causes and changes

* Original `SkillCoverage.choose` skipped every skill after its first successful start (`HEAD:SkillCoverage.java:34`). Eligible debt was capped at four and never protected subsequent uses. Existing tests explicitly required permanent shutdown. Replaced by continuous bounded opportunity aging, normalized utility, diversity, repeat penalties and native-failure backoff. Zero remains hard-ineligible; no positive score can bypass a gate.
* `ShenronPhase2CombatGoal.selectTacticalSkill` returned the maximum score for tactical contexts; P5 slash's base score is 3000 versus Celestial's 1. Both P2–P5 and Lindver suspended coverage during combos. The director now sees every offered pool, while a legal finite combo still owns its follow-up. Emergency counter keeps its independent reaction channel and otherwise joins the pool.
* `ShenronBossEntity.beginComboAttack` populated the combo queue before claiming the formation lease. A rejected claim left the queue armed with no native attack. Runtime showed `cast=IDLE`, `combo=true`, `brain=ATTACK` while entity ticks continued. Clearing this unowned queue fixes a permanent lock affecting both selectors (`ShenronBossEntity.java:1892`). A GameTest explicitly reserves the group lease and verifies that rejected basic starts leave no active combo.
* P1 body facing was overwritten toward the opponent while MoveControl tried to retreat (`ShenronBossEntity.java:2531`). P3/P5 flight ignored desired skill range (`ShenronBossEntity.java:1146`), and the ground orbit tangent could place a planned grab outside its 3.2-block gate. Existing locomotion now consumes the plan; a short movement window prevents another windup from immediately locking movement again. Plans for deferred effects survive until native effect commitment.
* Meteor Shower and Abyss Vortex checked shared leases at release and treated their own active summoning pose as an already-existing field (`ShenronPhase5Mirror.java:159`). Runtime showed five attempts and zero committed fields for each. Only that body's matching pose is excluded now; persistent fields, queued sibling casts and all other bodies' leases still participate. Native-release regressions check successful creation and continued duplicate-field rejection.
* Summon/control leases could continually renew and prevent an online-subject Absolute Command opening. A bounded resource window stops renewing conflicting leases, including new clone attacks; ordinary offense and existing effects continue. Native HP, subject, cooldown, resource and simultaneous-effect gates remain authoritative.

Movement hints expire after 70 entity ticks or 30 without distance progress, followed by a 100-tick retry gap. Resource reservations expire after 600 ticks with the same retry gap and never pause ordinary offense. Context and movement retain the existing sampling cadence; candidate work is bounded by the existing skill catalog. No damage, cooldown, animation, VFX, Rage/Shield value or Phase-transition rule was changed.
* P1 `desiredRange` always selected melee spacing outside survival. A movement hint alone still produced **Slash 21 / Strike 22 / Pulse 0** in the stationary-target audit. Body-facing code overrode MoveControl during retreat. Native GameTests after the locomotion fix produced repeated Pulse casts (one observed run **12 / 12 / 12**).
* Ground orbit offsets could exceed Grab's 3.2-block gate; flight used a fixed orbit independent of planned range/height. Ground/flight now consume the same bounded hint, with a locomotion window preventing another windup from immediately taking movement ownership.
* Meteor/Vortex were selected five times each with **zero native commits**. At release, `ShenronPhase5Mirror.collectLeases` counted the caster's own summoning pose as an existing field. Only that exact pose is excluded from revalidation; persistent fields, queued casts and every sibling's leases still count. Dedicated GameTests check both successful release and duplicate-field rejection.
* With online players, recurring summon leases could block Absolute Command for a whole fight. A bounded resource window stops renewing conflicting leases while ordinary offense continues. Existing leases must expire naturally; native eligibility is still authoritative. Real low-HP ultimate openings receive survival utility after all gates pass.

Hypotheses rejected: `TemporalDominion.valid()` does **not** mean Dominion is active. No temporal exclusion rule, damage, cooldown, Rage, Shield amount, animation, VFX or phase threshold was changed.

## Lifecycle and ownership

`eligible/offered → attempted → committed (Uses) → completed/interrupted`, plus confirmed-hit counters where the executor exposes a result. Deferred summons/fields/teleports commit only after spawn/begin/landing succeeds. Native begin rejection retains debt and applies a bounded retry delay. A selected skill is never credited by selection alone. Shield restoration's boolean native result is checked.

Coverage is per body and phase, UUID-bound in NBT. A cast retains a reference to its starting phase's coverage, so interruption during transition cannot write into the next phase. History, longest repeat streak, timestamps, opportunity debt, counters, failure backoff and blocked reason survive save/load; old Uses/Misses saves remain readable. Tactical plans remain transient and cancel on target loss/interrupt or expire; no cast queue is resurrected by loading. Clone/shadow/command-test casts do not contribute to the main body's coverage.

Movement plans: 70-tick deadline, 30 ticks without progress, then 100-tick backoff. Resource windows: 180-tick deadline, then the same backoff. They never start casts, fabricate player behavior or add teleport commands. Existing navigation collision checks remain in charge. Context sampling and existing group/crowd caches remain in use.

## Complete 36-ID mapping

All rows additionally retain native cooldown, alive/server/target, phase/cinematic/stun, group/control grace, active effect and mirror constraints. `C` = accepted native cast channel; `D` = deferred native success before coverage commit. Every cast still runs through `start/activateSkill → tickCast → stop`; persistent effects retain their native lifetime.

| ID | Runtime skill | Phases / selector | Native / retained tactical gate | Opportunity | Commit |
|---:|---|---|---|---|---|
| 1 | INHERITED_SLASH | 2,3,5 / CombatGoal | LOS, angle, slash interval, range (P5 ≤6) | Approach/face | C |
| 2 | INHERITED_HEAL | 2,3,5 / CombatGoal | Missing exact heal budget, safe range ≥8, HP policy; no final Rage | Retreat/heal preparation | C |
| 3 | SKY_LASERS | 2,3,5 / CombatGoal | Range ≤32, valid target | Ranged pressure / combos | C |
| 4 | SHADOW_CLONES | 2 only / CombatGoal | Two-clone cap; **intentionally unmapped in P5** | Native summon opening | D |
| 5 | GIANT_SWORD | 2,3,5 / CombatGoal | Shield ≥45%, LOS/range ≤24, safe heavy opening | Preserve Shield; existing laser→sword chain | D |
| 6 | AREA_CURSE | 2,3,5 / CombatGoal | Horizontal/height limits, no stacked control | Approach/angle, native combo | C |
| 7 | THROAT_GRAB | 3,5 / CombatGoal | LOS, ≤3.2, angle ≤45, control open | Close distance and lower flight altitude | C |
| 8 | PHASE3_CLONES | 3,5 / CombatGoal | P3 cap 4; P5 no current group | Summon opening; resource-window lease reservation | D |
| 9 | TORNADO_FIELD | 3,5 / CombatGoal | Native zone budgets/escape route, horizontal/height | Existing encirclement synergy | D |
| 10 | BLACK_HOLE | 3,5 / CombatGoal | Native zone budget, LOS, legal escape lane, control grace | Existing curse→hole chain | D |
| 11 | AIR_SLASH_BARRAGE | 3,5 / CombatGoal | LOS, ≤42, projectile budget | Existing throw/encirclement chain | C |
| 12 | GIANT_ARROW | 3,5 / CombatGoal | Shield ≥45%, LOS, ≥9 or airborne; max48 | Create 11-block firing range | C |
| 13 | RADIAL_SLASH | 3,5 / CombatGoal | LOS/height; near target or learned dodge opening | Close pressure | C |
| 14 | REFLECT_SHIELD | 3,5 / CombatGoal | **Conditional:** actual incoming ranged pressure | Observe real attacks; never invent them | C |
| 15 | PHASE3_BEAM | 3,5 / CombatGoal | LOS, ≤36 | Existing ranged/throw synergy | C |
| 16 | ABSORPTION_PUNISH | 3,5 / CombatGoal | **Conditional:** target absorption, LOS, ≤28 | Observe target resource | C |
| 17 | VOID_ORB | 3,5 / CombatGoal | LOS, range 12–28, control/zone/escape limits | Create 15-block firing lane | D |
| 18 | INJURY_PUNCH | 5 / CombatGoal | Native pull radius, LOS, no existing control | Approach/angle | C |
| 19 | LINDVER_SHADOW | 5 / CombatGoal | Range ≤32, LOS, no live/unloaded owned shade | Safe native spawn; reserve later control window | D |
| 20 | GIANT_SHADOW | 5 / CombatGoal | Range ≤64, LOS, no live/unloaded apparition | Safe native spawn | D |
| 21 | LINDVER_SHADOW_ULTIMATE | 5 / CombatGoal | Range ≤36, LOS, native shade/ultimate lease | Reserve legal ultimate opening | D |
| 22 | ABSOLUTE_ANNIHILATION | 5 / CombatGoal | HP <50%, native charge, no conflicting control/time/support | Resource window; survival utility | C |
| 23 | TEMPORAL_DOMINION | 5 / CombatGoal | Native valid body, not active/final Rage, time exclusions | Instant native buff; avoid closing ultimate window | C |
| 24 | THUNDERSTORM | 5 / CombatGoal | LOS, ≤36, group/control exclusions | Ranged pressure | C |
| 25 | PHASE5_MIRROR | 5 / CombatGoal | Native single mirror/cooldown, shared heavy-pressure budget | Existing formation planning | D |
| 26 | METEOR_SHOWER | 5 / CombatGoal | No active shower, mirror/vortex/zone exclusion | Wait for lease opening; own pose is not a field | D |
| 27 | SHIELD_RESTORATION | 5 / CombatGoal | Missing Shield, positive max Shield, native boolean success | Resource recovery | C |
| 28 | RANDOM_TELEPORT | 5 / CombatGoal | Native target/destinations, control/lease constraints | Native mobility only | D |
| 29 | ORBITAL_SHIELDS | 5 / CombatGoal | No active orbital shields, mirror defense constraints | Existing defense→teleport chain | D |
| 30 | TEMPORAL_DOMAIN | 5 / CombatGoal | Native time/charge exclusions, no ultimate/control conflict | Native resource opening | C |
| 31 | WARDEN_SUMMON | 5 / CombatGoal | Native group lease, legal floors, owner validity | Safe spawn; avoid renewing support during resource window | D |
| 32 | ABYSS_SCYTHE | 5 / CombatGoal | LOS, ≤30, native lifecycle | Pressure / combo utility | C |
| 33 | CELESTIAL_ANNIHILATION | 5 / CombatGoal | HP <10%, valid body, no pending terrain/cinematic or conflicting lease | Resource window; survival utility | C |
| 34 | ABSOLUTE_COMMAND | 5 / CombatGoal | HP ≥50%, real online subjects, no pending order/control/support conflict | Reserve a legal control window | C |
| 35 | ABYSS_VORTEX | 5 / CombatGoal | No active vortex, legal floor, heavy-pressure/zone exclusion | Wait for lease opening; own pose is not a field | D |
| 36 | REALITY_INVERSION | 5 / CombatGoal | Native field valid/not active, no control; healing/ranged/armor observation | Observe actual target; native chain | D |

P4 uses existing `selectionWeight → tacticalWeight → chooseCoverage → native start → mode → advanceAttack → finishAttack`. Its independent catalog is Power Buff, Air Slash, Dragon Volley, Shadow Chain, Sword Storm, Falling Sword, Dive Slam, Claw Frenzy, Shadow Trap, Homing Barrage, Impale, Aerial Assault, Ender Dragon Shadow, Ultimate Laser. All 14 have been observed committing in the long-fight harness. Ultimate still pays exactly 100 native Rage. Claw's own-HP <30% and all Rage, Death Mark, angle, geometry, cooldown and active-channel gates remain intact.

## Verification evidence and limits

Policy comparison compiled the original HEAD policy and the new policy side by side, with 32 seeds ×4096 decisions and a 100000:1 dominant skill. These are **policy decisions with simulated successful callbacks**, not Minecraft casts:

| Measure | Original | Director |
|---|---:|---:|
| Distinct across full sequence | 35 | 35 |
| Distinct in second half | 1 | 35 |
| Minimum uses per skill | 1 | 91 |
| Longest repeated skill streak | 4058 | 2 |

Reproduction harness: `build/director-simulation/DirectorSimulation.java`. Unit regression additionally checks hard-zero exclusion, failed starts/backoff, continuous diversity, combo opportunity accounting, plan progress/deadlines, owner-bound NBT/backward compatibility and target-loss history.

Native harness: `src/coverageTest/.../SkillCoverageGameTests.java`, run with `gradlew -I src/test/coverage.gradle test runGameTestServer`. It checks stationary P1 spacing, natural heal/teleport, heavy attacks, real 100-Rage ultimate, rejected begins, failed safe placement, deferred Meteor/Vortex release and duplicate prevention, long P2/P3/P4/P5 fights, real projectiles and online-player Absolute Command. Scripted dummy range/resource opportunities are intentionally separate from the stationary P1 planner test. They do not use ForceSkillTest to obtain natural coverage.

IntelliJ debugger was attempted, but the IDE-launched GameTest configuration registered no test classes and its dynamic test session disappeared without trace output. No debugger evidence is claimed. Runtime evidence here comes from the native Gradle GameTest server and retained test metrics. Earlier long-fight attempts also exposed bodies leaving the fixture's forced chunks; those runs are not acceptance evidence. The harness now keeps the body's actual chunk ticking and uses separate worlds per seed.

Exact native results, the 36-ID cast table, changed files, commands and limitations are in [SHENRON_SKILL_DIRECTOR_RESULTS.md](SHENRON_SKILL_DIRECTOR_RESULTS.md). Policy simulation measures selection callbacks, separately from real server casts. Native cast completion is separate from the lifetime of a released summon/field. Hit counters use exposed confirmed-hit callbacks and are not a complete damage ledger for every detached effect. Human-client visual/playability checks and a production multiplayer TPS profile remain outside this headless verification.
