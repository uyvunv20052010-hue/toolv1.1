# Shopee Auto Video (Android)

## Lấy / cập nhật file APK (Windows + Chrome)
1. Vào repo GitHub `tool-shopee-video` > **Add file > Upload files**.
2. Mở thư mục `ShopeeAutoVideo` đã giải nén, chọn **tất cả bên trong** (không kéo cả thư mục cha), kéo thả lên trang. Chọn ghi đè khi trùng tên.
3. Bấm **Commit changes**. Workflow "Build APK" tự chạy (hoặc Actions > Build APK > Run workflow).
4. Khi có dấu tích xanh, mở lần chạy đó, kéo xuống **Artifacts**, tải `ShopeeAutoVideo-apk`, giải nén lấy file `.apk`.
5. Chuyển sang điện thoại, cài đè. Mở app > bật Trợ năng > Lưu & mở Shopee > bấm ▶ ở cửa sổ nổi.

## Bản 1.1
- Cửa sổ nổi kéo di chuyển tự do; nút "—" thu nhỏ thành bong bóng "S" (kéo được, chạm để mở lại).
- Bỏ dòng chữ "Tool chỉ…".
- Tự lướt theo chu kỳ (mặc định 10s/lần). Mục "Xem 1 phút" không cần treo.
- Chỉ đứng chờ khi thấy ô xanh "Xem 10 mins để nhận"; không thấy thì cứ tự lướt.
- Ký bằng keystore cố định (app/keystore/shopee.jks) để các bản sau cài đè được, không bị lỗi chữ ký.
