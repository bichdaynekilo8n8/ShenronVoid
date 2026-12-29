# GĐ05 — Shattered Mosslorn City

## Cập nhật GĐ05.1 — Vòng thành phố quanh đấu trường

Từ layout v3, tâm thành phố là tọa độ tuyệt đối **(0, 0)** trong Unknown Realm. Các phần mô tả phép đặt thành phố ở xa và số liệu thử của GĐ05 bên dưới ghi lại layout v2.

- Tế đàn dùng bán kính 128 block theo `ShatteredAltar`. Mosslorn chỉ đặt lát có toàn bộ hình chiếu X/Z ở ngoài **R=160**, cả phía trên lẫn dưới đấu trường. Bán kính 512 của bộ sinh đảo GD04 vẫn áp dụng cho địa hình GD04.
- Giới hạn theo chunk nguyên là **X/Z=-496..495** trong mục tiêu ±500. Seed chọn hướng xoay quanh gốc, cao độ từng đảo và biến thể đổ nát. Các vết gãy sát đấu trường mở ra vùng đệm. Đại thư viện và khu sập chính được dời, hai đầu cầu vẫn thẳng tuyến ở phía nam và các mảnh nhỏ nằm rải rác trong các khe. Mật độ giảm ở dải ngoài cùng.
- Trong số 2.840 vị trí lát cơ sở, mỗi seed đặt 2.690 lát trên 2.684 chunk. Bỏ qua 118 vị trí chạm vùng đệm, 27 vị trí vượt biên và 5 vị trí di dời đụng lát nguồn đang chiếm chỗ. Tất cả 17 khu chính, 4 nhóm mảnh và 2.971 tệp NBT vẫn được giữ trong gói tài nguyên.
- `/svcity` trả về tâm và các mốc theo bố cục mới. Sương và bụi thành phố giảm dần khi đến vùng đệm để giữ tầm nhìn từ phía đấu trường.
- Các save cũ giữ chunk đã sinh, kể cả Mosslorn ở vị trí cũ và các chunk trống quanh tế đàn. Dùng world mới để xem trọn bố cục vòng.

Thay đổi nằm ở `ShatteredCityLayout.java`, `ShatteredCityGeneration.java`, `ShatteredCityCommands.java` và `MosslornAtmosphere.java`. Các bài kiểm tra cập nhật trong `ShatteredCityLayoutCheck.java`, `ShatteredCityDedicatedAssertions.java` và `UnknownRealmDedicatedTest.java`.

Gradle build thành công trên NeoForge 1.21.1 và Java 21. Cả 183 test đạt, gồm phép kiểm bố cục với 37 seed. Dedicated server nạp 2.971 NBT, xác nhận lệnh vào đưa người chơi thử nghiệm đến đúng đấu trường, kiểm tra di tích ở 8 hướng và khoảng đệm trên toàn dải Y tại 8 điểm mẫu. Hai save mới cùng seed `3812402` sinh 160 chunk mẫu theo thứ tự ngược nhau và có cùng chữ ký `50f073182db7dc9c`. Lối thư viện qua biên chunk, hai đầu cầu, viết vào barrel, reload tài nguyên và restart đều đã được kiểm tra. Chưa kiểm tra tầm nhìn trực tiếp bằng client.

## GĐ05 — Tài nguyên Mosslorn gốc

Shattered Mosslorn City chiếm vùng 1.024 × 1.024 block trong Unknown Realm. 17 đảo chính và 4 mảnh nhỏ được cắt từ bản đồ Mosslorn theo tọa độ nguồn. Đường phố, đường ray, cầu qua sông và đường chân trời vẫn định hướng được giữa các đảo mặc dù hai bên khe nứt khác cao độ.

## Nguồn và phân loại

- 11 gói `MOSSLORN_NBT_PART_01.zip` đến `MOSSLORN_NBT_PART_11.zip` trong `MAP/Trung tâm` chứa 4.096 NBT hợp lệ. Mỗi NBT là một lát 16 × 16 block, cao 105–384 block, xuất ở DataVersion 3465. Audit đọc đủ 124.805.286 bản ghi block, 622 loại block và 35 loại block entity. Các gói `EDGE` trong `MAP/Ngoại vi` nằm ngoài nguồn lõi của lần tích hợp này.
- 2.838 lát nguồn đóng góp vào 2.840 module cơ sở và 131 module thay thế cho các vùng hư hại. Bộ module 1.21.1 chứa 22.557.372 block và 50.549 bản ghi block entity tính cả các module thay thế. Mỗi seed chọn đúng một module cho một lát của mỗi đảo.
- **Cao ốc và nhà dân.** Các khu phố phía bắc và đông giữ nhà, đường, phòng và cầu thang. Cụm cao ốc phía nam nghiêng theo các lát ngang liên tục ở phần trên, với khối đế giữ nguyên vị trí. Một số mái và mặt đứng phía đông bị cắt theo mặt phá hủy.
- **Thư viện và kho lưu trữ.** Đại thư viện phía đông gồm lối đi, nhiều tầng kệ, sàn gỗ bắc qua biên chunk và tầng lửng. Các mảnh phía tây cũng chứa những dãy kệ của nguồn.
- **Đường phố, đường ray và cầu.** Hai đầu cầu qua sông giữ mặt cầu, chi tiết lan can và dốc gốc. Phía tây có hành lang ray cao và phía nam có cụm nhà ga/đường ray. Tàn tích phía nam được chia theo đường gãy với hai độ cao.
- **Công trình ngầm.** Độ sâu của đảo giữ lại các tuyến ray, hốc xây gạch và hành lang dưới mặt phố ở những phần nằm trong lát cắt. Các tầng rất sâu, lòng sông và màn chắn của bản đồ nguồn được lược bỏ ở mép đảo.
- **Tài nguyên chưa xác nhận.** ZIP không lập danh mục theo công trình. Kính màu và chuông xuất hiện trong nguồn, nhưng chưa xác định được một nhà thờ riêng biệt. Chưa xác định được một toa tàu hoàn chỉnh để báo đã tích hợp. Nhật ký gốc có thể nhắc tọa độ của bản đồ Mosslorn trước khi dịch chuyển.

## Biến thể và gameplay

| Dạng | Số đảo chính | Xử lý |
| --- | ---: | --- |
| Intact | 6 | Giữ kiến trúc và mật độ nội thất trong đường bao đảo |
| Damaged | 3 | Vết cắt mái và mặt đứng. Seed chọn mức vỡ giữa hai bộ lát dựng sẵn |
| Collapsed | 1 | Cắt khối trên theo dải sập và đặt gạch vụn tĩnh trên mặt đỡ |
| Tilted | 1 | Dịch theo độ cao phần thân cao ốc, giữ nguyên khối đế |
| Fractured | 2 | Lát gãy đối diện và hai đầu cầu ở cao độ khác nhau |
| Overgrown | 4 | Tán cây, dây leo và mái rêu nguồn, thêm mảng gạch rêu và rễ ở mép đá |

Các biến đổi giữ lại biển, cờ, đầu trang trí, sách, container và nội thất trong vùng được chọn. Bộ chuyển đổi nâng cấp dữ liệu qua Minecraft DataFixer, sửa mã màu chữ cũ và chuẩn hóa văn bản vật phẩm theo codec 1.21.1. Các phần ép nước ra mép đảo được làm khô và vật liệu rơi được thay bằng khối tĩnh. Hệ thống dùng lại loot table của dự án cho một số crate thực có trong nguồn. Các crate còn lại chủ yếu làm nội thất. Những block có tác dụng đặc biệt như command block, cổng, spawner, hopper, daylight detector và sculk sensor được loại bỏ hoặc thay thế.

Dùng `/svcity` ở quyền OP để lấy tọa độ thư viện, khu ray và cầu gãy. Các tuyến đứt đoạn dùng cơ chế bay Creative hoặc Elytra và pháo hoa để đi giữa đảo. Bụi và sương được xử lý phía client trong vùng thành phố, với tối đa một hạt bụi mỗi 16 tick.

## Worldgen và khả năng tái tạo

Vị trí nằm cách tâm khoảng 4.000–7.000 block và được chuyển sang phía đối diện vùng Shattered City thử nghiệm trước đây. World seed quyết định vị trí, góc xoay của cả bản đồ, độ cao từng đảo và mức hư hại. Thành phố sử dụng biome feature hiện có, mỗi lần đọc và đặt các module thuộc đúng chunk đang ở giai đoạn FEATURES. Các khoảng void trong vùng thành phố chặn sinh địa hình GD04. Các chunk đã lưu trước khi cài bản này giữ dữ liệu cũ. Nếu một save đã khám phá chính vùng mới, ranh giữa lát cũ và lát Mosslorn có thể xuất hiện ở đó.

Tái lập bằng Java 21 trong dự án:

```powershell
python -X utf8 tools/build_shattered_mosslorn.py '<đường dẫn MAP>'
python -X utf8 tools/build_shattered_mosslorn.py '<đường dẫn MAP>' --bake
.\gradlew.bat -I tools/mosslorn-datafix.gradle runMosslornConverter --offline
.\gradlew.bat test jar --offline
.\gradlew.bat -I src/test/unknown-realm.gradle runUnknownRealmSmoke -PcitySmoke=true -PaltarSmoke=true -PrealmRuntimeDir=build/mosslorn-smoke-final --offline
# Chạy lại lệnh smoke trên cùng thư mục để kiểm tra restart.
.\gradlew.bat -I src/test/unknown-realm.gradle runUnknownRealmSmoke -PcitySmoke=true -PaltarSmoke=true -PcityReverse=true -PrealmRuntimeDir=build/mosslorn-smoke-reverse --offline
```

Audit và bản xem từ trên xuống của nguồn nằm trong `build/mosslorn`. ZIP gốc chỉ được đọc. Mã chuyển đổi và mã smoke chạy qua Gradle init script riêng cho công việc phát triển.

## Kết quả kiểm thử

- Gradle `build --offline` trên Java 21 thành công. 183 JUnit test đạt. Kiểm tra bố cục dùng 37 seed, bao phủ cả bốn hướng xoay và xác minh giới hạn Y, bán kính, địa chỉ chunk và lựa chọn lát thay thế. JAR chứa đủ 2.971 NBT.
- Bộ chuyển đổi xác thực các block, thuộc tính, loại block entity và codec vật phẩm trên registry NeoForge 1.21.1. Nó nối loot cho 219 bản ghi crate và chuẩn hóa 118 chuỗi chữ cũ tính cả các lát thay thế. Dedicated server nạp cả 2.971 module qua `StructureTemplate` trong khoảng 12,3 giây ở lượt kiểm tra offline.
- Hai save mới của seed `3812402` tải cùng 153 chunk mẫu trên 17 đảo theo thứ tự ngược nhau. Chữ ký block giống nhau (`f311012aca91961d`). Hai lượt yêu cầu sinh mặc định mất 4,54 và 4,63 giây, khoảng 30 ms mỗi chunk được yêu cầu, gồm các chunk phụ thuộc. Đây là đo smoke trên máy phát triển.
- Dedicated smoke kiểm tra lối đi hai tầng và sàn bắc qua biên chunk trong thư viện, hai đầu cầu và void giữa chúng, rail, sách gốc trong lectern và crate có loot. Bốn lần nhảy nhanh giữa đảo qua player thử nghiệm không gây lỗi. Mẫu kiểm tra không sinh entity gạch vụn hay block rơi.
- Khởi động lại server tải 153 chunk mẫu trong khoảng 1,26 giây và giữ dấu chỉnh sửa block cùng vật phẩm có tên trong barrel. Bài kiểm tra tế đàn và cơ chế vào/ra Unknown Realm đều đạt ở cả hai lần khởi động.
- Chưa chạy phiên khám phá bằng client mạng thật, đo FPS của sương và bụi, hoặc benchmark toàn bộ 4.096 chunk trong một phiên. Bản xem từ trên xuống chỉ thể hiện bố cục đã xử lý offline.

## File triển khai

- `world/city/ShatteredCityLayout.java`, `ShatteredCityGeneration.java` và `ShatteredCityCommands.java` đọc manifest, định vị và sinh các lát Mosslorn.
- `world/city/MosslornAtmospherePacket.java`, `client/event/MosslornAtmosphere.java` và đăng ký payload trong `ShenronMod.java` đồng bộ vị trí và áp dụng hiệu ứng môi trường.
- `src/main/resources/data/shenronvoid/structure/mosslorn/` chứa 2.971 file `.nbt` và `layout.json`.
- `tools/build_shattered_mosslorn.py`, `tools/MosslornDataFix.java` và `tools/mosslorn-datafix.gradle` tạo bản tài nguyên đã xử lý.
- `ShatteredCityLayoutCheck.java`, `ShatteredCityDedicatedAssertions.java`, `UnknownRealmDedicatedTest.java` và `src/test/unknown-realm.gradle` kiểm tra bố cục và dedicated server.
