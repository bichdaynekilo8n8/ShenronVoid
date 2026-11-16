# Giai đoạn 02 — Cinematic timeline & synchronization

Nguồn đối chiếu: `E:/DOWNLOAD/Audit_Awakening_Cinematic_GD01.md` và repository hiện tại. Không sửa asset, rig, HP/shield/damage, AI, cooldown hoặc executor của 36 kỹ năng.

## Nguyên nhân và bản sửa

| Audit | Nguyên nhân | Sửa nền tảng |
|---|---|---|
| F01 | Renderer/core dùng predicate combat nên tự chặn ritual P5 | `shouldRenderSovereign()` là predicate trình diễn riêng; combat vẫn suppressed. Chỉ khôi phục đường render hiệu ứng đã tồn tại. |
| F02 | Cả save và load ánh xạ AWAKENING thành Phase 2 hoàn tất | Lưu đúng phase, elapsed và anchor; khôi phục bất tử/noGravity theo trạng thái đang chạy. Save cũ đã thành Phase 2 vẫn hoàn tất, không đoán/replay tiến trình đã mất. |
| F03 | P2/P3 thiếu elapsed metadata, P2/P3/P4 chỉ phát trigger một lần | Chuyển chính hai counter cũ sang SynchedEntityData; một controller lấy clip/seek từ state và elapsed. Không tạo FSM hay elapsed counter thứ hai. Hold frame cuối chờ server bàn giao, không tự kết thúc trạng thái trên client. |
| F04 | t100 phát SFX trước khi thử spawn; retry không tăng tick nên phát lại | Resolve/commit Lindver trước; commit tick rồi mới phát milestone. Tick đã lưu là receipt, không cần latch timeline trùng. |
| R05 | Không có nền an toàn thì không thể tạo body hợp lệ | Giữ chờ tại t100; retry có throttle cũ, không phát milestone thất bại, không ép spawn vào void. Khi nền có lại thì tiếp tục. Không tuyên bố đường bị blocked vẫn hoàn tất trong 140t. |
| R06 | Temporal bỏ entity tick: counter và movement cinematic bị chậm | Hook skip hiện có chỉ tiến công việc cinematic một lần/world tick, dùng timestamp snapshot làm guard. Bù đúng bước nâng người bị bỏ qua; không đổi rate/skip của combat. GameTest đối chứng trước sửa quan sát độ nâng 2,624 so với 4,032 block; test cùng timeline đạt sau sửa. |
| R07 | Movement và clamp rig vẫn ghi bone trong invocation P4 | Cinematic sở hữu full-body, movement dừng; rig stabilization bỏ qua cả P4. Reset transform rest ở biên trình diễn; death ưu tiên hơn cinematic, Final Rage không nhận cinematic pose. |
| R09 | Metadata lặp/lùi có thể emit souls cùng interval nhiều lần | Giữ high-water mark theo thực thể client bằng weak map; chỉ interval hiện tại, không replay backlog khi late join. |
| Rage | Stale P5 awakening metadata có thể lấy lại NoAI/physics khi Rage reload | Xóa progress awakening không còn hợp lệ khi vào/khôi phục Rage. Giữ nguyên clock 400 world tick, combat và death sequence gốc. |

P5 commit remaining trước SFX để một save được thực hiện từ callback âm thanh cũng thấy milestone đã đi qua. Các one-shot khác tiếp tục dùng tick/state đã commit. Đây không phải journal bảo đảm exactly-once khi process crash giữa hai lần world-save.

## Clock và vòng đời

- P1→P2: 200t; P2→P3: 400t; P3→P4: 100+40t trên đường spawn hợp lệ; P4→P5: 400t gồm farewell; Rage: clock 400t riêng, không khóa combat.
- NBT giữ completed work; snapshot được tái neo khi load, không cộng thời gian chunk không tick vào tiến trình.
- Spawn/tracking metadata đủ dựng kind + elapsed. Nội suy chỉ là view, giới hạn extrapolation 2t + partial; không thay phase client.
- UUID owner/body và receipt chết/discard giữ cơ chế cũ. Countdown materialize của body bám tiến trình owner; owner chưa resolve thì giữ chờ thay vì mở combat sớm.
- State trình diễn không có registry/ticket server mới. Client souls dùng weak keys và bỏ entry khi đổi level, entity bị loại bỏ hoặc ritual kết thúc; overlay tiếp tục kiểm tra thực thể hợp lệ.

## File production đã sửa/thêm

- `entity/ShenronBossEntity.java`: metadata, NBT, clock/seek, milestone, guard Rage.
- `entity/LindverEntity.java`: materialization theo owner hiện có.
- `mixin/ServerTemporalEntitiesMixin.java`: hook cinematic ở bước bị temporal bỏ qua.
- `combat/ShenronCinematicPresentation.java` (mới): phép nội suy và chọn interval thuần, không scheduler/FSM.
- `client/model/ShenronGeoModel.java`: bone ownership/reset, bỏ clamp cinematic P4, shared progress.
- `client/renderer/ShenronBossRenderer.java`, `ShenronSovereignRenderer.java`, `client/renderer/layer/ShenronSovereignCoreLayer.java`: shared progress và render gate đúng.
- `client/event/ShenronAwakeningClientEvents.java`, `ShenronPhase5SkyEvents.java`: shared clock và dedup souls.

Các đường dẫn trên tương đối với `src/main/java/com/bich/shenron/`. Không thay JSON animation, texture, shader hoặc nhạc.

## Kết quả kiểm thử

| Nhóm | Kết quả |
|---|---|
| Baseline `gradlew test --offline` trước sửa | PASS |
| Build artifact và unit/regression, gồm 2 test presentation mới | PASS — 109 tests, 0 failures/errors |
| GameTest cinematic mới | PASS — 9/9 |
| GameTest Phase 4 hiện có | PASS — 5/5 |
| GameTest Phase 5/Sovereign/Final Rage hiện có | PASS — 7/7, có logic multiplayer bằng FakePlayer |
| `git diff --check` | PASS |

GameTest mới kiểm tra reload 25/50/75% ở từng timeline, NBT/UUID/anchor, metadata snapshot cho late tracking, partial tick, handoff/HP/shield/locks, milestone SFX, owner/body load lại, retry không có nền, timeline P3 dưới field 23/30, độ nâng đối chứng, và Rage reload với stale awakening metadata.

Lệnh chạy:

```powershell
.\gradlew.bat build --offline
.\gradlew.bat -I src/test/cinematic.gradle runGameTestServer --offline
.\gradlew.bat -I src/test/phase4.gradle runGameTestServer --offline
.\gradlew.bat -I src/test/phase5.gradle runGameTestServer --offline
```

Log: `build/cinematic-gametest.log`, `build/cinematic-phase4-regression.log`, `build/cinematic-phase5-regression.log`; JUnit report: `build/reports/tests/test/index.html`. GameTest sources chỉ được đưa vào source set khi opt-in, không nằm trong JAR release.

## Chưa chạy / giới hạn bằng chứng

- Late join được kiểm tra bằng chính SynchedEntityData snapshot; chưa có client thật để kiểm chứng GeckoLib render, đồng thời nhiều góc nhìn hoặc độ trễ packet thực tế.
- Unload/load đi qua removal reason `UNLOADED_TO_CHUNK` và entity NBT thật; chưa thử restart toàn server hoặc ép unload chunk vật lý xuống đĩa theo mọi thứ tự. Test body trước owner đã chạy; không coi đó là bao phủ mọi thứ tự chunk I/O.
- Multiplayer FakePlayer kiểm tra server bookkeeping/combat; không thay thế hai/ba client render thật.
- Chưa benchmark FPS/MSPT/packet/particle, shader/resource reload hoặc nghe waveform SFX.
- R08 (LOD/giảm particle Phase 3) và R10 (chọn texture release) giữ nguyên vì giai đoạn này không nâng đồ họa/thay hiệu ứng.
- Đã thử skill `ij-debugger`: cấu hình IDE GameTestServer không nạp source set opt-in, dừng với `No test functions were given!`; logpoint vừa tạo đã được gỡ. Bằng chứng runtime dùng Gradle GameTest với NeoForge/mixin thật, không nhận là đã thu được debugger trace.

Không tuyên bố đã kiểm chứng đồng bộ hình ảnh multiplayer 100% hay exactly-once khi crash.
