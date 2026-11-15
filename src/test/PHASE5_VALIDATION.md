# Phase 5 — 2026-11-14

Giữ các goal, pipeline damage, mixin attribute, packet, NBT và death cinematic hiện có.

- Rage: gỡ NoAI, neo vị trí và nhánh return sớm; giữ mục tiêu, combo, skill thường, projectile và summon thường. Dùng `RealityRules.special` cho chọn skill, bắt đầu, tiếp tục và hủy special. Giữ latch một lần, clock server 400 tick, bất tử và hồi HP tuyến tính. Client nội suy theo timestamp server giữa các gói metadata. State vòng đời được suy ra từ các cờ đồng bộ hiện có: NORMAL → FINAL_RAGE → DEATH_CINEMATIC → DEAD.
- Damage Rage: giữ hệ số x2 tại event incoming; bổ sung x2 cho kiếm đi trực tiếp qua HP để không bỏ sót đường damage này. Force-skill thường đi qua goal hiện tại khi đang Rage; không dùng bước chuẩn bị test có thể reset Rage/AI.
- Skill 36: giữ 367 điểm, 140 tick, vùng 36×36, allowlist attribute an toàn và cơ chế view tạm thời. Heal/direct heal đảo qua pipeline damage có guard chống đệ quy; bỏ giá trị không hữu hạn. Hoàn nguyên hướng vận tốc khi leave/unload và dọn field của caster.
- Shadow: nhân alpha 0.4 ở mọi vertex của body/layer/held geometry; dragon shadow dùng cùng hằng số. Glow Shenron clone chuyển sang translucent emissive để alpha được shader áp dụng. Không sửa hitbox hoặc AI của bóng.

## File production đã sửa

Các đường dẫn Java dưới `src/main/java/com/bich/shenron/`:

| Nhóm | File |
|---|---|
| Entity/AI | `entity/ShenronBossEntity.java`, `entity/ai/ShenronMeleeAttackGoal.java`, `entity/ai/ShenronPhase2CombatGoal.java` |
| Skill/damage | `combat/RealityInversion.java`, `combat/ShenronPhase3SkillSystem.java`, `combat/ShenronPhase5Mirror.java`, `combat/ShenronPhase5LindverUltimateShadow.java`, `combat/ShenronScythe.java`, `combat/ShenronSwordDamage.java` |
| Lệnh | `command/ForceSkillTest.java` |
| Mixin | `mixin/RealityLivingMixin.java`, `mixin/RealityMobMixin.java`; xóa `mixin/EntityCombatLockMixin.java` vốn chỉ neo Rage |
| Renderer | `client/renderer/ShadowOpacity.java`, `client/renderer/ShenronBossRenderer.java`, `client/renderer/ShenronGiantShadowRenderer.java`, `client/renderer/LindverRenderer.java`, `client/renderer/LindverShadeRenderer.java`, `client/renderer/LindverEnderDragonShadowRenderer.java` |

`src/main/resources/shenronvoid.mixins.json`: bỏ đăng ký mixin neo vị trí đã xóa.

## Kiểm thử

Môi trường: Java 21.0.12.1, NeoForge 21.1.264, Minecraft 1.21.1, GeckoLib 4.8.4. GameTest nạp AttributeFix, Bookshelf và Prickle từ `run/mods` vào world riêng trong `build/phase5-gametest`.

| Lệnh | Kết quả |
|---|---|
| `gradlew.bat -I src/test/phase5.gradle runGameTestServer --console=plain` | PASS, 1 GameTest tích hợp |
| `gradlew.bat clean build --console=plain` | PASS, 49 JUnit, 0 fail/error/skip |

Marker của lần GameTest cuối: `PHASE5_PASS ticks=400 moved=274 ordinaryCastTicks=397`.

GameTest xác nhận HP hồi theo clock; damage/ghi HP/die không ngắt Rage; attribute tăng x2 không cộng dồn; outgoing damage 10 thành 20; skill đặc biệt và lệnh debug không lách khóa; skill thường và di chuyển tiếp tục; NBT reload ở tick 200; tick 400 chuyển sang cinematic cũ và cuối cùng entity bị remove, không Rage lần hai. Skill 36 xác nhận armor 100 thành -100, attack 1003 thành -1003, giảm damage 20% thành tăng 20%, đảo travel, heal/direct heal thành damage, đòn đánh thành heal, bỏ qua caster/clone đồng minh, hết hạn 140 tick và hoàn nguyên sau unload với modifier không đổi. JUnit mới kiểm tra alpha/vertex và giữ màu/toạ độ qua wrapper render.

Fixture nằm tại `src/phase5Test/java/com/bich/shenron/combat/Phase5GameTests.java`; init script `src/test/phase5.gradle`; unit test `src/test/java/com/bich/shenron/combat/ShadowOpacityTest.java`. Các fixture tùy chọn không được đóng vào JAR phát hành. Bộ smoke P0 cũ dùng yêu cầu Rage đứng yên là kiểm tra lịch sử; dùng GameTest mới cho tiêu chí Rage hiện tại.

Giới hạn: chưa chạy quan sát client thực tế, multiplayer nhiều máy, hoặc benchmark TPS khi nhiều boss/mod cùng hoạt động. GameTest chạy tick tăng tốc nên không đại diện benchmark 20 giây wall-clock. Cấu hình debugger mặc định của IDE không nạp fixture tùy chọn; xác minh runtime dựa trên GameTest Gradle. Các lỗi fixture lịch callback ban đầu đã sửa; lần chạy cuối không crash.
