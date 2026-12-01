package vn.rikkei.cinemabox.customer;

public record CustomerRequest(
        String fullName,
        String email,
        String phone,
        String memberLevel) {
}
