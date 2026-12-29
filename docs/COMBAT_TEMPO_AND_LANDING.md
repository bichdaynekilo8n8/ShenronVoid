# Combat tempo, grounded death and melee — 2026-11-17

Đợt này mở rộng phạm vi sang nhịp combat theo yêu cầu mới; giữ damage, HP, thời lượng charge/cinematic và luật giới hạn kênh đang hoạt động.

- **Kết liễu trên không:** bật landing trước charge, hủy AI/skill/flight lock, rơi có gia tốc và va chạm. Bù đúng một bước di chuyển khi vanilla `NoAI` không di chuyển theo chiều dọc. Chỉ collision block dưới chân mới được coi là sàn; không coi đầu người chơi là mặt đất. Sàn slab/cave dùng collision thật; bỏ teleport theo heightmap và timeout tự biến mất trên không. Grounded death đi thẳng vào charge như cũ. Nếu rơi xuống dưới đáy world thật sự không có sàn, vẫn có fallback để không lưu một xác bất tử vô hạn.
- **XP:** bắt đầu ở death tick **400**, đúng lúc model/cinematic kết thúc, thay cho 440. Giữ tổng **10.000.000 XP**, 800 orb/50 đợt. Kết thúc backend ở 502 thay cho 542; theo dõi orb đã trả để reload không nhân XP. NBT timeline version 3 chuyển clock version 2 bớt 40 tick sau đoạn cinematic, giữ nguyên số XP đã trả.
- **Phase 1–5:** follow-up 2 → 1 tick, quan sát 3–4 → 2 tick; recovery/reposition ngắn hơn. P1 Pulse/Strike/Teleport: 54/39/96 → 32/22/64 tick. P2/3/5 hệ số cooldown kỹ năng .60 → .32, sàn 20 → 6 tick. P4/Lindver dùng cùng .32, sàn 12 thay cho 30. Không đổi telegraph, cast duration, range, resource cost hay damage; vẫn chọn theo LOS, khoảng cách, kết quả đòn trước và lịch sử đa dạng chiêu.
- **Final Rage:** cooldown kỹ năng/global bằng 0, kể cả timer cũ sau reload và ghi timer mới. Giữ giới hạn một cast/channel, summon cap, control grace và kiểm tra đủ thời gian hoàn thành trước hết Rage. Ultimate được tăng trọng số; không loại hết connector/counter để buộc lặp một Ultimate. Playback x3 và duration 900 world tick giữ nguyên.
- **Đánh thường:** `animation.shenron.attack` giữ ID và 0,8s. Contact ở clip 0,20s + entry blend 2 tick = server hit tick 6. Khuỷu gập về phía trước theo bind pose, chân cố định, torso dẫn lực, offhand giữ guard, hồi phục hoàn tất trước đòn kế tiếp. Các joint không chuyển động có track tĩnh để không nhận pose dư từ skill trước.

## Kiểm thử

- `gradlew.bat test --offline`: 158 test PASS. Các test timing được cập nhật tại biên follow-up/cooldown mới; vẫn kiểm tra cancel, target loss, reload, control/range gates.
- `gradlew.bat -I src/test/death.gradle runGameTestServer --offline`: 3 GameTest server thật. Kiểm tra Phase 1/2/3/5 rơi xuống sàn full/slab, độ cao đến 240 block, reload giữa lúc rơi; Charge 200t rồi cinematic 400t; XP bắt đầu tại tick 400, đủ tổng sau reload; Rage bỏ cooldown cũ/mới nhưng skill ID sai vẫn bị từ chối.
- `node src/test/node/basic-melee.cjs`: PASS contact tick, 1.284 arm/torso SAT checks, foot planting, hinge direction, start/end continuity.
- `node src/test/node/animation-rework.cjs`: PASS toàn bộ 99 clip, 18.484 key/subframe samples, 2.710.889 finite global transforms; 93 ánh xạ clip giữ nguyên so với HEAD (ngoài thay đổi chuyển động đã được phép).
- Debugger IDE đã thử nhưng configuration không nạp fixture (`No test functions were given`); dùng dedicated GameTest qua Gradle để xác minh runtime. Không thay breakpoint của người dùng, đã dọn logpoint do agent tạo.

Chưa quan sát animation bằng client Minecraft hoặc đo TPS trong trận multiplayer dài. SAT chỉ bao phủ tay/thân của các đoạn được test, không bảo đảm mọi mesh ở mọi transition đều không xuyên nhau. Void không có block sàn là trường hợp vật lý không thể chạm đất; fallback dưới đáy world được giữ có chủ đích.

## File chính

### Sửa tiếp pose tay theo ảnh người chơi

Lượt sửa melee trước còn sót hai clip nối chuỗi `abyss_strike`/`void_pulse` và idle/walk/hover/fly dùng hướng gập khuỷu ngược với clip `attack` đã sửa. Đã re-author upper body Strike/Pulse (shoulder–arm–elbow–forearm–wrist–hand), dùng track tĩnh cho các correction joint để không nhận pose dư; đổi hướng gập ở bốn clip locomotion theo hinge đã kiểm tra trên rig. Đồng bộ endpoint Phase 5 JSON/bảng Java với hover mới. Không đổi timing, ID, damage hay AI trong lượt này.

`basic-melee.cjs` kiểm tra thêm hinge và va chạm tay/cẳng tay–thân cho cả chuỗi. Bake 99 clip, 158 regression và asset/FK Phase 2–4 đều PASS. Chưa xác nhận hình hiển thị qua client Minecraft đang chạy; ảnh tĩnh không xác định chắc chắn clip tại thời điểm chụp.

`ShenronBossEntity.java` (landing, XP, Rage cooldown), `ShenronPhase2CombatGoal.java` (tempo/selection), `ShenronPhase1TacticalRules.java`, `ShenronTacticalRules.java`, `ShenronMeleeAttackGoal.java`, `LindverCombatController.java`, `LindverSkillSelectionRules.java`; JSON Shenron, `tools/rework_animation.cjs`; GameTest/behavior/animation regression liên quan. Các thay đổi có sẵn trong workspace và đợt animation trước được giữ nguyên.
