# GD07B — Sovereign Rebirth

Ngày kiểm tra: 2026-11-15. Đặc tả: `E:/DOWNLOAD/PHASE5_REBIRTH_SPEC.md`.
Phạm vi: cinematic Phase 4→5. Workspace có sẵn thay đổi chưa commit của GD02–06B; không revert các thay đổi đó. Không thêm renderer, entity dựng cảnh, shader, texture hoặc sound ID mới.

## Tóm tắt diff và nguyên nhân

| File production, tương đối với `src/main/java/com/bich/shenron/` | Thay đổi GD07B |
|---|---|
| `entity/ShenronBossEntity.java` | Snapshot anchor A, nguồn LF và UUID body thật vào SynchedEntityData/NBT; latch 19 cue vào NBT. Khôi phục anchor cho NBT cũ. Resolve body bằng UUID server, ID + kiểm tra UUID/owner client. |
| `entity/LindverEntity.java` | Chốt farewell ground trước khi owner lấy anchor; giữ phép tìm đất cũ. Farewell đọc T owner, không cộng thêm một tick theo thứ tự tick entity. |
| `combat/ShenronPhase5Ritual.java` | Latch mỗi cue; cue heartbeat 105/131/157 bù attack OGG, peak hình ảnh vẫn 107/133/159. Giữ 11 armor lock 178…218, beacon220, charge300, release380. NBT cũ coi cue quá khứ đã hoàn tất. |
| `combat/ShenronCinematicPresentation.java` | Helper presentation cho glint bốn tick, fade khoảng cách40–48, core scale→1 và ring pulse→.45 trong392–400. Không thêm clock gameplay. |
| `client/renderer/ShenronSovereignRenderer.java` | Soul từ vị trí LF thật/snapshot đến K; gợn/sóng neo ở A dù Shenron bay. Ba ring, mesh lightning UUID-stable, giảm ngoại vi352–376 và giữ nhịp376–380. Sóng bạc/tím có mép ngoài≤32, LOD64/32/16 và cull96. Glint nhỏ tại bone khóa. |
| `client/renderer/layer/ShenronSovereignCoreLayer.java` | Deferred glint theo pivot giáp thật; giữ core renderer và không render lại body. Loại clone khỏi nhánh ritual. |
| `client/model/ShenronGeoModel.java` | Core scale blend về giá trị combat ở400, tránh bật scale tại handoff. |
| `client/event/ShenronPhase5SkyEvents.java` | Bỏ hoàn toàn ghi dayTime ở Pre/Post. Eclipse là dome render-only trước terrain; fog không ghi đè water/lava/snow/blindness/darkness. Không thay fog range. |
| `client/event/ShenronAwakeningClientEvents.java` | Dùng một lựa chọn encounter mỗi client tick, hysteresis2 block, fade40–48; soul phát từ LF, không replay backlog. Giảm flash và dọn reference khi owner/level mất. |
| `client/renderer/LindverRenderer.java` | Body Farewell thật có fullbright, alpha/shadow fade; bỏ nameplate trong Farewell. |
| `client/particle/SovereignSoulParticle.java` | Particle có weak owner reference; dọn khi owner mất/khác level/kết thúc ritual. Không tạo particle system khác. |

Lỗi anchor đã tái hiện **FAIL trước sửa**: receipt death đến trước `tickDeath`, owner bắt đầu Y58 nhưng body sau đó resolve ground Y40. Sau sửa test cùng tình huống PASS.

`ShenronPhase5Rules`, `ShenronPhase5Pose`, `LindverFarewellPose` giữ nguyên hash. Không sửa hai clip Phase5/Farewell, texture dormant/fractured, HP6400, shield64000, AI, cooldown, 36 skills hoặc Final Rage. `tickPhaseFiveAwakening`, guard combat, native Phase4 transition/tick và death receipt giữ nguyên hash so với snapshot đầu GD07B. Không sửa `TemporalDominion` hoặc world tick/time/weather. Handler music hiện có vẫn đổi group ở380; gain tiến về1 trước400 nên không cần sửa handler.

## Kết quả

| Kiểm tra | Kết quả, giới hạn |
|---|---|
| `gradlew build --offline` | **PASS**, 124 JUnit, 0 failure/error. `build/rebirth-final-build.log`. |
| Cinematic GameTest | **PASS 20/20**, lần cuối `build/rebirth-cinematic-audio-final.log`. Gồm P2/P3/P4/P5, temporal regression, anchor chết trên cao và SFX/lifecycle Rebirth. |
| Boundary save/load | **PASS** tại23/59/100/133/179/219/272/352/379/385/399; UUID/anchor/elapsed giữ nguyên. Unload/load cả body Farewell ở hai checkpoint đầu. Xóa cue mask ở133 để thử migration NBT cũ. |
| Cue latch | **PASS**: đủ19 cue, mỗi cue một lần dù gọi dispatcher lặp trong cùng tick và sau reload. Không phát release lần nữa ở400. |
| Late tracking | **PASS snapshot**: metadata spawn/tracking của entity mới chứa elapsed và anchor. Đây không phải hai client nối mạng thật. |
| Handoff400 | **PASS**: shield0 trong cinematic, full shield64000/HP max tại handoff; không còn invulnerable/invisible/NoAI/noPhysics bị giữ sai. NoGravity của flight Phase5 tiếp tục theo thiết kế cũ. |
| Native Phase5 GameTest | **PASS 7/7**, `build/rebirth-phase5.log`, gồm regression combat/skill/shield/Final Rage gốc; không dùng video để suy ra gameplay. |
| Asset | **PASS**: 57 JSON, 210 PNG CRC + inflate, clip20s/34bone và3s/80bone, parent/keys/scale hợp lệ, sáu Ogg/Vorbis resolve. Không chế tài nguyên thay thế. |
| Audio PCM | **PASS decode** bằng STB Vorbis cài sẵn; `build/phase5-rebirth/audio-audit.txt`. Heartbeat peak RMS80–90ms nên cue sớm2t; armor10–20ms, charge3970–3980ms, release60–70ms. Không đo network/device latency hoặc nghe mix từ video. |
| Scope regression | **PASS** `phase5-rebirth-regression.cjs`; audit P3/P4 vẫn PASS sau cập nhật fingerprint cho phần metadata/latch GD07B được phép. Kiểm tra clip cũ giữ nguyên qua audit asset các giai đoạn trước. |
| Client thật | **PASS chạy/quay**, 806 PNG / bốn take; front, side, upper, height. Take height giết body thật ởY138 và resource reload trong ascension. Client tự đóng bình thường. |
| Resource reload | **PASS** future hoàn tất, không có crash asset/bone/buffer trong lượt capture. Chưa thử mọi shader pack. |
| World time | **PASS** source audit không có `setDayTime` trong sky/ritual; client ghi nhận0 thay đổi dayTime trong đoạn render sky→level. |
| Release JAR | **PASS** không có preview/GameTest/`empty.nbt` fixture. `git diff --check` PASS; chỉ có cảnh báo line-ending Windows. |

## Hiệu năng, video và phần còn phải xem thực tế

Video: `build/phase5-rebirth/rebirth-four-angles.avi` (960×540, MJPEG10fps, **không audio**, 80.6s), cùng bốn AVI riêng và PNG trong `frames/`. Capture có rơi mẫu lúc tải nên thời lượng video không dùng để chứng minh400t; GameTest kiểm tra clock thật. Video được quay trước chỉnh lead-in heartbeat; phần hình ảnh giống bản cuối, video vốn không có âm thanh.

FPS trong lúc ghi PNG: front10–41, side35–44, upper32–42, height32–47. Bao gồm warm-up, reload và chi phí screenshot; **không phải benchmark so với baseline**. Không khẳng định FPS giảm dưới một tỷ lệ nào từ số liệu này.

Không thêm server particle hoặc effect entity. Soul schedule giữ tối đa3 mỗi4t rồi giảm2/1, không bù lịch sử khi late join. Mesh local cull96, environment48. Dome16×4×2 triangle =384 vertex; một glint tối đa16×12 +4×12 =240 vertex, các cửa sổ glint không chồng nhau. Đây là ngân sách từ source, **chưa phải phép đo tổng vertex/frametime trước-sau** để nghiệm thu mục tiêu≤25%. VFX procedural cũ được tái sử dụng; không thêm framebuffer hoặc shader asset.

Log client có lỗi auth/profile endpoint trả HTML và cảnh báo `GL_INVALID_OPERATION` / `GL_INVALID_ENUM` đã thấy trong các stage trước. Client vẫn hoàn tất; không coi log là sạch, không kết luận nguyên nhân GPU từ đó.

Cần QA thêm: nghe mix heartbeat/armor/release với nhạc khi player không spectator; hai client multiplayer và late join qua packet thật; chunk unload bằng di chuyển xa thay vì lifecycle/NBT fixture; Overworld ngày/đêm, End/Nether, dưới mái/qua terrain, fluid/snow/blindness/darkness; Minimal particles, nhiều encounter gần nhau, đổi dimension/disconnect/remove owner trong compression; shader packs và resource packs ngoài bộ mặc định; kiểm tra pose/UV trong Blockbench và cảm giác liên tục ở60/100/380/400. Release SFX tail có thể tới420 và music fade tới410–420 theo đặc tả, không khóa combat; không dừng toàn bộ sound manager ở400.

## Chạy lại

```powershell
node src/test/node/phase5-rebirth-assets.cjs
node src/test/node/phase5-rebirth-regression.cjs
node src/test/node/phase3-awakening-regression.cjs
node src/test/node/phase4-invocation-regression.cjs
.\gradlew.bat -I src/test/cinematic.gradle runGameTestServer test --offline
.\gradlew.bat -I src/test/phase5.gradle runGameTestServer --offline
.\gradlew.bat -I src/test/rebirth-preview.gradle runClient --offline
.\gradlew.bat build --offline
```

Preview opt-in dùng world copy riêng `build/rebirth-client/saves/SovereignRebirthPreview` và options; không dùng save cá nhân. Audio audit standalone ở `src/test/audio/SovereignAudioAudit.java`, dùng classpath LWJGL/STB và natives từ `build/moddev/clientLegacyClasspath.txt`; output ở `build/phase5-rebirth/audio-audit.txt`. Không tuyên bố nghiệm thu100% cho các mục client/multiplayer chưa chạy.
