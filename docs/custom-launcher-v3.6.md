# CleanYourTV 3.6 custom cho Mi Box

Bản custom giữ lưới 5 ứng dụng mỗi hàng và chừa khoảng trống phía trên Dock. Bốn nút mở menu nguồn, Wi-Fi, hình nền và cài đặt hệ thống. Home có đồng hồ, ngày dương, ngày âm, CPU và RAM khả dụng. CPU lấy mẫu đầu sau khoảng 750 ms. Sau đó hai chỉ số cập nhật mỗi 5 giây khi Home đang hiển thị. Menu giữ OK cho phép ẩn ứng dụng hoặc mở hộp xác nhận gỡ app của Android. Thư viện ứng dụng nằm cuối lưới.

Hình nền dùng 14 ảnh từ [bộ Scenes](../themes/scenes/), đóng gói khi build. Nút nguồn cần trợ năng của chính launcher để mở menu nguồn Android. Trên thiết bị thử, 3.6 đã được đặt làm Home mặc định qua package `com.gathin.tvhome.preview`. Việc đổi hình nền, trở về đúng vị trí trên thanh sau khi nhấn Back, mở Wi-Fi và hộp xác nhận gỡ cài đặt đã được thử trên MiTV-AFMU0, Android API 34.

## Gán nút remote

Trên MiTV-AFMU0, bật trợ năng **Màn hình chính** của CleanYourTV 3.6. Giữ OK trên biểu tượng **Cài đặt Mi Box** để mở **Gán nút remote**. Bấm nhanh biểu tượng sẽ mở cài đặt hệ thống. Bảng cho chọn ứng dụng, thư viện, Wi-Fi, cài đặt, màn hình chờ hoặc **Bỏ gán**.

Ánh xạ mặc định gồm YouTube → YouTube, Prime Video → Apple TV, Apps → Thư viện ứng dụng, Xiaomi TV+ → Phim4K và Mic → Tìm kiếm trong app đang dùng. Tìm kiếm cần firmware chuyển phím Mic cho trợ năng và ứng dụng có điểm mở tìm kiếm công khai. Nếu ứng dụng thiếu điểm mở đó, launcher hiện thông báo ngắn. Chọn **Trả về Giọng nói** trên hàng Mic để giao nút lại cho hệ thống. Các phím điều hướng và âm lượng vẫn dùng hành vi hệ thống. Lựa chọn mới có hiệu lực ngay và được lưu trong dữ liệu của launcher. Sau khi cài mới, bảng dùng lại ánh xạ mặc định. [Sơ đồ phím theo thiết bị](../examples/xiaomi-mitv-afmu0/README.md#remote-buttons)

## Nghiệm thu Mi Box 4K

Ngày 06/12/2026, người dùng nghiệm thu CleanYourTV 3.6 custom trên MiTV-AFMU0. Bản 3.6 là Home mặc định, bản 2.6 đã được gỡ và trợ năng 3.6 đã bật. Người dùng xác nhận YouTube, Prime Video → Apple TV, Apps → Thư viện ứng dụng và Xiaomi TV+ → Phim4K đều hoạt động trên remote thật.

Ngoại lệ đã chấp nhận: trên Mi Box này, nút Mic vẫn mở Trợ lý giọng nói khi được gán Tìm kiếm. Người dùng có thể chọn một phím khác trong bảng gán nút để thử chức năng tìm kiếm trên ứng dụng hỗ trợ.

Profile đã được đối chiếu trên box với đủ 27 gói tắt và 5 giới hạn chạy nền. Mã nguồn của bản đã nghiệm thu ở commit `0e53454a`.

## Cài mới onn. 4K Streaming Box (YOC)

Trong ba mẫu ngắn trên cùng box khi từng launcher lần lượt làm Home, PSS trung vị là khoảng 130 MiB cho Projectivy và 41 MiB cho CleanYourTV. RAM khả dụng của cả hệ thống không tăng trong lượt đo. Trong thử nghiệm này, cả hai launcher vẫn được cài và các trợ năng hiện có còn chạy. Đã trả Home về Projectivy sau thử nghiệm. Netflix mở được sau khi giới hạn chạy nền, còn phát video cần kiểm tra trên TV.

Trên onn. 4K, giữ OK trên biểu tượng Cài đặt hệ thống để mở bảng gán phím. Bảng có Hồ sơ, Lịch truyền hình, Disney+, Paramount+, YouTube và Cài đặt. Hồ sơ mở Thư viện ứng dụng, YouTube mở YouTube và Cài đặt mở trang cài đặt. Lịch truyền hình, Disney+ và Paramount+ giữ mặc định hệ thống cho đến khi được gán. Cần thử các nút bằng remote thật với trợ năng CleanYourTV bật. Thử cả thao tác giữ âm lượng trước khi chuyển khỏi TV Quick Actions.

[Profile onn. 4K](../tools/profiles/onn-yoc-api34.json) áp dụng 12 mục đã đối chiếu trên thiết bị, giới hạn Netflix chạy nền, bật trợ năng CleanYourTV và đặt launcher làm Home. Profile ưu tiên các mục đã có trong danh sách CleanYourTV hoặc đã được xác minh thuộc giao diện cũ, nhạc và màn hình chờ. Cấu hình gói khác có từ trước, dữ liệu ứng dụng và các lựa chọn remote cá nhân nằm ngoài phạm vi cài mới. Projectivy và TV Quick Actions đã được gỡ khi nghiệm thu thiết bị. Script cài mới không tự gỡ ứng dụng.

Sau khi hoàn tất thiết lập Android và kết nối ADB, chạy từ thư mục repo:

```powershell
.\tools\setup-onn-yoc.ps1
```

Script tự build APK với JDK 17 và Android SDK 34. Dùng `-ApkPath` nếu đã có APK tương thích, `-Serial` nếu có nhiều thiết bị online và `-VerifyOnly` để kiểm tra hiện trạng. Nếu Wi-Fi còn thuộc Setup Wizard, script dừng trước khi tắt nó. Kết nối lại Wi-Fi từ Cài đặt Android rồi chạy lại.

Kiểm tra sau khi gỡ hai app cũ ghi nhận khoảng 936 MiB RAM khả dụng, CPU toàn box khoảng 11% khi ở Home. Netflix vẫn có thể mở dịch vụ đề xuất sau reboot dù đã giới hạn chạy nền. Thử tắt receiver của Netflix cần kiểm tra riêng qua reboot và phát video trước khi thêm vào profile.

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

Profile Mi Box bật trợ năng của CleanYourTV để nút nguồn và các nút remote hoạt động sau khi cài lại. Các profile khác chỉ bật trợ năng này khi đặt `enableHomeKeyHelper` thành `true`.

Profile chỉ chứa tên gói và chính sách chạy nền. Sau khi đặt lại box, việc cài các ứng dụng, đăng nhập tài khoản, kết nối Wi-Fi và chọn lại hình nền thực hiện theo cài đặt của người dùng. Để thêm box khác, tạo một JSON bên cạnh profile Mi Box với các trường `device`, `model`, `sdk`, `disabledPackages` và `restrictedBackgroundPackages` sau khi xác minh trên đúng thiết bị.
