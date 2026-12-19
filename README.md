# OpenMini

OpenMini là ứng dụng Android AI client kết nối trực tiếp với **Gemini API**, sử dụng **Jetpack Compose (Kotlin)** cho giao diện và **Rust + UniFFI** cho lõi xử lý. Giao diện Liquid Glass dùng AGSL `RuntimeShader` trên Android 13+ và fallback trên các phiên bản Android cũ hơn.

> **Trạng thái:** mã nguồn đang ở giai đoạn phát triển/review. GitHub Actions được cấu hình để chạy Rust tests và tạo APK debug; chỉ xem APK là dùng được sau khi workflow hoàn tất thành công và đã kiểm thử trên thiết bị.

## Kiến trúc và tính năng

- **Rust core:** Gemini API streaming qua SSE, xử lý dữ liệu theo byte để tránh lỗi UTF-8 khi chunk mạng bị chia giữa ký tự; SQLite WAL; quản lý hội thoại; ThinkingConfig; Google Search grounding; hủy stream và regenerate.
- **Android UI:** Kotlin, Jetpack Compose, Material 3, giao diện Liquid Glass; hiển thị Markdown/code, sao chép code, trạng thái suy nghĩ và thống kê token.
- **Bảo mật:** API key được lưu bằng Android Keystore (AES-GCM). API key vẫn phải được gửi tới máy chủ Gemini hoặc endpoint do người dùng cấu hình để thực hiện yêu cầu. Chỉ cấu hình endpoint HTTPS đáng tin cậy.
- **Nền tảng:** Android 8.0+ (minSdk 26); ABI `arm64-v8a` và `armeabi-v7a`.

## Build APK bằng GitHub Actions

1. Mở tab **Actions** của repository và chọn workflow **Build OpenMini APK**.
2. Workflow tự chạy khi có push lên `main`; có thể chạy thủ công bằng **Run workflow**.
3. Chờ các bước Rust tests, build native libraries, sinh UniFFI Kotlin bindings và Gradle build hoàn tất.
4. Nếu workflow thành công, tải artifact **OpenMini-debug-apk** ở phần Artifacts của lần chạy đó.

APK debug không phải bản phát hành production. Để tạo APK Release có ký số và bật cập nhật trong ứng dụng, làm theo [hướng dẫn phát hành và cập nhật](docs/UPDATES.md).

## Cập nhật trong ứng dụng

Mở **Cài đặt → Cập nhật**, chọn Stable hoặc Nightly, kiểm tra phiên bản, tải APK và xác minh trước khi mở trình cài đặt Android. Quy trình ký số, cấu hình GitHub Secrets và lần chuyển đầu tiên từ Debug sang Release được mô tả trong [docs/UPDATES.md](docs/UPDATES.md).

## Build cục bộ

Yêu cầu JDK 17, Android SDK/NDK `27.2.12479018`, Rust stable cùng hai target `aarch64-linux-android` và `armv7-linux-androideabi`, `cargo-ndk`, và Gradle 8.10.2. Xem `.github/workflows/build-apk.yml` để biết thứ tự build được CI sử dụng.

## Báo cáo sự cố

OpenMini có thể thu thập metadata về lần thoát bất thường trước đó trên Android 11+ và chỉ gửi lên GitHub sau khi người dùng bật đồng ý trong **Cài đặt → Chẩn đoán**. Xem [cấu hình và quyền riêng tư](docs/CRASH_REPORTING.md).

## Cấu hình API

Mở **Settings** trong ứng dụng để nhập API key và cấu hình Gemini endpoint/model. Không commit API key, file cấu hình cá nhân, keystore hoặc secret vào repository.

## Kiểm tra tương thích build

Dự án ghim Kotlin Gradle Plugin 2.1.0 và Android Gradle Plugin 8.7.2; cặp phiên bản này nằm trong phạm vi tương thích được Kotlin công bố. Gradle 8.10.2 được workflow sử dụng.
