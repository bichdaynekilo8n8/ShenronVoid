# Shenron Void animation audit — 2026-11-17

Đã sửa mã nguồn animation; không sửa AI, damage, cooldown, VFX, trigger hay thời lượng gameplay/cinematic. Workspace có sẵn nhiều thay đổi death/world/rendering trước khi bắt đầu; các thay đổi đó được giữ nguyên.

## Kết quả

Kiểm kê đủ **99 clip: Shenron 38, Lindver 57, Giant Sword 4**. Kiểm tra 8 rig JSON: tên duy nhất, pivot hữu hạn, parent tồn tại, không có chu trình. Có [mapping 36 kỹ năng](ANIMATION_SKILL_MAPPING.md), gồm alias, pose Java ghi đè và clip dự phòng. Không tìm thấy bone tham chiếu bị thiếu.

**11 clip JSON được sửa:** 5 clip có thay đổi chuyển động/tối ưu; 6 clip khác chỉ sửa thứ tự timestamp, giữ nguyên ánh xạ thời gian → giá trị. 88 clip còn lại giữ nguyên nội dung; tổng cộng 94 clip giữ nguyên ánh xạ thời gian → giá trị.

| Clip | Thay đổi |
|---|---|
| phase5_awaken | Giữ kneel/support đầu clip. Sửa sáu track tay/khuỷu/cổ tay ở compression: roll không đổi dấu gần 170° khi release 380–386t. Đồng bộ bảng Java với JSON. |
| spear_attack | Làm lại đúng hai nhánh tóc `RightMidSideHair1_1`, `RightSideHangHair_1_3`: motion trễ, overshoot nhỏ, trở về pose đầu. Giữ body, weapon, wing và nhánh con. |
| giant_sword | Bỏ 6.321 key thẳng hàng chính xác: **8.217 → 1.896**. Giữ endpoint, timeline và đường nội suy tuyến tính. |
| injury_punch | Giữ anticipation 80t, impact 84t, end 100t. Sửa follow-through 89t để không nạp lại pose co tay sau đấm; công cụ authoring không tạo timestamp `4`/`4.0`, `5`/`5.0` trùng nhau. |
| absolute_annihilation | Thêm gather/pressure/resolve bất đối xứng và breathing cho clip dự phòng; sửa dấu pitch/yaw tay Java theo GeckoLib. Java vẫn sở hữu pose live theo charge clock đồng bộ. |
| phase4_invocation, throat_grab, phase3_clones, tornado_field, reflect_shield, death_cinematic | Sắp lại **150 track** theo timestamp tăng dần; key nguyên có `.0` để JS serializer không đẩy lên trước key phân số. Không đổi giá trị hay thời điểm. |

## Nguyên nhân hệ thống và cách sửa

1. **Thứ tự key JSON là dữ liệu runtime.** `BakedAnimationsAdapter.getKeyframes` của GeckoLib 4.8.4 duyệt insertion order, không sort. Key nguyên đứng trước key phân số tạo segment âm/sai tiến trình. Test mới dùng Gson/parser GeckoLib thật, không chỉ evaluator Node đã sort.
2. **Local Euler clamp sai quy ước dấu.** `stabilizeHumanoidRig` giới hạn elbow/knee dương sau khi GeckoLib đảo X/Y Bedrock, làm mất độ gập hợp lệ. Đã bỏ bộ clamp; không áp thêm giới hạn góc hàng loạt.
3. **Procedural pose lọt vào frame/entity kế tiếp.** Snapshot phục hồi rotation/position/scale/visibility trước lượt GeckoLib mới ở hai model chính. Death → gaze → procedural được tháo theo thứ tự ngược. Render lặp cùng instance/time giữ pose đã compose, đúng early-return GeckoLib; đổi rig làm mất hiệu lực cache.
4. **JSON/bảng Java khác easing.** `easeinoutquint` GeckoLib là hàm lũy thừa từng nửa, khác smootherstep. Sửa Phase 5/Farewell và generator cho cùng interpolation; test parity tại key/subframe dùng easing GeckoLib thật.
5. **Sword cancellation blend về rest pose.** Nay blend về pose controller hiện tại; weight 0 giữ pose đó. Sword model đặt lại root mỗi render. Blade live vẫn theo wrist/grip và clock hiện có, không thêm controller render trùng.
6. **Handoff death thường lệch nhẹ.** Root đầu fall đổi .20 → .23 rad, khớp cuối charge. Sovereign death vẫn sở hữu pose cuối cùng và không bị clamp; không sửa timeline death.
7. **Celestial giữ hai tay giống nhau quá lâu.** Đổi procedural arms thành một tay giữ invocation, tay kia gather/direct/resolve theo các mốc scene age hiện có, có breathing nhỏ. Clock 600t, release envelope và VFX được giữ nguyên; chưa xác minh trực quan pose mới này trong client.

## Controller và renderer

Đối chiếu Shenron movement/death/awakening/attack; GeoModel, Phase5Pose, AwakeningGazePose, SovereignDeathPose, SwordPoseApplier; model shadow/sword và held-sword. Attack trigger vẫn được server hủy ở biên cinematic như trước. Giữ transition timing để tránh dịch hit frame chưa đo trên client thật.

Đối chiếu Lindver movement/early/mid/late/ultimate, spear/impale/parry/claw, materialize và wing cuối cùng; GeoModel, Farewell, secondary motion, WingAnimationSystem. Wing chỉ sở hữu wing bones, dùng life_time để không reset nhịp flap, dừng khi summon/death. Giữ hệ thống server chọn wing mode. Kiểm tra loop Molang sin/cos/clamp với ba life_time; chưa mô phỏng packet loss.

Renderer giữ yaw chung, Laser aim và VFX hiện có. Không sửa renderer/VFX sẵn có của người dùng. Các rig shade/analytic sword reuse mesh đã đối chiếu ở source; nhiều client render đồng thời chưa được quan sát.

## Kiểm thử

- `gradlew.bat compileJava test --offline`: **PASS, 158 test, 0 failure**. JDK 21, GeckoLib 4.8.4 từ cache dự án. Gồm regression wing, secondary motion, sword, injury, Final Rage hiện có.
- `AnimationCompositionTest`: parser GeckoLib bake đủ 99 clip, không rớt clip, timestamp tăng nghiêm ngặt/không trùng, segment không âm; parity JSON/Java; phục hồi giữa entity/render pass; cancellation sword.
- `node src/test/node/animation-rework.cjs`: **PASS**, 18.500 mẫu key/subframe, 2.711.897 global bone transform hữu hạn, 42.966 so sánh đường sword trước/sau, 1.604 kiểm tra SAT hand/wrist–torso Phase 5 ở 15–20s. Kiểm tra loop gồm Molang life_time. Evaluator offline không thay thế renderer.
- Asset/FK checks Phase 2, Phase 3, Phase 4 invocation: **PASS**. Guard archive được đổi sang so sánh dữ liệu clip ngoài phạm vi với HEAD, chấp nhận timestamp canonical và các clip được phép sửa; không bỏ các kiểm tra support/foot.
- `phase5-rebirth-assets.cjs`, `sovereign-death-assets.cjs`: **PASS**; bài asset chung kiểm tra 68 JSON, 210 PNG CRC/inflate.
- `phase5-rebirth-regression.cjs`: **FAIL có sẵn**, tại hash `ShenronPhase5Rules.java`; tái hiện khi đọc source từ HEAD trước sửa. Không cập nhật hash gameplay để che lỗi; giữ nguyên file test này.
- `tools/rework_animation.cjs` chạy lại không đổi byte asset/table: **PASS idempotent**. Inventory tại `build/reports/animation/inventory.json`, tái tạo bằng `node tools/audit_animation.cjs --json`.

## Giới hạn còn lại

Đã xem dựng hình khối offline trước/sau Phase 5 tại `build/reports/animation/phase5-contact-sheet.png`. Đây là một góc chiếu, không texture/armor/renderer hay gaze procedural cuối cùng. SAT chỉ kiểm tra hand/wrist–torso đoạn đã sửa, không chứng minh mọi mesh không xuyên nhau.

Chưa chạy preview client Minecraft hoặc phiên multiplayer có render. Cần kiểm tra trực quan toàn bộ clip, combo transitions, head gaze cùng armor, wing/hair khi nhiều boss/shade cùng hiện, packet delay/late tracking và địa hình. Chênh lệch cast/clip và các gesture dùng chung nêu trong mapping được giữ nguyên. Không tuyên bố mọi kỹ năng có motion riêng hay đã hết lỗi animation.

## File thay đổi trong đợt này

- Hai JSON `animations/entity/shenron_phase1.animation.json`, `lindver.animation.json`.
- `client/model/ShenronGeoModel.java`, `LindverGeoModel.java`, `ShenronGiantSwordGeoModel.java`.
- `client/animation/ProceduralPoseSnapshot.java` (mới), `ShenronPhase5Pose.java`, `LindverFarewellPose.java`, `ShenronSwordPoseApplier.java`.
- `tools/build_void_sovereign_assets.py`, `rework_animation.cjs`, `audit_animation.cjs`, `animation_math.cjs`.
- `src/test/java/com/bich/shenron/client/animation/AnimationCompositionTest.java`, `src/test/node/animation-rework.cjs`; ba asset test Phase 2/3/4.
- Báo cáo này và mapping 36 kỹ năng.

## Tham khảo

Áp dụng nguyên tắc pose gốc độc lập, anticipation/action/recovery, secondary motion và một chủ sở hữu mỗi lớp. Không sao chép tài nguyên/model/keyframe mod khác.

- [GeckoLib 4 controller order/transition](https://github.com/bernie-g/geckolib/wiki/The-Animation-Controller-%28Geckolib4%29); source JAR 4.8.4 local: GeoModel, AnimationProcessor, EasingType, BakedAnimationsAdapter.
- [Blockbench transform spaces/pivot](https://blockbench.net/wiki/guides/blockbench-overview-tips/), [animation expressions](https://blockbench.net/wiki/guides/animation-expressions/).
- [Mowzie's Mobs Frostmaw](https://github.com/BobMowzie/MowziesMobs-Public/blob/main/src/main/java/com/bobmowzie/mowziesmobs/client/model/entity/ModelFrostmaw.java): chuỗi action/recovery và motion phụ.
- [Cataclysm Ignis](https://github.com/lender544/new1.20.1/blob/master/src/main/java/com/github/L_Ender/cataclysm/client/model/entity/Ignis_Model.java): khôi phục default pose trước animate.
- [BMD Gauntlet](https://github.com/barribob/bosses-of-mass-destruction/tree/master/src/main/kotlin/net/barribob/boss/mob/mobs/gauntlet): đã xem cây AnimationHolder/CodeAnimations/Action. Web cache không tải được hai file animation; chưa kiểm tra implementation chi tiết của mod này.
