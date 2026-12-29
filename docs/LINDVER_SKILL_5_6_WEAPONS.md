# Lindver Skill 5/6 — weapon synchronization

## Nguyên nhân xác định từ code

`LindverCombatController` ánh xạ ID 5 sang `LindverSwordStormSystem` và ID 6 sang `LindverFallingSwordSystem`. Hai system sinh đúng entity Lindver (`LindverMagicSwordEntity`, `LindverFallingSwordEntity`); lỗi nằm ở hai GeoModel: cả mesh, texture và animation đều trỏ tới `shenron_giant_sword`. Renderer còn dùng AutoGlowingGeoLayer với bộ asset đó.

Vũ khí Lindver hiện có là nhánh `Weapen` trong `geo/entity/lindver.geo.json`, gồm 15 bone/109 cube, dùng atlas `textures/entity/lindver.png` (512×512). Nhánh này có parent `AllBody_Molang`, không phải bone tay. `BladeLocator` nằm dưới `RightHand`. Animation tay thay đổi mà không có constraint sẽ khiến vũ khí độc lập với tay.

## Sửa đổi

- Tách nguyên nhánh `Weapen` sang `lindver_weapon.geo.json`: chỉ dịch tọa độ để pivot cầm nằm tại gốc. Giữ toàn bộ cube, rotation, kích thước, UV, hierarchy con và texture gốc. Không sửa rig/model/texture cơ thể, không tự vẽ vũ khí mới.
- `LindverWeaponDefinition` là nguồn chung cho resource, tên bone, bounds, scale charge, độ lệch grip và tâm VFX. Hai GeoModel chỉ dùng định nghĩa này. Animation resource riêng rỗng vì entity vũ khí dùng transform server và controller STOP, không mượn animation Shenron.
- Bỏ AutoGlowingGeoLayer khỏi hai renderer; không truy xuất glowmask/particle vũ khí Shenron. Giữ các particle vanilla và màu Lindver vốn có trong system.
- Trong đúng bốn pose `STORM_RISE`, `STORM_HOVER`, `FALL_CHARGE`, `FALL_RELEASE`, ràng buộc grip `Weapen` vào transform `BladeLocator` đang được animation điều khiển. Tính từ bone hiện tại, không đọc tracked matrix của frame trước. Tái sử dụng ProceduralPoseSnapshot để reset khi đổi entity, ngắt chiêu hay thoát pose. Bỏ qua chết, summoning, Ultimate, late skill và Phase V shadow. Không thêm layer cầm vũ khí thứ hai và không đổi hierarchy của model.

| Chiêu | Đồng bộ vũ khí và gameplay |
|---|---|
| 5 — Sword Storm | Giữ 8 entity server, rise 24 tick ảo, bắn tại 45/50/55/60/65/70/75/80, kết thúc channel 104. Renderer dùng polearm với scale 0.45 (tăng 1.8 lần so với bản 0.25); tổng chiều dài khoảng 1.78 block. +Y là mũi. Dịch model để mũi nằm tại vị trí projectile được server sweep; giữ yaw/pitch theo ray đã khóa, không homing mới. |
| 6 — Falling Sword | Giữ charge 120 tick, pose release từ tick 110, quỹ đạo rơi, AoE và damage cũ. Scale logic charge vẫn 0.14→1.35; hình ảnh nhân riêng 1.6, đạt scale 2.16 và tổng chiều dài khoảng 8.55 block khi tích đủ. Dịch grip để mũi polearm đi theo đúng mũi logic đang dùng, không kéo giãn mesh. Khi dissolve 18 tick, mũi tiếp tục nằm tại contact. Tâm VFX charge và dissolve dùng cùng hệ số phóng lớn. |

Giữ nguyên damage, cooldown, hitbox, tốc độ/quỹ đạo server, Rage, Death Mark, AI, số entity và quy tắc cleanup. Vũ khí đã release vẫn được hoàn thành quỹ đạo theo cơ chế hiện có; death/unload/cancel dọn theo system cũ. Client không tạo projectile hoặc tự gây damage. Không sửa code/asset của Shenron Phase I–III, V hay cinematic. Không xóa hoặc sửa clip animation Lindver hiện có trong lần sửa này.

## Kiểm thử và giới hạn

- `compileJava processResources test build --offline`: **PASS**, Java 21, **161 JUnit test**, 0 failure/error/skipped.
- `LindverWeaponPoseTest`: 1.000 bộ rotation/translation qua nhiều parent; grip và ba trục hướng khớp dưới sai số 0.0001 model unit; snapshot khôi phục pose khi ngắt/đổi entity.
- `node src/test/node/lindver-weapons.cjs`: **PASS** đối chiếu đủ 15 bone/109 cube với nguồn, UV và kích thước atlas, bounds tip/heel, 325 hướng bay và mũi cố định khi dissolve; không có dependency vũ khí Shenron trong hai đường thực thi.
- `node src/test/node/lindver-import.cjs`: **PASS**, bộ tài nguyên/animation trước đó vẫn phân giải được, không mất clip.
- `-I src/test/lindver-weapon.gradle runGameTestServer`: **4/4 PASS**: 8 vũ khí Skill 5 được phóng và cleanup; Skill 6 charge/impact damage hai thành phần đúng một lần và dissolve; cleanup khi ngắt/xóa caster; AI Phase IV tự chọn được cả 5 và 6.
- Lần GameTest đầu có lỗi trong fixture: sau khi ép chiêu kết thúc, helper khôi phục AI và bắt đầu lượt tiếp theo, làm phép đếm entity lẫn hai lượt. Đã cô lập hai ca ép chiêu bằng NoAI trước khi lưu fixture; ca AI tự nhiên vẫn bật AI riêng và đã qua.
- Đã thử skill `ij-debugger`: không có session sẵn; launcher IntelliJ thoát với `No test functions were given!`, không thu được runtime value từ logpoint. Đã gỡ logpoint của agent, giữ nguyên breakpoint người dùng và dùng GameTest qua Gradle thay thế.
- **Chưa kiểm chứng hình ảnh trong client, nhiều góc nhìn hoặc multiplayer thực tế.** Các kiểm tra toán học và GameTest server không chứng minh hết việc xuyên người/pose đẹp/đồng bộ mạng khi client lag. Không tuyên bố đã xem và nghiệm thu trong game.

Log runtime: `build/lindver-weapon-gametest-run.log`; JUnit: `build/reports/tests/test/index.html`.

## File của lần sửa này

- `src/main/java/com/bich/shenron/entity/LindverWeaponDefinition.java` (mới)
- `src/main/java/com/bich/shenron/entity/LindverFallingSwordEntity.java`
- `src/main/java/com/bich/shenron/combat/LindverFallingSwordSystem.java`
- `src/main/java/com/bich/shenron/client/animation/LindverWeaponPose.java` (mới)
- `src/main/java/com/bich/shenron/client/model/LindverGeoModel.java`
- `src/main/java/com/bich/shenron/client/model/LindverMagicSwordGeoModel.java`
- `src/main/java/com/bich/shenron/client/model/LindverFallingSwordGeoModel.java`
- `src/main/java/com/bich/shenron/client/renderer/LindverMagicSwordRenderer.java`
- `src/main/java/com/bich/shenron/client/renderer/LindverFallingSwordRenderer.java`
- `src/main/resources/assets/shenronvoid/geo/entity/lindver_weapon.geo.json` (mới)
- `src/main/resources/assets/shenronvoid/animations/entity/lindver_weapon.animation.json` (mới)
- `src/main/resources/assets/shenronvoid/lindver/weapon.json` (mới)
- `tools/extract_lindver_weapon.cjs` (mới; tái tạo asset từ rig hiện có)
- `src/test/java/com/bich/shenron/client/animation/LindverWeaponPoseTest.java` (mới)
- `src/test/node/lindver-weapons.cjs` (mới)
- `src/weaponTest/java/com/bich/shenron/combat/LindverWeaponGameTests.java` (mới)
- `src/test/lindver-weapon.gradle` (mới; test không được đóng gói vào build thường)
- `docs/LINDVER_SKILL_5_6_WEAPONS.md` (báo cáo này)

Các thay đổi chưa commit khác đã tồn tại trong workspace, không thuộc lần sửa vũ khí này.
