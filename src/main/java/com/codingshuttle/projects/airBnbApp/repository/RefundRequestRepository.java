package com.codingshuttle.projects.airBnbApp.repository;

import com.codingshuttle.projects.airBnbApp.entity.Booking;
import com.codingshuttle.projects.airBnbApp.entity.RefundRequest;
import com.codingshuttle.projects.airBnbApp.entity.enums.RefundStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface RefundRequestRepository extends JpaRepository<RefundRequest, Long> {

    Optional<RefundRequest> findByBookingId(Long bookingId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RefundRequest r WHERE r.booking.id = :bookingId")
    Optional<RefundRequest> findByBookingIdWithLock(@Param("bookingId") Long bookingId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RefundRequest r WHERE r.id = :id")
    Optional<RefundRequest> findByIdWithLock(@Param("id") Long id);

    @Query("SELECT r FROM RefundRequest r WHERE r.status IN :statuses AND (r.nextRetryAt IS NULL OR r.nextRetryAt <= :now)")
    List<RefundRequest> findPendingRefundsForRetry(@Param("statuses") List<RefundStatus> statuses, @Param("now") LocalDateTime now);
}
