package vn.rikkei.cinemabox.booking;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.common.ApiError.FieldViolation;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;
import vn.rikkei.cinemabox.common.ValidationFailedException;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.payment.PaymentGateway;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@Service
public class BookingService {

    private static final int MIN_QUANTITY = 1;
    private static final int MAX_QUANTITY = 6;
    private static final String CONFIRMED = "CONFIRMED";
    private static final String CANCELLED = "CANCELLED";
    private static final String GOLD = "GOLD";

    private final BookingRepository bookingRepository;
    private final CustomerRepository customerRepository;
    private final ShowtimeRepository showtimeRepository;
    private final PaymentGateway paymentGateway;

    public BookingService(BookingRepository bookingRepository,
                          CustomerRepository customerRepository,
                          ShowtimeRepository showtimeRepository,
                          PaymentGateway paymentGateway) {
        this.bookingRepository = bookingRepository;
        this.customerRepository = customerRepository;
        this.showtimeRepository = showtimeRepository;
        this.paymentGateway = paymentGateway;
    }

    /**
     * Toàn bộ việc đọc ghế, trừ ghế, gọi thanh toán và lưu vé nằm trong MỘT transaction.
     * Dòng suất chiếu bị khoá bi quan nên các request đồng thời được xử lý lần lượt.
     * Nếu thanh toán từ chối, exception thoát ra ngoài và transaction rollback: ghế giữ
     * nguyên, không có vé CONFIRMED nào của lần đặt này.
     */
    @Transactional
    public BookingResponse create(BookingRequest request) {
        List<FieldViolation> violations = validate(request);
        if (!violations.isEmpty()) {
            throw new ValidationFailedException(violations);
        }

        Customer customer = customerRepository.findById(request.customerId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy khách hàng id=" + request.customerId()));
        Showtime showtime = showtimeRepository.findByIdForUpdate(request.showtimeId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Không tìm thấy suất chiếu id=" + request.showtimeId()));

        int quantity = request.quantity();
        if (showtime.getAvailableSeats() < quantity) {
            throw new NotEnoughSeatsException("Suất chiếu id=" + showtime.getId() + " chỉ còn "
                    + showtime.getAvailableSeats() + " ghế, không đủ " + quantity + " vé");
        }

        long totalAmount = showtime.getPrice() * quantity;
        if (GOLD.equals(customer.getMemberLevel())) {
            totalAmount = totalAmount * 80 / 100;
        }

        String paymentRef = paymentGateway.charge(customer.getId(), totalAmount);

        showtime.setAvailableSeats(showtime.getAvailableSeats() - quantity);

        Booking booking = new Booking();
        booking.setCustomer(customer);
        booking.setShowtime(showtime);
        booking.setQuantity(quantity);
        booking.setTotalAmount(totalAmount);
        booking.setStatus(CONFIRMED);
        booking.setPaymentRef(paymentRef);

        return BookingResponse.from(bookingRepository.save(booking));
    }

    /** Huỷ vé CONFIRMED và trả lại đúng số ghế đã mua. */
    @Transactional
    public BookingResponse cancel(Long id) {
        Booking booking = bookingRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy vé id=" + id));

        if (!CONFIRMED.equals(booking.getStatus())) {
            throw new InvalidStateException("Chỉ huỷ được vé CONFIRMED, vé id=" + id
                    + " đang ở trạng thái " + booking.getStatus());
        }

        booking.setStatus(CANCELLED);
        showtimeRepository.releaseSeats(booking.getShowtime().getId(), booking.getQuantity());

        return BookingResponse.from(booking);
    }

    private List<FieldViolation> validate(BookingRequest request) {
        List<FieldViolation> violations = new ArrayList<>();

        if (request == null || request.customerId() == null) {
            violations.add(new FieldViolation("customerId", "customerId không được để trống"));
        }
        if (request == null || request.showtimeId() == null) {
            violations.add(new FieldViolation("showtimeId", "showtimeId không được để trống"));
        }
        if (request == null || request.quantity() == null) {
            violations.add(new FieldViolation("quantity", "quantity không được để trống"));
        } else if (request.quantity() < MIN_QUANTITY || request.quantity() > MAX_QUANTITY) {
            violations.add(new FieldViolation("quantity", "quantity phải từ " + MIN_QUANTITY
                    + " đến " + MAX_QUANTITY));
        }

        return violations;
    }
}
