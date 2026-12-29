# Lindver animation import — chưa hoàn thành toàn bộ

## Phạm vi và nguồn

Đã sửa repository trực tiếp. Nguồn đọc là thư mục `Ender_Dragon/Ender_Dragon` người dùng gắn, không tìm thấy file ZIP gốc ở thư mục Desktop. Có đủ 9 JSON, 342 mục, 332 tên duy nhất. ID dùng nhóm file cộng tên gốc mã hóa UTF-8 hex, nên tên trùng giữa các file không ghi đè nhau.

9 JSON animation, 3 rig, 2 controller và ysm.json được lưu gzip nguyên byte trong `tools/lindver-source/`; manifest chứa SHA-256. Không thêm dependency YSM. Không sửa geometry, texture, kích thước, damage, cooldown, hitbox, AI, Rage hoặc Death Mark.

## Kết quả kiểm kê

| Mức xử lý | Số lượng | Ý nghĩa |
|---|---:|---|
| converted | 61 | Các track tương thích được xuất đủ ở mức dữ liệu; chưa chứng nhận hình ảnh |
| partial | 170 | Xuất phần track tương thích; bone, expression hoặc event không hỗ trợ được ghi riêng |
| blocked | 111 | Không có track dùng được trên rig Lindver; không tạo clip rỗng để giả là đã chuyển |
| Tổng | 342 | Bao gồm 10 lần trùng tên giữa file |

**Chưa có animation nào được nghiệm thu trực quan trong client. Không được hiểu 61 là 61 animation đã được chứng minh chuyển động tự nhiên.**

Danh sách từng ID, tên nguồn, file, nhóm, track lỗi, biểu thức, bone thiếu và timeline gốc: [lindver-import-status.json](lindver-import-status.json). Bản registry đóng gói: `assets/shenronvoid/lindver/animation-catalog.json`. Có 231 clip có track trong `animations/entity/lindver_import.animation.json`. Các clip phụ thuộc súng, ngựa, Carry On, Parkour, rig tay riêng và projectile không tự động được đưa vào AI chiến đấu.

## Tích hợp hiện tại

Đã thay keyframe của 46 alias gameplay bằng adapter từ nguồn. Giữ alias hiện có để toàn bộ reference của Lindver và Shade tiếp tục phân giải. Không tạo hệ thống damage hoặc AI song song. Bảng đủ 57 pose: [LINDVER_GAMEPLAY_MAPPING.md](LINDVER_GAMEPLAY_MAPPING.md). Mapping máy đọc được nằm trong `assets/shenronvoid/lindver/gameplay-animation-mapping.json`.

Các bind pivot và bind rotation chung giữa hai rig được kiểm tra bằng assert. Ngoại lệ hierarchy duy nhất là 11 khớp Tail_Dynamics có sẵn. Các track YSM không hiểu không được thực thi hoặc thay bằng số 0 mà không báo: chúng được liệt kê trong unsupportedTracks. Model hiện có vẫn xử lý nhìn, đuôi động và hướng laser.

Adapter gameplay dùng thời lượng trước thay đổi; chặn timestamp không vượt thời lượng; root ngang bằng 0, root dọc giới hạn một model unit. Góc root/head/tail được giới hạn, scale cơ thể giữ 1. Góc Euler được unwrap để tránh nhảy tương đương 360 độ; các loop được hiệu chỉnh drift và đóng endpoint. Các thao tác này là chỉnh số học bảo thủ, **chưa thay thế việc xem chuyển động và chỉnh pose theo hình thể**. Nguồn nguyên byte vẫn được giữ để phục hồi easing/timeline/scale ban đầu. Chỉ bỏ các keyframe tuyến tính thừa với sai số không quá 1e-7 trong catalog; không giảm các đoạn Catmull-Rom hay pre/post.

Gộp bốn controller trigger toàn thân vào `lindver_action`; server vẫn gửi trigger. Controller cho phép callback ngắt trigger khi chết, materialize, Ultimate hoặc pose kỹ năng có ưu tiên. Skill controller có thứ tự Ultimate > late > mid > early. Cánh bay vẫn dùng controller có sẵn. Không thêm bộ đếm gameplay phía client.

Ultimate vẫn charge 100 tick, fire theo phase server 60 tick. Pose bắn là loop. Chưa có recovery mới được nghiệm thu. Các nguồn giữ/bắn cung chỉ có bone kiếm hiệu ứng đã bị bỏ khỏi Lindver, nên adapter hiện dùng stance kiếm thay thế; chưa xác nhận thích hợp về hình ảnh cho laser.

Death Mark là passive đi cùng hit đã xác nhận; Rage là tài nguyên server có aura particle. Chưa thêm trigger nguyền rủa, kích hoạt Death Mark hay các biến thể cuồng nộ độc lập, để tránh chiếm pose và làm sai nhịp hit hiện có.

## Kiểm thử

- Java: Temurin 21.0.12.1; GeckoLib 4.8.4, NeoForge 21.1.264 theo dependency hiện tại.
- `node src/test/node/lindver-import.cjs`: PASS kiểm kê 342/332, hash nguồn, bone, finite scalar, thời lượng, timestamp, root ngang, reference Java, 11 clip giữ nguyên, không có bước Euler liền kề >180 độ và không có loop seam >0.05 theo audit hiện có.
- `gradlew --gradle-user-home C:\Users\ASUS\.gradle build --offline --console=plain`: PASS; 159 JUnit test. Test mới dùng parser GeckoLib thực tế cho 231 clip import và 57 clip gameplay, kiểm tra không bị loader bỏ qua.
- Lần bake toàn catalog trong một bài test ban đầu bị **OutOfMemoryError** với heap worker mặc định. Test parser được đổi sang từng clip và dùng cache interning giống loader production. **Mức dùng bộ nhớ khi client tải đồng thời tất cả clip chưa được xác nhận.**
- Runtime `-I src/test/cinematic.gradle runGameTestServer`: **23/24 PASS**; `finalragereload25_50_75neverownscinematicpose` timeout ở 500 tick. Chưa xác định nguyên nhân và chưa có so sánh baseline để kết luận lỗi có sẵn. Không sửa hệ thống Final Rage ngoài phạm vi. Log: `build/cinematic-gametest/logs/latest.log`.
- Test snapshot cũ `phase4-invocation-assets.cjs`: chưa PASS. Sau khi sửa timestamp vượt thời lượng, đã dừng khi kiểm tra yêu cầu các clip khác phải giống HEAD; yêu cầu đó xung đột với thay animation gameplay. Chưa thay kiểm tra snapshot này bằng bộ assertion mới.
- Chưa kiểm tra client rendering, foot planting, xuyên cơ thể, multiplayer late tracking, liên kết visual hit chính xác từng skill hoặc Phase IV→V bằng hình ảnh. GameTestServer không chứng minh các phần này.

## Phần còn thiếu cụ thể

1. 170 mục partial và 111 mục blocked: xem từng mục trong JSON kiểm kê; gồm bone biểu cảm/ghế/kiếm hiệu ứng không tồn tại, biến YSM, timeline, rig tay và projectile riêng. Chưa retarget đầy đủ chúng.
2. 11 clip vẫn dùng bản hiện tại: `wing_parry`, `wings_takeoff`, `wings_climb`, `wings_hover`, `wings_cruise`, `wings_dive`, `wings_brake`, `wings_land`, `wings_glide`, `phase4_farewell`, `phase4_materialize`. Procedural farewell vẫn còn vì đang đồng bộ theo cinematic hiện có.
3. Chưa có bộ preview/command phát từng ID catalog trên model; catalog truy xuất bằng tài nguyên và test parser. Những clip ở catalog chưa mặc nhiên phát được qua animation resource gameplay của Lindver.
4. Chưa triển khai Turn/Chase/Dodge/Counter độc lập theo trạng thái; Chase dùng locomotion đang có. Combo dùng alias strike hiện tại, chưa chọn nhiều biến thể theo khoảng cách. Blend action vẫn 0 tick để không tự dịch thời điểm hit; chưa có blend in/out mới cho từng action.
5. Chưa xác nhận contact frame, windup/recovery và pose chuyển giữa mọi cặp skill. Việc giữ clip length không đủ chứng minh đồng bộ visual với damage. Các pose mới có thể cần chỉnh tiếp sau khi xem trong client.
6. Còn lỗi runtime test và rủi ro bộ nhớ nêu trên. Chưa thể tuyên bố thay thế hoàn toàn hoặc không phá gameplay.

## File của lần thay đổi này

- `src/main/java/com/bich/shenron/entity/LindverEntity.java`
- `src/main/resources/assets/shenronvoid/animations/entity/lindver.animation.json`
- `src/main/resources/assets/shenronvoid/animations/entity/lindver_import.animation.json`
- `src/main/resources/assets/shenronvoid/lindver/animation-catalog.json`
- `src/main/resources/assets/shenronvoid/lindver/gameplay-animation-mapping.json`
- `tools/import_lindver_animations.cjs`, `tools/retarget_lindver_gameplay.cjs`, `tools/lindver-source/**`
- `src/test/java/com/bich/shenron/combat/LindverImportedAnimationTest.java`
- `src/test/node/lindver-import.cjs`
- `docs/LINDVER_ANIMATION_REPORT.md`, `docs/LINDVER_GAMEPLAY_MAPPING.md`, `docs/lindver-import-status.json`

Các thay đổi chưa commit khác đã có trước phiên này; không tính chúng là kết quả của lần import.

Tái tạo: `node tools/retarget_lindver_gameplay.cjs`, sau đó chạy Node test và Gradle build. Không chạy lại `--capture` trên tài nguyên đã chuyển để tránh thay baseline timing/source snapshot.
