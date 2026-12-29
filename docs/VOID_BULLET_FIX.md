# Void Pulse và Abyss Strike

## Nguyên nhân

- `ShenronBossEntity.tickBasicCombat()` đưa đòn finisher qua hàm sát thương trực tiếp trước khi xét loại đòn. `VOID_PULSE` và `ABYSS_STRIKE` vì thế bỏ qua bước phóng. Ở ngoài 5,5 block, nhánh đó kết thúc mà không tạo đạn hay gây sát thương.
- `VoidBulletRenderer` nhân ma trận hướng camera lên mesh đã dùng tọa độ tương đối với camera. Minecraft cũng áp dụng ma trận đó trong bước `AFTER_PARTICLES`. Gói tin tới client và sát thương xảy ra, nhưng mesh nằm ngoài vị trí cần vẽ.
- Force-test mặc định chuẩn bị Shenron ở Phase 5. Kết quả chạy lệnh trước đây không xác minh được bộ chiêu của phase đang đứng.

## Thay đổi

- `ShenronBossEntity.java` dùng cùng bước phóng cho đòn thường và finisher. Nếu không thể phóng, Shenron hủy phần animation còn lại và giải phóng khóa combo.
- `ShenronPhase1ProjectileSystem.java` tính điểm phóng từ ngực của hai rig, theo scale và hướng của phát đạn. Tầm dịch ra trước được rút ngắn khi có mục tiêu chắn sát người. Bộ mô phỏng server xử lý trúng mục tiêu, vật cản, ranh giới đấu trường, đổi phase và hết tuổi đạn. Void Bullet giữ tốc độ **1,65 block/tick**, bán kính va chạm **0,40 block**, hướng cố định sau khi phóng và sát thương phép **4 + 2% máu tối đa của mục tiêu**.
- `VoidBulletRenderer.java` vẽ thân đạn, lõi, đuôi và hiệu ứng va chạm từ những đoạn đường bay server đã xác nhận. Renderer nội suy trong từng đoạn, cull theo frustum và bỏ lượt vẽ shadow. Khi thiếu texture vỏ, renderer dùng vật liệu tím với texture trắng thay cho vỏ thường.
- `AirSlashBarrageRenderer.java` điền đủ UV, lightmap và normal cho hai đường ghi đỉnh. Thiếu các trường này có thể làm client Vanilla thoát khi Air Slash chạy trong cùng trận đánh.
- `ForceSkillTest.java` giữ phase hiện tại cho `/sv skill shenron void_pulse [boss]`. Lệnh dùng được ở Phase 1, 2, 3 và 5.

## Chạy lại kiểm thử

```powershell
.\gradlew.bat --offline build
.\gradlew.bat --offline -I src/test/phase1.gradle runGameTestServer
.\gradlew.bat --offline -I src/test/void-bullet-client.gradle -PvoidBulletBackend=vanilla runClient
```

Client smoke test dùng bản sao thế giới **VoidBulletProbe** trong `build/void-bullet-client/<backend>/saves/`. Đặt các mod runtime của dự án trong thư mục `mods` của cấu hình thử nghiệm. Với `iris-off`, thêm Iris và Sodium rồi tắt shader. Với `bsl` hoặc `complementary`, thêm gói shader tương ứng vào `shaderpacks` và bật trong cấu hình Iris. Dùng bản sao thế giới vì fixture sẽ dựng sân thử nghiệm và di chuyển camera.

Fixture tự chạy một phát Void Pulse ở mỗi phase rồi lưu ảnh bay và va chạm vào `build/void-bullet-client/<backend>/captures/`. Nó đọc lại pixel từ framebuffer để phân biệt mesh thực sự hiển thị với trường hợp chỉ nhận gói tin. Build thường chỉ đóng gói mã và tài nguyên của mod.

## Kết quả kiểm chứng

| Kiểm tra | Kết quả |
| --- | --- |
| Build offline và JUnit | 211/211 đạt |
| GameTest Phase 1 | 9/9 đạt. Bao gồm 16 tổ hợp phase, loại đòn và finisher, sát thương khi va chạm, tắc nòng, đổi hướng để né và hai người xem nhận cùng các đoạn đạn trong Temporal Dominion. |
| GameTest Phase 2 | 6/6 đạt |
| GameTest Phase 3 | 9/11 đạt. `chokeholdsafety` và `areacurseusesexistingboundsandtiming` thất bại. |
| GameTest Phase 5 | 8/9 đạt. `allthirtyfiveexecutors` dừng ở mục `throat_grab`. |
| Client Vanilla, Iris/Sodium tắt shader, BSL 10.1.5 và Complementary Unbound r5.8.1 | 32/32 ảnh có pixel hiệu ứng tại vùng đường bay hoặc va chạm. |
| Ranh giới đấu trường Unknown Realm | Phép thử trong integrated server xác nhận đạn kết thúc ở biên và mục tiêu ngoài biên giữ nguyên máu. |

JAR đã build nằm ở `build/libs/shenronvoid-0.1.0.jar`. Log kiểm thử chính nằm ở `build/void-bullet-phase1-verified.log`, `build/void-bullet-regression-phase-{2,3,5}.log` và `build/void-bullet-client/`.
