package vn.rikkei.cinemabox.customer;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.rikkei.cinemabox.common.ApiError.FieldViolation;
import vn.rikkei.cinemabox.common.BadRequestException;
import vn.rikkei.cinemabox.common.ConflictException;
import vn.rikkei.cinemabox.common.PageResponse;
import vn.rikkei.cinemabox.common.ResourceNotFoundException;
import vn.rikkei.cinemabox.common.ValidationFailedException;

@Service
public class CustomerService {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern PHONE_PATTERN = Pattern.compile("^0\\d{9}$");

    private final CustomerRepository customerRepository;

    public CustomerService(CustomerRepository customerRepository) {
        this.customerRepository = customerRepository;
    }

    @Transactional
    public CustomerResponse create(CustomerRequest request) {
        List<FieldViolation> violations = new ArrayList<>();

        String fullName = request == null || request.fullName() == null ? null : request.fullName().trim();
        if (fullName == null || fullName.isEmpty()) {
            violations.add(new FieldViolation("fullName", "Họ tên không được để trống"));
        } else if (fullName.length() < 2 || fullName.length() > 80) {
            violations.add(new FieldViolation("fullName", "Họ tên phải từ 2 đến 80 ký tự"));
        }

        String email = request == null || request.email() == null ? null : request.email().trim();
        if (email == null || email.isEmpty()) {
            violations.add(new FieldViolation("email", "Email không được để trống"));
        } else if (email.length() > 150 || !EMAIL_PATTERN.matcher(email).matches()) {
            violations.add(new FieldViolation("email", "Email không đúng định dạng hoặc vượt quá 150 ký tự"));
        }

        String phone = request == null || request.phone() == null ? null : request.phone().trim();
        if (phone != null && !phone.isEmpty() && !PHONE_PATTERN.matcher(phone).matches()) {
            violations.add(new FieldViolation("phone", "Số điện thoại phải gồm 10 chữ số và bắt đầu bằng 0"));
        }

        String memberLevel = request == null || request.memberLevel() == null ? "" : request.memberLevel().trim();
        if (memberLevel.isEmpty()) {
            memberLevel = "STANDARD";
        } else if (!memberLevel.equals("STANDARD") && !memberLevel.equals("GOLD")) {
            violations.add(new FieldViolation("memberLevel", "Hạng thành viên chỉ nhận STANDARD hoặc GOLD"));
        }

        if (!violations.isEmpty()) {
            throw new ValidationFailedException(violations);
        }

        if (customerRepository.existsByEmail(email)) {
            throw new ConflictException("Email đã tồn tại: " + email);
        }

        Customer customer = new Customer();
        customer.setFullName(fullName);
        customer.setEmail(email);
        customer.setPhone(phone == null || phone.isEmpty() ? null : phone);
        customer.setMemberLevel(memberLevel);

        return CustomerResponse.from(customerRepository.save(customer));
    }

    @Transactional(readOnly = true)
    public CustomerResponse getById(Long id) {
        Customer customer = customerRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy khách hàng id=" + id));
        return CustomerResponse.from(customer);
    }

    @Transactional(readOnly = true)
    public PageResponse<CustomerResponse> list(int page, int size) {
        if (page < 0) {
            throw new BadRequestException("page phải lớn hơn hoặc bằng 0");
        }
        if (size < 1 || size > 30) {
            throw new BadRequestException("size phải nằm trong khoảng 1 đến 30");
        }
        Page<Customer> result = customerRepository.findAll(
                PageRequest.of(page, size, Sort.by("email").ascending()));
        return PageResponse.from(result.map(CustomerResponse::from));
    }
}
