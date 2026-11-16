# GD04B — Phase 2 Silver Awakening

Ngày kiểm tra: 2026-11-15. Phạm vi: Phase 1→2, 200 tick, theo `E:/DOWNLOAD/PHASE2_AWAKENING_SPEC.md`. Workspace đã có thay đổi GD02 trước bước này; không coi toàn bộ diff so với HEAD là thay đổi GD04B.

## Thay đổi và nguyên nhân

- `shenron_phase1.animation.json`: bake lại clip `animation.shenron.awaken` với 32 bone thật, scale 1, bù chân/ankle và breathing. Giữ root ở 0 từ tick 120 để không cộng thêm độ cao vào bay vật lý. Clip cũ được giữ nguyên thành `animation.shenron.phase4_invocation`; controller Phase 4 chỉ đổi tên tham chiếu sang bản sao đó.
- GeckoLib 4.8.4 duyệt keyframe theo thứ tự JSON. Timestamp nguyên `0`/`10` bị JavaScript đẩy lên đầu object, gây thời lượng keyframe âm khi bake. Generator hiện sắp thời gian và xuất timestamp thập phân cố định; test dùng parser GeckoLib thật kiểm tra lỗi này.
- `SilverAwakeningRules.java`, `ShenronBossEntity.java`: chỉ sampling pose P2 được retime bằng smootherstep theo bảng đặc tả; VFX vẫn dùng thời gian cinematic thật và partial tick. Giữ peak 164–172. Giữ SFX server, roar 164, bay vật lý và gameplay shockwave 200. Bỏ luồng particle server lặp đã được VFX mới thay thế.
- `SilverAwakeningVfx.java`, `ShenronVfxGeometry.java`, `ShenronSovereignRenderer.java`: mở primitive hình học hiện có để dùng chung, thêm một layer P2 cho hai vòng bạc, ribbon, sét ngắn và bụi hữu hạn. Anchor đi theo ma trận bone thực. Giới hạn khoảng cách 96 block, ba boss gần nhất, mức chất lượng và số segment; không tạo entity hiệu ứng. Các primitive gốc của Sovereign giữ nguyên công thức.
- `VoidEnergyShaderLayer.java`, `ShenronBossRenderer.java`, `ShenronGeoModel.java`: crack/glow dùng atlas và mask có sẵn, chỉ áp lên giáp, fade khi bàn giao; không tạo texture hoặc âm thanh giả. Orbit/atlas P2 dùng clock cinematic. Không thêm controller cạnh tranh với cinematic hiện có.
- `SilverAwakeningReceipt.java`, `ShenronMod.java`, `ShenronModClient.java`, `ShenronAwakeningClientEvents.java`: receipt server tại lúc hoàn tất giữ UUID, dimension, thời gian và tâm thế giới cố định cho tail tám tick. Chặn receipt trùng/cũ; cleanup khi hết hạn, mất entity, đổi level, logout hoặc reload tài nguyên. Tail không kéo dài trạng thái cinematic hay khóa combat. Flash có giới hạn và kiểm tra tầm nhìn, không đổi góc nhìn/FOV.
- Test/tool mới: `SilverAwakeningRulesTest.java`, `SilverAwakeningGameTests.java`, `phase2-awakening-assets.cjs`, `silver-preview.gradle`, `SilverAwakeningPreview.java`, `silver-preview-avi.cjs`.

Không sửa nội dung skill, HP/shield/damage/cooldown hoặc selector AI trong bước GD04B. `performAwakeningShockwave()` giữ nguyên so với HEAD. Các thay đổi GD02 đang có cho Phase 3–5/Final Rage được giữ lại; không mở rộng chúng trong bước này.

## Kết quả kiểm tra

| Kiểm tra | Kết quả | Phạm vi chứng minh |
|---|---|---|
| `gradlew.bat build --offline` | PASS | Build thường, 113 JUnit test; JAR không chứa fixture preview/GameTest |
| `gradlew.bat -I src/test/cinematic.gradle runGameTestServer --offline` | PASS | 10/10 GameTest bắt buộc, gồm 9 regression GD02 và 1 P2 mới |
| Parser GeckoLib 4.8.4 thật | PASS | Clip 200 tick, 32 bone, keyframe không âm/không NaN |
| `node src/test/node/phase2-awakening-assets.cjs` | PASS | Bone/key/path hợp lệ; 96 PNG atlas/mask hiện có đúng 128×128; kiểm tra thứ tự key, source Phase 4 và clip ngoài phạm vi |
| P2 reload tại 163/165/199 và sau hoàn tất | PASS | Giữ tiến độ, roar và shockwave đúng một lần; HP 1200/shield 6000, trả noAI/invulnerable/noGravity về trạng thái combat |
| Mốc bay/roar/shockwave | PASS | Không bay sớm trước 120, không vượt +1,5 block, roar 164, shockwave sau bàn giao 200 |
| Codec receipt | PASS | UUID/thời gian/tâm được giữ chính xác; tâm tail không đi theo boss sau bàn giao |
| Client Minecraft thật, ba góc | PASS chạy/quay | 315 frame ở góc trước, bên và trên; client kết thúc bình thường |
| `git diff --check` | PASS | Chỉ cảnh báo quy đổi LF/CRLF của workspace |

Các regression GD02 kiểm tra reload ở các mốc của cinematic khác; đây không phải bằng chứng đã chạy đủ mọi tình huống mạng thực tế. Trong log client có cảnh báo sampler shader tích hợp và lỗi dịch vụ profile khi offline; không thấy lỗi thiếu asset/bone hoặc lỗi buffer của VFX mới trong lượt quay.

Kiểm tra FK offline ở bước 0,25 tick: độ trượt chân lớn nhất 0,0012613 block, độ lún tăng thêm lớn nhất 0,0054920 block, so với tư thế tham chiếu của rig. Đây là số tính từ hierarchy/keyframe, không phải đo tiếp xúc sàn bằng pixel trong client.

Hash semantic clip Phase 4 được bảo toàn: `b8964c13d4633b438c4aa681377e6c3e8d7743f6473e09375ed4d5952afbfb5c`. Hash các animation khác ngoài awaken/alias: `ed210f6da880cd3b3104a8c00199e714db9e0a8600f49463f8357ca8f2e8277d`; script assert cả hai.

## Artifact và cách chạy lại

- JAR: `build/libs/shenronvoid-0.1.0.jar`.
- Video MJPEG AVI 960×540, 10 fps, **không có audio**: `build/phase2-awakening/silver-front.avi`, `silver-side.avi`, `silver-upper.avi`; bản ghép `silver-three-angles.avi` dài 31,5 giây.
- Frame PNG gốc: `build/phase2-awakening/frames/`. Các video cuối được xuất lại sau sửa thứ tự keyframe.
- Log: `build/silver-final-build.log`, `build/silver-gametest.log`, `build/silver-client.log`.
- Fixture client: `gradlew.bat -I src/test/silver-preview.gradle runClient --offline`. Dùng bản sao world riêng trong `build/silver-client`, tự bố trí camera spectator và kết thúc sau ba take. Camera này chỉ thuộc fixture opt-in; không có trong JAR phát hành. Script `node src/test/node/silver-preview-avi.cjs` ghép các JPEG đã chuyển từ frame PNG.

## Chưa nghiệm thu / cần chạy thủ công

- Blockbench/Minecraft: chuyển động tự nhiên, clearance bàn tay tối thiểu, tiếp xúc đế chân, xuyên giáp và đường nối silhouette khi đổi model ở tick 200. Chưa khẳng định khớp mỹ thuật 100% từ test số.
- Nghe SFX trong trận thực và kiểm tra bị nhạc/âm thanh khác che; video bàn giao không thu audio, GameTest chỉ xác nhận sự kiện server.
- Hai client thật, late join giữa cinematic, unload/reload chunk thật và mạng trễ; kiểm thử save/load tự động hiện dùng NBT remove/recreate trên server.
- Quan sát trực tiếp All/Decreased/Minimal, nhiều boss, che khuất, resource reload, đổi dimension/logout và pause. Code có giới hạn/cleanup, nhưng chưa chạy đủ ma trận tương tác này.
- Đo FPS/MSPT và lưu lượng packet trong multiplayer. Chưa có benchmark hiệu năng định lượng.

Trạng thái: nền tảng và luồng P2 đã triển khai, build/regression chạy đạt; còn nghiệm thu hình ảnh/âm thanh và multiplayer thủ công. Không tuyên bố coverage kiểm thử hay mức khớp đặc tả 100%.
