# CleanYourTV 3.6 custom cho Mi Box

Bản custom giữ lưới 5 ứng dụng mỗi hàng và chừa khoảng trống phía trên Dock. Bốn nút mở menu nguồn, Wi-Fi, hình nền và cài đặt hệ thống. Home có đồng hồ, ngày dương, ngày âm, CPU và RAM khả dụng. CPU lấy mẫu đầu sau khoảng 750 ms. Sau đó hai chỉ số cập nhật mỗi 5 giây khi Home đang hiển thị. Menu giữ OK cho phép ẩn ứng dụng hoặc mở hộp xác nhận gỡ app của Android. Thư viện ứng dụng nằm cuối lưới.

Hình nền dùng 14 ảnh từ [bộ Scenes](../themes/scenes/), đóng gói khi build. Nút nguồn cần trợ năng của chính launcher để mở menu nguồn Android. Trên thiết bị thử, 3.6 đã được đặt làm Home mặc định qua package `com.gathin.tvhome.preview`. Việc đổi hình nền, trở về đúng vị trí trên thanh sau khi nhấn Back, mở Wi-Fi và hộp xác nhận gỡ cài đặt đã được thử trên MiTV-AFMU0, Android API 34.

## Build trên Windows

Chuẩn bị JDK 17, Android SDK 34 và Platform Tools. Từ thư mục gốc của repo:

```powershell
.\launcher\gradlew.bat -p launcher :app:assembleRelease -PlauncherApplicationId=com.gathin.tvhome.preview
```

APK nằm tại `launcher/app/build/outputs/apk/release/app-release.apk`. Khi cập nhật package đã cài, dùng cùng khóa ký với bản đang chạy. APK được ký bằng debug keystore theo cấu hình Gradle của nhánh.

## Áp dụng profile

[Profile Mi Box](../tools/profiles/mibox-twilight-api34.json) lưu 27 gói tắt và 5 giới hạn chạy nền. Kết nối ADB với box đã qua thiết lập ban đầu rồi chạy từ thư mục gốc:

```powershell
.\tools\restore-custom-box.ps1 -ProfilePath .\tools\profiles\mibox-twilight-api34.json -ApkPath .\launcher\app\build\outputs\apk\release\app-release.apk
```

Dùng `-Serial` nếu có nhiều thiết bị kết nối. Dùng `-VerifyOnly` để đối chiếu profile mà không thay đổi box và không cần APK. Script kiểm tra model, tên thiết bị và API Android trước khi áp dụng. Script cài launcher, xác minh Home đã mở được rồi mới áp dụng các mục trong profile. Gói chưa cài được bỏ qua. Nhật ký trạng thái nằm trong phiên PowerShell.

Profile chỉ chứa tên gói và chính sách chạy nền. Sau khi đặt lại box, việc cài các ứng dụng, đăng nhập tài khoản, kết nối Wi-Fi và chọn lại hình nền thực hiện theo cài đặt của người dùng. Để thêm box khác, tạo một JSON bên cạnh profile Mi Box với các trường `device`, `model`, `sdk`, `disabledPackages` và `restrictedBackgroundPackages` sau khi xác minh trên đúng thiết bị.
