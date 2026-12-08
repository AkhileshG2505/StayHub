package com.codingshuttle.projects.airBnbApp.repository;

import com.codingshuttle.projects.airBnbApp.entity.Booking;
import com.codingshuttle.projects.airBnbApp.entity.Hotel;
import com.codingshuttle.projects.airBnbApp.entity.User;
import com.codingshuttle.projects.airBnbApp.entity.enums.BookingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {
    Optional<Booking> findByPaymentSessionId(@Param("sessionId") String sessionId);

    List<Booking> findByHotel(@Param("hotel") Hotel hotel);

    List<Booking> findByHotelAndCreatedAtBetween(@Param("hotel") Hotel hotel,
                                                 @Param("startDateTime") LocalDateTime startDateTime,
                                                 @Param("endDateTime") LocalDateTime endDateTime);

    List<Booking> findByUser(@Param("user") User user);

    @Query("""
            SELECT b FROM Booking b
            WHERE b.bookingStatus IN :statuses
            AND b.createdAt < :expiryThreshold
            """)
    List<Booking> findStaleBookings(@Param("statuses") List<BookingStatus> statuses,
                                    @Param("expiryThreshold") LocalDateTime expiryThreshold);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT b FROM Booking b WHERE b.id = :id")
    Optional<Booking> findByIdWithLock(@Param("id") Long id);

//
//    @Query("""
//            UPDATE Booking b
//            SET b.bookingStatus = :newStatus
//            WHERE b.id = :id AND b.bookingStatus = :expectedStatus
//            """)
//    @org.springframework.data.jpa.repository.Modifying
//    int updateStatusWithExpectedStatus(@Param("id") Long id,
//                                        @Param("newStatus") BookingStatus newStatus,
//                                        @Param("expectedStatus") BookingStatus expectedStatus);
//}

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Booking b
            SET b.bookingStatus = :newStatus
            WHERE b.id = :id AND b.bookingStatus = :expectedStatus
            """)
    int updateStatusWithExpectedStatus(
            @Param("id") Long id,
            @Param("newStatus") BookingStatus newStatus,
            @Param("expectedStatus") BookingStatus expectedStatus
    );

}
