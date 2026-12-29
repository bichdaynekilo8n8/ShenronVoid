# Nâng cấp save Unknown Realm lên Mosslorn-only

Sau khi nâng cấp mod, chunk mới tự dùng worldgen Mosslorn-only, kể cả với save từ trước khi có trường `layout_version`. Chunk đã sinh giữ nguyên dữ liệu. Chỗ tiếp giáp với chunk cũ có thể còn thấy đảo đá hoặc một phần đảo mới.

Từ layout v8, bộ sinh giữ chỗ cho ít nhất một đảo mỗi region thông thường rộng 512 block, với ngoại lệ quanh trung tâm, sát world border hoặc nơi đảo lân cận đã phủ region. Có thể kiểm tra v8 bằng cách đi tới vùng chưa từng tải. Lệnh `/svcity` trả vị trí theo kế hoạch và cho biết nếu tìm thấy block khớp NBT trong chunk đang tải. Các dải Void đã sinh ở bản trước vẫn thuộc dữ liệu save cũ.

Để dọn địa hình cũ mà vẫn giữ tiến trình, hãy reset có chọn lọc các region đã kiểm tra của Unknown Realm.

1. Đưa người chơi và các thực thể cần giữ ra khỏi vùng dự kiến reset. Ghi lại tọa độ công trình, cổng, điểm dịch chuyển và nơi có tài sản của người chơi. Dừng hẳn Minecraft hoặc server rồi sao lưu **toàn bộ thư mục world**. Mở một bản sao riêng để xác minh bản sao lưu khôi phục được.
2. Trên bản sao thử, lập danh sách file `r.<rx>.<rz>.mca` cần dọn trong `dimensions/shenronvoid/the_unknown_realm`. Một region bao phủ 512 × 512 block. Dùng phép chia làm tròn xuống cho tọa độ âm. Giữ trọn các region chứa đấu trường Shenron, arrival, cổng về, khu vực bảo vệ, công trình hoặc thực thể cần giữ. Với vùng trung tâm, giữ tối thiểu bốn region kết hợp `rx ∈ {-1, 0}` và `rz ∈ {-1, 0}`.
3. Chỉ chuyển các file đã chọn ra một thư mục cách ly, theo cùng tọa độ ở cả ba thư mục `region`, `entities` và `poi` nếu có. Giữ `level.dat`, `playerdata`, `advancements`, `stats`, thư mục `data` của world và dimension, cùng mọi dimension khác. Vào bản sao để kiểm tra cả vùng được sinh lại và các chunk giáp ranh, cổng đi/về, công trình và tiến trình boss.
4. Chỉ thao tác trên save thật sau khi quản trị viên xác nhận danh sách region và vị trí bản sao lưu đã kiểm chứng. Nếu cần quay lại, tắt server và khôi phục toàn bộ bản sao lưu để đồng bộ địa hình, người chơi và trạng thái boss.
