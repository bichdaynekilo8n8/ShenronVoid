# Phase 1 AI — 2026-11-14

Thay đổi chỉ áp dụng khi `isPhase1()`. Giữ công thức damage, animation JSON, VFX, projectile speed/count, shield và hệ thống force-test hiện có.

## File sửa trong lần nâng cấp này

Đường dẫn dưới `src/main/java/com/bich/shenron/`:

| File | Nội dung |
|---|---|
| `entity/ai/ShenronPhase1TacticalRules.java` | Mở rộng policy hiện có thành FSM theo từng boss; trọng số ngữ cảnh, giới hạn 1–2 đòn mỗi lượt, recovery, ba combo có deadline, cooldown và các ngưỡng tập trung. |
| `entity/ai/ShenronCombatMemory.java` | Thêm bộ nhớ hướng né/retreat/heal/đứng yên theo UUID, dùng chung giới hạn 32 mục tiêu, sample và decay; giữ API profile cũ cho các Phase khác. |
| `entity/ai/ShenronMeleeAttackGoal.java` | Khoảng áp sát vào tầm melee thật, strafe ngắn và reposition riêng; giới hạn dự đoán; dùng vị trí nhìn thấy cuối khi mất LOS. |
| `entity/ai/ShenronPhase2CombatGoal.java` | Nhánh Phase 1 dùng ý định teleport từ FSM, giữ ba hop/VFX/damage cũ; chọn escape/chase/sight, kiểm tra collision/fluid/floor/border và LOS ở điểm đến. Các nhánh Phase 2–5 giữ hành vi cũ. |
| `entity/ShenronBossEntity.java` | Nối FSM với animation/impact/targeting; hướng nhìn combat độc lập với yaw waypoint, giới hạn quay mỗi tick; khóa hướng 3 tick trước impact, cone Slash phía trước trong tầm vanilla, heal cần khoảng an toàn. Dọn trạng thái khi mất/đổi target, ngắt đòn, Awakening và unload; lưu cooldown qua NBT. |
| `combat/ShenronPhase1ProjectileSystem.java` | Chỉ Phase 1 dùng điểm ngắm đã commit; các Phase khác tiếp tục cách ngắm cũ. |

Test thêm/sửa: `src/test/java/com/bich/shenron/entity/ai/Phase1BehaviorTest.java`, `src/test/java/com/bich/shenron/entity/ai/Phase123TacticalPolicyTest.java`, `src/phase1Test/java/com/bich/shenron/combat/Phase1GameTests.java`, `src/test/phase1.gradle` và báo cáo này. Giữ các thay đổi Phase 5 từ yêu cầu trước.

## Logic chính

- FSM `IDLE → APPROACH → OBSERVE → ATTACK → RECOVERY → REPOSITION`; snapshot mỗi 5 entity tick, navigation giữ nhịp cập nhật có sẵn. Không thêm vòng quét entity/pathfinding mỗi tick.
- Slash là đòn ưu tiên khi vào hitbox melee thực tế, nhìn thấy và đã quay hợp lý. Hướng commit trước impact; không đổi sang nạn nhân mới hoặc bẻ hướng sau commit. Range vanilla không tăng; phần kiểm tra phía trước được thu hẹp cho Phase 1.
- Strike ưu tiên shield, retreat và né lặp lại; Pulse ưu tiên tầm trung, giữ khoảng cách, dùng đồ hồi phục và đứng yên. Điểm ngắm dự đoán tối đa 2 tick/1.25 block, không homing sau khi phóng.
- Heal xét khi HP ≤65%, đủ thiếu HP và sẵn cooldown, yêu cầu khoảng cách ≥8 block lúc chọn và lúc tác dụng. Nếu đang bị áp sát, có thể escape bằng teleport rồi heal; mục tiêu áp sát lại sẽ làm heal không có tác dụng. Cooldown gốc 140 tick vẫn giữ; ngắt cast không cho spam lại ngay.
- Combo chase/defense/survival chỉ tiếp tục khi đúng UUID, còn deadline và đáp ứng tầm/LOS/cooldown. Né khỏi hướng/range sẽ có reposition; hết cơ hội không cưỡng ép Slash.
- Lệnh `/sv skill` vẫn dùng đường `ForceSkillTest` trực tiếp, không đi qua bộ chọn chiến thuật/cooldown của FSM. Immunity stun vốn có của Shenron được giữ nguyên.

## Kết quả kiểm thử

Java 21.0.12.1, NeoForge 21.1.264, Minecraft 1.21.1, GeckoLib 4.8.4. Fixture GameTest dùng AttributeFix/Bookshelf/Prickle có sẵn trong `run/mods`, được copy vào world test riêng; không thêm dependency production.

| Lệnh | Kết quả |
|---|---|
| `gradlew.bat clean compileJava build --console=plain` | PASS; 58 JUnit, 0 fail/error/skip. |
| `gradlew.bat -I src/test/phase1.gradle runGameTestServer --console=plain` | PASS; 2 GameTest tích hợp. |
| `gradlew.bat -I command-tests.init.gradle runGameTestServer --console=plain` | PASS; 4 GameTest lệnh/lifecycle có sẵn. |
| `gradlew.bat -I src/test/phase5.gradle runGameTestServer --console=plain` | PASS; hồi quy Rage/Skill 36. |

Marker lần Phase 1 cuối: `PHASE1_PASS moves=410 castTicks=231 slashTicks=45 heals=1 teleportHops=4 states=[IDLE, APPROACH, OBSERVE, ATTACK, RECOVERY, REPOSITION]`.

Marker multiplayer mô phỏng: `PHASE1_MULTIPLAYER_PASS online=2 targetSwap=true disconnect=true`.

Marker hồi quy Phase 5: `PHASE5_PASS ticks=400 moved=288 ordinaryCastTicks=397`.

GameTest xác nhận Slash trúng ở 8 hướng, không gây damage trước impact, không trúng khi né sau lưng/né ngang/ra ngoài tầm sau commit. Bài thử AI có mục tiêu đứng yên, áp sát, chạy trốn, strafe và đổi hướng, dùng shield/đồ ăn, tường obsidian che LOS, HP thấp, đổi mục tiêu, NBT load, chuyển Phase bằng damage hợp lệ và `/sv skill 1`. Có assertion vị trí đến teleport không collision/liquid và heal chỉ tác dụng ở khoảng cách an toàn. Dummy kịch bản dùng cơ chế immortal có sẵn để skill theo phần trăm HP không giết nó trước các bước tiếp theo; các probe xác minh damage Slash dùng nạn nhân thường. Unit test bổ sung combo timeout/cancel, turn budget, cooldown qua load/mất target, snapshot ngoài tầm/không hợp lệ và memory decay/capacity.

Các lỗi thiết lập fixture trong quá trình kiểm tra đã sửa; lần chạy cuối PASS. Log được lưu dưới `build/phase1-*.log`. Fixture tùy chọn không nằm trong JAR phát hành.

## Chưa xác minh trực tiếp

Chưa quan sát model/animation trên client thật, multiplayer qua mạng với latency, benchmark TPS nhiều boss, hoặc mọi địa hình/mod bên ngoài. Multiplayer ở đây dùng hai FakePlayer đăng ký trong server. GameTest chạy tick tăng tốc, không phải benchmark thời gian thực. Các nhánh Phase 2–5 được giữ sau guard Phase 1; hồi quy hiện có đã PASS, chưa chơi thủ công toàn bộ các Phase.
