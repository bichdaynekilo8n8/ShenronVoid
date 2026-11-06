# Shenron Void Phase 6 — video đối chiếu trong Minecraft

Mỗi clip dài **10–20 giây**, quay ở cùng góc máy và cùng khoảng cách. Chỉ ghi **PASS** sau khi xem video thực tế; các script kiểm tra asset không thay thế kiểm tra trong game.

1. **Giant Sword / Giant Shadow**: quay chếch 45° và ngang. Kiểm tra chuôi nằm trong bàn tay phải, không bị nhân đôi hoặc rơi; lưỡi lên trời khi tụ lực, chém dọc, tip chạm nền đúng tick 199, khói tan biến.
2. **Shenron**: 10–20 giây cho mỗi idle, walk, hover, fly, attack, combo và chuyển Phase. Kiểm tra không đứng hình hoặc bật đột ngột giữa chuyển động.
3. **Lindver**: 10–20 giây cho idle/walk/fly/landing, parry và 14 kỹ năng. So sánh cánh, đòn thương và hitbox đúng thời điểm gây damage.
4. **AoE/VFX**: quay từ trên cao Sky Lasers, Abyss Nova, Giant Sword, Meteor Shower, Vortex. Đặt armor stand tại tâm, sát mép và ngoài mép hitbox; xác nhận cảnh báo đúng vùng sát thương.
5. **Shield/bossbar**: quay HP 100%→0%, Shield 100%→0%→hồi, cả Lindver và Phase 5. Chụp một frame kiểm tra UV, vệt đen, alpha, tỉ lệ GUI 2× và 3×.
6. **Chuyển Phase/Death**: quay liên tục từ Lindver chết tới Phase 5 thức tỉnh, Final Rage, toàn bộ death charge/cinematic và credits. Tắt/mở lại world giữa các lần để kiểm tra hồi phục trạng thái.
7. **Âm thanh**: quay video có tiếng game; kiểm tra các lần bắt đầu/dừng nhạc, armor lock, impact, outro. Nghe bằng tai nghe để phát hiện chồng âm/nhạc phát lại.

Ghi kèm: phiên bản mod, Forge/NeoForge build, độ phân giải, GUI scale, FPS thấp nhất/trung bình (F3), shader/mod bổ sung, ping và số người chơi. Chạy thử cả client đơn và dedicated server nếu có dự án Gradle đầy đủ.
