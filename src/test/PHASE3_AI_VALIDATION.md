# Phase 3 Battlefield Sovereign — 2026-11-14

## File sửa trong lần này

Đường dẫn dưới `src/main/java/com/bich/shenron/`:

| File | Thay đổi |
|---|---|
| `entity/ai/ShenronTacticalRules.java` | Controller Phase 3 kế thừa trực tiếp lifecycle Phase 2; thêm tactic, hysteresis, điều kiện skill và combo A/B/C có timeout, interrupt, recovery. Các ngưỡng AI tập trung tại đây. |
| `entity/ai/ShenronCombatMemory.java` | Đếm áp lực projectile/phép theo các tick khác nhau, cửa sổ hữu hạn và thời gian tối thiểu; giữ API/profile cũ và giới hạn 32 mục tiêu. |
| `entity/ai/ShenronPhase2CombatGoal.java` | Dùng executor/animation/cooldown cũ; kiểm tra lại điều kiện khi chọn và bắt đầu cast, khóa aim, telegraph, trì hoãn combo, phân vai clone và kiểm tra ngân sách cả đội hình. |
| `entity/ai/ShenronMeleeAttackGoal.java` | Dùng khoảng cách/reposition và giới hạn dự đoán của controller chung cho Phase 3. |
| `entity/ShenronBossEntity.java` | Snapshot server, lịch tấn công chung, aim melee, NBT cooldown, generation/slot đội hình và cleanup khi reload/đổi Phase. |
| `combat/ShenronPhase3SkillSystem.java` | Zoning có hành lang thoát; giới hạn hazard/projectile cả đội hình; kiểm tra collision, mặt sàn, chất lỏng, tốc độ và dự báo đạn theo thời gian; sử dụng điểm ngắm đã commit. |
| `combat/ShenronPhase1ProjectileSystem.java` | Đòn kế thừa Phase 3 dùng aim đã commit và tham gia ngân sách/dự báo đường thoát; không đổi tốc độ, số lượng hay damage của đạn. |
| `entity/ShenronGiantSwordEntity.java` | Áp dụng giới hạn lead hiện có của Phase 2 cho Phase 3; giữ timeline, hitbox và damage. |

Test mới: `src/test/java/com/bich/shenron/entity/ai/Phase3BehaviorTest.java`, `src/phase3Test/java/com/bich/shenron/combat/Phase3GameTests.java`, `src/test/phase3.gradle` và báo cáo này. Giữ các thay đổi Phase 1/2/5 từ yêu cầu trước.

## Logic chính

- Chỉ bật khi combat Phase chính xác bằng 3; clone phải thuộc chủ Phase 3. Tái sử dụng State, timing, memory, targeting và executor hiện có. Không sửa công thức damage/cooldown, chỉ số sức mạnh, animation JSON hoặc renderer.
- Tactic gồm ANALYZE, ZONE_CONTROL, ENCIRCLE, PREDICT/PUNISH, COUNTER, RECOVER/REPOSITION; cần bằng chứng qua nhiều snapshot và có hold time, tránh đổi liên tục. Dự đoán tối đa 2 tick/1.25 block, có sai số; không đọc input.
- Reflect cần ít nhất ba tick bị đánh tầm xa khác nhau trong cửa sổ 80 tick và chuỗi kéo dài tối thiểu 10 tick. Một chiêu nhiều hit cùng tick hoặc ba hit rời rạc không đủ. Kiểm tra lại dữ liệu thật lúc chọn/start; telegraph 10 tick rồi giữ 60 tick hiệu lực gốc. Absorption Punish yêu cầu absorption thật >0 lúc chọn/start/impact.
- Grab chỉ bắt trong tầm 3.2 block, đúng góc và LOS; hụt không nối. Sau throw có recovery tối thiểu 36 tick rồi reposition/observe trước Barrage. Curse chờ 90 tick sau cast trước reposition/observe; Black Hole vẫn kiểm tra hết stun, control grace, LOS, cooldown và đường thoát. Bỏ nối cast tức thời riêng Phase 3.
- Combo A chỉ tiếp tục khi Tornado thực sự được tạo. Combo B chỉ mở sau throw thành công. Combo C là đề xuất sau cửa sổ thoát, không bảo đảm hoàn thành. Mất/đổi target, timeout, terrain hoặc tài nguyên không phù hợp đều hủy/fallback.
- Tornado bố trí tối đa hai vùng cách nhau 14 block, giữ hành lang ở giữa. Black Hole khóa vùng cảnh báo lệch mục tiêu và kiểm tra lại trước spawn. Orb chọn làn bên cạnh và từ chối đường bay cắt hành lang thoát. Beam giữ một ray trong toàn lượt active; Arrow/Barrage không sửa hướng sau commit.
- Collision probe dùng kích thước thật của mục tiêu, mặt sàn, biên giới/chunk đã load, chất lỏng, speed/item use/crouch/stun và forecast đạn đang bay. Cache 10 tick; kiểm tra lại ở thời điểm tạo hazard. Không xác minh được thì hủy vùng/combo. Đây là kiểm tra bảo thủ, không phải pathfinder đầy đủ cho mọi địa hình động.
- Đội hình tối đa bốn clone, ba vai trò PRESSURE/FLANK/ATTACK, bốn slot riêng và lịch khởi đầu đòn chung. Clone không có crowd-control/Ultimate; chỉ ATTACK nhận Barrage. Bù clone dùng slot thiếu, kể cả khi clone khác đang unload. Ngân sách 88 đạn ảo gồm cả đòn kế thừa; không Grab/Curse vào volley đồng minh chưa kết thúc và không chồng các vùng hút/khống chế.
- Tải lại chủ Phase 3 mở thế hệ đội hình mới: clone cũ bị chặn combat, slot NBT cũ được giải phóng. Clone unload riêng vẫn giữ token để trở lại đúng chủ đang sống. Phase 5 giữ cơ chế slot cũ. Cooldown chiến thuật được lưu; combo/aim không được khôi phục giữa cast.
- `/sv skill <id>` giữ đường ForceSkillTest trực tiếp, không bị controller, cooldown AI hoặc kiểm tra chiến thuật chặn; các kiểm tra an toàn kỹ thuật gốc vẫn giữ.

## Build/test cuối

Java 21.0.12.1, Minecraft 1.21.1, NeoForge 21.1.264, GeckoLib 4.8.4. Các fixture server dùng mod runtime sẵn có trong `run/mods`, không thêm dependency production.

| Lệnh | Kết quả |
|---|---|
| `gradlew.bat clean compileJava build --console=plain` | PASS; 78 JUnit, 0 fail/error/skip. |
| `gradlew.bat -I src/test/phase3.gradle test runGameTestServer --console=plain` | PASS; 4 GameTest Phase 3. |
| `gradlew.bat -I src/test/phase2.gradle runGameTestServer --console=plain` | PASS; 3 GameTest hồi quy Phase 2. |
| `gradlew.bat -I src/test/phase1.gradle runGameTestServer --console=plain` | PASS; 2 GameTest hồi quy Phase 1. |
| `gradlew.bat -I command-tests.init.gradle runGameTestServer --console=plain` | PASS; 4 GameTest ép skill/lifecycle có sẵn. |
| `gradlew.bat -I src/test/phase5.gradle runGameTestServer --console=plain` | PASS; 1 GameTest Rage/Reality Inversion. |

Lượt Phase 3 cuối: `moves=766 castTicks=479 starts=9` trong 1080 tick, chín loại skill, có clone/Reflect/zoning và đủ sáu State của lifecycle. Kịch bản có cận chiến, bay, spam phép, chạy vòng, vật cản, absorption, hồi máu, HP thấp, đổi attacker và NBT reload.

Probe xác nhận Beam/Barrage/Arrow né được; yaw melee không giật về hướng cũ; Grab hụt không nối và throw trúng chờ recovery; Black Hole giữ vùng đã cảnh báo; Orb tạo được làn bên và mục tiêu thoát không mất HP; Reflect có telegraph/hết hiệu lực; absorption bằng 0 không gây punish damage. Terrain kín hủy field, cửa thoát hẹp hợp lệ được nhận diện, đạn kế thừa tham gia dự báo thời gian. Test đội hình kiểm tra bù clone/slot/generation khi reload. Multiplayer dùng hai FakePlayer đăng ký trong server: đổi target ngắt cast, logout bị loại và chuyển Phase dọn intent.

JAR được build sạch sau các fixture tùy chọn; log cuối lưu tại `build/phase3-*.log`. Các lỗi phát hiện trong quá trình kiểm tra đã sửa; các lượt cuối PASS.

## Chưa xác minh trực tiếp

Chưa quan sát model/GeckoLib/VFX trên client thật, multiplayer có latency, chơi thủ công toàn bộ Phase 4–5, mọi địa hình động/mod ngoài hoặc benchmark TPS nhiều boss. GameTest server tăng tốc không phải benchmark TPS. Các nguồn magic tùy biến không dùng tag projectile hoặc damage type magic chuẩn chưa được kiểm thử. Compiler còn thông báo deprecated API có sẵn; không còn lỗi build/test ở các lượt cuối.
