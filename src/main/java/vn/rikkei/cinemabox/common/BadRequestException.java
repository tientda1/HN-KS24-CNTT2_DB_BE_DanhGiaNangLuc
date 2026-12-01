package vn.rikkei.cinemabox.common;

/** Tham số/đường dẫn sai kiểu hoặc ngoài phạm vi. GlobalExceptionHandler chuyển thành 400 BAD_REQUEST. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
