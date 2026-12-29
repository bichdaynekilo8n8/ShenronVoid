# Lindver Phase IV — sửa player không gây được damage

## Nguyên nhân đã tái hiện

`LindverCombatController.onIncoming` dùng `!LindverTacticalAI.isEnemy(...)` để hủy hit. `isEnemy` là điều kiện chọn mục tiêu/tấn công của AI: nó cố ý loại Creative, Spectator và player không có instance hiện hành trong PlayerList. Dùng nó để xét damage đi vào khiến Creative không thể đánh Lindver, và hit hợp lệ từ fake/mod-player hoặc projectile owner cũng bị loại.

Đã chạy debugger IntelliJ trên mod snapshot riêng, quan sát đúng nhánh hủy tại `LindverCombatController.onIncoming`: `creative=true`, HP **3600**, shield **24000** sau đòn player 100. Không phải hit bị trừ vào khiên: khiên không mất điểm nào. Bộ test trước sửa có 3 ca lỗi: Creative melee, arrow được quy nguồn player không thuộc AI PlayerList, và đánh sau cinematic handoff. Log baseline: `build/phase4-damage-before.log`.

Survival online không bị chặn bởi điều kiện Creative; không suy luận rằng mọi trường hợp Survival đều có cùng nguyên nhân. Bản sửa được kiểm chứng riêng cho Survival/Adventure, các trạng thái khiên và vòng đời Phase IV bên dưới.

## Sửa trực tiếp

- Tách quan hệ đồng minh thành `isCombatAlly`, được dùng chung để không lặp/sai quan hệ owner, Lindver, clone và team.
- Thêm điều kiện nhận hit `canReceiveDamageFrom`: Lindver thật nhận hit từ Creative và nguồn player/mod hợp lệ mà không yêu cầu chúng phải là mục tiêu AI được phép săn.
- `onIncoming` dùng điều kiện nhận hit này. Giữ nguyên điều kiện AI: Lindver **không tấn công Creative/Spectator**; không mở friendly fire vào chủ hoặc đồng minh.
- Giữ chính sách locked-victim riêng của bóng Phase V; không đổi Chiêu 19/21.
- Giữ nguyên miễn thương lúc materialize/chờ owner, miễn thương kỹ năng được thiết kế sẵn, parry, phản damage, damage cap, shield, HP, cooldown, AI, damage gây ra và chuyển phase. Không xóa khiên hoặc sửa độ khó để làm test qua.

**Cơ chế khiên vẫn giữ nguyên:** Phase IV có 24.000 khiên. Hit được nhận sẽ trừ khiên trước; HP không giảm khi khiên còn điểm. Hit phá khiên không tràn sang HP. Sau khi khiên vỡ, HP nhận damage theo interval/cap/giảm thương hiện có. Ví dụ hit test 100: shield 24.000 → 23.900, HP vẫn 3.600.

## Kiểm tra runtime

`-I src/test/phase4-damage.gradle runGameTestServer`: **12/12 PASS**:

1. Creative melee trừ khiên nhưng Creative không trở thành mục tiêu AI.
2. Survival online trừ khiên; owner/HUD dùng đúng shield của Lindver; hit cùng tick bị rate-limit.
3. Projectile được quy nguồn fake/mod-player không bị loại bởi PlayerList của AI.
4. Player gây damage HP khi khiên đã vỡ; cap vẫn hoạt động.
5. Chủ và Spectator không làm mất khiên.
6. Owner unload giữ bảo vệ tạm thời; owner reload khôi phục nhận damage, không reset khiên.
7. Triệu hồi tự nhiên Phase III→IV miễn thương khi materialize và nhận hit ngay sau handoff.
8. Gọi **Player.attack thật** ở Survival, Adventure và Creative đều làm giảm khiên.
9. **Arrow bay thật** va chạm Lindver và làm mất khiên, không bị Shenron vô hình chặn.
10. Player cùng team với owner vẫn không gây friendly fire, kể cả Creative.
11. Hit phá khiên không tràn HP; sau interval hiện có, player gây damage HP bình thường.
12. Đòn player thông thường giết Lindver có HP thấp sẽ phát death receipt, chạy farewell và chuyển đúng owner sang Phase V; encounter thứ hai không bị tác động. Không dùng genericKill để chứng minh đường chết này.

`-I src/test/phase4.gradle runGameTestServer`: **5/5 PASS**, gồm 14 executor, laser/passive, AI encounter độc lập, multiplayer/trap/blocking và warning/dodge.

Một fixture hồi quy laser cũ đo Rage tại tick 162. Debugger xác nhận lúc đó caster đã cast Chiêu 2, Rage **4**, nên assertion “laser miss phải còn 2” đang tính cả lượt mới. Đã chuyển assertion về tick 151–159 của chính channel laser. Giữ nguyên kiểm tra 6 pulse, dodge không damage/mark, hết channel và passive; không sửa gameplay/AI để đáp ứng assertion.

Kiểm tra bổ sung `-I src/test/lindver-ultimate-inheritance.gradle runGameTestServer`: **3/3 PASS**, giữ parity Ultimate/Chiêu 21 sau khi tách predicate liên minh. Tổng **20/20 GameTest runtime PASS**. `compileJava processResources test build --offline`: **PASS, 161 JUnit test, 0 failure/error/skipped**. Không coi kiểm tra server là nghiệm thu hình ảnh/client hoặc xác nhận trực tiếp mọi trạng thái trong save/modpack của người dùng.

## File thuộc lần sửa

- `src/main/java/com/bich/shenron/combat/LindverCombatController.java`
- `src/main/java/com/bich/shenron/combat/LindverTacticalAI.java`
- `src/phase4DamageTest/java/com/bich/shenron/combat/LindverPlayerDamageGameTests.java` (mới)
- `src/test/phase4-damage.gradle` (mới; GameTest và snapshot debugger không đóng gói vào build thường)
- `src/phase4Test/java/com/bich/shenron/combat/Phase4GameTests.java` (cô lập phép đo Rage của lượt laser)
- `docs/LINDVER_PHASE4_PLAYER_DAMAGE_FIX.md`

Log: `build/phase4-damage-after.log`, `build/phase4-regression-damage-fix.log`, `build/phase4-damage-ultimate-regression.log`. Đã gỡ breakpoint/logpoint của agent, giữ nguyên breakpoint người dùng.
