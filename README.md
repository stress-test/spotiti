# YTM Lite

App Android nghe YouTube Music: tìm bài, phát nền, điều khiển ở thông báo và màn hình khóa,
thư viện có **danh sách phát** (lưu trong máy) và **tải về** để nghe offline.
Logic gọi API lấy từ ytm-rs 0.4.1 (`src/ytmapi.rs`, `src/ytm.rs`, `src/innertube.rs`).

## Build APK (không cần cài gì trên máy)
1. Tạo repo GitHub (nên để private), đẩy toàn bộ thư mục này lên nhánh `main`.
2. Vào tab **Actions** → **Build APK** → chạy (tự chạy khi push). Khoảng 3-6 phút.
3. Tải artifact `ytm-lite-apk` → giải nén → cài file `app-release.apk` trên điện thoại
   (cho phép "cài từ nguồn không xác định").

APK ký bằng `keystore/ytmlite.jks` cố định nên bản mới cài đè bản cũ được.
Khóa này nằm công khai trong repo: chỉ dùng cá nhân. Muốn phát hành thì tạo khóa riêng.

## Vì sao ít tốn pin và mượt
- Chỉ phát âm thanh (AAC), tắt track video, không giải mã hình.
- Bộ đệm 60-120 giây: mạng và CPU nghỉ lâu giữa các lần tải.
- ExoPlayer trong foreground service, `WAKE_MODE_NETWORK` chỉ giữ máy thức khi đang phát.
- Link nhạc chỉ lấy lúc phát từng bài (không giải sẵn cả hàng chờ), có cache 20 phút.
- Thanh tua chỉ cập nhật khi app đang hiện và đang phát; không có tác vụ nền, polling hay wake-lock riêng.
- Bài tải về phát thẳng từ file trong máy (không dùng mạng); tải bằng WorkManager nên hệ thống tự gom việc, chỉ chạy khi có mạng.
- Giao diện Compose Material 3, tự theo chế độ sáng/tối (tối tiết kiệm pin màn OLED); R8 thu nhỏ APK.

## Chưa có (làm tiếp được)
Đăng nhập tài khoản (nên danh sách phát chỉ lưu trong máy, chưa đồng bộ với YouTube Music), lời bài hát, hẹn giờ tắt, lưu hàng chờ, sắp xếp lại bài trong danh sách.

## Lưu ý
- Mã này chưa được biên dịch thử khi viết (môi trường không có Android SDK). Nếu CI báo lỗi, gửi log cho mình để sửa.
- YouTube hay đổi API/chặn client; `Yt.kt` là nơi cần cập nhật.
