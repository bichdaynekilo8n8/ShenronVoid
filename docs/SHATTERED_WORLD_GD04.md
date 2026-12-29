# GĐ04 — Shattered World Generation

Unknown Realm dùng `shenronvoid:shattered_void` (nền air) và biome feature
`shenronvoid:shattered_world`. Generator riêng cần thiết vì vanilla flat bỏ qua
biome features khi toàn bộ layer là air. Các dimension vanilla không thay đổi.

## Quy tắc placement

- Seed + tọa độ region 192×192 + salt GĐ04 quyết định toàn bộ layout.
- Mỗi region có tối đa 9 mảnh, dùng chung palette tro đá, đá nhạt hoặc blackstone.
- Đảo vỡ, nền móng, tháp, cầu gãy, cột, cung điện, tường và đại sảnh bị xé dùng
  cùng bộ hình học procedural, có xoay, độ cao lệch và đường nứt xuyên công trình.
- Kích thước nhỏ/trung bình chiếm phần lớn; tier lớn chỉ có 3% cơ hội ban đầu và
  còn phải vượt kiểm tra khoảng cách. Cung điện chỉ nằm trong tier lớn.
- Xét toàn bộ bounding box: Y từ -60 đến 200, khoảng cách gần nhất đến tâm phải
  lớn hơn 512. Không ghi vào tế đàn hoặc vùng đệm quanh tế đàn.
- Xác suất region có cụm: 42% ở vùng 512–2.500; 80% ở 2.500–10.000;
  ngoài 10.000 giảm liên tục về 12%. Quyết định mật độ dùng tâm region;
  kiểm tra bảo vệ tế đàn dùng toàn bộ bounding box từng mảnh.
- Các mảnh cách nhau ít nhất 6 block theo bounding box ngang; vùng biên region
  trống ít nhất 8 block. Region trống và khoảng cách giữa mảnh tạo khoảng void.
- Feature gọi một lần mỗi chunk trong pipeline decoration chuẩn; chỉ emit block
  thuộc chunk đó, không tải chunk bên cạnh, không tạo entity, không đọc địa hình
  đã sinh để quyết định placement. Không có cache hoặc RNG dùng chung giữa luồng.
- Reload không chạy lại decoration trên chunk đã sinh. Không backfill các chunk
  cũ; vùng đã khám phá trước GĐ04 vẫn giữ nguyên.

## Kiểm chứng

```powershell
.\gradlew.bat test jar --offline
.\gradlew.bat -I src/test/shattered-world.gradle runShatteredSmoke --offline
# Chạy cùng lệnh lần nữa để kiểm tra process restart.
.\gradlew.bat -I src/test/shattered-world.gradle runShatteredSmoke --offline
# World riêng cho seed thứ hai; cũng chạy hai lần.
.\gradlew.bat -I src/test/shattered-world.gradle runShatteredSmoke -PshatteredSeed=-91723129 --offline
```

Kết quả ngày 2026-11-17:

- Toàn bộ 154 JUnit tests đạt, JAR build thành công.
- 7 seed gồm 0, 1, -1, 3812402, Long.MIN_VALUE, Long.MAX_VALUE và 91723129:
  kiểm tra >100.000 region, toàn bộ bounding box, palette cụm, đủ 8 loại mảnh,
  tần suất kích thước, khoảng cách; so sánh hình học nguyên mảnh với hợp các chunk
  tải ngẫu nhiên, bao gồm tọa độ âm và block sát biên chunk.
- Tỷ lệ region có cụm đo được: R=1.500: 38,6%; R=6.000: 79,1%;
  R=40.000: 33,6%; R=29.000.000: 11,6% (mẫu 7 seed × 720 góc).
- Benchmark layout/emit 4.320 chunk: khoảng 0,024 ms/chunk trên máy thử;
  chỉ đo planner và hình học, chưa bao gồm Minecraft chunk pipeline.
- Dedicated server seed 3812402 và -91723129: native FEATURES→FULL sinh block
  khớp vị trí và tổng số block theo planner trên vùng 3×3 chunk được yêu cầu theo
  thứ tự đảo; resource reload giữ nguyên chunk và block người chơi đã sửa.
- Mẫu dedicated 9 chunk/seed gồm yêu cầu sinh chunk, chunk phụ thuộc và assertions:
  tổng khoảng 145 ms và 169 ms (~16,1 và ~18,8 ms/chunk). Đây là phép đo smoke
  nhỏ, không phải benchmark tải server hoặc cam kết độ trễ.
- Cả hai seed có checkpoint/hash để xác nhận save và process restart.
  Marker pass/fail cùng thời gian nằm trong `build/shattered-gd04-<seed>/logs/latest.log`.
- Mã dedicated verification chỉ được thêm qua init script, không thuộc release JAR.

Chưa kiểm tra trực quan bằng client trong phiên này. Khi chỉnh hình học, cần xem
thêm silhouette đảo, tỷ lệ void và kiến trúc ở nhiều độ cao trong game.
