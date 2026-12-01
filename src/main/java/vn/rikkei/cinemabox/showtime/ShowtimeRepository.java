package vn.rikkei.cinemabox.showtime;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ShowtimeRepository extends JpaRepository<Showtime, Long> {

    long countByRoom_Id(Long roomId);

    /**
     * Khoá dòng suất chiếu tới khi transaction kết thúc: các request đặt vé cùng một
     * suất chiếu xếp hàng lần lượt, nhờ đó không bao giờ đọc/trừ ghế trên cùng một
     * trạng thái cũ (chống bán vượt ghế).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Showtime s where s.id = :id")
    Optional<Showtime> findByIdForUpdate(@Param("id") Long id);

    /** Trả ghế khi huỷ vé; cộng nguyên tử ngay trong câu UPDATE. */
    @Modifying
    @Query("update Showtime s set s.availableSeats = s.availableSeats + :quantity where s.id = :id")
    int releaseSeats(@Param("id") Long id, @Param("quantity") int quantity);
}
