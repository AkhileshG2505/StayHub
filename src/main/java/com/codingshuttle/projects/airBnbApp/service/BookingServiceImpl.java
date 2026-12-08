package com.codingshuttle.projects.airBnbApp.service;

import com.codingshuttle.projects.airBnbApp.dto.BookingDto;
import com.codingshuttle.projects.airBnbApp.dto.BookingRequest;
import com.codingshuttle.projects.airBnbApp.dto.GuestDto;
import com.codingshuttle.projects.airBnbApp.dto.HotelReportDto;
import com.codingshuttle.projects.airBnbApp.entity.*;
import com.codingshuttle.projects.airBnbApp.entity.enums.BookingStatus;
import com.codingshuttle.projects.airBnbApp.entity.enums.RefundStatus;
import com.codingshuttle.projects.airBnbApp.exception.ResourceNotFoundException;
import com.codingshuttle.projects.airBnbApp.exception.UnAuthorisedException;
import com.codingshuttle.projects.airBnbApp.repository.*;
import com.codingshuttle.projects.airBnbApp.strategy.PricingService;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.model.Refund;
import com.stripe.model.checkout.Session;
import com.stripe.param.RefundCreateParams;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.modelmapper.ModelMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Collectors;

import static com.codingshuttle.projects.airBnbApp.util.AppUtils.getCurrentUser;

@Service
@Slf4j
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService{
    private final GuestRepository guestRepository;
    private final ModelMapper modelMapper;

    private final BookingRepository bookingRepository;
    private final HotelRepository hotelRepository;
    private final RoomRepository roomRepository;
    private final InventoryRepository inventoryRepository;
    private final CheckoutService checkoutService;
    private final PricingService pricingService;
    private final StripeEventRepository stripeEventRepository;
    private final RefundRequestRepository refundRequestRepository;
    private final BookingExpiryService bookingExpiryService;

    @Value("${frontend.url}")
    private String frontendUrl;

    // How long an unpaid booking is held. Kept equal to the Stripe checkout session lifetime
    // (Stripe's minimum is 30 minutes, see CheckoutServiceImpl) so late payers are not charged.
    @Value("${booking.expiry-minutes:30}")
    private long bookingExpiryMinutes;

    @Override
    @Transactional
    public BookingDto initialiseBooking(BookingRequest bookingRequest) {

        log.info("Initialising booking for hotel : {}, room: {}, date {}-{}", bookingRequest.getHotelId(),
                bookingRequest.getRoomId(), bookingRequest.getCheckInDate(), bookingRequest.getCheckOutDate());

        // Validate booking request
        if (bookingRequest.getCheckInDate() == null || bookingRequest.getCheckOutDate() == null) {
            throw new IllegalArgumentException("Check-in and check-out dates are required");
        }

        if (!bookingRequest.getCheckInDate().isBefore(bookingRequest.getCheckOutDate())) {
            throw new IllegalArgumentException("Check-in date must be strictly before check-out date");
        }

        if (bookingRequest.getCheckInDate().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Check-in date cannot be in the past");
        }

        if (bookingRequest.getRoomsCount() == null || bookingRequest.getRoomsCount() < 1) {
            throw new IllegalArgumentException("Rooms count must be at least 1");
        }

        Hotel hotel = hotelRepository.findById(bookingRequest.getHotelId()).orElseThrow(() ->
                new ResourceNotFoundException("Hotel not found with id: "+bookingRequest.getHotelId()));

        if (!hotel.getActive()) {
            throw new IllegalStateException("Hotel is not active and cannot accept bookings");
        }

        Room room = roomRepository.findById(bookingRequest.getRoomId()).orElseThrow(() ->
                new ResourceNotFoundException("Room not found with id: "+bookingRequest.getRoomId()));

        if (!room.getHotel().getId().equals(hotel.getId())) {
            throw new IllegalArgumentException("Room does not belong to the specified hotel");
        }

        List<Inventory> inventoryList = inventoryRepository.findAndLockAvailableInventory(room.getId(),
                bookingRequest.getCheckInDate(), bookingRequest.getCheckOutDate(), bookingRequest.getRoomsCount());

        // Standard hotel booking: check-in date occupied, check-out date NOT occupied
        // Booking Dec 10 to Dec 12 occupies Dec 10 and Dec 11 (2 nights)
        long daysCount = ChronoUnit.DAYS.between(bookingRequest.getCheckInDate(), bookingRequest.getCheckOutDate());

        if (inventoryList.size() != daysCount) {
            throw new IllegalStateException("Room is not available anymore");
        }

        // Reserve the room/ update the booked count of inventories
        int affectedRows = inventoryRepository.initBooking(room.getId(), bookingRequest.getCheckInDate(),
                bookingRequest.getCheckOutDate(), bookingRequest.getRoomsCount());

        if (affectedRows != daysCount) {
            throw new IllegalStateException("Failed to reserve inventory for all dates. Expected: " + daysCount + ", Actual: " + affectedRows);
        }

        BigDecimal priceForOneRoom = pricingService.calculateTotalPrice(inventoryList);
        BigDecimal totalPrice = priceForOneRoom.multiply(BigDecimal.valueOf(bookingRequest.getRoomsCount()));

        Booking booking = Booking.builder()
                .bookingStatus(BookingStatus.RESERVED)
                .hotel(hotel)
                .room(room)
                .checkInDate(bookingRequest.getCheckInDate())
                .checkOutDate(bookingRequest.getCheckOutDate())
                .user(getCurrentUser())
                .roomsCount(bookingRequest.getRoomsCount())
                .amount(totalPrice)
                .build();

        booking = bookingRepository.save(booking);
        return modelMapper.map(booking, BookingDto.class);
    }

    @Override
    @Transactional
    public BookingDto addGuests(Long bookingId, List<Long> guestIdList) {

        log.info("Adding guests for booking with id: {}", bookingId);

        Booking booking = bookingRepository.findById(bookingId).orElseThrow(() ->
                new ResourceNotFoundException("Booking not found with id: "+bookingId));
        User user = getCurrentUser();

        if (!user.equals(booking.getUser())) {
            throw new UnAuthorisedException("Booking does not belong to this user with id: "+user.getId());
        }

        if (hasBookingExpired(booking)) {
            throw new IllegalStateException("Booking has already expired");
        }

        if(booking.getBookingStatus() != BookingStatus.RESERVED) {
            throw new IllegalStateException("Booking is not under reserved state, cannot add guests");
        }

        for (Long guestId: guestIdList) {
            Guest guest = guestRepository.findById(guestId)
                    .orElseThrow(() -> new ResourceNotFoundException("Guest not found with id: "+guestId));

            // A user may only attach their own guests. Same message as "not found" so guest ids
            // of other users cannot be probed.
            if (guest.getUser() == null || !user.equals(guest.getUser())) {
                throw new ResourceNotFoundException("Guest not found with id: "+guestId);
            }
            booking.getGuests().add(guest);
        }

        booking.setBookingStatus(BookingStatus.GUESTS_ADDED);
        booking = bookingRepository.save(booking);
        return modelMapper.map(booking, BookingDto.class);
    }

//    @Override
//    @Transactional
//    public String initiatePayments(Long bookingId) {
//        Booking booking = bookingRepository.findById(bookingId).orElseThrow(
//                () -> new ResourceNotFoundException("Booking not found with id: "+bookingId)
//        );
//        User user = getCurrentUser();
//        if (!user.equals(booking.getUser())) {
//            throw new UnAuthorisedException("Booking does not belong to this user with id: "+user.getId());
//        }
//        if (hasBookingExpired(booking)) {
//            throw new IllegalStateException("Booking has already expired");
//        }
//
//        if (booking.getBookingStatus() != BookingStatus.GUESTS_ADDED) {
//            throw new IllegalStateException("Payment can only be initiated when booking status is GUESTS_ADDED. Current status: " + booking.getBookingStatus());
//        }
//
//        String sessionUrl = checkoutService.getCheckoutSession(booking,
//                frontendUrl+"/payments/" +bookingId +"/status",
//                frontendUrl+"/payments/" +bookingId +"/status");
//
//        booking.setBookingStatus(BookingStatus.PAYMENTS_PENDING);
//        bookingRepository.save(booking);
//
//        return sessionUrl;
//    }

    @Override
    @Transactional
    public String initiatePayments(Long bookingId) {

        Booking booking = bookingRepository.findByIdWithLock(bookingId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Booking not found with id: " + bookingId));

        User user = getCurrentUser();

        if (!user.equals(booking.getUser())) {
            throw new UnAuthorisedException(
                    "Booking does not belong to this user with id: " + user.getId());
        }

        if (hasBookingExpired(booking)) {
            throw new IllegalStateException("Booking has already expired");
        }

        if (booking.getBookingStatus() != BookingStatus.GUESTS_ADDED) {
            throw new IllegalStateException(
                    "Payment can only be initiated when booking status is GUESTS_ADDED. Current status: "
                            + booking.getBookingStatus());
        }

        String sessionUrl = checkoutService.getCheckoutSession(
                booking,
                frontendUrl + "/payments/" + bookingId + "/status",
                frontendUrl + "/payments/" + bookingId + "/status"
        );

        booking.setBookingStatus(BookingStatus.PAYMENTS_PENDING);
        bookingRepository.save(booking);

        return sessionUrl;
    }

//    @Override
//    @Transactional
//    public void capturePayment(Event event) {
//        if ("checkout.session.completed".equals(event.getType())) {
//            Session session;
//            try {
//                session = (Session) event.getDataObjectDeserializer().getObject().orElse(null);
//            } catch (Exception e) {
//                log.error("Failed to deserialize Stripe event data for event type: {}", event.getType(), e);
//                throw new RuntimeException("Failed to deserialize Stripe event data", e);
//            }
//
//            if (session == null) {
//                log.error("Stripe event deserialization returned null for event type: {}", event.getType());
//                throw new RuntimeException("Stripe event deserialization returned null");
//            }
//
//            String sessionId = session.getId();
//            Booking booking =
//                    bookingRepository.findByPaymentSessionId(sessionId).orElseThrow(() ->
//                            new ResourceNotFoundException("Booking not found for session ID: "+sessionId));
//
//            // Idempotency check: if already confirmed, skip processing
//            if (booking.getBookingStatus() == BookingStatus.CONFIRMED) {
//                log.info("Booking {} already confirmed, skipping duplicate webhook processing", booking.getId());
//                return;
//            }
//
//            // Validate Stripe session payment status
//            if (!"paid".equals(session.getPaymentStatus())) {
//                log.error("Payment session {} is not paid. Status: {}", sessionId, session.getPaymentStatus());
//                throw new IllegalStateException("Payment session is not paid");
//            }
//
//            // Validate session ID and amount match booking
//            if (!booking.getPaymentSessionId().equals(sessionId)) {
//                log.error("Payment session ID mismatch. Booking: {}, Event: {}", booking.getPaymentSessionId(), sessionId);
//                throw new IllegalStateException("Payment session ID mismatch");
//            }
//
//            long expectedAmountInCents = booking.getAmount().multiply(BigDecimal.valueOf(100)).longValue();
//            if (!session.getAmountTotal().equals(expectedAmountInCents)) {
//                log.error("Payment amount mismatch. Expected: {}, Actual: {}", expectedAmountInCents, session.getAmountTotal());
//                throw new IllegalStateException("Payment amount mismatch");
//            }
//
//            if (!"inr".equals(session.getCurrency())) {
//                log.error("Currency mismatch. Expected: inr, Actual: {}", session.getCurrency());
//                throw new IllegalStateException("Currency mismatch");
//            }
//
//            // Lock booking for state transition
//            Booking lockedBooking = bookingRepository.findByIdWithLock(booking.getId())
//                    .orElseThrow(() -> new ResourceNotFoundException("Booking not found with id: " + booking.getId()));
//
//            // Atomic status transition from PAYMENTS_PENDING to CONFIRMED
//            int updated = bookingRepository.updateStatusWithExpectedStatus(
//                    lockedBooking.getId(),
//                    BookingStatus.CONFIRMED,
//                    BookingStatus.PAYMENTS_PENDING
//            );
//
//            if (updated == 0) {
//                log.warn("Booking {} status transition failed - status may have changed", lockedBooking.getId());
//                // Re-check status to handle idempotency
//                if (lockedBooking.getBookingStatus() == BookingStatus.CONFIRMED) {
//                    log.info("Booking {} already confirmed by another thread", lockedBooking.getId());
//                    return;
//                }
//                throw new IllegalStateException("Booking status transition failed. Current status: " + lockedBooking.getBookingStatus());
//            }
//
//            inventoryRepository.findAndLockReservedInventory(lockedBooking.getRoom().getId(), lockedBooking.getCheckInDate(),
//                    lockedBooking.getCheckOutDate(), lockedBooking.getRoomsCount());
//
//            long daysCount = ChronoUnit.DAYS.between(lockedBooking.getCheckInDate(), lockedBooking.getCheckOutDate()) + 1;
//            int affectedRows = inventoryRepository.confirmBooking(lockedBooking.getRoom().getId(), lockedBooking.getCheckInDate(),
//                    lockedBooking.getCheckOutDate(), lockedBooking.getRoomsCount());
//
//            if (affectedRows != daysCount) {
//                throw new IllegalStateException("Failed to confirm booking inventory for all dates. Expected: " + daysCount + ", Actual: " + affectedRows);
//            }
//
//            log.info("Successfully confirmed the booking for Booking ID: {}", lockedBooking.getId());
//        } else {
//            log.warn("Unhandled event type: {}", event.getType());
//        }
//    }


    @Override
    @Transactional
    public void capturePayment(Event event) {

        if (!"checkout.session.completed".equals(event.getType())) {
            log.info("Ignoring Stripe event type: {}", event.getType());
            return;
        }

        String eventId = event.getId();

        // Idempotency: check if this event has already been processed
        // A repeated delivery is not an error: return normally so the webhook answers 2xx and
        // Stripe stops retrying.
        if (stripeEventRepository.findByEventId(eventId).isPresent()) {
            log.info("Stripe event {} already processed, skipping", eventId);
            return;
        }

        // Record the event as processed BEFORE processing the booking
        // This ensures transactional safety - if recording fails, the whole transaction rolls back
        // and Stripe will retry the webhook
        recordStripeEvent(eventId, event.getType());

        Session session;

        try {
            session = (Session) event.getDataObjectDeserializer()
                    .getObject()
                    .orElseThrow(() -> {
                        log.error("Stripe event deserialization returned empty Optional for event type: {}. This may indicate API version mismatch.", event.getType());
                        return new IllegalStateException(
                                "Unable to deserialize Stripe checkout session - API version may be mismatched. Ensure Stripe Dashboard webhook is configured with the correct API version.");
                    });
        } catch (ClassCastException e) {
            log.error("Failed to cast Stripe event data to Session for event type: {}", event.getType(), e);
            throw new IllegalStateException("Invalid Stripe webhook payload type", e);
        } catch (Exception e) {
            log.error("Failed to deserialize Stripe event for event type: {}", event.getType(), e);
            throw new IllegalStateException("Invalid Stripe webhook payload", e);
        }

        String sessionId = session.getId();

        if (!"paid".equals(session.getPaymentStatus())) {
            throw new IllegalStateException("Stripe payment is not completed");
        }

        Booking booking = bookingRepository.findByPaymentSessionId(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Booking not found for session ID: " + sessionId));

        // Lock booking before processing the webhook.
        Booking lockedBooking = bookingRepository.findByIdWithLock(booking.getId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Booking not found with id: " + booking.getId()));

        // Idempotency: do not process an already confirmed booking.
        if (lockedBooking.getBookingStatus() == BookingStatus.CONFIRMED) {
            log.info("Booking {} already confirmed", lockedBooking.getId());
            return;
        }

        // Handle late payment for expired booking
        if (lockedBooking.getBookingStatus() == BookingStatus.EXPIRED) {
            log.warn("Received payment for expired booking {}, initiating refund", lockedBooking.getId());
            initiateRefundForExpiredBooking(lockedBooking, session);
            return;
        }

        if (lockedBooking.getBookingStatus() != BookingStatus.PAYMENTS_PENDING) {
            throw new IllegalStateException(
                    "Booking is not awaiting payment. Current status: "
                            + lockedBooking.getBookingStatus());
        }

        // Validate payment details.
        if (!sessionId.equals(lockedBooking.getPaymentSessionId())) {
            throw new IllegalStateException("Payment session ID mismatch");
        }

        long expectedAmountInCents = lockedBooking.getAmount()
                .setScale(2, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100))
                .longValueExact();

        if (session.getAmountTotal() == null
                || session.getAmountTotal() != expectedAmountInCents) {
            throw new IllegalStateException("Payment amount mismatch");
        }

        if (!"inr".equalsIgnoreCase(session.getCurrency())) {
            throw new IllegalStateException("Payment currency mismatch");
        }

        // Lock and verify every reserved inventory row.
        List<Inventory> reservedInventory =
                inventoryRepository.findAndLockReservedInventory(
                        lockedBooking.getRoom().getId(),
                        lockedBooking.getCheckInDate(),
                        lockedBooking.getCheckOutDate(),
                        lockedBooking.getRoomsCount());

        // Standard hotel booking: check-in occupied, check-out NOT occupied
        long expectedDays = ChronoUnit.DAYS.between(
                lockedBooking.getCheckInDate(),
                lockedBooking.getCheckOutDate());

        if (reservedInventory.size() != expectedDays) {
            throw new IllegalStateException(
                    "Reserved inventory is incomplete. Expected: "
                            + expectedDays + ", Found: " + reservedInventory.size());
        }

        // Atomically transition booking status.
        int updated = bookingRepository.updateStatusWithExpectedStatus(
                lockedBooking.getId(),
                BookingStatus.CONFIRMED,
                BookingStatus.PAYMENTS_PENDING);

        if (updated != 1) {
            throw new IllegalStateException("Booking status transition failed");
        }

        // Convert reserved inventory into booked inventory.
        int affectedRows = inventoryRepository.confirmBooking(
                lockedBooking.getRoom().getId(),
                lockedBooking.getCheckInDate(),
                lockedBooking.getCheckOutDate(),
                lockedBooking.getRoomsCount());

        if (affectedRows != expectedDays) {
            throw new IllegalStateException(
                    "Inventory confirmation failed. Expected: "
                            + expectedDays + ", Updated: " + affectedRows);
        }

        log.info("Successfully confirmed booking {}", lockedBooking.getId());
    }

    private void recordStripeEvent(String eventId, String eventType) {
        StripeEvent stripeEvent = StripeEvent.builder()
                .eventId(eventId)
                .eventType(eventType)
                .processed(true)
                .processedAt(java.time.LocalDateTime.now())
                .build();
        stripeEventRepository.save(stripeEvent);
    }

    // Runs inside the capturePayment transaction, so the refund record is saved (or rolled back)
    // together with the processed-event record. The Stripe refund call itself is made later by
    // RefundService, never while this transaction is open.
    private void initiateRefundForExpiredBooking(Booking booking, Session session) {
        log.info("Creating refund request for expired booking {}", booking.getId());

        if (refundRequestRepository.findByBookingId(booking.getId()).isPresent()) {
            log.info("Refund request already exists for expired booking {}, skipping", booking.getId());
            return;
        }

        RefundRequest refundRequest = RefundRequest.builder()
                .booking(booking)
                .paymentSessionId(session.getId())
                .paymentIntentId(session.getPaymentIntent())
                .amount(booking.getAmount())
                .currency("inr")
                .status(RefundStatus.PENDING)
                .retryCount(0)
                .nextRetryAt(LocalDateTime.now())
                .build();

        refundRequestRepository.save(refundRequest);
        log.info("Refund request created for expired booking {}", booking.getId());
    }

    @Override
    @Transactional
    public void cancelBooking(Long bookingId) {
        Booking booking = bookingRepository.findByIdWithLock(bookingId).orElseThrow(
                () -> new ResourceNotFoundException("Booking not found with id: "+bookingId)
        );
        User user = getCurrentUser();
        if (!user.equals(booking.getUser())) {
            throw new UnAuthorisedException("Booking does not belong to this user with id: "+user.getId());
        }

        if(booking.getBookingStatus() != BookingStatus.CONFIRMED) {
            throw new IllegalStateException("Only confirmed bookings can be cancelled");
        }

        // Check for duplicate refund request
        refundRequestRepository.findByBookingId(bookingId).ifPresent(existingRefund -> {
            throw new IllegalStateException("Refund already requested for this booking");
        });

        // Atomic status transition from CONFIRMED to CANCELLED
        int updated = bookingRepository.updateStatusWithExpectedStatus(
                bookingId,
                BookingStatus.CANCELLED,
                BookingStatus.CONFIRMED
        );

        if (updated == 0) {
            throw new IllegalStateException("Booking status transition failed. Booking may have been cancelled already");
        }

        List<Inventory> bookedInventory =
                inventoryRepository.findAndLockBookedInventory(
                        booking.getRoom().getId(),
                        booking.getCheckInDate(),
                        booking.getCheckOutDate(),
                        booking.getRoomsCount()
                );

        // Standard hotel booking: check-in occupied, check-out NOT occupied
        long daysCount = ChronoUnit.DAYS.between(
                booking.getCheckInDate(),
                booking.getCheckOutDate()
        );

        if (bookedInventory.size() != daysCount) {
            throw new IllegalStateException(
                    "Booked inventory is incomplete. Expected: "
                            + daysCount + ", Found: " + bookedInventory.size()
            );
        }

        int affectedRows = inventoryRepository.cancelBooking(booking.getRoom().getId(), booking.getCheckInDate(),
                booking.getCheckOutDate(), booking.getRoomsCount());

        if (affectedRows != daysCount) {
            throw new IllegalStateException("Failed to cancel booking inventory for all dates. Expected: " + daysCount + ", Actual: " + affectedRows);
        }

        // Create durable refund request - processed asynchronously after transaction commit
        createRefundRequest(booking);
    }

    // Saves the refund record in the same transaction as the cancellation. No Stripe call is made
    // here: RefundService looks up the payment intent from the stored session id and retries on
    // failure, so a Stripe outage can no longer lose the refund.
    private void createRefundRequest(Booking booking) {
        RefundRequest refundRequest = RefundRequest.builder()
                .booking(booking)
                .paymentSessionId(booking.getPaymentSessionId())
                .amount(booking.getAmount())
                .currency("inr")
                .status(RefundStatus.PENDING)
                .retryCount(0)
                .nextRetryAt(LocalDateTime.now())
                .build();

        refundRequestRepository.save(refundRequest);
        log.info("Refund request created for booking ID: {}", booking.getId());
    }

    @Override
    public BookingStatus getBookingStatus(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId).orElseThrow(
                () -> new ResourceNotFoundException("Booking not found with id: "+bookingId)
        );
        User user = getCurrentUser();
        if (!user.equals(booking.getUser())) {
            throw new UnAuthorisedException("Booking does not belong to this user with id: "+user.getId());
        }

        return booking.getBookingStatus();
    }

    @Override
    public List<BookingDto> getAllBookingsByHotelId(Long hotelId) {
        Hotel hotel = hotelRepository.findById(hotelId).orElseThrow(() -> new ResourceNotFoundException("Hotel not " +
                "found with ID: "+hotelId));
        User user = getCurrentUser();

        log.info("Getting all booking for the hotel with ID: {}", hotelId);

        if(!user.equals(hotel.getOwner())) throw new AccessDeniedException("You are not the owner of hotel with id: "+hotelId);

        List<Booking> bookings = bookingRepository.findByHotel(hotel);

        return bookings.stream()
                .map((element) -> modelMapper.map(element, BookingDto.class))
                .collect(Collectors.toList());
    }

    @Override
    public HotelReportDto getHotelReport(Long hotelId, LocalDate startDate, LocalDate endDate) {

        Hotel hotel = hotelRepository.findById(hotelId).orElseThrow(() -> new ResourceNotFoundException("Hotel not " +
                "found with ID: "+hotelId));
        User user = getCurrentUser();

        log.info("Generating report for hotel with ID: {}", hotelId);

        if(!user.equals(hotel.getOwner())) throw new AccessDeniedException("You are not the owner of hotel with id: "+hotelId);

        LocalDateTime startDateTime = startDate.atStartOfDay();
        LocalDateTime endDateTime = endDate.atTime(LocalTime.MAX);

        List<Booking> bookings = bookingRepository.findByHotelAndCreatedAtBetween(hotel, startDateTime, endDateTime);

        Long totalConfirmedBookings = bookings
                .stream()
                .filter(booking -> booking.getBookingStatus() == BookingStatus.CONFIRMED)
                .count();

        BigDecimal totalRevenueOfConfirmedBookings = bookings.stream()
                .filter(booking -> booking.getBookingStatus() == BookingStatus.CONFIRMED)
                .map(Booking::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal avgRevenue = totalConfirmedBookings == 0 ? BigDecimal.ZERO :
                totalRevenueOfConfirmedBookings.divide(BigDecimal.valueOf(totalConfirmedBookings), RoundingMode.HALF_UP);

        return new HotelReportDto(totalConfirmedBookings, totalRevenueOfConfirmedBookings, avgRevenue);
    }

    @Override
    public List<BookingDto> getMyBookings() {
        User user = getCurrentUser();

        return bookingRepository.findByUser(user)
                .stream().
                map((element) -> modelMapper.map(element, BookingDto.class))
                .collect(Collectors.toList());
    }

    public boolean hasBookingExpired(Booking booking) {
        return booking.getCreatedAt().plusMinutes(bookingExpiryMinutes).isBefore(LocalDateTime.now());
    }

    @Scheduled(fixedRate = 300000) // Run every 5 minutes
    public void expireStaleBookings() {
        log.info("Running scheduled job to expire stale bookings");
        LocalDateTime expiryThreshold = LocalDateTime.now().minusMinutes(bookingExpiryMinutes);

        List<BookingStatus> staleStatuses = List.of(
            BookingStatus.RESERVED,
            BookingStatus.GUESTS_ADDED,
            BookingStatus.PAYMENTS_PENDING
        );

        List<Booking> staleBookings = bookingRepository.findStaleBookings(staleStatuses, expiryThreshold);

        int expiredCount = 0;
        for (Booking booking : staleBookings) {
            try {
                boolean success = bookingExpiryService.expireSingleBooking(booking.getId(), staleStatuses);
                if (success) {
                    expiredCount++;
                    if (booking.getBookingStatus() == BookingStatus.PAYMENTS_PENDING) {
                        closeStripeSession(booking.getPaymentSessionId());
                    }
                }
            } catch (Exception e) {
                log.error("Failed to expire booking with id: {}", booking.getId(), e);
                // Continue processing other bookings - one failure should not affect others
            }
        }

        log.info("Completed scheduled job. Expired {} bookings", expiredCount);
    }

    // Best effort: close the Stripe checkout page of an expired booking so nobody can still pay
    // for it. If the customer already paid, the session is "complete", we leave it alone, and the
    // webhook refunds the payment because the booking is EXPIRED.
    private void closeStripeSession(String sessionId) {
        if (sessionId == null) {
            return;
        }
        try {
            Session stripeSession = Session.retrieve(sessionId);
            if ("open".equals(stripeSession.getStatus())) {
                stripeSession.expire();
                log.info("Expired Stripe session {}", sessionId);
            }
        } catch (StripeException e) {
            log.warn("Could not expire Stripe session {}: {}", sessionId, e.getMessage());
        }
    }
}
