# Phase 2 tactical AI — 2026-11-14

## File sửa trong lần nâng cấp này

Đường dẫn dưới `src/main/java/com/bich/shenron/`:

| File | Thay đổi |
|---|---|
| `entity/ai/ShenronTacticalRules.java` | Controller Phase 2 trong policy hiện có, dùng lại State/timing Phase 1. Trọng số chiến thuật, giới hạn skill, combo A/B/C có deadline/cancel, recovery/reposition và khoảng nghỉ giữa các kỹ năng khống chế. |
| `entity/ai/ShenronCombatMemory.java` | Dùng chung bộ nhớ thói quen qua `observeHabits`; giữ API Phase 1 và giới hạn/decay hiện có. |
| `entity/ai/ShenronPhase2CombatGoal.java` | Nối controller với executor cũ; kiểm tra lại từng bước, Nova chỉ sau Grasp trúng; dự đoán có giới hạn/sai số, điểm ngắm Slash được commit, teleport chọn hướng tiếp cận/thoát hiểm và kiểm tra điểm đến. |
| `entity/ai/ShenronMeleeAttackGoal.java` | Khoảng áp sát/recovery theo chiến thuật; dự đoán và cập nhật đường đi dùng nhịp sẵn có, dùng vị trí nhìn thấy cuối khi mất LOS. |
| `entity/ShenronBossEntity.java` | Snapshot mỗi 5 tick; aim/melee dùng cơ chế Phase 1; heal cần khoảng cách an toàn cả lúc chọn và tác dụng; counter cần chuỗi hit gần đây. Clone có vai trò flank, chung lịch đánh, tối đa hai bản và tuổi thọ 240 tick. Dọn FSM khi đổi target/Phase/chết/unload; lưu cooldown chiến thuật qua NBT. Chặn Curse nối Ultimate khi mục tiêu còn bị khống chế/trong khoảng nghỉ. |
| `entity/ShenronGiantSwordEntity.java` | Chặn lead quá lớn/không hữu hạn riêng Phase 2; giữ nguyên timeline, tốc độ quay, thời điểm khóa hướng, sector và damage. |
| `combat/ShenronPhase1ProjectileSystem.java` | Phase 2 dùng điểm ngắm đã commit; giữ projectile speed/count, collision và damage hiện có. |

Test mới: `src/test/java/com/bich/shenron/entity/ai/Phase2BehaviorTest.java`, `src/phase2Test/java/com/bich/shenron/combat/Phase2GameTests.java`, `src/test/phase2.gradle`, báo cáo này. Các thay đổi Phase 1/5 từ yêu cầu trước được giữ lại.

## Logic chính

- Chỉ bật controller mới khi combat Phase chính xác bằng 2; clone phải thuộc chủ Phase 2. Phase 1/3–5 và đường `ForceSkillTest` giữ nhánh riêng. Không sửa công thức damage, chỉ số sức mạnh, animation JSON hay VFX.
- Chiến thuật được chấm điểm từ khoảng cách/LOS/độ cao/HP/shield/hành vi quan sát và bộ nhớ ngắn hạn. Trọng số skill bổ sung vào bộ chọn hiện có; giảm lặp Slash và lặp chiêu. Không đọc input. Bộ nhớ tối đa 32 mục tiêu, tự giảm ảnh hưởng; không thêm quét toàn thế giới hay pathfinding mỗi tick.
- Dự đoán tối đa 2 tick/1.25 block; Meteor khóa vùng từ lúc cast, từng Laser có vị trí warning cố định. Sword giữ khóa hướng gốc ở tick 180, impact 199; có thể đánh hụt. Đòn melee dùng tầm thật và cone/hướng commit của Phase 1.
- A: Meteor quan sát phản ứng → Grasp khi hợp lệ → Nova chỉ khi Grasp gây hit lên đúng mục tiêu và Nova còn đủ tầm/LOS/cooldown. B: Clones → Teleport hợp lệ → Slash khi đủ tầm/góc. C: Lasers → Sword chỉ khi có cơ hội; đổi điều kiện thì chọn phương án khác hoặc hủy. Mỗi bước đều có recovery/reposition, không kích hoạt cast kế tiếp ngay trong tick kết thúc cast cũ.
- Heal xét HP ≤75%, thiếu đủ lượng heal gốc và khoảng cách ≥8 block; áp sát trong thời gian thi triển làm heal không tác dụng. Teleport có thể tạo khoảng cách khi thấp HP. Counter giữ ngưỡng ba hit/50 tick và cooldown gốc; yêu cầu quá hạn không dùng lại sau một hit mới.
- Grasp/Curse cách nhau ít nhất 160 tick từ lúc bắt đầu cast; Sword/Ultimate cũng kiểm tra trạng thái khống chế. Clone giữ moveset cũ, không được cấp thêm skill khống chế; các lượt clone cách nhau ≥32 tick và không bắt đầu khi chủ đang Grasp/Nova/Curse/Sword/Ultimate. Clone hết hạn giải phóng slot hiện có.
- `/sv skill <id>` tiếp tục dùng đường ép cast trực tiếp, bỏ qua quyết định chiến thuật/cooldown AI; các kiểm tra an toàn kỹ thuật hiện có vẫn giữ.

## Build/test cuối

Java 21.0.12.1, Minecraft 1.21.1, NeoForge 21.1.264, GeckoLib 4.8.4. Fixture server dùng AttributeFix/Bookshelf/Prickle có sẵn trong `run/mods`; không thêm dependency production.

| Lệnh | Kết quả |
|---|---|
| `gradlew.bat clean compileJava build --console=plain` | PASS; 69 JUnit, 0 fail/error/skip. |
| `gradlew.bat -I src/test/phase2.gradle test runGameTestServer --console=plain` | PASS; 3 GameTest Phase 2 và unit test. |
| `gradlew.bat -I src/test/phase1.gradle runGameTestServer --console=plain` | PASS; 2 GameTest hồi quy Phase 1. |
| `gradlew.bat -I command-tests.init.gradle runGameTestServer --console=plain` | PASS; 4 GameTest lệnh/lifecycle. |
| `gradlew.bat -I src/test/phase5.gradle runGameTestServer --console=plain` | PASS; 1 GameTest Rage/Reality Inversion. |

Marker Phase 2 cuối: `PHASE2_AI_PASS moves=477 castTicks=529 hops=2`, tám loại skill khác nhau và đủ sáu trạng thái FSM trong 900 tick. Có standing/close pressure/ranged/strafe/đổi hướng/độ cao/shield/ăn hồi phục/tường chắn LOS/HP thấp/đổi attacker/reload. Counter, nhánh chọn trọng số, A/B/C, timeout, recovery, tầm/góc/LOS, cooldown qua target loss/reload và snapshot giữa hai nhịp scheduler được kiểm tra thêm bằng unit test.

Probe executor xác nhận Grasp trúng cho phép kế hoạch Nova có delay; Grasp hụt không nối Nova; heal không tác dụng khi bị áp sát; né sau hướng Sword đã khóa không mất HP; Laser không bám sau warning; Meteor không đổi vị trí sau activation; lead vẫn hữu hạn khi vận tốc đầu vào rất lớn. Clone có hai role khác nhau, không cùng nhận lượt đánh, hết hạn và trả slot. Test multiplayer dùng hai FakePlayer đăng ký trong server: đổi target hợp lệ ngắt cast cũ, logout bị loại, ba hit mới tạo counter và chuyển Phase dọn ý định.

Đã sửa lỗi thời điểm cập nhật strategy được GameTest phát hiện: scheduler có thể bắt đầu cast giữa hai snapshot; strategy nay cập nhật cùng context, độc lập với deadline của state. Lần chạy cuối tất cả test PASS. JAR phát hành được build sạch sau các fixture tùy chọn; log lưu tại `build/phase2-*.log`.

## Phần chưa xác minh trực tiếp

Chưa quan sát model/animation/VFX trên client thật, multiplayer có latency, chơi thủ công toàn bộ Phase 3–4, mọi địa hình hẹp/mod bên ngoài, hoặc benchmark TPS nhiều boss. Test server tăng tốc xác nhận logic và không crash trong các kịch bản trên; không phải bằng chứng về TPS thực tế hay chất lượng hình ảnh GeckoLib. Compiler còn thông báo deprecated API có sẵn; không có lỗi build/test còn tồn tại trong các lần chạy cuối.
