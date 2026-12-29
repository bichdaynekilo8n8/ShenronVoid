# Audit socket thi triển của Shenron và Lindver

Tick trong bảng tính từ đầu cast, trừ các timeline do thực thể triệu hồi sở hữu. Các trường, triệu hồi và chùm pháo từ trời vẫn dùng tâm của cơ chế đó. Cột va chạm mô tả đường kiểm tra gameplay trên server.

## Shenron Phase 1–5

| Chiêu | Animation hoặc pose | Socket hoặc điểm phát | Release / impact | Va chạm |
| --- | --- | --- | --- | --- |
| Basic Void Slash | `attack` | FIST | 6 | Tầm cận chiến, góc khóa và ray từ nắm đấm tới bề mặt mục tiêu |
| Abyss Strike trực tiếp | `abyss_strike` | PALM_R | 14 | Lưỡi chém quét đoạn bay, xuyên mục tiêu và dừng ở vật cản cứng |
| Void Bullet | `void_pulse` | PALM_R | 14 | Đạn quét đoạn, kiểm tra vật cản và mục tiêu đầu tiên |
| Phase 1 Heal | `inherited_heal` | BODY | 14 | Hồi máu cho caster |
| Void Annihilation | `void_annihilation` | BODY | Hết đồng hồ ultimate | Vùng sát thương xung quanh caster |
| Void Teleport | `phase2_teleport` | GROUND / TARGET | 4, 10, 16 | Các điểm blink hợp lệ và kiểm tra mục tiêu tại lần cuối |
| Abyss Nova | `abyss_nova` | BODY | 39 | Vùng nổ quanh caster |
| Void Grasp | `void_grasp` | TARGET | 23 | Khóa vùng và kiểm tra mục tiêu lúc chụp |
| Dark Meteor | `dark_meteor` | SKY → GROUND | Theo slot trong `RealityRules.darkMeteorImpactRemaining` | Vùng tác động tại điểm đất đã đánh dấu |
| Counter Burst | `counter_burst` | BODY | 16 | Xung quanh caster |
| 1 Inherited Slash | `abyss_strike` | PALM_R | 12 | Cùng trình quét của Abyss Strike |
| 2 Inherited Heal | `inherited_heal` | BODY | 14 | Hồi máu cho caster |
| 3 Sky Lasers | `sky_lasers` / Void Celestial Judgment | SKY → GROUND | Cảnh báo từ tick 6, mỗi 4 tick, chạm sau 10 tick. Judgment dùng timeline riêng | Cột sát thương qua điểm đã khóa |
| 4 Shadow Clones | `shadow_clones` | GROUND | 16 | Clone sở hữu pose và đòn đánh riêng |
| 5 Giant Sword | `giant_sword` / `ShenronSwordPose` | WEAPON_GRIP → WEAPON_TIP | 199 của thực thể kiếm | Mũi kiếm tiếp xúc mặt đất và vùng tác động lưỡi kiếm |
| 6 Area Curse | `area_curse` | GROUND | 16 | Vùng hiệu ứng tại chân caster |
| 7 Throat Grab | `throat_grab` + `ThroatGrabPose` | PALM_R | Bắt 5, hút mỗi 10 tick, ném 105 | Cổ mục tiêu, kiểm tra đường di chuyển và gắn theo socket |
| 8 Phase 3 Clones | `phase3_clones` | GROUND | 22 | Từng clone sở hữu pose và collider riêng |
| 9 Tornado Field | `tornado_field` | GROUND | 20 | Cột hút và sát thương theo vùng quanh tâm lốc |
| 10 Black Hole | `black_hole` | TARGET | 15 | Tâm đã khóa, vùng hút và nổ khi kết thúc |
| 11 Air Slash Barrage | `air_slash_barrage` | PALM_R / PALM_L | 8 / 18 / 27 / 36 (5 + 4 + 5 + 4 nhát) | Quét đoạn từ lòng bàn tay của mỗi nhịp vung, kiểm tra vật cản trước khi phóng |
| 12 Giant Arrow | `giant_arrow` | PALM_L | 160 | Ray mũi tên và vùng va chạm khi bay |
| 13 Radial Slash | `radial_slash` | BODY | 22 | Các tia quét tỏa tròn |
| 14 Reflect Shield | `reflect_shield` | BODY | Kích hoạt theo cửa sổ phản đòn | Bộ xử lý sự kiện nhận sát thương |
| 15 Phase 3 Beam | `phase3_beam` | DUAL_CAST | Tụ 0–9, phát 10–29 | Ray kết thúc ở vật cản và thể tích beam quét mục tiêu |
| 16 Absorption Punish | `absorption_punish` | TARGET | 14 | Kiểm tra mục tiêu và hấp thụ |
| 17 Void Orb | `void_orb` | DUAL_CAST | 79 | Quả cầu tách khỏi socket, kiểm tra biên arena, vật cản, vùng hút và nổ |
| 18 Injury Punch | `injury_punch` | FIST | 84 | Tiếp xúc tại bề mặt mục tiêu với tầm đánh và kiểm tra vật cản |
| 19 Lindver Shadow | `lindver_shadow` | GROUND | 0 | Thực thể Lindver Shadow dùng các kỹ năng được phép trên rig Lindver |
| 20 Giant Shadow | `giant_shadow` / `ShenronSwordPose` | GROUND → WEAPON_TIP | Spawn 0, chạm 199 của shadow | Vùng chém và điểm tiếp xúc kiếm của shadow |
| 21 Lindver Shadow Ultimate | `lindver_shadow_ultimate` → `ultimate_charge/fire` | GROUND → MOUTH | Spawn 0, laser từ 100 của shadow | Dùng cùng bộ ray và collider của Ultimate Lindver |
| 22 Absolute Annihilation | `absolute_annihilation` + pose dùng chung | PALM_R khi tụ, BODY khi nổ | 240 tick charge | Xung sát thương giữ tâm vùng quanh caster |
| 23 Temporal Dominion | Pose hiện hành | BODY | 0 | Thay đổi thời gian theo vùng, không có projectile |
| 24 Thunderstorm | `thunderstorm` | SKY → GROUND | 10 nhát từ tick 8 | Cột sát thương tại điểm đã khóa |
| 25 Phase 5 Mirror | `phase5_mirror` | GROUND | 20 | Mirror sở hữu cast, pose và vị trí tấn công riêng |
| 26 Meteor Shower | `meteor_shower` | SKY → GROUND | 20 | Các điểm rơi và vùng nổ riêng |
| 27 Shield Restoration | `inherited_heal` | BODY | Cấp khi bắt đầu, dựng trong 24 tick | Hồi shield |
| 28 Random Teleport | `random_teleport` / `void_grasp` | TARGET → GROUND | 12 | Điểm đến hợp lệ của mục tiêu |
| 29 Orbital Shields | `orbital_shields` | BODY | 20 | Khiên theo quỹ đạo và xử lý sát thương hướng đến boss |
| 30 Temporal Domain | `temporal_domain` | GROUND | Hết 160 tick charge | Vùng Domain và bộ xử lý riêng |
| 31 Warden Summon | `warden_summon` | GROUND | 20 | Warden được triệu hồi với collider riêng |
| 32 Abyss Scythe | `abyss_scythe` + `ScythePose` | Rig lưỡi hái độc lập | Quét 120–136 | Hình học lưỡi hái cùng pose với renderer, quét dưới tick |
| 33 Celestial Annihilation | `celestial_annihilation` / Java pose | SKY → GROUND | 440 | Vùng va chạm tại tâm cảnh |
| 34 Absolute Command | `absolute_command` | GROUND | 60 tick chuẩn bị, xử lý theo lệnh | Vùng kiểm tra của từng lệnh |
| 35 Abyss Vortex | `abyss_vortex` | GROUND | 20 | Ranh giới xoáy, xung định kỳ và sát thương tích lũy |
| 36 Reality Inversion | `reality_inversion` | BODY | 20 | Đảo thuộc tính/hiệu ứng theo bộ xử lý kỹ năng |
| Phase, chuyển dạng, rage, death | Awakening, invocation, farewell, death poses | GROUND / BODY / SKY theo cảnh | Timeline của từng phase | Các trường và hiệu ứng chuyển phase hiện hành |

## Lindver

| Chiêu | Animation hoặc pose | Socket hoặc điểm phát | Release / impact | Va chạm |
| --- | --- | --- | --- | --- |
| Basic / combo | `spear_attack` | WEAPON_TIP | 7 / 7, 18, 29, 40, 51 | Tầm, góc spear và kiểm tra mục tiêu |
| 1 Power Buff | `power_buff` | BODY | Buff ở đầu cast, xung VFX 8 | Hệ số outgoing damage trong 200 tick |
| 2 Air Slash | `air_slash` | WEAPON_EDGE tại BladeLocator | 7, tương ứng clip tick 4.36 | Lưỡi chém quét theo điểm và trục blade đã tháo khỏi rig |
| 3 Dragon Volley | `dragon_charge` → `dragon_release` | MOUTH | 60 | Sáu projectile cùng socket, mỗi quả một hướng, để lại vùng breath |
| 4 Shadow Chain | `shadow_vanish` và dash pose của phantom | PALM_R → TARGET | Spawn 5/22/39/57/77, hit 11/27/44/62/86 | Đường dash khóa và các blade segment của phantom |
| 5 Sword Storm | `storm_rise` → `storm_hover` | SKY / tâm quỹ đạo | 45–80, bước 5 | Từng kiếm bay và kiểm tra va chạm độc lập |
| 6 Falling Sword | `falling_charge` → `falling_release` | SKY → TARGET | 120 | Mũi kiếm quét rơi và vùng nổ ở mặt đất |
| 7 Dive Slam | `dive_flight` → `dive_strike` → `dive_land` | GROUND | 32 | Vùng dội và ray từ nơi tiếp đất |
| 8 Claw Frenzy | `frenzy_one/two/three/pounce/land` | FINGER → GROUND | 9, 21, 33, 58 | Kiểm tra lunge, cận chiến và AoE khi pounce |
| 9 Shadow Trap | `trap_step` và decoy | GROUND | Trong bước dash 0–7 | Vùng bẫy tại điểm rời đi, kích hoạt theo mục tiêu |
| 10 Homing Barrage | `barrage_rise/hover/dive/land` | CHEST → GROUND | 30, 40, 50, 60, 70; chạm đất 104 | Năm cụm orbital, projectile homing và AoE tiếp đất |
| 11 Impale | `impale_rush/hold/throw` | WEAPON_GRIP / WEAPON_TIP | Rush 8, giữ 60 tick, pulse ở 30 của hold | Pin, kiểm tra đường di chuyển và sweep khi ném |
| 12 Aerial Assault | `aerial_orbit/dash/shot/land` | PALM_R hoặc BODY | Theo lượt cơ động | Orb quét đoạn; dash quét thân; va chạm AoE tại impact |
| 13 Ender Dragon Shadow | Pose triệu hồi / rig dragon shadow | SKY | 18 | Hành lang bay khóa của dragon, collider theo tick |
| 14 Ultimate Laser | `ultimate_charge` → `ultimate_fire` | MOUTH | 100–159, pulse 100/110/120/130/140/150 | Beam cắt bởi block với thể tích và pulse do server xác định |
| Passive, Wing Parry, phase, shadow | Wing poses, materialize, farewell | BODY / GROUND | Theo trạng thái | Shield, Rage, điều kiện bay và attribution của caster |

## Kiểm tra vị trí

Bật `F3+B` để xem vị trí bone đã render (xanh lam) và vị trí cùng pose tính bằng bộ đánh giá dùng chung (xanh lá). Thêm `-Dshenronvoid.debugCasting=true` vào JVM server để vẽ điểm phóng do server xác nhận và các mẫu đỏ trên hướng bay, bề rộng hitbox hoặc điểm va chạm.

`CastingSocketsTest` đối chiếu ma trận bone GeckoLib với socket server ở Giant Arrow, kiểm tra ba rig và lịch 18 nhát Barrage ở tốc độ 3×. GameTest Phase 3 kiểm tra thêm đồng hồ cast, hủy cast và va chạm Void Orb/beam.
