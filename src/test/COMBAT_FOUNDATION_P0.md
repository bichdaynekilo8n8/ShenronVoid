# Combat Foundation P0 — 07/11/2026

Gốc: `src(20261107-135611).zip`. Giải nén bản vá tại thư mục gốc dự án để ghi đè `src/`. Không có dependency, JAR, cấu hình máy thử hoặc source không đổi trong ZIP.

**Sửa:** hồi Shield toàn bộ Phase sau 200 tick; bảo vệ lúc vỡ đủ 20 tick; khóa helper/đòn nhiều thành phần và damage tồn đọng khi combat bị khóa; hủy Vortex, Afterglow, kiếm, sóng hủy diệt và công việc địa hình (giữ hoàn tất relight cho phần đã sửa). Bảo vệ đồng minh hai chiều. Rage chặn cả `moveTo`/`setPosRaw`; tracker không mất boss khi tạm đổi trạng thái tracking. Cleanup được chạy lại sau NBT load. Giữ pipeline Incoming/Pre sẵn có cho damage cap, Shield và kháng HP, không thêm điểm trừ damage.

| Kiểm tra đã chạy | Kết quả |
|---|---|
| `./gradlew clean build --stacktrace --console=plain` | PASS; 41 JUnit test, 0 fail/error/skip |
| Combat Foundation: cap, Shield, kháng HP, dữ liệu lỗi, Rage, queue đồng thời/reentrant | 7/7 JUnit PASS |
| Server NeoForge: immunity, đồng minh, Shield không tràn HP, khóa MAX_HEALTH, laser trúng/hủy, P1→P2→P3→P4, HP/Shield NBT | PASS |
| Server: Shield bảo vệ 20 tick/hồi đầy đúng 200 tick ở P1/2/3/5 | PASS |
| Server: Rage 400 tick, khóa kỹ năng/raw sword/generic-kill wave/knockback/teleport/setPosRaw, unload/reload NBT, restart ở tick 200, Death/reload/removed một lần | PASS |
| Python regression | 9/10 PASS; harness Phase 4 có 63 lỗi stub, tái hiện đúng 63 lỗi trên ZIP gốc |

Marker thực tế: `COMBAT_P0_DAMAGE_PHASE_PASS checks=97`; `COMBAT_P0_RESTART_CHECKPOINT checks=4302`; `COMBAT_P0_RESTART_RESUMED ticks=200`; `COMBAT_P0_PASS checks=3306 rageTicks=400 restart=true deathRemoved=true`. Số checks là assertion, không phải số test độc lập.

**Môi trường/giới hạn:** ZIP chỉ có `src`, nên build bằng harness tạm: Java 21.0.13, NeoForge 21.1.219, GeckoLib 4.8.4, AttributeFix 21.1.3 + Bookshelf 21.1.81 + Prickle 21.1.11. Có fallback nhận diện đường dẫn Java cho NeoForm trong sandbox; không sửa mã Minecraft hay đưa harness vào ZIP. Restart kiểm tra bằng checkpoint NBT entity giữa hai JVM; unload kiểm tra qua `UNLOADED_TO_CHUNK` và 20 world tick vắng entity. Chưa xác minh unload chunk tự nhiên/tái nạp trực tiếp từ chunk, client/bossbar/animation, multiplayer hoặc mọi mod bên ngoài. Harness Phase 4 cũ còn lỗi stub nêu trên; production code biên dịch thành công.

**Chạy lại trong dự án đầy đủ:** `./gradlew -I src/test/combat-foundation.gradle test`; chạy `./gradlew -I src/test/combat-foundation.gradle -PcombatP0Smoke=true runCombatP0` hai lần trên world thử mới (lần 1 dừng ở checkpoint, lần 2 hoàn tất). Không bật property smoke khi build bản chơi.

**File thêm/sửa:**

```text
src/main/java/com/bich/shenron/combat/CelestialTerrain.java
src/main/java/com/bich/shenron/combat/RealityRules.java
src/main/java/com/bich/shenron/combat/ShenronAbyssVortex.java
src/main/java/com/bich/shenron/combat/ShenronCombatDamage.java
src/main/java/com/bich/shenron/combat/ShenronFinalRage.java
src/main/java/com/bich/shenron/combat/ShenronIntegrityHandler.java
src/main/java/com/bich/shenron/combat/ShenronPhase3SkillSystem.java
src/main/java/com/bich/shenron/combat/ShenronPhase5AbsoluteAnnihilation.java
src/main/java/com/bich/shenron/combat/ShenronSilverAfterglow.java
src/main/java/com/bich/shenron/combat/ShenronSwordDamage.java
src/main/java/com/bich/shenron/entity/ShenronBossEntity.java
src/main/java/com/bich/shenron/entity/ShenronDeathCinematic.java
src/main/java/com/bich/shenron/entity/ShenronGiantSwordEntity.java
src/main/java/com/bich/shenron/mixin/EntityCombatLockMixin.java
src/main/resources/shenronvoid.mixins.json
src/smokeTest/java/com/bich/shenron/combat/ShenronCombatFoundationSmokeTest.java
src/test/COMBAT_FOUNDATION_P0.md
src/test/java/com/bich/shenron/combat/ShenronCombatFoundationTest.java
src/test/python/ultimate_laser_harness.py
```
