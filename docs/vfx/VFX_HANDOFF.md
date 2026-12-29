# ShenronVoid Cinematic VFX Engine 2.0

## Prompt 4 · Skyfracture Relic

### Profile, socket và material

| Nguồn | Material và asset | Chuyển động |
| --- | --- | --- |
| Abyssal | `SOUL_ENERGY`, `SOFT_SMOKE`, OBJ `abyss_core`, map `abyss_flow` và `abyss_trail` | Lõi tối kéo dài, wisp hữu cơ, nhịp tim và sương mỏng quanh thân. Ribbon thu về `abyssal_socket`. |
| Destruction | `PLASMA`, OBJ `ruin_core`, map `ruin_flow` và `ruin_trail` | Lõi nén, dải plasma đỏ/cam có nhịp ngắn, ba luồng chiết xuất từ Wither và tro nóng. Ribbon thu về `destruction_socket`. |
| Eternity | `COSMIC`, OBJ `eternity_core`, map `eternity_flow` và `eternity_trail` | Cung nâng cao, hai dải xoắn, halo tinh vân và bụi tím. Ribbon thu về `eternity_socket`. |
| Silver / hợp nhất | `MAGIC_RIBBON`, map `silver_flow` và `silver_trail`, OBJ `silver_core` và `convergence_core` | Mảnh bạc và lõi hội tụ trước pickup. Ba màu giữ orbit riêng đến trước flash. Lõi giữa cập nhật theo ba bit năng lượng trên item. |

`RelicEnergyRender` dùng material có depth test của Foundation và atlas `shared/motion`. LOW giảm mật độ mẫu và lớp xoắn phụ. Cả hai lớp ribbon chính, lõi và điểm cuối vẫn được vẽ. Mask trên GeckoLib đi theo `RelicComponents.ENERGY`, với accent riêng cho tín hiệu khóa và hấp thụ. Capture giáp từng Relic seal và tay, làm mới theo frame. AWAKENING nhận vị trí Relic ban đầu từ packet và socket pose từ `GuardianAwakeningVfx`. ABSORPTION lấy socket live hoặc archive của Boss, sử dụng điểm server nếu chưa có pose khớp UUID. Relic cất trong inventory dùng vị trí thân của người mang cho hiệu ứng ngoài thế giới.

Giữ bộ geo, clip `animation.skyfracture_relic.assembly`, glow/seal atlas, OBJ lõi và các cue audio hiện tại. Không cần texture hoặc OBJ mới. Các OBJ `*_flow` còn trong thư mục resource và registry cũ. Relic dùng flow/trail PNG để dựng ribbon theo đường cong. Distortion của hội tụ tiếp tục qua giới hạn capability của `FractureLens`.

### Effect IDs và timeline

ID trong bảng gọi được bằng `/shenvfx relic preview <id>` trên bản dev. Cả chuỗi dùng `/shenvfx relic gallery`, dừng bằng `/shenvfx relic stop`. Có thể cầm Relic thật để kiểm tra góc nhìn, tay và glowmask trong gallery. Gallery dùng receipt cục bộ với Boss giả lập để so hình giữa các profile trong một world.

| ID | Nguồn thời gian và mốc hình ảnh |
| --- | --- |
| `formation` | `FracturePacket.Scene`, mảnh hội tụ, clip lắp ráp từ tick 232, pulse 417–440. Projection dừng khi item đã tạo hoặc được nhặt. |
| `pickup` | `CLAIM` 44 tick, lõi bạc theo cung 5–36, khóa tại item 24–44. |
| `abyssal_target`, `destruction_target`, `eternity_target` | `RELIC_TARGET` 48 tick. Các packet làm mới cùng link giữ nhịp pulse trên Boss. |
| `abyssal_resonance`, `destruction_resonance`, `eternity_resonance` | `RELIC_CHANNEL` 200 tick, nạp từ 20, đầu luồng đi 51–100, nhánh lan 101–141, bloom 174–196, fade 192–200. |
| `channel_cancel` | `RELIC_STOP` hoặc mất actor đã được theo dõi. Luồng thu theo cung cũ trong tối đa 12 tick và dừng các âm thanh lặp. |
| `abyssal_awakening`, `destruction_awakening`, `eternity_awakening` | `AWAKENING` 168 tick. Infusion và transform theo `GuardianAwakening`, burst 108/111/116, reveal theo rig hiện tại. |
| `abyssal_absorption`, `destruction_absorption`, `eternity_absorption` | `ABSORPTION` 240 tick. Chiết xuất và tạo lõi 0–78, kết thúc các dòng cấp ở 124, chuyển lõi 120–210, khóa 196–223, dissolve 219–240. |
| `final_convergence` | `FINAL_CONVERGENCE` 140 tick. Orbit mở 20–47, nén 71–105, pulse và lõi hợp nhất 108–140. Handoff tới Gateway đọc mask đã đồng bộ. |

`RelicCinematics` quản lý cache theo phiên receipt. Ba hàm `RelicVisualPath.channelPoint`, `absorption` và `convergence` cung cấp vị trí lấy mẫu theo partial tick. Đầu stream và audio dùng cùng quỹ đạo. Các điều kiện progression, thành phần item, thời lượng và định dạng packet tiếp tục do server hiện tại quản lý.

### Kiểm thử Relic

- Gradle offline `build` và `py -B tools/check_relic_vfx.py --jar build/libs/shenronvoid-0.1.0.jar` đạt. Kiểm tra 16 cảnh preview, 31 texture, UV của 5 OBJ lõi, 77 sound file, quan hệ cha con của socket và 5 hằng timeline. Các bài kiểm tra static của Shared và Boss cũng đạt.
- Gallery Vanilla chạy đủ cảnh trong một world. Fixture phát các receipt mô phỏng và thêm một receipt `ABSORPTION` qua kết nối tích hợp khi Warden thật chết. Lượt gallery ghi ảnh LOW của Eternity và ba profile. Các lượt đầu phát hiện fixture chưa gắn seal hợp lệ sau khi thiết lập custody, nên phần kiểm tra gắn Relic cần lượt riêng. Ảnh gallery ở `build/relic-vfx-smoke/vanilla-checked/screenshots/`.
- Lượt Vanilla với seal hợp lệ đạt cho pickup, kênh Destruction ở offhand trong first-person và third-person, Abyssal sau khi người chơi đổi tay và vị trí trong lúc hấp thụ, cùng hội tụ với mask 7. Fixture dùng thao tác đổi tay của Vanilla. Ảnh ở `build/relic-vfx-smoke/vanilla-live-slots/screenshots/`.
- Iris và MakeUp Ultra Fast 9.5e chạy đạt bốn cảnh đại diện trên. Lõi giữ màu và các lớp alpha còn thấy trong ảnh. Ribbon plasma mờ hơn ở một số đoạn dưới shader pack này. Ảnh ở `build/relic-vfx-smoke/iris-live-slots/screenshots/`.
- Bản đóng gói cuối giảm bề rộng vòng khóa và bán kính xung bạc khi sát camera. Hai cảnh cận tay chạy lại trên Vanilla và đạt. Ảnh ở `build/relic-vfx-smoke/vanilla-closeups/screenshots/`.
- Giới hạn kiểm chứng gồm tiến trình tự nhiên ở Nether và End, chuỗi Unknown Gateway, multiplayer, các shader pack khác và âm thanh nghe thực tế. Fixture dùng audio driver giả lập. Relic hiện dùng slot tay và inventory của item.

## Prompt 3 · Boss Combat VFX

Manifest nguồn ở [BOSS_EFFECT_MANIFEST.tsv](BOSS_EFFECT_MANIFEST.tsv). Mỗi dòng ghi ID hoặc trạng thái, phase, renderer, marker, socket và lớp hình ảnh đã chuyển. Các phase phụ thuộc điều kiện cast trong combat controller. Cột migration gồm `shared` cho lớp chính đã chuyển, `hybrid` cho shared art bên cạnh cue hoặc mesh riêng và `legacy` cho đường render chưa migrate.

| Boss / profile | Shared | Hybrid | Legacy | Thay đổi đã nối |
| --- | ---: | ---: | ---: | --- |
| Shenron / Silver | 2 | 31 | 22 | Phase 3 beam, Sky Lasers, contact theo packet, heal hai tay, orb collapse, accretion, ward theo slot, Final Rage và một số phase/death beats. |
| Lindver / Shadow | 0 | 14 | 6 | Ultimate tách muzzle và prism server, orb dark core và ribbon, Magic Sword, contact của các chiêu có receipt. |
| Warden / Abyssal | 0 | 27 | 4 | Nhịp tim và charge ở socket đã capture, slash từ tay, Soul Beam, áp suất Sonic và Shockwave trên hazard entities, release aura. |
| Wither / Destruction | 0 | 10 | 5 | Muzzle đọc ba vị trí theo rig, beam chính theo ray server, trail Skull, soul transfer, plasma/ash ở impact và body release. |
| Dragon / Eternity | 3 | 13 | 4 | Muzzle và exhale theo FX bone, crystal laser/heal, Plasma Bolt, Void Orb, Sky Beam, wing/tail trail theo mẫu pose và burst thay particle trang trí hàng loạt. |

Pose đang render đi qua `BossCombatVfx` để dùng geometry và material của shared preset tại partial tick. Cast liên tục và beam giữ clock gốc, radius và điểm cuối từ game. Impact theo packet đi qua Director với key ổn định. Profile có thể override bằng `SharedVfx.Options.withProfile(...)` cho cùng primitive. Prism của Lindver dùng bốn rail và đường viền ở hai đầu để đọc vùng nguy hiểm khi particle giảm. Sky Beam giữ vòng báo theo radius của entity.

Năm HUD dùng palette và phase accent chung. HP, shield, trạng thái, plate và dữ liệu sync đến từ renderer hiện có. Độ sáng phase accent theo tuỳ chọn reduced flash. Dragon dùng renderer Vanilla trong khoảng cache GeckoLib chưa sẵn sàng khi reload, sau đó trở về rig đã thức tỉnh.

### Kiểm thử Boss VFX

- `py tools/check_boss_vfx.py` đạt cho 141 dòng manifest, registry Shenron, Lindver, Warden, Wither, Dragon, 7 FX bones và 18 Dragon clip. Có kiểm tra ba đầu Wither, skeleton Warden/Lindver và socket clips Shenron.
- `py tools/check_shared_vfx.py --jar build/libs/shenronvoid-0.1.0.jar` và Gradle offline `build` đạt. Release JAR chứa các lớp Boss mới. Fixture chỉ có trong thư mục build.
- Phiên Vanilla tích hợp dùng Overworld và End của cùng một save. Fixture phát cast state và packet vào renderer thật. Ảnh ghi lại beam, slash, awakening và phase ở nhóm Overworld, cùng charge, crystal beam và Sky Beam của Dragon trong End. Fixture cũng phát receipt `SILVER_SHOCK`, `DEATH_LANDING` và `REWARD` của Shenron.
- Reload khi Dragon ở trong cảnh phát hiện race của cache animation GeckoLib và đã được sửa. Retest nhắm riêng Lindver Ultimate và Dragon xác nhận renderer ổn định sau resource reload. Ảnh LOW và HIGH của Lindver cho thấy cùng mép cảnh báo và hai đầu prism. Ảnh và log nằm ở `build/boss-vfx-smoke/` và `build/boss-vfx-*.log`.

Giới hạn hiện tại gồm 41 mục legacy và các phần riêng trong những mục hybrid. Các nhánh còn việc gồm Absolute Annihilation, Celestial Annihilation, ritual triệu hồi Shenron, một số weapon/projectile của Lindver và Domain cinematic. Wither có ba charge socket và một ray damage server cho LASER. Ba beam tấn công độc lập cần dữ liệu hướng và contact tương ứng từ server. Smoke test chạy các nhóm đại diện. Các hook contact thêm sau preview nhóm đã qua build và kiểm tra manifest. Kiểm thử từng điều kiện AI, toàn bộ summon/death, HUD linked của Lindver và toàn bộ GUI scale còn thiếu. Shader, multiplayer, portal secondary view và GPU timing thuộc lượt kiểm thử sau.

## Prompt 2 · Shared VFX Effects Library

### Danh mục

Các ID dưới đây có tiền tố `shenronvoid:shared/`. Preset nằm ở `assets/shenronvoid/vfx/effects/shared/`, với `primitive`, `profile`, `size`, `duration`, `fade_in`, `fade_out`, `span` local tùy chọn, `terrain` và quyền vẽ trong portal cùng level qua `portal`.

| ID | Hình ảnh và dữ liệu đầu vào |
| --- | --- |
| `beam` | Nạp tại source rồi phát lõi chữ thập và plasma nhiễu, dùng UV cuộn và contact của server hoặc block raycast. `size` điều chỉnh bề ngang, `range` giới hạn chiều dài. |
| `slash`, `cross_slash`, `radial_slash`, `aerial_slash` | Arc mesh dùng flipbook 8 frame, ribbon thuôn và tan theo tuổi. Trục sweep lấy từ source yaw hoặc vector source → target. |
| `shockwave` | Mặt sóng có texture áp lực, bụi từ bề mặt và mép mở rộng đến `size × scale`. Bản có `terrain` dò độ cao trong tick và ngắt dải ở bậc cao hoặc mặt đất bị thiếu. Có thể tạo preset air bằng `terrain: false`. |
| `orb`, `orb_shadow`, `orb_abyssal`, `orb_destruction`, `orb_eternity` | Orb ma lực, hư vô, linh hồn, lửa và thiên thể. Có nạp, lõi và shell riêng, trail theo vị trí đã lấy mẫu, detonation và dissolve. Tự đi theo cung nếu cấp target, hoặc bám projectile nếu chỉ cấp source. |
| `lightning` | Hai lớp ribbon, nhánh ổn định theo seed và contact. Điểm gãy thân dùng cùng chỉ số giữa các LOD. |
| `aura` | Các dải xoáy theo socket, độ dày và alpha thay đổi theo intensity. Có khoảng hở giữa các dải quanh actor. |
| `smoke` | Flipbook 8 frame theo tuổi mote, phồng dần, lực nổi, drag, nhiễu vị trí và va chạm quét theo quỹ đạo. |
| `stream` | Bézier 4 điểm, wisps xoắn, pulse chạy từ source đến target, mote hội tụ tại socket cuối. Hai socket lấy mẫu độc lập để dùng cho hấp thụ, hồi máu và nghi thức. |
| `portal_rim`, `space_rift`, `portal_surface` | Vành plasma hoặc khe dọc bất quy tắc, mép sáng và tia lửa, có nở và khép lại. Surface là cast độc lập ở cùng socket. `distortion` dùng veil fallback của Foundation. |
| `impact`, `debris` | Flash, dấu trên mặt va chạm, bụi, spark và chip. Dấu định hướng theo normal, màu chip theo map color của BlockState, lượng phát theo force và budget. |

### API và vòng đời

Gọi trên client thread từ packet handler hoặc visual controller. Dùng khóa `(effect, owner UUID, cast)` riêng cho từng lần thi triển, revision tăng dần và thời gian world tick của server. `World`, `Actor` hoặc `Bone` đều dùng được cho cả hai đầu. Với `Bone`, truyền adapter lấy pose từ cache animation hiện có.

```java
var key = new VfxDirector.Key(SharedVfx.id("beam"), ownerId, castId);
var source = new VfxAttachment.Bone(boss, "muzzle", Vec3.ZERO, bonePoseAdapter);
var contact = new SharedVfx.Contact(hitPoint, hitNormal, hitBlockState, 1.7);
var options = SharedVfx.Options.DEFAULT.withContact(contact);
SharedVfx.update(level, key, revision, castStartTick, seed, source, options);
// Khi hết cue hoặc có packet hủy
SharedVfx.stop(level, key, revision + 1, 6);
```

- `Options.DEFAULT` phát một lần theo duration của preset. `Playback.CONTINUOUS` giữ effect đến khi stop hoặc entity bị gỡ. Duration trong chế độ này là thời gian đi tới trạng thái ổn định. Dùng cho aura, stream, portal và beam giữ lâu.
- Duration override nhận 1–12000 tick, 0 dùng preset. `Envelope(start, peak, end, easing)` dùng intensity 0–2, với `LINEAR`, `SMOOTH`, `EASE_OUT`. Scale, RGB, range, LOD, material alpha và seed có thể truyền độc lập.
- `Contact` ưu tiên hơn target socket. Dùng contact gameplay đã xác nhận, đặc biệt với beam xuyên hoặc va chạm entity. Khi thiếu contact, beam và lightning có thể clip block phía client để vẽ. `force` trong khoảng (0, 4], `surface` có thể null khi va chạm trên không.
- `fadeTicks = 0` hủy ngay cả sprite đã phát. Fade có thời hạn tối đa 200 tick. Flash, quỹ đạo và chi tiết ngẫu nhiên lấy theo tick hoặc seed của lần cast. Logout và đổi world xóa instance. Preview reload dừng scene trước khi tải registry mới.

### Visual profiles và material

| Profile | Art, silhouette và chuyển động | Material lớp ngoài |
| --- | --- | --- |
| Sovereign / Silver | Relic Silver bạc trắng, viền tím nhạt và sóng sáng đều, ba strand. | `energy_glow` |
| Shadow | Relic Convergence kết hợp lõi void tối, viền tím lạnh, ba thùy và hai strand xoáy ngược, đuôi dài hơn Silver. | `distortion` |
| Abyssal | Relic Abyss cyan và xanh linh hồn, hai thùy, dải trôi chậm và persistence dài. | `soul_energy` |
| Destruction | Relic Ruin đỏ nóng, lõi cam tro, năm mấu nhiễu xoáy nhanh, tan ngắn. | `plasma` |
| Eternity | Relic Eternity tím tinh vân, bốn thùy, bốn strand xoáy ngược và persistence dài nhất. | `cosmic` |

Lõi beam, cạnh slash và flash dùng `emissive_mask` trên texture riêng qua fallback Iris của Foundation. Slash fringe dùng `magic_ribbon`, bolt ngoài dùng `lightning`, decal dùng `ground_decal`, sương và chip dùng `soft_smoke`. Surface trang trí dùng material alpha của profile để fade đồng bộ với opening/closing. Portal rim, rift và surface vẽ độc lập với IP. Foundation cung cấp halo kiểm tra depth, chưa có đèn chiếu địa hình hay soft intersection lấy mẫu scene depth. Smoke vẫn có alpha mềm, depth test và collision trong cả hai renderer.

### Kiểm kê và tài nguyên

| Nhóm | Quyết định |
| --- | --- |
| `textures/vfx/` · 211 PNG, 31 metadata, 2 JSON | Tái dùng flipbook Inherited Slash 1024×64, trail, bolt/veil Gateway, bộ Relic core/flow/trail và lõi tối. Giữ sigil, glyph, masks và metadata cinematic mang nhận diện riêng. Nâng cấp nhóm 72×72 với vân lặp như `beam_core`, `beam_plasma`, `clone_fog` khi migrate làm hình ảnh chính. `gateway/invalid` trùng byte với `ruin_sigil`, cả hai có khai báo trong `SkillMeshes`. Bảy cặp PNG death/summon trùng nhau, gồm lightning/plasma/shock và ribbon/stream. |
| `textures/particle/` · 132 PNG | Giữ sprite gắn registry và particle atlas cho cue cụ thể. Các sprite đến 8×8 và lõi 3×3 phù hợp cho điểm sáng, ưu tiên flipbook mới cho khói lớn. Có ba nhóm trùng byte trong `cosmic/`, gồm `bolt_sparks/collapse_wave/gravity_stream`, `electric_arc/gaze_charge/void_stream` và nhóm dùng chung với `ember`. |
| `textures/effect/` · 4 PNG | Tái dùng `celestial_portal`. Giữ `celestial_planet`, `lindver_dive_crack` và `absolute_command_seal` cho biểu tượng, bề mặt và cue hiện có. |
| `models/vfx/` · 68 OBJ | Giữ silhouette của inherited slash và mesh authored thuộc Gateway/cinematic. `flat`, orb, column và các OBJ hình học dùng lại dưới nhiều tint là ứng viên chuyển sang kernel chung khi đóng vai trò hiệu ứng chính. Relic `convergence_flow/silver_flow`, `eternity_core/silver_core` và các cặp cinematic `canopy`, `plane`, `pressure` trùng byte. |
| `SkillMeshes`, `SovereignAssetRenderer` | Giữ enum asset, các offset, AABB, material group và cache OBJ cho geometry authored. Kernel shared tạo UV và hình dạng theo thời gian tại runtime. |
| `NativeSprites`, `CombatBursts`, `ShenronVfxGeometry` | Tái dùng pool, particle budget và batch. Sprite shared thêm flipbook, swept collision và fade theo receipt. Giữ cue packet và các ring/bolt/line helper của renderer cũ cho tới lượt migrate. |

Asset gốc mới là `textures/vfx/shared/motion.png`, atlas RGBA 512×512 gồm tám frame sương, bốn frame áp lực, chip, spark, flash và filament. Registry tải 20 JSON mới. Tất cả asset legacy được giữ lại. `NativeHealEffects` hiện phát `ShenronHealOptions`; tìm theo đường dẫn và enum cho thấy bộ `inherited_heal/{core,flow,pulse,mote}` chưa có caller render trực tiếp. `GATEWAY_INVALID` và `GATEWAY_SIGIL_RUIN` vẫn phục vụ cue riêng dù PNG giống nhau. Các trail Relic và `trail_{arrow,barrage,meteor,orb}` được tham chiếu qua đường dẫn ghép trong `SkillMeshes`.

### Mapping cho Prompt 3–6

| Legacy renderer | Shared ID | Dữ liệu giữ khi migrate |
| --- | --- | --- |
| `ShenronPhase3BeamRenderer`, `LindverUltimateLaserRenderer`, `GuardianCombatVfx`, `SoulBeamRenderer`, `SkyLaserRenderer` | `beam` | Muzzle/socket, điểm cuối, server range và hình cảnh báo. |
| `InheritedSlashVfx`, `LindverAirSlashRenderer`, `AirSlashBarrageRenderer`, `RadialSlashRenderer` | `slash`, `cross_slash`, `aerial_slash`, `radial_slash` | Pose vũ khí, góc quét và thời điểm hit. |
| `LindverDiveSlamRenderer`, `AreaCurseRenderer`, `HeavenlyPunishmentRenderer` | `shockwave`, `impact`, `debris` | Bán kính thật, normal, độ cao và vật liệu bề mặt. |
| `VoidOrbRenderer`, `VoidOrbMesh`, `LindverHomingOrbRenderer` | `orb*` | Vị trí hoặc socket của projectile, contact và tuổi cast. |
| `GatewayLightningVfx`, bolt từ `ShenronVfxGeometry` | `lightning` | Seed cố định, nguồn, đích và thời điểm chạm. |
| `LindverPowerAuraRenderer`, `ShenronFinalRageAuraRenderer`, awakening layers | `aura`, `smoke` | Phase, pose và đường nhìn silhouette của boss. |
| `NativeHealEffects`, `CovenantParticles` | `stream`, `smoke`, `impact` | Socket caster/receiver, nhịp packet và loại cue. |
| `GatewayVfx`, decor của `UnknownGatewayRenderer` | `portal_rim`, `portal_surface`, `space_rift` | World pose, form factor, mở/đóng. Portal traversal vẫn do Gateway sở hữu. |

### Developer preview

- `/shenvfx shared list`
- `/shenvfx shared preview <id>` nhận tên ngắn hoặc ID đầy đủ, ví dụ `beam`.
- `/shenvfx shared gallery` đặt toàn bộ preset trước người chơi và lặp lại trong một world. Đứng trên địa hình bằng phẳng để quan sát các cue mặt đất.
- `/shenvfx shared quality <low|balanced|high|cinematic|config>` đổi quality trong preview. `config` trở lại cấu hình client.
- `/shenvfx shared debug` bật marker source xanh, target cam, AABB xanh dương, số draw/quad và số mote đang sống. Thời gian CPU gồm alpha submit và flush qua backend, đo theo frame.
- `/shenvfx shared stop` dọn gallery. `/shenvfx shared reload` dừng và reload resource packs. Các lệnh shared được đăng ký ở dev client.

### Kiểm thử Prompt 2

- `py tools/check_shared_vfx.py --jar build/libs/shenronvoid-0.1.0.jar` kiểm schema, preset/primitive/profile, 23 texture tham chiếu, kích thước atlas và UV của 30.099 mặt trên 68 OBJ. Kiểm tra thêm class và tài nguyên trong release JAR.
- Offline Gradle `build` và đóng gói JAR đạt với NeoForge 21.1.264, Java 21 và cache cục bộ. Mỗi cấu hình cuối chạy toàn gallery trong một world phẳng.

| Cấu hình | Kết quả |
| --- | --- |
| Dev client, renderer Vanilla | 20/20 preset lấy được pose và chạy qua Director, tối đa 44 mote sống trong gallery. Ảnh theo nhiều mốc tick xác nhận orb có lõi đặc và shell riêng, pulse/terrain, slash và các lớp portal hiển thị. |
| Dev client, Iris 1.8.12 + Sodium 0.6.13, MakeUp-UltraFast 9.5e | Pack hoạt động trong world, 20/20 preset lấy được pose, tối đa 44 mote sống. Main view giữ được silhouette và alpha. Pack cho ánh sáng tối hơn ở beam, aura và sương. |

Hai phiên xác minh quality LOW, stop dọn hết cast/mote, cast continuous có hai actor socket, từ chối revision cũ, fade hết hạn và nạp lại 20 ID sau resource reload. Phiên Iris cũng kiểm lệnh preview với ID đầy đủ. Phạm vi runtime là main view trong world phẳng. Chưa xác minh secondary portal view, cache bone trên model Boss, terrain phức tạp, shader pack khác và GPU frame time.

## Backend và dependency

Backend native dùng `RenderLevelStageEvent`, `RenderType`, buffer riêng của mod, OBJ cache hiện có và texture của ShenronVoid. Nó giữ nguyên stack render dev hiện tại. Đã gỡ LDLib2 2.2.44 khỏi Gradle và mod metadata sau khi kiểm tra symbol, tài nguyên và dependency. GeckoLib vẫn sở hữu animation và model bones.

| Thành phần | Artifact NeoForge 1.21.1 và quyết định |
| --- | --- |
| Runtime | Minecraft 1.21.1, NeoForge 21.1.264, Java 21, ModDevGradle 2.0.148, Parchment 2024.11.17. |
| GeckoLib | `software.bernie.geckolib:geckolib-neoforge-1.21.1:4.8.4`, MIT. Giữ lại cho GeoRenderer và socket. [Artifact](https://www.curseforge.com/minecraft/mc-mods/geckolib/files/7707149) · [Giấy phép](https://www.curseforge.com/minecraft/mc-mods/geckolib/license) |
| Iris và Sodium | Iris 1.8.12 `YL57xq9U:t3ruzodq`, Sodium 0.6.13 `AANobbMI:Pb3OXVqC` ở dev profile. Iris API v0 dùng cho trạng thái pack và shadow. Bridge riêng cho sky dimension dùng API nội bộ của bản đã ghim, kèm buffered fallback. [Iris](https://modrinth.com/mod/iris/version/1.8.12%2B1.21.1-neoforge) · [Sodium](https://modrinth.com/mod/sodium/version/mc1.21.1-0.6.13-neoforge) |
| Immersive Portals for (Neo)Forge | `zf4Szzx2:HbBv6YVB`, 6.0.7, Apache-2.0. Bản NeoForge dùng đường tương thích Sodium 0.6, Iris được mô tả là experimental. Compile-only ở mod chính, bật theo dev profile. [Bản phát hành](https://modrinth.com/mod/immersive-portals-neoforge/version/6.0.7) |
| Veil | `foundry.veil:veil-neoforge-1.21.1:4.6.0`, LGPLv3. Quasar, Pinwheel shader/post và LightRenderer có nhiều tính năng nhất. Nguồn NeoForge khai báo MoLang compiler và GLSL processor dạng Jar-in-Jar, ImGuiMC compile-only. Nhánh này nhắm Sodium 0.8.x. Issue LightRenderer + Iris vẫn mở. Đánh giá tĩnh, chưa cài. [Artifact](https://maven.blamejared.com/foundry/veil/veil-neoforge-1.21.1/4.6.0/) · [Gradle upstream](https://github.com/FoundryMC/Veil/blob/1.21/neoforge/build.gradle) · [Phiên bản](https://github.com/FoundryMC/Veil/blob/1.21/gradle.properties) · [Issue Iris](https://github.com/FoundryMC/Veil/issues/83) |
| Lodestone | `maven.modrinth:bN3xUWdo:CohX6yP1`, 1.8.2, LGPL-3.0-only. Particle, render types và post shader trùng phạm vi native đang dùng. Bản phát hành không liệt kê dependency bắt buộc trên Modrinth. Nhánh nguồn có hook Curios compile-only và dev runtime. Chưa xác nhận toàn bộ metadata của jar hoặc lợi ích runtime. [Bản phát hành](https://modrinth.com/mod/lodestonelib/version/1.8.2) · [Gradle upstream](https://github.com/LodestarMC/Lodestone/blob/1.21/build.gradle.kts) |
| Photon | Đối chiếu `com.lowdragmc.photon:photon-neoforge-1.21.1:2.2.9:all`. Cần LDLib2 ≥2.2.43, đóng gói KilaGraph 21.1.0.15 trong jar. Dùng API FX/timeline, shader graph và dynamic light. README hiện hành nêu CC BY-NC-SA 4.0, metadata nhánh 1.21 ghi GPL-3.0. Cần đối chiếu licence trong đúng jar trước khi phân phối. Chưa cài. [Bản phát hành](https://modrinth.com/mod/photon-editor/version/mc1.21.1-2.2.9-neoforge) · [API](https://low-drag-mc.github.io/LowDragMC-Doc/en/photon2/java-api/) · [README](https://github.com/Low-Drag-MC/Photon) · [Metadata nguồn](https://github.com/Low-Drag-MC/Photon/blob/1.21/gradle.properties) |

Metadata jar cục bộ xác nhận Iris là LGPL-3.0-only, cần Sodium và đóng gói GLSL Transformer 2.0.1, jcpp 1.4.14 cùng các module Fabric API. Sodium là PolyForm-Shield-1.0.0 và đóng gói renderer API cùng NeoForge service. GeckoLib và IP không có JAR-in-JAR trong các artifact đã kiểm tra. Jar IP chứa ba mod ID `imm_ptl`, `immersive_portals_core` và `q_misc_util`. Các candidate Veil, Lodestone và Photon mới được so sánh tĩnh theo nguồn và metadata công khai.

## Kiến trúc và API

- `VfxDirector.update(level, Key(effect, ownerUUID, cast), revision, startedAt, seed, attachment)` upsert snapshot trên client thread. Dùng world tick đồng bộ cho `startedAt`, tăng revision cho correction và stop. `stop(..., fadeTicks)` fade hoặc hủy tức thì khi bằng 0. Burst đã có dùng `CombatBursts.play/stop` và receipt riêng theo cue, owner, beat.
- Timeline đọc từ `assets/<namespace>/vfx/effects/<id>.json`. Mỗi layer có shape, material, offset/span cục bộ, size, ARGB, khoảng tick `[from, until)` và priority. `benchmark.json` là ví dụ. Definition có duration, fade in/out, cờ portal và sound ID tùy chọn. Late join bắt đầu ở tuổi hiện tại, bỏ qua âm thanh cũ. Packets hiện có vẫn dùng payload riêng. Mỗi renderer cần nối snapshot của nó khi migrate.
- `VfxAttachment.World` dùng tọa độ và yaw thế giới. `Actor` theo entity và offset cục bộ. `Bone` nhận adapter lấy mẫu pose world-space. Dùng adapter cho GeckoLib đã cache pose hoặc lấy mẫu socket bằng `CastingSockets`. Director lấy mẫu ở tick và nội suy khi render. Pose thiếu tạm ẩn layer. Entity bị gỡ hoặc khác level kết thúc attachment.
- `NativeSprites` pool tối đa 512 mote theo quality, lấy mẫu trail và phát queued emission trong tick. Burst giữ shortcut JSON hiện có. `ShenronVisualBudget` dùng LOW, BALANCED, HIGH và CINEMATIC cho particle, mesh, halo và post. Cấp trước hạn mức cho impact/cue, giảm decoration ở xa. Camera và frustum chỉ lọc draw.
- `CinematicRenderPipeline` và `RenderContext` giữ camera, level và partial tick theo view. Hand được scope bằng `TemporalHandsMixin`, GUI bằng lifecycle frame, shadow bằng Iris API, portal theo độ sâu render của IP. Backend native dùng render target đang bound. Portal chỉ vẽ nội dung đủ điều kiện trong level đã có dữ liệu, với depth attachment hiện hành. Post giữ guard main-view và một scratch target.
- `CinematicLights` là halo emissive depth-tested có giới hạn. Distortion world material là veil alpha. Screen distortion riêng đi qua `CinematicPost`. Khi reload, definition registry thay snapshot và buffer native được tạo lại khi cần. World change và logout xóa vòng đời client.

## Material IDs

Tên dưới đây là giá trị JSON. Material alpha đọc depth và chỉ ghi màu. Cutout đọc/ghi depth và dùng ánh sáng scene. Depth test là LEQUAL, mặt hai phía. Texture tham chiếu nằm trong `VfxMaterialRegistry`.

| ID | Chính sách |
| --- | --- |
| `energy_core`, `portal_surface` | Cutout, lightmap scene, opacity ổn định. |
| `energy_glow`, `magic_ribbon`, `lightning`, `ground_decal` | Alpha, sàn block light theo material, fade theo tuổi layer. |
| `emissive_mask` | Alpha, shader emissive vanilla và entity translucent fallback dưới Iris. |
| `plasma`, `soul_energy`, `cosmic` | Alpha, lightmap trộn với sàn phát sáng, pulse theo tuổi. |
| `soft_smoke` | Alpha, lightmap scene, fade vào/ra. Mote native giữ envelope riêng của profile. |
| `distortion` | Alpha, lightmap với sàn thấp, veil fade cho fallback world-space. |

## Audit và Prompt 2

- Hai đường laser còn sống. `ShenronPhase3BeamRenderer` dùng OBJ qua `SovereignAssetRenderer`. `LindverUltimateLaserRenderer` giữ prism cảnh báo theo server và dùng `Phase3BeamMesh` cho thân beam. Xung particle của Lindver đã chuyển sang client entity tick. Dùng lại ray/cast hiện có khi hợp nhất phần thân beam.
- `CovenantParticles` và `SkillMeshes` còn truyền socket từ render. Hệ mới coalesce và lấy mẫu trong tick. Các renderer chỉ dựng hình như `GuardianCombatVfx`, `LindverPowerAuraRenderer`, `NativeHealEffects` và layer awakening còn material và batch riêng. Chuyển từng renderer, lấy thiết lập depth và priority từ material registry, giữ đường gợi ý né đòn.
- `SovereignAssetRenderer` vẫn xếp opaque trước translucent trong batch legacy ở `AFTER_PARTICLES`. Backend mới vẽ cutout ở `AFTER_ENTITIES` và alpha ở `AFTER_PARTICLES`. Đưa asset opaque cũ sang stage sớm khi các caller đã nộp được đủ draw. AABB mesh, OBJ cache và group material hiện có nên tái sử dụng.
- Mixin sky, hand, depth và IP lấy actor/level từ view hiện hành. Phần sky Iris liên quan framebuffer đã resolve vẫn dùng bridge có sẵn. Kiểm thử riêng pack reload, Fabulous, portal đệ quy và chuyển dimension. Hệ mới theo một ClientLevel simulation. Portal đến level khác cần nguồn snapshot cho level đích trước khi có thể hiển thị effect.
- `CinematicMaterials.SHEETS` vẫn là shared buffer của legacy renderer. Lập danh sách caller và chuyển sang buffer có lifecycle nếu các renderer đó được migrate. Post scratch và buffer của backend mới được hủy theo reload/logout hoặc generation. Soft smoke hiện dùng texture alpha và depth-test, chưa có soft intersection dựa trên depth texture. Chưa có chiếu sáng địa hình.

## Benchmark và xác minh

Mở world dev trống và đứng yên. Chạy `/shenvfx benchmark native` và `/shenvfx benchmark legacy` ở cùng góc camera, quality và cài đặt đồ họa. `/shenvfx benchmark stop` dọn scene. Scene dùng cùng seed, orb, textured laser, soft smoke, ribbon và halo. Chế độ legacy giữ geometry của fixture và dùng shader/material cũ. Số p50/p95 đo CPU submit và flush theo stage sau 30 frame warmup, 120 frame mẫu. Đây là phép đo fixture, chưa đo GPU time hoặc tổng FPS của trận boss.

| Cấu hình | Native p50 / p95 | Legacy p50 / p95 | Kết quả |
| --- | ---: | ---: | --- |
| Dev client, world phẳng, vanilla renderer | 0.361 / 0.630 ms | 0.316 / 0.469 ms | Cả hai mode nộp tới 5 layer mỗi pass. Reload asset và shutdown thành công. |
| Dev client, world phẳng, Iris + Sodium + IP, MakeUp-UltraFast 9.5e | 0.519 / 0.799 ms | 0.331 / 0.628 ms | Đã xác nhận Iris hoạt động trong world. Đã đo main view khi IP được nạp. Reload asset và shutdown thành công. |

Offline Gradle `build` đạt với cache NeoForge và IP 6.0.7 có cùng checksum với artifact đã ghim. Đã kiểm tra dependency graph, 12 material textures, JSON fixture và nội dung release JAR. Native có CPU submit cao hơn legacy ở cả hai lần đo. Chưa chạy full regression, đo GPU hoặc so sánh runtime với Veil/Lodestone. Shader smoke ghi cảnh báo texture icon của màn hình giới thiệu IP và một `GL_INVALID_OPERATION` ở màn hình khởi động, trước khi benchmark vào world. Chưa đo portal secondary view, chuyển dimension hoặc trận boss dưới shader pack.
