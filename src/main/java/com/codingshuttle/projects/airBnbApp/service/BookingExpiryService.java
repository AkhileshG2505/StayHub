package com.codingshuttle.projects.airBnbApp.service;

import com.codingshuttle.projects.airBnbApp.entity.Booking;
import com.codingshuttle.projects.airBnbApp.entity.enums.BookingStatus;
import com.codingshuttle.projects.airBnbApp.repository.BookingRepository;
import com.codingshuttle.projects.airBnbApp.repository.InventoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Expires ONE stale booking in its own transaction.
 *
 * This lives in a separate bean on purpose: when BookingServiceImpl called its own
 * expireSingleBooking(), Spring's proxy was bypassed, so @Transactional was ignored and the
 * pessimistic-lock query failed with "no transaction in progress". Calling it from another
 * bean goes through the proxy, so each booking gets its own transaction (one failure does
 * not roll back the others).
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class BookingExpiryService {

    private final BookingRepository bookingRepository;
    private final InventoryRepository inventoryRepository;

    @Transactional
    public boolean expireSingleBooking(Long bookingId, List<BookingStatus> staleStatuses) {
        log.info("Processing stale booking with id: {}", bookingId);

        // Lock booking for atomic status transition
        Booking lockedBooking = bookingRepository.findByIdWithLock(bookingId).orElse(null);

        if (lockedBooking == null) {
            log.warn("Booking {} not found during expiration", bookingId);
            return false;
        }

        // Verify still in stale status
        if (!staleStatuses.contains(lockedBooking.getBookingStatus())) {
            log.info("Booking {} status changed to {}, skipping", lockedBooking.getId(), lockedBooking.getBookingStatus());
            return false;
        }

        // Atomic status transition to EXPIRED
        int updated = bookingRepository.updateStatusWithExpectedStatus(
                lockedBooking.getId(),
                BookingStatus.EXPIRED,
                lockedBooking.getBookingStatus()
        );

        if (updated == 0) {
            log.warn("Booking {} status transition failed during expiration", lockedBooking.getId());
            return false;
        }

        // Release reserved inventory only after successful status transition
        // Standard hotel booking: check-in occupied, check-out NOT occupied
        long daysCount = ChronoUnit.DAYS.between(lockedBooking.getCheckInDate(), lockedBooking.getCheckOutDate());
        int affectedRows = inventoryRepository.releaseReservedInventory(
                lockedBooking.getRoom().getId(),
                lockedBooking.getCheckInDate(),
                lockedBooking.getCheckOutDate(),
                lockedBooking.getRoomsCount()
        );

        if (affectedRows != daysCount) {
            log.error("Failed to release inventory for booking {}. Expected: {}, Actual: {}",
                    lockedBooking.getId(), daysCount, affectedRows);
            // Throwing rolls back the status change too, so the booking is retried on the next run
            throw new IllegalStateException("Inventory release failed for booking " + lockedBooking.getId());
        }

        log.info("Successfully expired booking with id: {}", lockedBooking.getId());
        return true;
    }
}
