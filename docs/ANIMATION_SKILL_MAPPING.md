# 36 skill IDs -> runtime animation

Read from `ShenronPhase5Rules.NUMBERED`, `ShenronPhase2CombatGoal.Skill.triggerName` and `ShenronBossEntity.registerControllers`. Times are unchanged server ticks; clip names omit `animation.shenron.`. ID 4 remains Phase-2-only, deliberately not inherited by Phase 5.

| ID | Skill | Cast ticks | Trigger -> clip | Final pose / dependency |
|---|---|---|---|---|
| 1 | inherited_slash | 22 | abyss_strike -> abyss_strike | GeckoLib |
| 2 | inherited_heal | 24 | inherited_heal -> inherited_heal | GeckoLib |
| 3 | sky_lasers | 68 | sky_lasers -> sky_lasers | GeckoLib |
| 4 | shadow_clones | 30 | shadow_clones -> shadow_clones | Phase 2 only |
| 5 | giant_sword | 248 | giant_sword -> giant_sword | ShenronSwordPose, held grip; JSON fallback |
| 6 | area_curse | 32 | area_curse -> area_curse | GeckoLib |
| 7 | throat_grab | 115 | throat_grab -> throat_grab | Clip 110t / cast 115t |
| 8 | phase3_clones | 40 | phase3_clones -> phase3_clones | GeckoLib |
| 9 | tornado_field | 40 | tornado_field -> tornado_field | GeckoLib |
| 10 | black_hole | 30 | black_hole -> black_hole | GeckoLib |
| 11 | air_slash_barrage | 52 | air_slash_barrage -> air_slash_barrage | GeckoLib |
| 12 | giant_arrow | 170 | giant_arrow -> giant_arrow | GeckoLib |
| 13 | radial_slash | 42 | radial_slash -> radial_slash | GeckoLib |
| 14 | reflect_shield | 60 | reflect_shield -> reflect_shield | GeckoLib |
| 15 | phase3_beam | 30 | phase3_beam -> phase3_beam | GeckoLib |
| 16 | absorption_punish | 24 | absorption_punish -> absorption_punish | GeckoLib |
| 17 | void_orb | 80 | void_orb -> dark_meteor | Shared 48t clip / cast 80t |
| 18 | injury_punch | 100 | injury_punch -> injury_punch | Anticipation 80t, impact 84t, end 100t |
| 19 | lindver_shadow | 40 | shadow_clones -> shadow_clones | Shade uses Lindver rig |
| 20 | giant_shadow | 40 | shadow_clones -> shadow_clones | Apparition uses ShenronSwordPose |
| 21 | lindver_shadow_ultimate | 40 | shadow_clones -> shadow_clones | Shade uses Lindver Ultimate clips |
| 22 | absolute_annihilation | 240 | absolute_annihilation -> absolute_annihilation | applyAnnihilationPose, synchronized charge age |
| 23 | temporal_dominion | 1 | No trigger | Instant buff; current pose continues |
| 24 | thunderstorm | 68 | thunderstorm -> sky_lasers | Shared clip |
| 25 | phase5_mirror | 36 | shadow_clones -> shadow_clones | Mirror has its own animation instance |
| 26 | meteor_shower | 48 | meteor_shower -> meteor_shower | GeckoLib |
| 27 | shield_restoration | 24 | shield_restoration -> inherited_heal | Shared clip |
| 28 | random_teleport | 32 | random_teleport -> void_grasp | Shared clip |
| 29 | orbital_shields | 40 | orbital_shields -> reflect_shield | Clip 60t / cast 40t |
| 30 | temporal_domain | 160 | temporal_domain -> reflect_shield | Controller requests a loop |
| 31 | warden_summon | 40 | shadow_clones -> shadow_clones | Shared summon pose |
| 32 | abyss_scythe | 148 | shadow_clones -> shadow_clones | ShenronSwordPoseApplier + shoulder roll |
| 33 | celestial_annihilation | 600 | celestial_annihilation -> sky_lasers | Java asymmetric gather/direct/resolve follows scene age |
| 34 | absolute_command | 100 | absolute_command -> sky_lasers | Controller requests a loop |
| 35 | abyss_vortex | 40 | abyss_vortex -> sky_lasers | Shared clip |
| 36 | reality_inversion | 40 | reality_inversion -> reflect_shield | Shared clip |

These shared clips are existing design choices. This pass preserves IDs, server durations, triggers and playback rates. Cast/clip mismatches and reused gestures still need in-game review before claiming that every skill has a distinct movement language.

The four standalone sword clips are also used by Lindver sword entities. Shenron's own sword entity has no controllers: the visible blade is attached to `giant_sword_grip` through `ShenronSwordHeldLayer`, using formation/opacity and the same `ShenronSwordRules` clock as the analytic body pose. Adding four controllers there would duplicate the existing presentation.
