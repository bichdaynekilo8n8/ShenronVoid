# Combat Foundation P0 — 06/11/2026

Áp dụng lên đúng bản `src(20261106-074545).zip`: giải nén ZIP bản vá vào thư mục gốc dự án, chấp nhận ghi đè. Gói chỉ chứa file sửa/thêm; không có toàn bộ source, thư viện, class hay cấu hình máy kiểm thử.

## Đã sửa

- Từ chối damage âm/NaN/vô hạn, miễn nhiễm và sát thương đồng minh trước mọi pool Shield; giới hạn 100 trước khi vào vanilla/Orbital Shield. Ether Shield dùng giới hạn đồng thời 100 và 12% Shield tối đa, thống nhất mọi Phase. Giữ cơ chế khóa đòn, bảo vệ lúc vỡ và lịch hồi Shield hiện có.
- Giữ một điểm trừ Shield tại Incoming và một điểm áp dụng kháng HP tại Pre. Laser/Meteor chỉ tạo hồi Shield khi đòn thực sự làm giảm HP hoặc absorption; đòn bị hủy hoặc damage bằng 0 không tạo hồi Shield. Hồi Shield tự nhiên và kỹ năng hồi chủ động vẫn giữ nguyên.
- Khóa MAX_HEALTH và chặn tăng HP tùy ý, kể cả listener cố chèn hồi máu vào trong sự kiện damage. Giữ hồi máu kế thừa, hút máu và hồi máu có chủ đích của Reality Inversion qua đường ghi được cho phép. Không đổi công thức damage/animation của các chiêu.
- Final Rage lưu số tick đã chạy thay vì suy từ giờ thế giới: 400 tick mô phỏng khi boss được tick, không cộng thời gian chunk không hoạt động. Hồi tuyến tính 5% HP tối đa/20 tick, bảo vệ callback trùng, lưu cờ dùng một lần và tiến độ qua NBT. Đủ 400 tick chuyển vào chuỗi Death cũ một lần.
- Khóa helper gây sát thương, đòn đang cast, Meteor tồn đọng, Scythe, vùng tác động và summon/projectile thuộc boss; chặn copy có owner đã vào Rage/Death hoặc đổi Phase. Rage chặn knockback, push, teleport thường, đổi dimension và randomTeleport; stun cũ được giải phóng.
- Nạp HP từ trường Health gốc trong NBT, không dùng HP đã bị vanilla clamp tạm trong lúc load. Khôi phục theo mức tối đa của Phase để tránh mất HP khi reload các Phase trên 1024 HP. Giá trị NaN không làm vỡ Shield.

## Kết quả thực tế

Bản gửi chỉ có `src`, thiếu build.gradle/wrapper. Kiểm tra bằng harness Gradle tạm, Java 21.0.9, NeoForge 21.1.219 (Minecraft 1.21.1), GeckoLib 4.8.4; không đưa harness máy kiểm thử vào bản vá.

| Kiểm tra | Kết quả |
|---|---|
| compileJava + compileTestJava | PASS |
| JUnit | 38 test; 0 lỗi, 0 thất bại, 0 bỏ qua |
| Số học 100 damage/12%, dữ liệu không hợp lệ, kháng chỉ tác động HP | PASS |
| Server: Shield trừ một lần, vỡ không tràn HP, bảo vệ khi vỡ, kháng HP đúng một lần, listener không thể tự hồi HP | PASS |
| Server: laser damage 0 không hồi Shield; laser trúng hồi đúng một lần; đồng minh/void không làm mất Shield | PASS |
| Server: đòn kết liễu P1→thức tỉnh P2, P2→P3, P3→P4; HP/Shield qua NBT reload | PASS |
| Server: Rage tick 0→400, callback trùng, khóa damage/HP/stun/push/teleport, cleanup summon/projectile/Meteor | PASS |
| Unload/reload logic | PASS: save/load NBT và RemovalReason.UNLOADED_TO_CHUNK, có 20 world tick vắng entity ở tick Rage 100 |
| Restart tiến trình | PASS: lưu checkpoint NBT tại tick 200, dừng JVM, tiến trình server mới nạp lại tick 200 và tiếp tục |
| Death sau Rage + reload khi đang Death | PASS: vào Death tại tick 400, reload lúc đang charge, boss bị xóa ở cuối chuỗi; không Rage lần hai |
| Init script kiểm thử | PASS cấu hình Gradle |
| runClient | ĐÃ THỬ, chưa vào game: DevLaunch 1.0.2 không có trong cache offline; launcher báo ClassNotFoundException: net.neoforged.devlaunch.Main |

Log marker server của lượt cuối: `COMBAT_P0_DAMAGE_PHASE_PASS checks=67`, `COMBAT_P0_RESTART_CHECKPOINT checks=1871`, `COMBAT_P0_RESTART_RESUMED ticks=200`, `COMBAT_P0_PASS checks=2506 rageTicks=400 restart=true deathRemoved=true`. Đây là số assertion trong vòng lặp, không phải số test độc lập.

**Giới hạn cần phân biệt:** server thực có chạy cả hai tiến trình, nhưng fixture tạm bỏ yêu cầu AttributeFix trong metadata sinh ra vì máy không có dependency đó; khóa MAX_HEALTH của chính mod vẫn chạy. Metadata/dependency trong source gửi lại không bị đổi. Chưa xác minh cả modpack có AttributeFix, việc unload chunk tự nhiên/khôi phục entity trực tiếp từ file chunk, nhiều người chơi, bossbar/animation trên client và tương tác với mọi mod bên ngoài. Restart đã kiểm tra qua checkpoint NBT của entity, không chứng nhận mọi đường lưu world/chunk.

## Chạy lại trong dự án đầy đủ

```powershell
.\gradlew.bat -I src/test/combat-foundation.gradle test
.\gradlew.bat -I src/test/combat-foundation.gradle -PcombatP0Smoke=true runCombatP0
```

Lệnh server tạo run `combatP0` trong `run-combat-p0`, chỉ dùng world thử nghiệm. Sau checkpoint tick 200 và server tự dừng, chạy lại chính lệnh đó để hoàn thành bài test restart/Death. Muốn chạy từ đầu, dùng thư mục world thử nghiệm mới. Cần dependency, EULA và cấu hình chạy server thông thường của dự án. Init script không thay thế build.gradle, chỉ thêm JUnit/classpath và nguồn smoke khi bật property; không dùng property smoke khi build bản chơi.
