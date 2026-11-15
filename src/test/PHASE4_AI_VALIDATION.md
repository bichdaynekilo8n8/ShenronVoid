# Phase 4 Lindver — 2026-11-14

## File sửa trong lần này

Đường dẫn dưới `src/main/java/com/bich/shenron/`:

| File | Thay đổi |
|---|---|
| `combat/LindverSkillSelectionRules.java` | FSM và intent nằm trong policy hiện có; memory có decay, điều kiện skill, trọng số Death Mark/Rage, combo có timeout/cooldown và recovery. Hằng số chiến thuật tập trung. |
| `combat/LindverCombatController.java` | Nối policy vào một attack clock hiện có; kiểm tra trạng thái trước chọn, báo start/finish/interrupt; hủy cast khi đổi target; sửa idle selector vẫn đánh khi NoAI. |
| `combat/LindverTacticalAI.java` | Pursue/flank/disengage/Rage positioning dùng movement/pathfinding cũ; snapshot mỗi 5 tick; giới hạn lead, xoay và góc blink; bỏ target player đã disconnect. |
| `combat/LindverDeathMarkSystem.java` | API đọc stack theo đúng caster/target và hạn dùng, phục vụ trọng số AI. |
| `combat/LindverShadowTrapSystem.java` | Báo tác động thật cho combo, kể cả stun thành công nhưng damage bị miễn nhiễm; không cấp Mark/Rage cho damage không trúng. |
| `combat/LindverShadowChainSystem.java` | Chốt vị trí từng nhịp trước hit, cảnh báo sớm, kiểm tra lại tầm/LOS; không bám theo bước né sau cảnh báo. |
| `combat/LindverDragonVolleySystem.java` | Sáu đạn theo hình quạt cố định, chừa làn giữa; giữ số đạn, tốc độ, damage. |
| `combat/LindverFallingSwordSystem.java` | Chốt vùng rơi trong 30 tick cuối charge, không kéo cảnh báo theo mục tiêu đến lúc thả. |
| `combat/LindverSwordStormSystem.java` | Dùng lead có giới hạn. |
| `combat/LindverEnderDragonShadowSystem.java` | Giới hạn lead và xoay khi chuẩn bị; đường bay sau thả vẫn cố định và có collision. |
| `combat/LindverUltimateLaserRules.java`, `combat/LindverUltimateLaserSystem.java` | Native Laser chốt hướng tick 90, xoay tối đa 6 độ/tick trước đó; charge 100 tick, bắn 60 tick, 36 block và damage giữ nguyên. |
| `entity/LindverHomingOrbEntity.java` | Native homing tối đa 8 độ/tick, không sửa tốc độ/damage/lifetime. |

Test: `src/test/java/com/bich/shenron/combat/LindverAssassinBehaviorTest.java`, `src/phase4Test/java/com/bich/shenron/combat/Phase4GameTests.java`, `src/test/phase4.gradle`. Fixture `src/commandTest/java/com/bich/shenron/command/CommandGameTests.java` đăng ký FakePlayer vào danh sách online khi kiểm tra raw Void.

## Logic chính

- Dùng controller/movement/executor, cooldown và attack recovery gốc. FSM OBSERVE/PURSUE/FLANK/ATTACK/CHAIN/RECOVER/REPOSITION không có scheduler riêng. Dữ liệu hành vi chỉ giữ cho một target hiện tại; mẫu 5 tick, decay khi khuất tầm nhìn.
- Combo là ưu tiên có điều kiện, không bắt buộc: Storm → Chain → Air Slash; Volley → Dive; Trap tác động thật → Impale; Buff → đòn thường. Mỗi bước vẫn qua cooldown, tầm, góc, LOS và kiểm tra kỹ thuật của executor. Đổi target, ngắt cast, timeout hoặc hành động khác hủy kế hoạch.
- Sau Trap tác động lên target đang chọn, AI không mở kỹ năng trong 80 tick: vượt stun gốc 60 tick và để khoảng phản công. Impale vẫn phải có đường lao hợp lệ. Trap hụt không tự mở combo.
- Rage 70–99 ưu tiên định vị và giảm trọng số chuỗi dài. Rage 100 ưu tiên Laser khi đúng góc/tầm/LOS và trạng thái hợp lệ; không chen skill trong channel. Buff không tự nối Laser. Công thức +2 cast/+8 hit đầu tiên mỗi cast giữ nguyên.
- Death Mark dùng hit server hợp lệ; giữ 7 stack, 200 tick, công thức kích nổ. Không tự thêm stack theo quyết định AI. Nội tại gia tốc và modifier gốc không đổi.
- Chỉ bật policy mới cho Lindver thường/Phase 4; Phase 5 shadow và ForceSkillTest giữ đường thực thi cũ. `/sv skill lindver <id>` vẫn ép trực tiếp, không bị điều kiện chiến thuật chặn.
- Shenron vẫn dùng cơ chế điều phối/bind body và HP mirror cho status/UI hiện có; không sửa Phase controller, bossbar, summon/death cinematic, stats hoặc animation JSON.

## Kiểm thử

Môi trường: Java 21.0.12.1, Minecraft 1.21.1, NeoForge 21.1.264, GeckoLib 4.8.4. Các GameTest sử dụng mod runtime có sẵn trong `run/mods`, không thêm dependency production.

Năm GameTest Phase 4:

1. Ép đủ 14 executor thật, theo dõi toàn bộ cast tới khi nhả channel, gồm Aerial 800 tick và Laser 160 tick.
2. Laser không nhận Rage 99; Rage 100 tiêu tài nguyên đúng; đứng yên charge/fire, không gây damage trước 100 tick, hướng không đổi sau tick 90, né thành công không có hit Mark/Rage. Bảy physical hit kiểm tra stack/kích nổ và chống thưởng Rage lặp.
3. Trận linked Phase 4 chạy 1000 tick: đứng yên, chạy xa, vòng ngang, dùng khiên/thức ăn, bay, tường che LOS, HP thấp, đổi mục tiêu. Xác nhận di chuyển/đa dạng skill/recovery, Shenron ẩn và không đánh, một modifier gia tốc ổn định.
4. Hai FakePlayer online: Trap tác động thật, không Impale trong cửa sổ thoát, block bằng khiên không cấp Mark/Rage, đổi target hủy cast, disconnect loại target.
5. Shadow Chain ở gia tốc 75% có đủ năm cảnh báo và toàn bộ đòn có thể hụt khi né đúng hướng; Falling Sword giữ điểm cảnh báo và có thể hụt; không nhận Mark/Rage miễn phí.

| Lệnh | Kết quả cuối |
|---|---|
| `gradlew.bat clean compileJava build --console=plain` | PASS; 85 JUnit, không fail/error/skip. |
| `gradlew.bat -I src/test/phase4.gradle test runGameTestServer --console=plain` | PASS; 5 GameTest Phase 4; lượt hồi quy cuối cũng PASS cả 5. |
| `gradlew.bat -I command-tests.init.gradle runGameTestServer --console=plain` | PASS; 4 GameTest lệnh/lifecycle. |
| `gradlew.bat -I src/test/phase1.gradle runGameTestServer --console=plain` | PASS; 2 GameTest. |
| `gradlew.bat -I src/test/phase2.gradle runGameTestServer --console=plain` | PASS; 3 GameTest. |
| `gradlew.bat -I src/test/phase3.gradle runGameTestServer --console=plain` | PASS; 4 GameTest. |
| `gradlew.bat -I src/test/phase5.gradle runGameTestServer --console=plain` | PASS; 1 GameTest. |

Tổng cộng 19 GameTest. Lượt Phase 4 cuối: 567 tick di chuyển, 11 lần bắt đầu đòn, 5 loại skill trong bài AI 1000 tick; các bài executor riêng xác nhận đủ 14 kỹ năng. `git diff --check` không lỗi whitespace. JAR sạch `build/libs/shenronvoid-0.1.0.jar` không chứa lớp GameTest hoặc template test; log được lưu trong `build/phase4-*.log`.

## Giới hạn

Đã kiểm tra bằng unit test và dedicated GameTest server; chưa chạy client tương tác để đánh giá cảm giác chiến đấu, GeckoLib/VFX bằng mắt, độ trễ mạng thật, tải TPS dài hạn, mọi địa hình hẹp hoặc tổ hợp mod ngoài bộ runtime trên. FakePlayer không thay thế kiểm thử multiplayer với nhiều client thật. Bài đủ 14 executor xác nhận cast tiến triển/kết thúc, không chứng minh mọi tình huống damage của từng kỹ năng.
