# Continuous casting follow-up

Requested behavior: preserve tactical selection, diversity, opportunity planning and native legality, while reducing downtime between legal casts.

Changes:

* Successful P1 casts return to observation after 2 ticks; the separate basic-attack recovery timer uses the same delay. Escaped attacks and interruptions retain their original recovery/reposition handling.
* Successful P2–P5 casts return to selection after 2 ticks instead of stacking recovery, reposition and observation waits. The global post-cast delay is reduced to 2 ticks for the main body and Sovereign mirror. Normal ranged pursuit no longer creates a 45-tick selection blackout for the main tactical controller.
* Lindver uses one 5-tick observation interval between successful native channels, replacing the 60-tick normal group wait and stacked behavior recovery. Its existing per-skill cooldowns and native eligibility remain authoritative.
* Explicit throw/curse escape windows, interrupted-cast recovery, Final Rage's recovery rule, group concurrency, stun/cinematic locks and every skill's windup, duration, damage, Rage, Shield and intrinsic cooldown remain intact.
* No skill scoring, coverage aging, anti-repeat, combo choice, resource planner, skill catalog or phase-transition rule was changed. There is no immediate recursive cast loop: every follow-up re-enters the existing selector and native checks.

The recovery tests now check prompt successful follow-ups and continued interruption/control safety. Long-fight GameTests verify that faster pacing still commits all reachable skills through native execution. The Lindver fixture also keeps the actual body chunk ticking, matching the protection already used for Shenron fixtures.

The previous audit/results document describes the diversity baseline before this pacing follow-up. Current pacing logs are `build/continuous-casting-seed0.log`, `build/continuous-casting-seed29.log` and `build/continuous-casting-unit.log`.

Verification: production compile and 125 unit tests PASS; all 17 coverage GameTests PASS for both seed offsets 0 and 29. The natural catalogs remain P1 5/5 across its cases, P2 11/11, P3 21/21, Lindver 14/14, and P5 35/35 across the long fight and online-player case. P5 ID #4 stays intentionally unmapped.

Observed catalog casts in the same-duration scripted harness, seed offset 0:

| Phase | Diversity baseline | Continuous pacing | Distinct skills retained |
|---|---:|---:|---:|
| P2 | 68 | 134 | 11/11 |
| P3 | 119 | 170 | 21/21 |
| P5 long fight | 146 | 236 | 34/34; Absolute Command verified separately |

The tracked repeat streak remains 1 in these native runs. This is a cast-activity observation, not a production DPS benchmark. Lindver's enlarged, ticking fixture commits all 14 skills in both runs; its synthetic low-HP body later dies in that fixture, so its raw totals are not used as a sustained-uptime comparison. Native rejected starts remain recorded separately and are never credited as successful casts.

Timing denotes readiness to make another legal decision. It does not bypass a cooling-down skill, create missing resources, interrupt an active animation, or override a concurrency/escape gate. Existing running Minecraft clients need a restart to load these class changes; they are not hot-reloaded into the current world.
