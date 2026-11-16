# GD05B — Phase 3 Abyssal Ascension

Kiểm tra ngày 2026-11-15, theo `E:/DOWNLOAD/PHASE3_AWAKENING_SPEC.md`. Chỉ nâng cấp trình diễn Phase 2→3. Workspace đã chứa thay đổi GD02/GD04B chưa commit; toàn bộ diff với HEAD không phải chỉ riêng GD05B.

## File và thay đổi

- `src/main/resources/assets/shenronvoid/animations/entity/shenron_phase1.animation.json`: chỉ sửa `animation.shenron.phase3_awaken`, 20 giây/400 tick/32 bone thật. Chùng 0–60, mở 60–200, hội tụ 200–332, giữ pose 344–360, bung peak 368, settle và blend 392–400 sang hover frame đầu lấy từ asset thật. Movement controller hiện STOP trong nghi thức và chọn hover khi đứng yên trên không lúc bàn giao; không hard-code các góc hover ví dụ trong đặc tả. Easing H/out-cubic được bake tương thích parser GeckoLib 4.8.4; timestamp luôn có phần thập phân và đúng thứ tự. Không sửa các clip khác.
- `client/model/ShenronGeoModel.java`: blend entry 0–8 từ pose được lưu riêng của đúng entity P2, không dùng pose cache của boss khác. Late tracking sau tick 8 lấy thẳng pose hiện tại. Cache yếu và có giới hạn, reset khi reload tài nguyên/đổi level; không theo dõi pose các Phase khác. Orbit/atlas chỉ ở P3 cinematic chuyển sang clock đồng bộ, dùng partial khi render. Không đổi clock temporal chung hoặc anatomical clamp của combat.
- `combat/AbyssalAwakeningRules.java` mới: curve trình diễn, hush/glow/music, spin liên tục, profile khoảng cách/hysteresis, cửa sổ xung và ngân sách. Không thêm FSM/counter gameplay.
- `client/renderer/layer/AbyssalAwakeningVfx.java` mới: một layer capture/defer body/hand anchor thật rồi dựng ba ấn hai viền, ba khe ngắt mỗi ấn, ký hiệu, ribbon hội tụ, sét nhánh hữu hạn, ba shard lõi và hai cung space-fold. Ribbon chỉ đi ở nửa trước, không flip vị trí đột ngột khi pha đi qua nửa sau. Xung giữ snapshot tâm thế giới nếu quan sát được onset; late join không dựng giả xung cũ. Không có packet tail hoặc gameplay callback.
- `client/renderer/ShenronVfxGeometry.java`: thêm bounded bolt 12/6 đoạn dùng line/triangle chung; các primitive P2/P5 cũ giữ nguyên. Mesh P3 dùng cùng RenderType depth-tested, alpha blend, không depth-write của shared VFX; không thêm shader/texture/SoundEvent.
- `client/renderer/ShenronBossRenderer.java`, `ShenronModClient.java`: gắn layer và cleanup resource reload, mở bounds trình diễn tối đa 11S+0,5; hitbox giữ nguyên. Điều phối AutoGlow fade vào/ra để không còn pass sáng thứ ba giữ brightness trong khoảng lặng.
- `client/renderer/layer/VoidEnergyShaderLayer.java`: giữ hai pass gốc, chỉ điều chế flow/pulse khi P3 awakening; dùng shield atlas/glowmask hiện có và trả về chính sách gốc ở tick 400. Không ép cracked atlas khi shield đầy.
- `client/event/ShenronBossMusicHandler.java`: envelope P3 nhân vào volume track đang phát, giữ playback/group P1–3. Gain 5% trong 344–360, hồi mềm 16 client game tick sau bàn giao, pause không làm gain P3 chạy bằng wall clock. Không đổi mixer hoặc âm lượng người chơi; không áp duck lên các Phase khác.
- `entity/ShenronBossEntity.java`: chỉ đổi particle trình diễn entry/spawn/finish P3. Không sửa logic bay, phase/HP/shield/bất tử/noGravity, target/AI, navigation, cooldown hoặc sound. Script scope audit đối chiếu baseline trước GD05B xác nhận toàn bộ phần còn lại của file giữ nguyên, kể cả Temporal Dominion/tick-rate hooks.
- Kiểm thử/tool: `AbyssalAwakeningRulesTest.java`, `AbyssalAwakeningGameTests.java`, `phase3-awakening-assets.cjs`, `phase3-awakening-regression.cjs`, `abyssal-preview.gradle`, `src/abyssalPreview/.../AbyssalAwakeningPreview.java`. Tool AVI hiện có thêm tham số prefix, mặc định P2 giữ nguyên. Audit P2 loại riêng clip P3 khỏi hash các clip ngoài phạm vi và vẫn kiểm clip P2/Phase 4.

## Particle trước/sau

Đếm theo code cho một nghi thức liên tục 400 tick, gồm entry và finish, chưa tính particle con của EXPLOSION_EMITTER, khác biệt resource pack, số player tracking hay packet mạng thực nhận.

| Hạng mục | Trước | Sau |
|---|---:|---:|
| Vòng, số lần gọi `sendParticles` | 9.600 | 0 |
| Tổng số lần gọi `sendParticles` | 9.823 | 3 |
| Tổng tham số count yêu cầu | 16.254 | 26 |
| Entry FLASH | 2 | 1 |
| Finish EXPLOSION_EMITTER / END_ROD | 8 / 240 | 1 / 24 |

Đã bỏ nhánh rainbow vòng mỗi 2 tick, END_ROD/SPARK mỗi 4 tick, FLASH tại 80/180/300 và CLOUD từ 320. Giữ nguyên các `playSound` tại entry0, 80/180/300 và finish400, gồm volume/pitch. Burst vanilla cuối vẫn có thể tồn tại sau tick 400 theo tuổi thọ particle gốc; không coi nó là mesh cinematic bị leak.

## Kiểm thử

| Kiểm tra | Kết quả | Bằng chứng/phạm vi |
|---|---|---|
| Build thường | PASS | `build/abyssal-final-build.log`; 116 JUnit, 0 failures/errors |
| GameTest cinematic | PASS | `build/abyssal-gametest-final.log`; 12/12, gồm 10 regression cũ và 2 P3 mới |
| P3 trên nền và đã ở trên không | PASS | Giữ startY, không ép xuống nền, không bay trước 120, vẫn có bay sau 200, không vượt điều kiện cap baseline quá một bước |
| Reload sát mốc | PASS | NBT remove/recreate tại 79/81/179/301/399; regression GD02 cũng có 25/50/75% và metadata late tracking |
| SFX/bàn giao | PASS | Entry1 lần, sonic3 lần đúng tick/pitch, finish1 lần; về P3 airborne combat với HP/shield gốc, không còn cờ ritual/bất tử/noAI/invisible |
| Scope gameplay server | PASS | Hash phần ngoài ba method và phần không phải particle trong entry/finish; so nguyên văn lệnh milestone sound với baseline trước GD05B |
| Asset/parser | PASS | 32 bone có trong `shenron_day19_phase2.geo.json`, 400 tick, scale1, keyframe hợp lệ, parser GeckoLib thật không tạo duration âm/NaN |
| FK chân offline | PASS theo mô hình tính | Bốn góc đế, bước 0,25 tick, 0–119: trượt tối đa 0,00004653 block, lún tăng thêm 0,00030687 block; giới hạn knee95°/leg45° khi bake |
| Root/hold | PASS | Không root lift từ 120; pose giữ nguyên 344–360. Nhả bù chân mềm trong 120–128; không đổi vị trí entity |
| Các Phase khác | PASS audit/regression | Hash semantic mọi clip trừ P3 giữ nguyên: `ba1af679cde66ba69b5320b8f8049960d2b8d34f935b73b38b377497612e0a79`; audit P2 cũng PASS |
| Runtime client | PASS chạy/quay | Ba góc thật, 624 PNG, client kết thúc bình thường; không thấy exception asset/parser/buffer mới |
| JAR | PASS | Không chứa preview/GameTest fixture |
| Full multiplayer/GPU benchmark | CHƯA CHẠY/CHƯA NGHIỆM THU | Xem giới hạn bên dưới |

FK là kiểm tra hierarchy/keyframe, không phải phép đo pixel hoặc nghiệm thu va chạm hình học trong client. Hai test server không thay thế trận chiến nhiều player.

## Ngân sách và vòng đời

- Full/Medium/Low dùng 64/32/16 segment mỗi viền, 12/6/0 ký hiệu; ribbon 4×16 / 2×12 / 0 khi hội tụ; sét tối đa 3×2 / 2×1 / 0. Sét/ribbon hết trước 344; mọi mesh gate tắt khi cờ P3 tắt hoặc t≥400.
- Chặn cứng số triangle, gồm hai mặt: Full 3.864, Medium 3.000, Low 460. Tối đa hai boss có chi tiết; boss thứ ba Low, các boss sau chỉ body/glow. Tổng cap scene 2×3.864+460=8.188, nhỏ hơn 8.192. Đây là giới hạn code, chưa phải draw-call/GPU profile đo thật.
- Low vẫn có ba ấn và core, chỉ xung release360. Khoảng cách 32/64/96 với hysteresis 2 block; tại biên có thể giữ profile cũ đến 34/66/98 để tránh nhấp nháy. Ngưỡng combat cũ không thay đổi.
- Một RenderType mesh bổ sung; dùng deferred queue sau body, snapshot anchor một lượt, map tối đa ba boss, năm tâm xung hữu hạn/boss. Query entity chỉ trong vùng camera mỗi client tick, không quét toàn world hoặc mỗi render frame. Không có effect entity, trail history, raycast mỗi frame hay mạng gửi theo vertex.
- Xóa state khi không còn boss hợp lệ, instance thay thế/timeline lùi, đổi level, logout, reload tài nguyên. Body/AI không phải chờ visual tail.

## Video và số đo tham khảo

Artifact: `build/phase3-awakening/abyssal-three-angles.avi` (62,4 giây); riêng `abyssal-front.avi`, `abyssal-side.avi`, `abyssal-upper.avi` (20,8 giây/góc). MJPEG AVI 960×540, 10 fps, **không có audio**. Frame PNG gốc trong `build/phase3-awakening/frames/`. JAR: `build/libs/shenronvoid-0.1.0.jar`.

Fixture quay trong bản sao world riêng `build/abyssal-client`; thao tác spectator camera/daytime/platform chỉ thuộc fixture opt-in, không đóng gói vào mod. Bản thứ tư cùng camera trước bỏ mesh P3, giữ body/glow làm đối chiếu. Ở lượt cuối:

| Scene, một boss, All, 960×540 | Render-event CPU p50 / p95 ms | FPS lấy mẫu |
|---|---|---|
| Trước, Full mesh | 2,7414 / 3,4729 | 35–45 |
| Bên, Full mesh | 2,4631 / 3,1011 | 44–47 |
| Trên, Full mesh | 2,3580 / 2,8551 | 41–42 |
| Trước, body/glow-only | 2,1998 / 2,7286 | 45–46 |

CPU Intel Core 5 210H, Windows; chưa ghi được GPU/driver để chuẩn hóa benchmark. `render-samples.txt` lưu sample/FPS. Thời gian đo quanh render event gồm world/body/UI submission, loại phần ghi PNG sau đó; không phải GPU frame-time. FPS có ảnh hưởng của capture và warm-up. Client có nhiều `GL_INVALID_OPERATION`/`GL_INVALID_ENUM`; cùng dạng lỗi đã có trong log GD04B. Chưa truy nguyên OpenGL trong phạm vi này. **Không dùng các số trên để tuyên bố đạt ngưỡng p95 GPU +2ms, hay kết luận hiệu năng multiplayer.**

## Chưa xác minh thủ công

- Blockbench và client gần: clearance tay với giáp/ngực/pauldron ≥0,03S, khoảng cách hai tay ≥0,10S, silhouette mọi góc; bù chân offline không chứng minh hết va chạm mesh. Chưa nghiệm thu đầy đủ nền dốc/không phẳng và trần thấp.
- Seam 392–400 và frame hover đầu trong mạng trễ/đổi target ngay sau nghi thức; chưa xác nhận mọi tổ hợp controller bằng video cận cảnh.
- Nghe SFX/music duck thực tế, resource pack và gain recovery khi pause; video không thu âm. GameTest chứng minh sự kiện SFX server, không chứng minh mix âm thanh client.
- Hai client thật, late join ở 80/180/300/350/395, lag cao, chunk unload/reload thật, reconnect, resource reload và đổi dimension. Metadata/NBT regression không thay thế các ca này.
- All/Decreased/Minimal ở 31/33,63/65,95/97 block và 1/2/3 boss, occlusion/culling cạnh màn hình; cap có trong code nhưng chưa chạy đủ ma trận nghiệm thu.
- Network packet/particle thực nhận, MSPT và GPU p50/p95 trên scene chuẩn. Chưa tuyên bố không có mọi dạng visual leak; source gate/expiry và video cho thấy vòng cinematic không tồn tại vô hạn, còn cleanup tương tác cần kiểm tiếp.

Lệnh chạy lại:

```powershell
node src/test/node/phase3-awakening-assets.cjs
node src/test/node/phase3-awakening-regression.cjs
node src/test/node/phase2-awakening-assets.cjs
.\gradlew.bat -I src/test/cinematic.gradle runGameTestServer --offline
.\gradlew.bat -I src/test/abyssal-preview.gradle runClient --offline
.\gradlew.bat build --offline
```

Trạng thái: đã triển khai và build/regression đạt; còn nghiệm thu mỹ thuật, âm thanh và multiplayer. Không khẳng định khớp đặc tả hoặc kiểm thử 100%.
