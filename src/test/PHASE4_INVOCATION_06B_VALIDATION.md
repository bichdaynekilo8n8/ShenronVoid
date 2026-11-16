# GD06B — Lindver Invocation

Ngày kiểm tra: 2026-11-15. Nguồn yêu cầu: `E:/DOWNLOAD/PHASE4_LINDVER_SPEC.md`. Chỉ thay nghi thức Phase 3→4 và lifecycle cần thiết cho nghi thức. Workspace đã có GD02–05B chưa commit; không coi toàn bộ diff với HEAD là GD06B.

## File/animation thay đổi

| File | Thay đổi GD06B |
|---|---|
| `entity/ShenronBossEntity.java` | Dùng clip `animation.shenron.phase4_summon`; giữ counter 100+40, thêm pause/identity/generation/ground dimension/cue metadata. Giữ S/facing, chỉ theo body khi đã invisible. Preview đất có kiểm collision; retry dùng gate 20 world tick hiện có. Rollback last-pos/slot khi add thất bại. Commit body/focus dùng chung cho handoff và body chunk cũ. |
| `entity/LindverEntity.java` | Linked materialization latch giữ immunity/AI gate tới owner commit 140, remaining phản ánh cùng T. Reconcile trước native AI; giữ chân/facing/gravity tạm, không bật noPhysics hoặc NoAI vĩnh viễn. Materialize controller state-driven lấy M trực tiếp, không chạy lại trigger khi load. Standalone giữ countdown cũ; shadow/farewell không nhận pose này. |
| `animations/entity/shenron_phase1.animation.json` | Thêm `animation.shenron.phase4_summon`, 7s/140t, 32 bone; giữ nguyên mọi clip cũ. Mapping trước đó đã được GD04B đưa sang bản sao awaken tên `phase4_invocation`; GD06B thay mapping thực tế này bằng clip riêng. Không thêm trigger phát lại. |
| `animations/entity/lindver.animation.json` | Thêm `animation.lindver.phase4_materialize`, 2s/40t; B0 lấy đủ rotation/position/scale của 198 bone từ idle0, cộng delta cho thân/tay/chân/cánh rồi về đúng B0 tại M40. Không đổi idle/flight/skill/farewell. |
| `client/model/ShenronGeoModel.java` | Blend entry sáu tick từ pose riêng của đúng owner, giữ quyền cinematic sẵn có; WAIT100 thêm breathing nhỏ bằng world game tick, không tăng T hoặc root yaw. Bù tiếp xúc chân bake offline. |
| `client/model/LindverGeoModel.java` | Materialize giữ quyền pose; neutral các correction Molang/tail dynamics, scale móng=1; không ghi đè B0 cánh/tóc/vũ khí bằng idle/flight/free-look. |
| `client/renderer/ShenronBossRenderer.java` | AlphaS fade 120–140; tắt shadow/nameplate trong invocation; bounds chứa cả hai vị trí để capture khi beam còn trong frustum. Các layer glow Phase 4 vẫn tắt như trước. |
| `client/renderer/LindverRenderer.java` | Alpha0 thật lúc M0 chỉ cho linked invocation, scale0.72→1 tại chân; tint silhouette của body thật, không fake entity hay thêm body pass. Shadow/nameplate theo lifecycle. Không áp scale materialize vào farewell/shadow. |
| `client/renderer/layer/InvocationAnchorLayer.java` mới | Một capture layer dùng chung cho cả hai actor, lấy đầy đủ ma trận bone và normal lòng bàn tay; defer sau mesh body. |
| `client/renderer/LindverInvocationRenderer.java` mới | Render một lần/encounter trong world space: ground seal, hai seal nổi, 36 glyph hình học, portal/vortex, H→R rồi H→B. Dùng shared ring/line/triangle; culling, LOD, snapshot/generation và cleanup hữu hạn. |
| `combat/LindverInvocationRules.java` mới | Curve alpha/scale/aperture, không điều khiển gameplay. |
| `client/event/ShenronBossMusicHandler.java` | Giữ bài P1–3 đến T120, duck 60–100, tăng nhạc Lindver 120–140; dùng track handler hiện có, không tạo music player khác hoặc đổi mixer. |
| `ShenronModClient.java` | Đăng ký cleanup resource reload cho VFX invocation. Không cần payload mạng mới vì snapshot nằm trong SynchedEntityData. |

Không sửa `LindverCombatController`, tactical/skill selection, executor, movement/combat policy, Rage/Ultimate/Death Mark, damage hoặc chỉ số. `ShenronPhase4Controller` và death/discard policy hiện có được tái sử dụng nguyên trạng. Script scope audit đối chiếu các method P2/P3/Phase5, kill/discard và native damage/acceleration với baseline trước GD06B.

Test/tool mới: `LindverInvocationRulesTest.java`, `LindverInvocationGameTests.java`, `phase4-invocation-assets.cjs`, `phase4-invocation-regression.cjs`, `invocation-preview.gradle`, fixture trong `src/invocationPreview`. Audit P2/P3 chỉ cập nhật phạm vi/hash để cho phép clip và lifecycle P4 mới, vẫn kiểm nội dung P2/P3. Tool AVI hiện có thêm tùy chọn góc height; mặc định ba góc P2/P3 giữ nguyên.

## Nguyên nhân và cách xử lý

1. **Pose cũ không phải invocation:** clip awaken dùng lại không mô tả chuyển giao sang actor độc lập. Hai clip mới dùng rig thực, easing bake linear hai tick, timestamp thập phân đúng thứ tự GeckoLib 4.8.4.
2. **Shenron snap tới body khi còn thấy:** `trackPhaseFourBody()` trước đây luôn setPos. Nay vẫn mirror vitality/last-pos/handle, chỉ setPos sau handoff invisible; S/facing có NBT riêng để tiếp tục qua reload.
3. **WAIT hoặc chunk lệch đồng hồ:** pose clamp tại 100 trước khi body add được xác nhận; WAIT không cộng partial/extrapolation. Body thiếu tracking thì không dựng link giả. Linked body không tự giảm countdown tới0; owner commit boundary140 mới giải phóng latch, bất kể thứ tự tick.
4. **Add bị hủy để lại last-pos:** publish hai slot trước join listener như nguồn, nhưng khi add fail rollback UUID, handle, last-pos và owner tags của object chưa add. Giữ gate retry20t và không biến lần thử thất bại thành nhánh recovery/heal.
5. **Focus bị mất khi vào Phase4 và khi load chunk cũ:** debugger ghi nhận commit T140 nhưng `lastAttackerTargetUuid=null`. `clearRelentlessPursuitTarget()` xóa attacker trùng target cũ; giờ lưu riêng `InvocationFocus` trước cleanup và qua NBT. Đường commit chung release gate và gọi `inheritFocus` một lần cho cả body ban đầu và snapshot139 load sau owner140, không heal/cue replay. Logpoint sau sửa ghi `INHERIT_FIXED body=73 target=21 alive=true gate=false`, rồi body khôi phục92 cũng nhận target21. GameTest stale-body/focus đã PASS; logpoint agent được dọn, breakpoint người dùng giữ nguyên. Không sửa selector hoặc hàm `inheritFocus`.
6. **Các cue mới có thể replay sau load:** cue mask server lưu NBT, đánh dấu trước playSound. Save cũ không có mask được migrate theo T/body identity: bỏ cue đã qua, cho phép cue tương lai. Ground anchor có dimension, reject anchor của world khác.
7. **Layer/procedural pose tranh bone:** movement/skill/flight không sở hữu bone khi linked materialize; death/farewell vẫn ưu tiên. Model không áp free-look/Molang/dynamics lên pose cánh authored. Nameplate/shadow không lộ thân ở alpha0.

## VFX/SFX và phần dùng fallback

- Ground seal mở 20–40; seal nổi xuất hiện từ40/60; portal lên70% từ60–80, giữ khi WAIT100. Sau body add, aperture lên100% trong M0–10 và tan M24–40. Shenron alpha giữ1 tới120 rồi giảm; Lindver dùng đúng smoothstep M/40, scale0.72+0.28×alpha.
- Preview R chỉ là portal, không có entity/silhouette. Sau add, portal ở chân body thật; endpoint nhận năng lượng từ `UpperBody`, H từ `right_hand` và normal lòng bàn tay. Chuyển R→B trong bốn tick. Beam Bézier có basis dự phòng cho hướng đứng và bỏ khi distance<0.15; không damage/knockback/hút/va chạm.
- Dùng **glyph/vector vortex bằng mesh**, không tạo các PNG atlas được đề xuất trong đặc tả. Dùng **vanilla SFX fallback**: enchantment table0, amethyst20, wither tại add thành công, enderman110, dragon flap120, beacon140. Không tham chiếu OGG vắng; **không thêm hum loop** (đặc tả cho phép bỏ fallback loop). Không phát SFX từ cả server lẫn renderer.
- Một RenderType mesh depth-tested từ shared VFX, không post-process, camera/FOV lock hoặc shader mới. Portal có nền alpha thấp, không mặt đen opaque che body. Chính body thật được tint silhouette; không render body đặc lần thứ hai/thứ ba.
- LOD gần 48 segment/rim, 36 glyph, beam16–48 segment; Medium24 và Low12 segment/rim, giảm glyph/ribbon trước. Tối đa ba encounter mesh gần camera trong128 block; actor/body vẫn theo lifecycle thật. Không scan world mỗi render frame, không effect entity/trail history.
- Nhánh particle trang trí server của invocation đã được thay bằng mesh: không còn vòng18 điểm/2t, spark/4t, FLASH/180 END_ROD breach hoặc PORTAL/3t của nhánh cũ. Không sửa particle combat khác.

## Kết quả kiểm thử

| Kiểm tra | Kết quả và phạm vi |
|---|---|
| Build thường/unit | PASS — 118 JUnit, không failure/error; log `build/invocation-final-build.log` |
| Cinematic GameTest | PASS — 18/18; log `build/invocation-gametest-final.log` |
| Phase 4 native GameTest | PASS — 5/5; đủ 14 executor, Ultimate100t charge/60t fire/lock90, pursuit/target swap và independent AI có hành động thật; `build/invocation-phase4-regression.log` |
| Ground thấp, owner đang ở trên cao / trần thấp | PASS server: S giữ nguyên, body xuất hiện ở ground thấp hơn khoảng40 block; test đường hầm2,5block buộc chọn chỗ chứa được body3block trước add; cùng UUID tới handoff |
| WAIT_GROUND | PASS: ít nhất200 world tick giữT100/frame5s/visible, không body UUID hoặc breach; cung cấp nền lại thì đúng một body và 40t materialize |
| Add cancellation | PASS: event hủy lần add đầu; rollback cả UUID lẫn last-pos, retry sau đó thành công, breach1 lần |
| WAIT_BODY/recovery | PASS: unload giữaT121, giữT/UUID60t, load lại đúng body; HP700/shield3500 không bị hồi khi recovery/handoff |
| Save/reload | PASS: T10/87/111/139; mask cũ ở87 và anchor sai dimension được kiểm tra; metadata chứa generation/T/owner UUID/latch |
| Tick order | PASS: nhiều body tick tại owner139 không tự mở AI; owner140 mới release. Body snapshot139 load sau owner140 được release với focus còn hợp lệ |
| Identity/death | PASS: hai owner không bind nhầm body; 140 không phải victory; death receipt đúng cặp đưa một encounter sang farewell/Phase5, encounter kia tiếp tục độc lập |
| Admin kill giữa materialize | PASS: ngoại lệ generic kill giữ nguyên, xóa latch/remaining trước farewell và vẫn vào Phase5 awakening |
| Asset/parser | PASS: 7s/32bone và2s/198bone, numeric channel/easing/order hợp lệ, parser GeckoLib thật không có duration âm/NaN; mọi channel M40 về B0 |
| Clip cũ | PASS hash: tất cả clip cũ của hai file giữ nguyên; audit P2/P3 cũng đạt |
| FK chân Shenron offline | PASS toán học trên nền phẳng: trượt tối đa0,00000497 block; lún tăng thêm0,00022940 block, lấy mẫu0,25t trên toàn140t |
| Client thật/cleanup | PASS chạy/quay: 300 PNG/bốn take; assertion không còn encounter state từt144. Không thấy exception asset/bone/buffer mới |
| JAR | PASS — không chứa class preview/GameTest hoặc template empty.nbt của fixture |

FK không thay thế đo clearance/va chạm mesh trong Blockbench/client. Metadata/NBT GameTest không phải hai client mạng thật. Các log có nhãn multiplayer của suite cũ là kịch bản server, không phải nghiệm thu hai máy kết nối.

## Artifact

- `build/libs/shenronvoid-0.1.0.jar`.
- `build/phase4-invocation/invocation-four-angles.avi`: MJPEG 960×540/10fps,30giây, **không audio**. Các file riêng `invocation-front.avi`, `invocation-side.avi`, `invocation-upper.avi`, `invocation-height.avi`:7,5giây/góc.
- PNG trong `build/phase4-invocation/frames/`. Góc height cuối dùng camera xa hơn để thấy đủ hai actor chênh34block, không đổi FOV. Camera/platform/daytime/spectator chỉ nằm trong fixture opt-in ở world copy `build/invocation-client`, không có trong JAR.
- Log client `build/invocation-client-final.log`, `build/invocation-height-client.log`. Assertion/FPS trong `client-four-takes-checks.txt` và `client-checks.txt` dưới thư mục artifact. FPS35–52 ở các góc gần và43–48 ở góc height cuối khi ghi PNG; **không phải benchmark**. Có lỗi OpenGL generic tương tự baseline GD04B/GD05B; chưa truy nguyên GPU/driver, không tuyên bố đạt một ngưỡng GPU frame-time.

## Còn cần nghiệm thu thủ công

- Tay đặt lên ngực/duỗi về portal, clearance giáp/cổ tay, chân trên nền dốc, tóc/màng cánh/vũ khí ở mọi góc gần; mức độ tự nhiên của silhouette và seam idle cuối. Chưa khẳng định khớp mỹ thuật100%.
- Mix vanilla SFX/nhạc/resource pack và pause; video không thu audio. Chưa có texture rune/portal/ribbon hoặc OGG invocation riêng như bộ asset đề xuất.
- Hai client thật/late join tại10/87/100/111/139, packet trễ, chunk unload thật theo entity storage, reconnect và resource reload. Đã có guard/reset nhưng chưa chạy hết ma trận mạng.
- Chuyển dimension thực tế, entity scale tùy biến, fallback focus rất xa, R≈S, nền bị sửa liên tục và ba encounter đồng thời với All/Decreased/Minimal. Reject dimension trong NBT đã test, chưa thay thế bài test chuyển dimension runtime.
- Đếm draw/triangle/packet/MSPT/GPU trong scene chuẩn. Kiểm tra FPS trong lúc capture không chứng minh hiệu năng production hoặc mọi tình huống visual leak.

Lệnh chạy lại:

```powershell
node src/test/node/phase4-invocation-assets.cjs
node src/test/node/phase4-invocation-regression.cjs
.\gradlew.bat -I src/test/cinematic.gradle runGameTestServer --offline
.\gradlew.bat -I src/test/phase4.gradle runGameTestServer --offline
.\gradlew.bat -I src/test/invocation-preview.gradle runClient --offline
.\gradlew.bat build --offline
```

Fixture preview cần world copy riêng và options trong `build/invocation-client`; không dùng save cá nhân. Chạy riêng cảnh height bằng `-PinvocationPreviewStart=3`. Không tuyên bố nghiệm thu100% từ các test trên.
