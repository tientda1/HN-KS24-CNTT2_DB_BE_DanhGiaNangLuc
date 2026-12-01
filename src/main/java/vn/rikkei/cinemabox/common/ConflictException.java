package vn.rikkei.cinemabox.common;

/** Trùng dữ liệu duy nhất. GlobalExceptionHandler chuyển thành 409 CONFLICT. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
