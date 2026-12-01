# Bài làm CinemaBox – Database + Backend

Họ tên:
Mã sinh viên:
Lớp:

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [x] I2  - [x] I3  - [x] Endpoint GET /api/rooms/{id}
- [x] F1  - [x] F2  - [x] F3  - [x] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có): Đã làm thêm Mục 4.3 (đặt vé, chống bán vượt ghế, hoàn tác thanh toán lỗi, huỷ vé, test tự động).

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Tôi dùng khoá bi quan (`SELECT ... FOR UPDATE`, ánh xạ bằng `@Lock(PESSIMISTIC_WRITE)` trên `ShowtimeRepository.findByIdForUpdate`). Trong một transaction, request đặt vé khoá dòng suất chiếu, đọc `available_seats`, kiểm tra đủ ghế rồi mới trừ ghế và lưu vé; request cùng suất chiếu phải xếp hàng nên không bao giờ hai request cùng đọc một số ghế cũ. Tôi chọn khoá bi quan thay vì kiểm tra rồi cập nhật thường vì cách đó bị race condition, còn khoá bi quan giữ đúng cả khi có request thanh toán lỗi chen giữa. Đã kiểm chứng bằng test `datVeDongThoi_khongBanVuotSoGhe`: 30 luồng cùng đặt 1 vé vào suất còn 10 ghế, kết quả đúng 10 vé CONFIRMED, 20 request nhận 409 NOT_ENOUGH_SEATS, `available_seats` còn 0 và không âm.

### Cách bạn hoàn tác khi thanh toán lỗi

Toàn bộ việc khoá suất chiếu, kiểm tra ghế, gọi `PaymentGateway.charge`, trừ ghế và lưu vé nằm trong cùng một transaction. Tôi chỉ trừ ghế và ghi vé sau khi `charge` trả về thành công, nên khi cổng thanh toán ném `PaymentFailedException`, transaction rollback và dữ liệu không đổi: số ghế giữ nguyên, không có dòng `bookings` nào được tạo. Test `thanhToanBiTuChoi_tra402_vaDuLieuDuocHoanTac` kiểm tra request 6 vé với giá 300.000 đồng (vượt hạn mức 1.000.000 đồng) trả 402 PAYMENT_FAILED, sau đó ghế vẫn là 10 và bảng `bookings` không có dòng nào cho suất chiếu đó.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

Lớp `BookingApiTest` (9 test):
- `datVeHopLe_tra201_truGhe_vaLuuVeConfirmed`: đặt 2 vé trả 201, tổng tiền đúng, có `paymentRef`, ghế giảm 2, có 1 vé CONFIRMED.
- `khachGold_duocGiam20PhanTram`: khách GOLD mua 2 vé giá 100.000 đồng chỉ trả 160.000 đồng.
- `thanhToanBiTuChoi_tra402_vaDuLieuDuocHoanTac`: thanh toán bị từ chối trả 402, ghế và bảng bookings không đổi (test bắt buộc của đề).
- `khongDuGhe_tra409_vaKhongDoiDuLieu`: suất còn 1 ghế, đặt 2 vé trả 409 NOT_ENOUGH_SEATS, dữ liệu không đổi.
- `datVeSaiDuLieu_tra400_vaKhongDoiDuLieu`: quantity 0, quantity 7, thiếu customerId đều trả 400 VALIDATION_FAILED kèm đúng tên trường.
- `khachHoacSuatChieuKhongTonTai_tra404`: khách/suất chiếu không tồn tại trả 404 NOT_FOUND.
- `datVeDongThoi_khongBanVuotSoGhe`: 30 luồng cùng đặt vào suất còn 10 ghế, đúng 10 thành công, không bán vượt, không từ chối nhầm.
- `huyVe_traLaiGhe_vaChiHuyDuocMotLan`: huỷ vé trả lại ghế và chuyển CANCELLED; huỷ lần hai trả 409 INVALID_STATE; vé không tồn tại trả 404.
- `coSoDuLieu_tuChanSoGheAm`: câu UPDATE đặt `available_seats = -1` bị ràng buộc CHECK của cơ sở dữ liệu chặn.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Cách chống bán vượt ghế khi nhiều request đặt cùng lúc | Gợi ý dùng `@Lock(PESSIMISTIC_WRITE)` trên dòng suất chiếu, kiểm tra và trừ ghế trong cùng transaction | Giữ. Đã kiểm chứng bằng test 30 luồng trên 10 ghế: đúng 10 vé thành công, ghế còn 0. |
| 2 | Làm sao hoàn tác khi cổng thanh toán từ chối | Gợi ý gọi `charge` trước khi trừ ghế để lỗi không kịp thay đổi dữ liệu, hoặc trừ ghế rồi rollback | Giữ cách gọi `charge` trước khi ghi dữ liệu, vì nó đơn giản và chắc chắn không để lại vé rác; test 402 xác nhận ghế và bookings không đổi. |
| 3 | Viết test đồng thời bằng JUnit | Gợi ý dùng `ExecutorService`, `CountDownLatch` và đếm số lần thành công/thất bại | Sửa lại để mỗi test tự tạo phim/phòng/suất chiếu/khách riêng, không phụ thuộc id và dữ liệu mẫu; đã chạy `./gradlew test` xanh toàn bộ. |
