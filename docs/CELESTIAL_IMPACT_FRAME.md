# Skill 33 — Cinematic Impact Frame

## Phạm vi

Chỉ bổ sung lớp cinematic client. Giữ nguyên gameplay, damage, phá block,
thời gian, model, texture, animation, âm thanh, particle và renderer chiêu 33.
Không ghi đè những chỉnh sửa có sẵn trong workspace.

`CelestialAnnihilation.tick()` gọi `impact()` tại impact có thẩm quyền phía server
(mốc hiện tại: tick 440). Packet mới được gửi ngay sau latch `HIT` và enqueue
terrain hiện có. Snapshot cảnh, login và đổi dimension không phát lại packet impact.
Không dùng thời điểm dự đoán trong renderer để kích hoạt cinematic.

## Hiệu ứng

- Monochrome tương phản cao, silhouette hành tinh/vùng va chạm với viền sáng.
- Một shockwave mở rộng, speed lines và các vết nứt góc cạnh hướng về tâm va chạm.
- Không đảo polarity, không flash trắng toàn màn hình; giới hạn highlight shader.
- Giữ impact 160 ms, fade smoothstep 220 ms; tổng 380 ms theo đồng hồ monotonic.
- Tâm chiếu theo camera hiện tại mỗi frame. Impact phía sau camera/ngoài màn hình
  không tạo flash ở giữa màn hình.
- Server gửi trong cùng dimension, bán kính 512 block. Client kiểm tra lại dimension,
  khoảng cách, chống packet trùng theo owner/castStart và bỏ occurrence quá cũ.
- Mỗi pulse có trạng thái riêng; tối đa 8 pulse. Khi chồng nhau, một post-process
  dùng pulse có trọng số cao nhất để tránh cộng dồn flash/chi phí render.
- Sau 256 block, cường độ giảm mượt về 0 tại 512 block.
- Dọn pulse theo thời gian thực, cache chống lặp theo world tick; reset khi đổi
  ClientLevel/ngắt kết nối. Resource reload đóng/tạo lại tài nguyên shader.

PostChain riêng chạy tại AFTER_LEVEL, sau pipeline world/particle hiện có.
Không cài hoặc thay GameRenderer.postEffect, không thay renderer chiêu 33.
Tái sử dụng vertex shader `minecraft:blit`, framebuffer và shader giữa các frame;
resize khi kích thước framebuffer đổi. Lỗi shader chỉ vô hiệu lớp mới.

## Khả năng tiếp cận

File `config/shenronvoid-celestial-impact-client.toml`:

```toml
intensity = 1.0
flash = true
```

`intensity` nhận 0–1; 0 tắt lớp cinematic mới.
`flash = false` tắt monochrome/silhouette, giữ các đường shockwave dịu hơn.
Các tùy chọn này chỉ tác động hiệu ứng mới; VFX/flash gốc vẫn giữ nguyên.

## File thay đổi trong tác vụ

Sửa:
- `src/main/java/com/bich/shenron/ShenronMod.java`: đăng ký packet và client config.
- `src/main/java/com/bich/shenron/combat/CelestialAnnihilation.java`: thêm gửi packet tại impact thật.

Thêm:
- `src/main/java/com/bich/shenron/combat/CelestialImpactPacket.java`
- `src/main/java/com/bich/shenron/combat/CelestialImpactConfig.java`
- `src/main/java/com/bich/shenron/client/temporal/CelestialImpactFrame.java`
- `src/main/java/com/bich/shenron/client/temporal/CelestialImpactTiming.java`
- `src/main/resources/assets/shenronvoid/shaders/post/celestial_impact.json`
- `src/main/resources/assets/shenronvoid/shaders/program/celestial_impact.json`
- `src/main/resources/assets/shenronvoid/shaders/program/celestial_impact.fsh`
- `src/test/java/com/bich/shenron/client/temporal/CelestialImpactTimingTest.java`
- `docs/CELESTIAL_IMPACT_FRAME.md`

## Kết quả kiểm tra

- Java 21, Minecraft 1.21.1, NeoForge 21.1.264: `gradlew build` thành công.
- 182 JUnit test: 0 lỗi, 0 thất bại, 0 bỏ qua.
- Test mới: chống lặp, tách owner/cast, bỏ occurrence cũ, reset,
  envelope 160 + 220 ms và lấy mẫu 15/30/60/144/240 FPS.
- `gradlew -I src/test/celestial.gradle runGameTestServer`: cả 2 GameTest đạt.
  Xác nhận damage chính xác, impact một lần, thời gian cũ, phá địa hình/chất lỏng,
  bảo vệ block bất hoại và phục hồi job terrain.
- Shader GLSL 150 compile/link với vertex shader blit vanilla trong OpenGL context
  ẩn trên Intel Graphics: đạt, tất cả uniform cần thiết đều hoạt động.
- JAR phát hành có đủ shader/class mới, không chứa CelestialGameTests/CommandGameTests.

Chưa xác minh hình ảnh trong phiên singleplayer hoặc multiplayer có người chơi thật;
chưa đo FPS thực tế hoặc kiểm tra shader pack bên thứ ba. Test 15–240 FPS ở trên
kiểm tra tính độc lập theo thời gian của envelope, không phải benchmark GPU.
