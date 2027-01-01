# Quy ước VFX của ShenronVoid

Áp dụng cho mọi hiệu ứng mới và mọi lần nâng cấp. Khi tài liệu bàn giao cũ khác với quy ước này, dùng quy ước này.

## Môi trường

- Minecraft 1.21.1, Java 21, NeoForge 21.1.264, GeckoLib 4.8.4, LDLib2 2.2.44 và Photon 2.2.9. Bản Photon `all` chứa KilaGraph 21.1.0.15 trong JarJar. Tránh nạp thêm một bản KilaGraph trên classpath.
- Dùng phiên bản trong `gradle.properties` và đối chiếu metadata NeoForge, JAR lồng, API và mixin khi đổi phiên bản. Chỉ gọi Photon, renderer, camera và bộ phát âm thanh từ client.

## Quyền quyết định và vòng đời

Server quyết định cast, mục tiêu, hướng, vùng trúng, vật cản, sát thương, AI, thời gian, hồi chiêu và tiến trình. Dùng lại trạng thái đồng bộ của entity hoặc packet hiện có. Chỉ mở rộng dữ liệu mạng khi thiếu dữ liệu trình bày. Không gửi kết quả va chạm, sát thương hay sự kiện theo từng khung hình từ client.

1. Chuyển sự kiện server tới `VfxDirector` với khóa gồm ID hiệu ứng, UUID chủ thể và ID cast. Giữ tick bắt đầu, phiên bản cập nhật và seed ổn định cho cùng một cast.
2. Đọc `VfxTimeline` theo tuổi cast ở 20 TPS, kể cả khi thời gian entity bị đóng băng. Bỏ cập nhật cũ và lặp. Người vào muộn thấy pha hiện hành và nghe loop còn hiệu lực. Bỏ qua âm thanh và va chạm đã qua.
3. Dùng `VfxAttachment.World`, `Actor` hoặc `Bone`. Lấy socket từ pose GeckoLib đã đánh giá. Nếu thiếu pose, chỉ dùng điểm mà server đã xác định hoặc ẩn lớp phụ. Giữ nguyên đoạn tia, bán kính và hướng hitbox khi bone dịch chuyển.
4. `VfxRegistry` đọc `assets/shenronvoid/vfx/effects`. Dùng `SharedVfx` cho hiệu ứng dùng chung, `sustain` cho aura được chủ thể duy trì và `stop` để hủy. `VfxRenderBackend` chuyển dữ liệu tới `PhotonSkillRuntime` cho beam, sprite, trail và `PhotonCombatRuntime` cho burst. `PhotonRenderPolicy` quản lý material, depth, shader và giới hạn tài nguyên.
5. Gửi tín hiệu âm thanh theo vị trí tới `SpatialSoundController`. Mỗi chủ thể và cast chỉ có một loop cho mỗi cue. Cập nhật nguồn và suy giảm theo khoảng cách. Không phát cùng cue ở cả server và client.
6. Khi kết thúc, hủy cast, mất chủ thể, đổi world, logout hoặc reload, thu hồi emitter, nguồn âm, ánh sáng, lịch sử và tham chiếu cũ. Tái sử dụng emitter cùng material khi còn hợp lệ. Không tái sử dụng runtime đã hủy.

## Sáu pha và mẫu kiểm chứng

Mẫu `lindver_ultimate.json` dùng `LindverUltimateLaserVfx` và dữ liệu của `LindverUltimateLaserSystem`. Tick bắt đầu trên entity là ID cast trong phạm vi UUID của Lindver.

| Pha | Tick của mẫu | Hành vi |
| --- | --- | --- |
| Preparation | 0–5 | Tích năng lượng ở socket miệng, bắt đầu âm thanh và loop |
| Telegraph | 6–99 | Hiển thị vùng ngắm và trạng thái khóa theo dữ liệu server |
| Release | 100 | Chuyển sang tia bắn khi server xác nhận, phát âm thanh một lần |
| Impact | 100, 110, 120, 130, 140, 150 | Tạo xung ở đầu đoạn tia đã bị giới hạn bởi vật cản. Xung đầu trùng Release |
| Aftermath | 151–159 | Giảm cường độ và kết thúc loop theo thời gian còn lại |
| Cleanup | 160 hoặc hủy sớm | Thu hồi tài nguyên của cast |

Trong world thử nghiệm có quyền lệnh cấp 2, dùng `/sv summon lindver` nếu chưa có boss rồi `/sv ultimate lindver`. Dùng `/sv debug hitbox on` và `/sv debug hitbox off` để so vùng trúng. Kiểm tra thêm trường hợp vào muộn, F3+T giữa chiêu, mất boss và hai boss bắn cùng lúc. Kiểm tra bằng cả vanilla và Iris.

## Tài nguyên và hiệu năng

- Java điều phối timeline, transform, material, âm thanh và tài nguyên đã thiết kế. Dùng Photon, texture động, model đã bake, GeckoLib hoặc renderer chuyên dụng cho asset. Không tự dựng line, stroke, ring, disk, quad, sphere hay tam giác làm VFX, kể cả khi tải asset lỗi. Báo đường dẫn lỗi và bỏ lớp bị lỗi.
- Kiểm tra đường dẫn JSON, texture, UV, model, sound event và OGG khi preload hoặc reload. Giữ nguồn và giấy phép của tài nguyên. Tránh raycast hoặc tạo emitter trong mỗi lần render. Chỉ tiến timeline một lần cho mỗi tick, kể cả khi có portal hoặc shadow pass.
- Dùng `visualQuality` với Low, Medium, High, Ultra. Cấu hình cũ Balanced tương ứng Medium và Cinematic tương ứng Ultra. `ShenronVisualBudget` giới hạn số hạt, emitter và model. Giữ tín hiệu gameplay trước lớp trang trí, giảm chi tiết theo khoảng cách và loại đối tượng ngoài frustum. Tôn trọng giới hạn particle của Minecraft, giảm chớp sáng và rung camera.
- Kiểm tra bằng `gradlew.bat compileJava test build`. Các lệnh dev `/shenvfx shared list`, `/shenvfx shared preview <effect>`, `/shenvfx benchmark photon` và `/shenvfx benchmark stop` phục vụ kiểm tra riêng từng preset và chi phí phát hiệu ứng.

## Thư viện preset

Các nhóm `shared`, `shenron`, `lindver`, `relic`, `gateway`, `guardian`, `catastrophe` và `domain` nằm trong `assets/shenronvoid/vfx/library/presets`. Khai báo layer ở preset gốc. Biến thể tham chiếu `base` và chọn `palette` trong `catalog.json`. `VfxRegistry` đọc và kiểm tra đường dẫn tài nguyên khi reload. Material và emitter dùng lại trong giới hạn của pool.

Biến thể có thể khai báo `material` cho các lớp chính. Layer `link` dùng model OBJ dọc trục +Z từ 0 đến 1 để nối hai attachment.

```java
var preset = SharedVfx.preset("shenron/royal_blade");
var key = new VfxDirector.Key(preset, caster.getUUID(), castId);
var attachment = VfxAttachment.castingSocket(caster, CastingSockets.Socket.PALM_R, Vec3.ZERO);
var options = SharedVfx.Options.DEFAULT.withRadius(1.5);
SharedVfx.update(level, key, revision, serverStartTick, SharedVfx.seed(key), attachment, options);
```

Source nhận world pose, entity pose hoặc socket GeckoLib. Với beam, truyền đầu cuối bằng `withTarget` hoặc điểm chạm server bằng `withContact`. `Options` cho phép chỉnh RGB, scale, radius, range, duration, envelope, LOD và material. Seed đi theo cast và layer. `from` và `until` là tỷ lệ trong duration, nên thay thời lượng giữ được trình tự layer. Dùng `sustain` cho aura đang hoạt động và `stop` khi hủy.

Các atlas PNG có bốn frame ngang. Kila cấp material emissive, glowmask, Fresnel, noise dissolve, UV scroll, flow map và soft particles. Distortion lấy màu cảnh khi caller bật `withDistortion(true)` và client hỗ trợ lấy mẫu scene. Khi dùng Iris hoặc giảm hiệu ứng, lớp rift vẫn giữ texture, flow và silhouette. Fog dùng hạt mềm với texture động. Các OBJ của thư viện gồm kiếm năng lượng, tinh thể, plasma, khe nứt, giáp năng lượng và thiên thể.

Chạy `/shenvfx shared preview shared/noise_dissolve`, `/shenvfx shared preview shenron/royal_blade` hoặc `/shenvfx shared preview gateway/threshold` để kiểm tra model, material và các lớp sau khi reload. Thử `shared/energy_trail` để kiểm tra preview với điểm gắn đang di chuyển.

Tham khảo cách giữ tín hiệu tấn công dễ đọc, tách điểm phát khỏi điểm chạm và phối hợp các lớp trình bày. Tài nguyên và mã triển khai của thư viện thuộc project ShenronVoid. [Mowzie's Mobs](https://github.com/BobMowzie/MowziesMobs-Public) · [Bosses of Mass Destruction](https://github.com/barribob/bosses-of-mass-destruction) · [Alex's Caves](https://github.com/AlexModGuy/AlexsCaves/blob/main/src/main/java/com/github/alexmodguy/alexscaves/server/entity/living/TremorzillaEntity.java) · [Iron's Spells](https://github.com/iron431/Irons-Spells-n-Spellbooks) · [Photon Material System](https://low-drag-mc.github.io/LowDragMC-Doc/en/photon2/shaders-and-gpu/material-system.html).
