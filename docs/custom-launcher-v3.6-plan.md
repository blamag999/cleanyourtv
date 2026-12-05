# Kế hoạch tùy chỉnh CleanYourTV 3.6

Mã nguồn đã thử trên Mi Box và cách build, cài lại được ghi trong [Hướng dẫn bản custom](custom-launcher-v3.6.md). Hướng dẫn đó mô tả trạng thái đã triển khai. Nội dung bên dưới lưu lịch sử phân tích và các phương án đã xem xét.

## Phạm vi triển khai đã chốt

Dùng CleanYourTV 3.6 làm baseline. Đợt tùy chỉnh đầu gồm hai thay đổi:

1. Thanh nhanh có ba nút chỉ dùng biểu tượng, từ trái sang phải là Khởi động lại, Cài đặt CleanYourTV và Cài đặt Mi Box. Dùng lại các lối vào cài đặt sẵn có. Khởi động lại cần xác nhận với focus mặc định ở Hủy. Khả năng gọi hộp khởi động lại hay Menu nguồn phụ thuộc firmware.
2. Thêm Google Photos làm nguồn hình nền tùy chọn. Người dùng chọn bộ ảnh, có thể đổi ảnh ngay hoặc xoay theo chu kỳ. Xác minh quyền truy cập và điều kiện sử dụng ảnh lâu dài trước khi triển khai. Tùy chọn dùng chung bộ ảnh chỉ áp dụng cho màn hình chờ CleanYourTV nếu có thể tái dùng cơ chế hình nền sẵn có. Ambient Mode hiện tại vẫn do Mi Box quản lý.

Giữ bố cục, menu ứng dụng, thống kê và các tùy chọn của 3.6. Các ý tưởng giao diện bổ sung, thời tiết, cảm biến nhiệt độ, updater và các tính năng trong bảng F01–F11 là tham chiếu cho đợt sau. Quyết định phạm vi này áp dụng khi lập kế hoạch triển khai và nghiệm thu. Gate 2 về migration, ký APK và khôi phục HOME vẫn cần thực hiện trước khi thử nâng cấp.

## Baseline và bằng chứng

Baseline trên fork là commit [4f357655](https://github.com/blamag999/cleanyourtv/commit/4f3576552871be4485e3e093220687adbc576028). Đợt này chỉ lập kế hoạch trên `custom/launcher-v3.6`. Mọi lần cài, chuyển HOME, debloat và phát hành đều nằm ngoài đợt này.

| Hạng mục | APK 2.6 trích từ audit | Mã nguồn 3.6 tại baseline |
| --- | --- | --- |
| Phiên bản | 2.6, versionCode 7 | 3.6, versionCode 15 |
| Package | `com.gathin.tvhome` | Cùng package mặc định. Gradle có tùy chọn `launcherApplicationId` cho firmware có danh sách HOME |
| SDK | min 26, target 34, compile 34 | min 26, target 34, compile 34 |
| Ký APK | `apksigner verify` PASS, một chứng chỉ Android Debug, scheme v2 | Release dùng `signingConfigs.debug`. Chứng chỉ của APK tương lai phụ thuộc keystore thực tế |
| Mạng | APK khai báo `INTERNET`, JSON có khóa thời tiết | Manifest launcher không khai báo `INTERNET`, parser không đọc các khóa thời tiết cũ |
| Tối ưu và mở rộng | Audit là ảnh chụp trạng thái, chưa xác định mã nguồn chính xác đã build APK | Release dùng R8 và shrinkResources. Có module cards cần người dùng duyệt, add-on tùy chọn, `bench.py` và Perfetto |

SHA-256 của `base.apk` khớp manifest audit. Metadata được đọc trực tiếp bằng `aapt dump badging` và khớp package dump. Audit còn có JSON, `theme_revision` và 14 hình nền. File ZIP, APK, ảnh, dump và giá trị cấu hình cá nhân chỉ dùng cục bộ. Các phép so sánh là giữa APK thực tế và snapshot mã nguồn 3.6. Chưa có kết quả chạy 3.6 hay lịch sử từng tính năng giữa hai bản.

Nguồn baseline: [Gradle](../launcher/app/build.gradle), [manifest](../launcher/app/src/main/AndroidManifest.xml), [Config.java](../launcher/app/src/main/java/com/gathin/tvhome/Config.java), [theme keys](../themes/README.md), [launcher settings](launcher.md), [module cards](modules.md), [bench](../tools/bench.py) và [Perfetto](../tools/trace.md).

## Migration cấu hình

| Nhóm | Xử lý |
| --- | --- |
| Dock | Giữ nguyên thứ tự `dock_apps`. Kiểm tra 8 vị trí trên ảnh tổng hợp và thiết bị thử. `columns` nhận 1–8 từ theme, còn override bằng remote hiện chỉ nhận 4–7. Chỉ bổ sung `columns: 8` khi preview cho thấy cần. Báo app thiếu trước khi áp dụng, tránh mất ý định sắp xếp khi chuyển profile. Kiểm tra tác động của `fill_dock` và thứ tự đã lưu trên TV. |
| Hình nền | Giữ `wallpaper`, `wallpaper_rotation_minutes`, `wallpaper_dim`, `dock_band`, `background_color` và tài sản ảnh theo đường dẫn tương đối. Kiểm tra xoay theo chu kỳ cũ, restart và chọn ảnh cố định bằng remote. |
| Lịch và thống kê | Giữ `lunar_date`, `lunar_utc_offset` và `show_stats`. Kiểm tra lịch Việt cả khi locale hệ thống khác, giao ngày và tháng nhuận. Kiểm tra CPU và RAM theo khả năng đọc của Android trên từng thiết bị. |
| Tùy chọn Home | Giữ `handle_view_inputs`, `always_show_names`, `dock_title`, `app_library`, `library_button`, `reduced_motion` và `tile_menu`. `handle_view_inputs` điều khiển intent hệ thống. Ẩn nút giao diện bằng `show_inputs_pill`, kiểm thử phím Input riêng. |
| 5 khóa legacy | Parser 3.6 không đọc `weather_lat`, `weather_lon`, `weather_place`, `dream_button` và `top_compact`. Giữ nguyên trong bản gốc và báo ở preview. Weather chỉ chuyển sau khi duyệt F05. Đối chiếu hành vi hai khóa giao diện bằng ảnh thử rồi mới ánh xạ, ví dụ đường vào Clock Dream hoặc kiểu thanh đầu trang tương ứng. |

Dùng một định dạng import/export có phiên bản cho theme, lựa chọn remote, thứ tự app và tài sản ảnh. Nhận JSON 2.6 chưa version qua bộ chuyển đổi có allowlist và giới hạn kiểu/miền. Cho xem trước mục giữ được, mục chưa ánh xạ, app thiếu và ảnh lỗi. Dùng dữ liệu giả cho fixture, giới hạn kích thước/số lượng ảnh và từ chối đường dẫn tuyệt đối, thoát thư mục hoặc trùng đích. Giữ nguyên bản gốc. Ghi staging và chỉ thay bộ đang hoạt động sau khi kiểm tra hết, có snapshot tự khôi phục khi lỗi hoặc bị ngắt. Import lại cùng nội dung phải cho cùng kết quả. Bản export nằm ở nơi người dùng chọn và có tùy chọn bỏ dữ liệu vị trí.

Thứ tự ưu tiên 3.6 là mặc định XML → theme → lựa chọn trên TV. `Config` có bản sao JSON nội bộ và dùng `theme_revision` để đồng bộ hoặc xóa một số override cũ. Xuất riêng override và thứ tự đã lưu nếu có thể truy cập hợp lệ. Khi import, tạo revision đích và áp lại override sau bước đồng bộ. Không dựa vào Android Auto Backup vì manifest 3.6 đặt `allowBackup=false`. Audit hiện có đủ dữ liệu theme đã thấy, còn SharedPreferences và thứ tự chỉnh trực tiếp cần kiểm chứng riêng.

## Signing và đường quay lại

- **Cập nhật tại chỗ** chỉ khi APK thử dùng cùng applicationId, versionCode tăng và chứng chỉ khớp APK 2.6 đã xác minh. So chứng chỉ thực tế bằng `apksigner verify --verbose --print-certs` trên cả hai APK và thử nâng cấp trên thiết bị thử. Tên Android Debug không chứng minh cùng khóa. APK sao lưu chỉ chứa chứng chỉ công khai. Chưa xác nhận có khóa riêng tương ứng để ký bản mới.
- **Cài song song** là hướng ưu tiên nếu thiếu khóa cũ. Chọn applicationId riêng và khóa release riêng ngoài Git, đặt tên nhận diện rõ, rà soát component, authority, helper và mặc định HOME theo build. Dữ liệu ứng dụng tách theo package nên chuyển qua import. Chỉ chuyển HOME khi firmware cho phép và đã thử mở thủ công, nhập dữ liệu, vào Settings, nhấn HOME và reboot. Quay về launcher cũ bằng Home picker hoặc đường khôi phục đã thử.
- **Cài sạch cùng package** chỉ xem xét nếu firmware không chấp nhận package mới và người dùng duyệt rủi ro mất app data. Xác minh launcher thay thế và kiểm thử export/import trước. Quay lại 2.6 bằng APK sao lưu riêng và dữ liệu gốc. Android có thể chặn hạ version tại chỗ, nên phải diễn tập đường phục hồi trên thiết bị thử trước.
- Bản custom phát hành cần khóa release ổn định có bản sao lưu bảo mật, versionCode tăng và APK được xác minh trước upload. Việc đổi khóa cho package cũ chỉ cân nhắc khi có khóa nguồn, lineage hợp lệ và đã kiểm thử trên API thực tế. [Tài liệu ký Android](https://developer.android.com/studio/publish/app-signing).

## Rà soát F01–F11

| Mã | Baseline 3.6 và hạng mục còn lại | Tiêu chí nghiệm thu |
| --- | --- | --- |
| F01 | **Cải tiến.** Locale `vi` và resources tiếng Việt đã có. Rà các chuỗi fallback, format ngày, placeholder, thuật ngữ và chữ động. | Duyệt Home, menu, Settings, thẻ lỗi và Clock Dream bằng tiếng Việt trên remote, so cả chuỗi có dấu và độ dài trên 720p. |
| F02 | **Có sẵn trong theme.** `show_inputs_pill=false` ẩn nút và mục trong top menu. Thêm công tắc remote nếu duyệt. | D-pad bỏ qua vị trí ẩn, phím Input và hành vi hệ thống được thử riêng. |
| F03 | **Cải tiến.** Có Settings, reorder, menu giữ OK, số cột, giảm hiệu ứng, wallpaper và định dạng đồng hồ. Mở rộng các mục đã duyệt trong F02/F04–F08. | Hoàn thành chọn, đổi, hủy, lưu và reset bằng D-pad/OK/Back. Focus quay lại mục hợp lệ sau khi đổi bố cục. |
| F04 | **Cải tiến.** Có `columns` 1–8 trong theme và tile tự co. Bổ sung phạm vi remote được duyệt và điều khiển kích thước/khoảng cách có giới hạn. | Dock 8 app và lưới vẫn vừa ở 720p/1080p, focus không chồng nhau, Back khôi phục preview. |
| F05 | **Cải tiến và phát triển mới.** Có lịch âm, lịch dương và format đồng hồ. Thêm công tắc riêng. Đề xuất thử thời tiết qua add-on tùy chọn, duyệt nguồn, tần suất, vị trí và cache trước. | Lịch âm đúng múi giờ và tháng nhuận. Khi offline weather hiển thị cache có tuổi dữ liệu hoặc tự ẩn. Launcher chính giữ mô hình hiện tại không cần INTERNET theo thiết kế add-on. |
| F06 | **Cải tiến.** `show_stats` có CPU, bộ nhớ và dung lượng. Xác định số RAM khả dụng, đo CPU trên firmware và thêm nhiệt độ nếu có nguồn hợp lệ. | Kiểm tra giá trị/đơn vị và trạng thái không hỗ trợ. Dừng polling khi rời Home, không dùng quyền mới chỉ để lấy nhiệt độ. |
| F07 | **Cải tiến.** Theme đã có một số cờ độc lập như greeting, stats và Inputs. Thêm cờ có phạm vi rõ cho các phần được duyệt. | Tắt từng phần kết thúc công việc nền tương ứng và không tạo focus chết. Vẫn vào được Settings. |
| F08 | **Phát triển mới trên cơ chế theme.** Dùng pipeline ở mục migration cho backup/restore bằng remote. | Round-trip dữ liệu giả đầy đủ, lỗi ảnh/JSON/dung lượng không làm hỏng cấu hình đang dùng. |
| F09 | **Phát triển mới cho launcher.** Bắt đầu từ GitHub Release thủ công. Updater tự kiểm tra là lựa chọn sau khi duyệt quyền mạng và bề mặt cập nhật. | Kiểm tra đúng package, signer và versionCode, công bố SHA-256, Android yêu cầu người dùng chấp thuận cài. |
| F10 | **Cải tiến.** Tái dùng themes và preset chung, lựa chọn profile Mi Box hoặc TX3 Mini thủ công. | Xác nhận Android API, độ phân giải, keymap và khả năng HOME từng firmware. Nếu TX3 Mini chạy Armbian, profile APK chỉ dùng khi boot Android tương thích. |
| F11 | **Đo và cải tiến.** Tái dùng R8, reduced motion, `bench.py` và Perfetto. Đo cùng thiết bị, theme, thao tác và trạng thái nhiệt. | Ghi median/p95 độ trễ D-pad, jank, cold start, thời gian về Home, idle PSS và CPU cho 2.6, 3.6 và custom. Chốt ngưỡng từ baseline đo lặp trước khi nhận các thay đổi. |

## Thứ tự và gate

1. **G1 — Giao diện và phạm vi.** Duyệt mockup Home/Settings dùng dữ liệu giả, ưu tiên F01–F04, F05 phần lịch và F07. Chốt hành vi nút Inputs và cách xử lý hai khóa bố cục cũ trước khi sửa mã. F11 lấy baseline xuyên suốt.
2. **G2 — Dữ liệu, package và signing.** Duyệt đường nâng cấp hoặc cài song song, chủ sở hữu khóa, báo cáo ánh xạ và preview F08, cách khôi phục HOME và app data. Kiểm thử fixture cũ, dữ liệu lỗi và retry trước khi dùng backup thật.
3. **G3 — Thiết bị thử và tính năng tùy chọn.** Duyệt môi trường Android thử, profile F10, nguồn/vị trí weather, số liệu nhiệt độ, và cách phát hành/cập nhật F09. Đo F11, thử reboot, HOME, mở ứng dụng, thiết lập và rollback. Việc thử trên thiết bị cần được duyệt riêng.
4. **G4 — Phát hành và cài thực tế.** Chỉ sau khi nghiệm thu các gate trước. Duyệt APK mới, fingerprint, SHA-256, kết quả thử và rollback. Xin duyệt riêng cho GitHub Release và thiết bị đích.

## Phạm vi giao diện đã duyệt

- Dựa trên bố cục CleanYourTV đang dùng. Góc trên trái có đồng hồ và ngày dương nổi bật, tiếp đến là âm lịch rồi một hàng biểu tượng và số liệu CPU, tỷ lệ RAM khả dụng và nhiệt độ. Bật tắt riêng từng mục. Chỉ hiện nhiệt độ khi có nguồn đo phù hợp.
- Góc trên phải có ba biểu tượng, từ trái sang phải là Khởi động lại, Cài đặt CleanYourTV, Cài đặt Mi Box. Khởi động lại có xác nhận với focus ở Hủy. Kiểm tra khả năng mở hộp khởi động lại hoặc menu nguồn của firmware. Các biểu tượng có nhãn trợ năng.
- Giữ cách quản lý app bằng menu giữ OK và App library của CleanYourTV. Thêm ứng dụng từ thư viện để hiện trên Home và ẩn trực tiếp từ menu của ô ứng dụng. Tổng số ô theo số ứng dụng được chọn hiển thị. Cài đặt bố cục chỉ chỉnh số ô mỗi hàng, không có mục nhập tổng số app hay danh sách chọn từng app. Banner 16:9 có giới hạn kích thước để ít cột không làm ô quá lớn.
- Hình nền có thể đổi ngay hoặc luân phiên. Giữ nền có sẵn, cho chọn bộ ảnh qua Google Photos và tùy chọn dùng chung với màn hình chờ CleanYourTV. Không có mục tải ảnh từ thiết bị. Google Photos, quyền lưu ảnh và đường dùng chung màn hình chờ cần thử riêng. Giữ Ambient Mode hiện tại trên Mi Box cho đến khi người dùng chủ động đổi.
- Ưu tiên tái dùng giao diện, trình đọc theme và cơ chế hình nền sẵn có. Chỉ lấy thống kê khi Home đang hiện và mục tương ứng bật. Google Photos là tùy chọn, tách khỏi luồng mở Home. Giữ hiệu ứng nhẹ và đo độ trễ remote, PSS và CPU idle qua F11.
