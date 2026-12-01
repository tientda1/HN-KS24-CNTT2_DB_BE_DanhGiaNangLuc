package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.PreparedStatement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.web.servlet.MockMvc;
import vn.rikkei.cinemabox.booking.BookingRequest;
import vn.rikkei.cinemabox.booking.BookingResponse;
import vn.rikkei.cinemabox.booking.BookingService;
import vn.rikkei.cinemabox.booking.NotEnoughSeatsException;

/**
 * Test cho API đặt vé. Mỗi test tự tạo dữ liệu riêng nên không phụ thuộc dữ liệu mẫu.
 */
@SpringBootTest
@AutoConfigureMockMvc
class BookingApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private BookingService bookingService;

    private long insert(String sql, Object... args) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, new String[]{"id"});
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            return ps;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    private long taoSuatChieu(long price, int availableSeats) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        long movieId = insert(
                "INSERT INTO movies (title, genre, duration_min, age_rating, release_date) VALUES (?,?,?,?,?)",
                "Phim test " + suffix, "ACTION", 100, "T13", LocalDate.of(2026, 1, 1));
        long roomId = insert(
                "INSERT INTO rooms (name, total_seats) VALUES (?,?)",
                "Phòng test " + suffix, Math.max(availableSeats, 1));
        return insert(
                "INSERT INTO showtimes (movie_id, room_id, start_time, price, available_seats) VALUES (?,?,?,?,?)",
                movieId, roomId, LocalDateTime.of(2026, 12, 10, 19, 0), price, availableSeats);
    }

    private long taoKhach(String memberLevel) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return insert(
                "INSERT INTO customers (full_name, email, phone, member_level, created_at) VALUES (?,?,?,?,?)",
                "Khách test", "test-" + suffix + "@example.com", "0900000000", memberLevel, LocalDateTime.now());
    }

    private int gheConLai(long showtimeId) {
        return jdbc.queryForObject("SELECT available_seats FROM showtimes WHERE id = ?", Integer.class, showtimeId);
    }

    private int soVeConfirmed(long showtimeId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                Integer.class, showtimeId);
    }

    private int soVeBatKy(long showtimeId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE showtime_id = ?", Integer.class, showtimeId);
    }

    @Test
    void datVeHopLe_tra201_truGhe_vaLuuVeConfirmed() throws Exception {
        long showtimeId = taoSuatChieu(100_000L, 10);
        long customerId = taoKhach("STANDARD");

        String body = "{\"customerId\":" + customerId + ",\"showtimeId\":" + showtimeId + ",\"quantity\":2}";

        String paymentRef = mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customerId").value(customerId))
                .andExpect(jsonPath("$.showtimeId").value(showtimeId))
                .andExpect(jsonPath("$.quantity").value(2))
                .andExpect(jsonPath("$.totalAmount").value(200000))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").isNotEmpty())
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        assertTrue(paymentRef.contains("PAY-"));
        assertEquals(8, gheConLai(showtimeId));
        assertEquals(1, soVeConfirmed(showtimeId));
    }

    @Test
    void khachGold_duocGiam20PhanTram() throws Exception {
        long showtimeId = taoSuatChieu(100_000L, 10);
        long customerId = taoKhach("GOLD");

        String body = "{\"customerId\":" + customerId + ",\"showtimeId\":" + showtimeId + ",\"quantity\":2}";

        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(160000));
    }

    @Test
    void thanhToanBiTuChoi_tra402_vaDuLieuDuocHoanTac() throws Exception {
        long showtimeId = taoSuatChieu(300_000L, 10);
        long customerId = taoKhach("STANDARD");

        String body = "{\"customerId\":" + customerId + ",\"showtimeId\":" + showtimeId + ",\"quantity\":6}";

        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        assertEquals(10, gheConLai(showtimeId), "thanh toán lỗi phải hoàn nguyên số ghế");
        assertEquals(0, soVeBatKy(showtimeId), "không được để lại vé nào của lần đặt thất bại");
    }

    @Test
    void khongDuGhe_tra409_vaKhongDoiDuLieu() throws Exception {
        long showtimeId = taoSuatChieu(100_000L, 1);
        long customerId = taoKhach("STANDARD");

        String body = "{\"customerId\":" + customerId + ",\"showtimeId\":" + showtimeId + ",\"quantity\":2}";

        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        assertEquals(1, gheConLai(showtimeId));
        assertEquals(0, soVeBatKy(showtimeId));
    }

    @Test
    void datVeSaiDuLieu_tra400_vaKhongDoiDuLieu() throws Exception {
        long showtimeId = taoSuatChieu(100_000L, 10);
        long customerId = taoKhach("STANDARD");

        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":" + customerId + ",\"showtimeId\":" + showtimeId
                                + ",\"quantity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("quantity"));

        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":" + customerId + ",\"showtimeId\":" + showtimeId
                                + ",\"quantity\":7}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"showtimeId\":" + showtimeId + ",\"quantity\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("customerId"));

        assertEquals(10, gheConLai(showtimeId));
        assertEquals(0, soVeBatKy(showtimeId));
    }

    @Test
    void khachHoacSuatChieuKhongTonTai_tra404() throws Exception {
        long showtimeId = taoSuatChieu(100_000L, 10);
        long customerId = taoKhach("STANDARD");

        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":999999,\"showtimeId\":" + showtimeId + ",\"quantity\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));

        mvc.perform(post("/api/bookings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":" + customerId + ",\"showtimeId\":999999,\"quantity\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void datVeDongThoi_khongBanVuotSoGhe() throws Exception {
        int soGhe = 10;
        int soRequest = 30;
        long showtimeId = taoSuatChieu(100_000L, soGhe);
        long customerId = taoKhach("STANDARD");

        ExecutorService pool = Executors.newFixedThreadPool(soRequest);
        CountDownLatch batDau = new CountDownLatch(1);
        List<Future<String>> ketQua = new ArrayList<>();
        try {
            for (int i = 0; i < soRequest; i++) {
                ketQua.add(pool.submit(() -> {
                    batDau.await();
                    try {
                        bookingService.create(new BookingRequest(customerId, showtimeId, 1));
                        return "OK";
                    } catch (NotEnoughSeatsException e) {
                        return "HET_GHE";
                    }
                }));
            }
            batDau.countDown();

            int thanhCong = 0;
            int hetGhe = 0;
            for (Future<String> f : ketQua) {
                if ("OK".equals(f.get(60, TimeUnit.SECONDS))) {
                    thanhCong++;
                } else {
                    hetGhe++;
                }
            }

            assertEquals(soGhe, thanhCong, "mọi ghế còn lại phải bán được, không từ chối nhầm");
            assertEquals(soRequest - soGhe, hetGhe);
            assertEquals(0, gheConLai(showtimeId));
            assertEquals(soGhe, soVeConfirmed(showtimeId));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void huyVe_traLaiGhe_vaChiHuyDuocMotLan() throws Exception {
        long showtimeId = taoSuatChieu(100_000L, 10);
        long customerId = taoKhach("STANDARD");
        BookingResponse booking = bookingService.create(new BookingRequest(customerId, showtimeId, 2));
        assertEquals(8, gheConLai(showtimeId));

        mvc.perform(post("/api/bookings/" + booking.id() + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.quantity").value(2));

        assertEquals(10, gheConLai(showtimeId));

        mvc.perform(post("/api/bookings/" + booking.id() + "/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));

        assertEquals(10, gheConLai(showtimeId), "huỷ lần hai không được trả ghế thêm");

        mvc.perform(post("/api/bookings/999999/cancel"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void coSoDuLieu_tuChanSoGheAm() {
        long showtimeId = taoSuatChieu(100_000L, 10);

        assertThrows(DataAccessException.class, () -> jdbc.update(
                "UPDATE showtimes SET available_seats = -1 WHERE id = ?", showtimeId));
    }
}
