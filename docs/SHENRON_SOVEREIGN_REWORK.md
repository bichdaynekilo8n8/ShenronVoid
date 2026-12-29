# Shenron Absolute Sovereign

## Đường thi triển và hiệu ứng

| Kỹ năng hoặc hệ thống | Animation, va chạm và hiệu ứng |
| --- | --- |
| Basic Attack, Inherited Slash, Void Pulse | GeckoLib và rig số dùng chung. Nắm đấm ở tick 6, Void Pulse ở tick 14. Projectile và điểm chạm đi theo đoạn server đã kiểm tra. Cú đánh hụt chỉ có vệt vung. |
| Inherited Heal, Shield Restoration, Reflect Shield, Orbital Shields | Xác nhận hồi HP hoặc khiên bằng kết quả server. Khiên nhận đòn phát tại mặt tiếp xúc và từng khiên quỹ đạo có độ bền riêng. |
| Void Teleport, Dodge, Pursuit, Random Teleport | Rạn không gian ở hai đầu của lần dịch chuyển thành công. Random Teleport bám mục tiêu được dịch chuyển. |
| Abyss Nova, Counter Burst, Void Grasp, Throat Grab | Vùng nén theo charge, biên cảnh báo theo bán kính damage. Throat Grab bám tay và cổ mục tiêu, có phản hồi theo đòn siết, ném và va chạm vật cản. |
| Sky Lasers, Void Celestial Judgment, Void Annihilation | Cổng và chỉ dấu vùng đáp bám tâm server. Các cột laser dùng điểm kết thúc raycast. Void Annihilation khóa tâm, duy trì cảnh báo và kết thúc khi cast bị hủy. |
| Giant Sword, Abyss Scythe, Giant Shadow | Vũ khí GeckoLib và vệt từ rig đang chạy. Dấu va chạm theo nhát quét và điểm impact từ executor. |
| Air Slash Barrage, Giant Arrow, Radial Slash, Void Orb | Barrage giữ 18 lưỡi ở tick 8/18/27/36. Giant Arrow dựng cung tại tay trái và rời tay tick 160. Radial Slash giữ số projectile. Void Orb rời hai tay ở tick 79. |
| Phase 3 Beam, Lindver Ultimate Shadow | Charge theo socket, khóa hướng và chiều dài từ raycast. Lõi beam và contact là hai lớp độc lập. |
| Area Curse, Tornado Field, Black Hole, Abyss Vortex | Telegraph theo giới hạn đòn thật. Tornado và Vortex bám thực thể đã đồng bộ, có vật chất chuyển động quanh lõi. Black Hole giữ tâm và bán kính native. |
| Absorption Punish, Injury Punch, Reality Inversion | Dấu ấn theo mục tiêu. Các sự kiện sát thương, hút Absorption và đảo hiệu ứng dựa trên thay đổi thực tế phía server. |
| Shadow Clones, Phase 3 Clones, Lindver Shadow, Warden Summon, Phase 5 Mirror | Năng lượng khi hiện hình, model thật, dấu khi rời sân. Warden có vệt cào và beam phát từ sự kiện sonic native. ID 4 vẫn trống ở Phase 5. |
| Dark Meteor, Meteor Shower, Thunderstorm | Các đợt đánh và vùng rơi giữ lịch server. Meteor Shower có khe nứt trên cao và hiệu ứng từ điểm va chạm. |
| Absolute Annihilation, Celestial Annihilation, Temporal Dominion, Temporal Domain, Absolute Command | Giữ các mốc combat và world clock gốc. Telegraph và impact theo bán kính, bước tiến hoặc trạng thái luật đã đồng bộ. |
| Awakening, Summoning, Final Rage, Death Cinematic | Receipt cho nhịp chuyển pha, chạm đất và phần thưởng. Các lớp aura và phân rã dùng asset riêng, dựa trên pose và tiến độ native. |

## Xác minh

`CastingSocketsTest` kiểm tra mã cast, tăng tốc, nhiều cast cùng tick và rig các form. `ShenronSovereignUtilityTest` kiểm tra tầm nhìn, áp lực đội hình và điều kiện nối combo. `ShieldRestorationMeshTest` kiểm tra asset và ngân sách CUE/BODY/DECORATION. `basic-melee.cjs` kiểm tra các mẫu tay và thân trong animation. Overlay `F3+B` kết hợp `-Dshenronvoid.debugCasting=true` hiển thị điểm release và đoạn collision server.

Đã loại các lượt phát particle vanilla trực tiếp trong những executor chính của Shenron. Đường dùng chung với Lindver và Warden gốc giữ hiệu ứng của thực thể độc lập. Cần xác nhận toàn bộ kỹ năng kế thừa của đệ tử và các hiệu ứng gián tiếp trong tất cả tình huống trước khi kết luận mức vanilla bằng 0 trên toàn boss.

## Kết quả chạy game

- Dedicated NeoForge đạt 30/30 GameTest, gồm nhóm skill audit, Warden Summon và vòng đời Absolute Command.
- Void Pulse qua tám ảnh kiểm tra đoạn bay và điểm chạm ở Phase 1, 2, 3 và 5 trên mỗi cấu hình được chạy. Các cấu hình gồm client thiếu Photon và shader, client Iris + BSL có Photon, và client Sodium không shader có Photon.
- Ở 1920×1175 trên RTX 3050 6 GB Laptop, cảnh Void Pulse đạt 106,7 FPS trung bình với Sodium và 3,33 ms/tick server. Client không Sodium đạt 23,5 FPS và 2,89 ms/tick. Đây là cảnh một Shenron với các lần bắn tuần tự. Chưa đo nhiều boss, trận Phase 5 hỗn hợp hoặc phiên multiplayer dài.
