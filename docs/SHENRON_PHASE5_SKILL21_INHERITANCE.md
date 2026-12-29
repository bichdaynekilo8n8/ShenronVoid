# Chiêu 21 Phase V kế thừa Ultimate Lindver

Chiêu 21 là `LINDVER_SHADOW_ULTIMATE`, tương ứng Ultimate số 14 của Lindver. Nó vẫn triệu hồi đúng một Lindver bóng, thi triển một lần rồi biến mất. Không đổi thành kỹ năng 5/6 hay thêm một hệ thống laser riêng.

## Thay đổi

Trước đây `Beam.fixedAim` khóa hướng bóng ngay khi sinh và bỏ qua Rage/Death Mark khi laser trúng. Bản mới dùng chung toàn bộ channel native với Lindver thật:

| Thành phần | Hành vi kế thừa |
|---|---|
| Xuất hiện | Chọn vị trí an toàn như trước, quay về mục tiêu trước khi mở channel |
| Charge | 100 tick; cập nhật hướng với giới hạn quay native, khóa hướng ở tick 90 |
| Fire | 60 tick, giữ hướng đã khóa; pulse tại tuổi 100/110/120/130/140/150 |
| Damage | Dùng nguyên công thức Void, kiểm tra thể tích beam, tường, chunk và absorption của Lindver |
| Rage | Bóng nhận sẵn 100 Rage riêng để chấp nhận một lần triệu hồi; engine tiêu thụ 100, thưởng +2 khi cast và +8 một lần khi trúng |
| Death Mark | Mỗi pulse trúng hợp lệ gọi đúng passive gốc; không có bản damage/mark mô phỏng riêng |
| Recovery | Ghi cooldown native lên chính bóng; hết channel thì dọn laser và bóng bằng lifecycle có sẵn |
| Animation/VFX | Dùng cùng LindverEntity, controller Ultimate, LindverGeoModel, renderer và dữ liệu laser đồng bộ; không tạo thêm entity laser |
| Temporal | Renderer dùng TemporalEntityTime giống server để không tắt visual sớm khi đồng hồ entity bị làm chậm |

Ngoại lệ hợp lý cho kỹ năng triệu hồi được giữ: Shenron trả điều kiện/cooldown Chiêu 21 của riêng mình, không cần tích Rage của Lindver thật; bóng sở hữu Rage đã nạp và chỉ được cast một lần. Không chia sẻ hoặc rút Rage/cooldown từ Lindver thật. Không tự bật AI thường, đuổi mục tiêu, cast chiêu khác, hoặc đánh đồng minh. Lease Chiêu 19 vẫn độc lập.

## Kiểm chứng

- `compileJava processResources test build --offline`: **PASS, 161 JUnit test**.
- `-I src/test/lindver-ultimate-inheritance.gradle runGameTestServer`: **3/3 PASS** trên NeoForge thực tế.
- So sánh native và bóng trong hai arena: không damage trong windup; mỗi pulse 9.999 với target 10.000 Max HP; tổng 59.994 sau 6 pulse; Rage cùng về 2 sau cast và 10 sau hit; 6 stack Death Mark; cùng deadline cooldown. Dùng target bất tử của bộ test để đo đủ 6 pulse mà không thay damage.
- Đổi vị trí mục tiêu trong charge: bóng đổi hướng, giữ hướng từ tick 90 và không retarget khi fire; caster không dịch chuyển.
- Stun dọn channel/bóng và không gây damage sớm; có thể cấp lease mới; xóa owner dọn bóng mới; cleanup không xóa lease Chiêu 19.
- Log: `build/lindver-ultimate-inheritance-run.log`.

Chưa nghiệm thu hình ảnh trong client hoặc multiplayer thật. Không dùng kết quả GameTest server để khẳng định đã xem animation/VFX. Harness Python cũ `ultimate_laser_harness.py` không chạy trong lần này; nó còn kỳ vọng chính sách cũ “fixed initial aim / no shadow Rage consumed”, không phải bằng chứng cho hợp đồng kế thừa mới. Bộ GameTest mới kiểm tra trực tiếp mã thật.

## File sửa/thêm trong lần này

- `src/main/java/com/bich/shenron/combat/LindverUltimateLaserSystem.java`
- `src/main/java/com/bich/shenron/combat/LindverRageSystem.java`
- `src/main/java/com/bich/shenron/combat/ShenronPhase5LindverUltimateShadow.java`
- `src/main/java/com/bich/shenron/client/renderer/LindverUltimateLaserRenderer.java`
- `src/ultimateInheritanceTest/java/com/bich/shenron/combat/LindverUltimateInheritanceGameTests.java`
- `src/test/lindver-ultimate-inheritance.gradle`
- `docs/SHENRON_PHASE5_SKILL21_INHERITANCE.md`
