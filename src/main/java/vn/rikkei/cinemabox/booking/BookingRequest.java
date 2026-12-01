package vn.rikkei.cinemabox.booking;

/** Body đặt vé: cả 3 trường bắt buộc, quantity từ 1 đến 6. */
public record BookingRequest(
        Long customerId,
        Long showtimeId,
        Integer quantity) {
}
