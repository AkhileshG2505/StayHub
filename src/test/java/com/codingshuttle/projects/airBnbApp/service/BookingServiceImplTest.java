package com.codingshuttle.projects.airBnbApp.service;

import com.codingshuttle.projects.airBnbApp.dto.BookingDto;
import com.codingshuttle.projects.airBnbApp.dto.BookingRequest;
import com.codingshuttle.projects.airBnbApp.entity.*;
import com.codingshuttle.projects.airBnbApp.entity.enums.BookingStatus;
import com.codingshuttle.projects.airBnbApp.exception.ResourceNotFoundException;
import com.codingshuttle.projects.airBnbApp.repository.*;
import com.codingshuttle.projects.airBnbApp.strategy.PricingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.modelmapper.ModelMapper;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.codingshuttle.projects.airBnbApp.entity.RefundRequest;
import com.codingshuttle.projects.airBnbApp.entity.enums.RefundStatus;
import com.codingshuttle.projects.airBnbApp.exception.UnAuthorisedException;
import java.time.LocalDateTime;

import java.util.Collections;
import com.stripe.model.Event;
import com.stripe.model.EventDataObjectDeserializer;
import com.stripe.model.StripeObject;
import com.stripe.model.checkout.Session;

import java.time.LocalDateTime;
import java.util.HashSet;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class BookingServiceImplTest {

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private GuestRepository guestRepository;

    @Mock
    private ModelMapper modelMapper;

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private HotelRepository hotelRepository;

    @Mock
    private InventoryRepository inventoryRepository;

    @Mock
    private CheckoutService checkoutService;

    @Mock
    private PricingService pricingService;

    @Mock
    private StripeEventRepository stripeEventRepository;

    @Mock
    private RefundRequestRepository refundRequestRepository;

    @Mock
    private BookingExpiryService bookingExpiryService;

    @InjectMocks
    private BookingServiceImpl bookingService;

    @Test
    void shouldThrowExceptionWhenBookingDatesAreMissing() {


        BookingRequest request = new BookingRequest();


        assertThrows(
                IllegalArgumentException.class,
                () -> bookingService.initialiseBooking(request)
        );

    }

    @Test
    void shouldThrowExceptionWhenCheckInIsAfterCheckOut() {

        // Arrange
        BookingRequest request = new BookingRequest();
        request.setCheckInDate(LocalDate.of(2026, 12, 20));
        request.setCheckOutDate(LocalDate.of(2026, 12, 18));

        // Act & Assert
        assertThrows(
                IllegalArgumentException.class,
                () -> bookingService.initialiseBooking(request)
        );
    }

    @Test
    void shouldThrowExceptionWhenCheckInDateIsInPast() {
        BookingRequest request = new BookingRequest();

        request.setCheckInDate(LocalDate.now().minusDays(2));
        request.setCheckOutDate(LocalDate.now().plusDays(2));

        assertThrows(
                IllegalArgumentException.class,
                () -> bookingService.initialiseBooking(request)
        );
    }

    @Test
    void shouldThrowExceptionWhenRoomsCountIsNull() {
        BookingRequest request = new BookingRequest();

        request.setCheckInDate(LocalDate.now().plusDays(2));
        request.setCheckOutDate(LocalDate.now().plusDays(5));

        assertThrows(
                IllegalArgumentException.class,
                () -> bookingService.initialiseBooking(request)
        );
    }

    @Test
    void shouldThrowExceptionWhenRoomsCountIsZero() {
        BookingRequest request = new BookingRequest();

        request.setCheckInDate(LocalDate.now().plusDays(2));
        request.setCheckOutDate(LocalDate.now().plusDays(5));
        request.setRoomsCount(0);

        assertThrows(
                IllegalArgumentException.class,
                () -> bookingService.initialiseBooking(request)
        );
    }

    @Test
    void shouldThrowExceptionWhenHotelDoesNotExist() {
        BookingRequest request = new BookingRequest();

        request.setHotelId(1L);
        request.setRoomId(10L);
        request.setCheckInDate(LocalDate.now().plusDays(2));
        request.setCheckOutDate(LocalDate.now().plusDays(5));
        request.setRoomsCount(1);

        when(hotelRepository.findById(1L))
                .thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> bookingService.initialiseBooking(request)
        );
    }

    @Test
    void shouldThrowExceptionWhenRoomDoesNotExist() {
        BookingRequest request = new BookingRequest();
        request.setHotelId(1L);
        request.setRoomId(10L);
        request.setCheckInDate(LocalDate.now().plusDays(2));
        request.setCheckOutDate(LocalDate.now().plusDays(5));
        request.setRoomsCount(1);

        Hotel hotel = mock(Hotel.class);

        when(hotelRepository.findById(1L))
                .thenReturn(Optional.of(hotel));

        when(hotel.getActive()).thenReturn(true);

        when(roomRepository.findById(10L))
                .thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> bookingService.initialiseBooking(request)
        );
    }

    @Test
    void shouldThrowExceptionWhenRoomBelongsToDifferentHotel() {
        BookingRequest request = new BookingRequest();
        request.setHotelId(1L);
        request.setRoomId(10L);
        request.setCheckInDate(LocalDate.now().plusDays(2));
        request.setCheckOutDate(LocalDate.now().plusDays(5));
        request.setRoomsCount(1);

        Hotel hotel = mock(Hotel.class);
        Hotel differentHotel = mock(Hotel.class);
        Room room = mock(Room.class);

        when(hotelRepository.findById(1L))
                .thenReturn(Optional.of(hotel));

        when(hotel.getActive()).thenReturn(true);
        when(hotel.getId()).thenReturn(1L);

        when(roomRepository.findById(10L))
                .thenReturn(Optional.of(room));

        when(room.getHotel()).thenReturn(differentHotel);
        when(differentHotel.getId()).thenReturn(2L);

        assertThrows(
                IllegalArgumentException.class,
                () -> bookingService.initialiseBooking(request)
        );
    }

    @Test
    void shouldThrowExceptionWhenInventoryIsUnavailable() {
        BookingRequest request = new BookingRequest();
        request.setHotelId(1L);
        request.setRoomId(10L);
        request.setCheckInDate(LocalDate.now().plusDays(2));
        request.setCheckOutDate(LocalDate.now().plusDays(5));
        request.setRoomsCount(1);

        Hotel hotel = mock(Hotel.class);
        Room room = mock(Room.class);

        when(hotelRepository.findById(1L))
                .thenReturn(Optional.of(hotel));

        when(hotel.getActive()).thenReturn(true);
        when(hotel.getId()).thenReturn(1L);

        when(roomRepository.findById(10L))
                .thenReturn(Optional.of(room));

        when(room.getHotel()).thenReturn(hotel);
        when(room.getId()).thenReturn(10L);

        when(inventoryRepository.findAndLockAvailableInventory(
                10L,
                request.getCheckInDate(),
                request.getCheckOutDate(),
                1
        )).thenReturn(List.of());

        assertThrows(
                IllegalStateException.class,
                () -> bookingService.initialiseBooking(request)
        );
    }
    @Test
    void shouldThrowExceptionWhenHotelIsInactive() {
        BookingRequest request = new BookingRequest();
        request.setHotelId(1L);
        request.setCheckInDate(LocalDate.now().plusDays(2));
        request.setCheckOutDate(LocalDate.now().plusDays(5));
        request.setRoomsCount(1);

        Hotel hotel = mock(Hotel.class);

        when(hotelRepository.findById(1L))
                .thenReturn(Optional.of(hotel));

        when(hotel.getActive()).thenReturn(false);

        assertThrows(
                IllegalStateException.class,
                () -> bookingService.initialiseBooking(request)
        );
    }
    @Test
    void shouldSuccessfullyCreateBooking() {

        LocalDate checkIn = LocalDate.now().plusDays(2);
        LocalDate checkOut = LocalDate.now().plusDays(5);

        // 1. Prepare request
        BookingRequest request = new BookingRequest();
        request.setHotelId(1L);
        request.setRoomId(10L);
        request.setCheckInDate(checkIn);
        request.setCheckOutDate(checkOut);
        request.setRoomsCount(2);

        // 2. Set authenticated user
        User user = mock(User.class);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        user, null, Collections.emptyList()
                )
        );

        try {
            // 3. Mock hotel
            Hotel hotel = mock(Hotel.class);

            when(hotelRepository.findById(1L))
                    .thenReturn(Optional.of(hotel));
            when(hotel.getActive()).thenReturn(true);
            when(hotel.getId()).thenReturn(1L);

            // 4. Mock room
            Room room = mock(Room.class);

            when(roomRepository.findById(10L))
                    .thenReturn(Optional.of(room));
            when(room.getHotel()).thenReturn(hotel);
            when(room.getId()).thenReturn(10L);

            // 5. Mock four available inventory records
            List<Inventory> inventoryList = List.of(
                    mock(Inventory.class),
                    mock(Inventory.class),
                    mock(Inventory.class)
            );

            when(inventoryRepository.findAndLockAvailableInventory(
                    anyLong(),
                    any(LocalDate.class),
                    any(LocalDate.class),
                    anyInt()
            )).thenReturn(inventoryList);

            when(inventoryRepository.initBooking(
                    10L, checkIn, checkOut, 2
            )).thenReturn(3);

            // 6. Mock pricing
            when(pricingService.calculateTotalPrice(inventoryList))
                    .thenReturn(new BigDecimal("1000.00"));

            // 7. Mock booking save
            when(bookingRepository.save(any(Booking.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));

            BookingDto expectedDto = mock(BookingDto.class);

            when(modelMapper.map(any(Booking.class), eq(BookingDto.class)))
                    .thenReturn(expectedDto);

            // 8. Execute service method
            BookingDto result = bookingService.initialiseBooking(request);

            // 9. Verify result
            assertNotNull(result);

            ArgumentCaptor<Booking> captor =
                    ArgumentCaptor.forClass(Booking.class);

            verify(bookingRepository).save(captor.capture());

            Booking savedBooking = captor.getValue();

            assertEquals(BookingStatus.RESERVED, savedBooking.getBookingStatus());
            assertEquals(user, savedBooking.getUser());
            assertEquals(2, savedBooking.getRoomsCount());
            assertEquals(new BigDecimal("2000.00"), savedBooking.getAmount());

            verify(inventoryRepository).initBooking(
                    10L, checkIn, checkOut, 2
            );

        } finally {
            SecurityContextHolder.clearContext();
        }
    }


    @Test
    void shouldSuccessfullyAddGuestsToBooking() {

        User user = mock(User.class);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        user, null, Collections.emptyList()
                )
        );

        try {
            Booking booking = Booking.builder()
                    .id(1L)
                    .user(user)
                    .bookingStatus(BookingStatus.RESERVED)
                    .createdAt(LocalDateTime.now().plusMinutes(5))
                    .guests(new HashSet<>())
                    .build();

            Guest guest = new Guest();
            guest.setId(101L);
            guest.setName("Rahul");
            guest.setUser(user);

            when(bookingRepository.findById(1L))
                    .thenReturn(Optional.of(booking));

            when(guestRepository.findById(101L))
                    .thenReturn(Optional.of(guest));

            when(bookingRepository.save(any(Booking.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));

            BookingDto expectedDto = mock(BookingDto.class);

            when(modelMapper.map(any(Booking.class), eq(BookingDto.class)))
                    .thenReturn(expectedDto);

            BookingDto result = bookingService.addGuests(1L, List.of(101L));

            assertNotNull(result);
            assertEquals(expectedDto, result);
            assertEquals(BookingStatus.GUESTS_ADDED, booking.getBookingStatus());
            assertEquals(1, booking.getGuests().size());
            assertTrue(booking.getGuests().contains(guest));

            verify(bookingRepository).save(booking);

        } finally {
            SecurityContextHolder.clearContext();
        }
    }


    @Test
    void shouldSuccessfullyInitiatePayment() {

        User user = mock(User.class);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        user, null, Collections.emptyList()
                )
        );

        try {
            Booking booking = Booking.builder()
                    .id(1L)
                    .user(user)
                    .bookingStatus(BookingStatus.GUESTS_ADDED)
                    .createdAt(LocalDateTime.now().plusMinutes(5))
                    .build();

            when(bookingRepository.findByIdWithLock(1L))
                    .thenReturn(Optional.of(booking));

            when(checkoutService.getCheckoutSession(
                    eq(booking), anyString(), anyString()
            )).thenReturn("https://stripe.test/checkout");

            when(bookingRepository.save(any(Booking.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));

            String result = bookingService.initiatePayments(1L);

            assertEquals("https://stripe.test/checkout", result);
            assertEquals(BookingStatus.PAYMENTS_PENDING, booking.getBookingStatus());

            verify(checkoutService).getCheckoutSession(
                    eq(booking), anyString(), anyString()
            );

            verify(bookingRepository).save(booking);

        } finally {
            SecurityContextHolder.clearContext();
        }
    }


    @Test
    void shouldSuccessfullyCapturePaymentAndConfirmBooking() {

        Event event = mock(Event.class);
        EventDataObjectDeserializer deserializer =
                mock(EventDataObjectDeserializer.class);

        Session session = mock(Session.class);

        when(event.getId()).thenReturn("evt_123");
        when(event.getType()).thenReturn("checkout.session.completed");
        when(event.getDataObjectDeserializer()).thenReturn(deserializer);

        when(deserializer.getObject())
                .thenReturn(Optional.<StripeObject>of(session));

        when(session.getId()).thenReturn("cs_123");
        when(session.getPaymentStatus()).thenReturn("paid");
        when(session.getAmountTotal()).thenReturn(200000L);
        when(session.getCurrency()).thenReturn("inr");

        Room room = mock(Room.class);
        when(room.getId()).thenReturn(10L);

        Booking booking = Booking.builder()
                .id(1L)
                .room(room)
                .bookingStatus(BookingStatus.PAYMENTS_PENDING)
                .checkInDate(LocalDate.now().plusDays(2))
                .checkOutDate(LocalDate.now().plusDays(5))
                .roomsCount(2)
                .amount(new BigDecimal("2000.00"))
                .paymentSessionId("cs_123")
                .build();

        when(stripeEventRepository.findByEventId("evt_123"))
                .thenReturn(Optional.empty());

        when(bookingRepository.findByPaymentSessionId("cs_123"))
                .thenReturn(Optional.of(booking));

        when(bookingRepository.findByIdWithLock(1L))
                .thenReturn(Optional.of(booking));

        when(inventoryRepository.findAndLockReservedInventory(
                10L,
                booking.getCheckInDate(),
                booking.getCheckOutDate(),
                2
        )).thenReturn(List.of(
                mock(Inventory.class),
                mock(Inventory.class),
                mock(Inventory.class)
        ));

        when(bookingRepository.updateStatusWithExpectedStatus(
                1L,
                BookingStatus.CONFIRMED,
                BookingStatus.PAYMENTS_PENDING
        )).thenReturn(1);

        when(inventoryRepository.confirmBooking(
                10L,
                booking.getCheckInDate(),
                booking.getCheckOutDate(),
                2
        )).thenReturn(3);

        bookingService.capturePayment(event);

        verify(stripeEventRepository).save(any(StripeEvent.class));

        verify(bookingRepository).updateStatusWithExpectedStatus(
                1L,
                BookingStatus.CONFIRMED,
                BookingStatus.PAYMENTS_PENDING
        );

        verify(inventoryRepository).confirmBooking(
                10L,
                booking.getCheckInDate(),
                booking.getCheckOutDate(),
                2
        );
    }


    @Test
    void shouldIgnoreDuplicateStripeWebhook() {

        Event event = mock(Event.class);

        when(event.getId()).thenReturn("evt_123");
        when(event.getType()).thenReturn("checkout.session.completed");

        when(stripeEventRepository.findByEventId("evt_123"))
                .thenReturn(Optional.of(
                        StripeEvent.builder()
                                .id(1L)
                                .eventId("evt_123")
                                .eventType("checkout.session.completed")
                                .processed(true)
                                .processedAt(LocalDateTime.now())
                                .build()
                ));

        bookingService.capturePayment(event);

        verify(stripeEventRepository).findByEventId("evt_123");

        verify(stripeEventRepository, never()).save(any(StripeEvent.class));

        verify(bookingRepository, never()).findByPaymentSessionId(anyString());
    }


    @Test
    void shouldSuccessfullyCancelBookingAndCreateRefundRequest() {

        User user = mock(User.class);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        user, null, Collections.emptyList()
                )
        );

        try {
            Room room = mock(Room.class);
            when(room.getId()).thenReturn(10L);

            Booking booking = Booking.builder()
                    .id(1L)
                    .user(user)
                    .room(room)
                    .bookingStatus(BookingStatus.CONFIRMED)
                    .checkInDate(LocalDate.now().plusDays(2))
                    .checkOutDate(LocalDate.now().plusDays(5))
                    .roomsCount(2)
                    .amount(new BigDecimal("2000.00"))
                    .paymentSessionId("cs_123")
                    .build();

            when(bookingRepository.findByIdWithLock(1L))
                    .thenReturn(Optional.of(booking));

            when(refundRequestRepository.findByBookingId(1L))
                    .thenReturn(Optional.empty());

            when(bookingRepository.updateStatusWithExpectedStatus(
                    1L, BookingStatus.CANCELLED, BookingStatus.CONFIRMED
            )).thenReturn(1);

            when(inventoryRepository.findAndLockBookedInventory(
                    10L, booking.getCheckInDate(),
                    booking.getCheckOutDate(), 2
            )).thenReturn(List.of(
                    mock(Inventory.class),
                    mock(Inventory.class),
                    mock(Inventory.class)
            ));

            when(inventoryRepository.cancelBooking(
                    10L, booking.getCheckInDate(),
                    booking.getCheckOutDate(), 2
            )).thenReturn(3);

            bookingService.cancelBooking(1L);

            verify(bookingRepository).updateStatusWithExpectedStatus(
                    1L, BookingStatus.CANCELLED, BookingStatus.CONFIRMED
            );

            verify(inventoryRepository).cancelBooking(
                    10L, booking.getCheckInDate(),
                    booking.getCheckOutDate(), 2
            );

            ArgumentCaptor<RefundRequest> captor =
                    ArgumentCaptor.forClass(RefundRequest.class);

            verify(refundRequestRepository).save(captor.capture());

            RefundRequest refund = captor.getValue();

            assertEquals(booking, refund.getBooking());
            assertEquals(new BigDecimal("2000.00"), refund.getAmount());
            assertEquals("inr", refund.getCurrency());
            assertEquals("cs_123", refund.getPaymentSessionId());
            assertEquals(RefundStatus.PENDING, refund.getStatus());

        } finally {
            SecurityContextHolder.clearContext();
        }
    }


    @Test
    void shouldThrowExceptionWhenAnotherUserCancelsBooking() {

        User bookingOwner = mock(User.class);
        User anotherUser = mock(User.class);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        anotherUser, null, Collections.emptyList()
                )
        );

        try {
            Booking booking = Booking.builder()
                    .id(1L)
                    .user(bookingOwner)
                    .bookingStatus(BookingStatus.CONFIRMED)
                    .build();

            when(bookingRepository.findByIdWithLock(1L))
                    .thenReturn(Optional.of(booking));

            assertThrows(
                    UnAuthorisedException.class,
                    () -> bookingService.cancelBooking(1L)
            );

            verify(bookingRepository, never())
                    .updateStatusWithExpectedStatus(
                            anyLong(), any(), any()
                    );

            verify(inventoryRepository, never())
                    .cancelBooking(anyLong(), any(), any(), anyInt());

            verify(refundRequestRepository, never())
                    .save(any(RefundRequest.class));

        } finally {
            SecurityContextHolder.clearContext();
        }
    }


    @Test
    void shouldThrowExceptionWhenCancellingNonConfirmedBooking() {

        User user = mock(User.class);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        user, null, Collections.emptyList()
                )
        );

        try {
            Booking booking = Booking.builder()
                    .id(1L)
                    .user(user)
                    .bookingStatus(BookingStatus.RESERVED)
                    .build();

            when(bookingRepository.findByIdWithLock(1L))
                    .thenReturn(Optional.of(booking));

            assertThrows(
                    IllegalStateException.class,
                    () -> bookingService.cancelBooking(1L)
            );

            verify(bookingRepository, never())
                    .updateStatusWithExpectedStatus(
                            anyLong(), any(), any()
                    );

            verify(refundRequestRepository, never())
                    .save(any(RefundRequest.class));

        } finally {
            SecurityContextHolder.clearContext();
        }
    }


    @Test
    void shouldThrowExceptionWhenRefundAlreadyExists() {

        User user = mock(User.class);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        user, null, Collections.emptyList()
                )
        );

        try {
            Booking booking = Booking.builder()
                    .id(1L)
                    .user(user)
                    .bookingStatus(BookingStatus.CONFIRMED)
                    .build();

            RefundRequest existingRefund = RefundRequest.builder()
                    .id(10L)
                    .booking(booking)
                    .amount(new BigDecimal("2000.00"))
                    .currency("inr")
                    .status(RefundStatus.PENDING)
                    .retryCount(0)
                    .build();

            when(bookingRepository.findByIdWithLock(1L))
                    .thenReturn(Optional.of(booking));

            when(refundRequestRepository.findByBookingId(1L))
                    .thenReturn(Optional.of(existingRefund));

            assertThrows(
                    IllegalStateException.class,
                    () -> bookingService.cancelBooking(1L)
            );

            verify(bookingRepository, never())
                    .updateStatusWithExpectedStatus(
                            anyLong(), any(), any()
                    );

            verify(inventoryRepository, never())
                    .cancelBooking(anyLong(), any(), any(), anyInt());

            verify(refundRequestRepository, never())
                    .save(any(RefundRequest.class));

        } finally {
            SecurityContextHolder.clearContext();
        }
    }


    @Test
    void shouldThrowExceptionWhenInventoryCancellationFails() {

        User user = mock(User.class);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        user, null, Collections.emptyList()
                )
        );

        try {
            Room room = mock(Room.class);
            when(room.getId()).thenReturn(10L);

            Booking booking = Booking.builder()
                    .id(1L)
                    .user(user)
                    .room(room)
                    .bookingStatus(BookingStatus.CONFIRMED)
                    .checkInDate(LocalDate.now().plusDays(2))
                    .checkOutDate(LocalDate.now().plusDays(5))
                    .roomsCount(2)
                    .amount(new BigDecimal("2000.00"))
                    .build();

            when(bookingRepository.findByIdWithLock(1L))
                    .thenReturn(Optional.of(booking));

            when(refundRequestRepository.findByBookingId(1L))
                    .thenReturn(Optional.empty());

            when(bookingRepository.updateStatusWithExpectedStatus(
                    1L, BookingStatus.CANCELLED, BookingStatus.CONFIRMED
            )).thenReturn(1);

            when(inventoryRepository.findAndLockBookedInventory(
                    10L, booking.getCheckInDate(),
                    booking.getCheckOutDate(), 2
            )).thenReturn(List.of(
                    mock(Inventory.class),
                    mock(Inventory.class),
                    mock(Inventory.class)
            ));

            when(inventoryRepository.cancelBooking(
                    10L, booking.getCheckInDate(),
                    booking.getCheckOutDate(), 2
            )).thenReturn(2);

            assertThrows(
                    IllegalStateException.class,
                    () -> bookingService.cancelBooking(1L)
            );

            verify(inventoryRepository).cancelBooking(
                    10L, booking.getCheckInDate(),
                    booking.getCheckOutDate(), 2
            );

            verify(refundRequestRepository, never())
                    .save(any(RefundRequest.class));

        } finally {
            SecurityContextHolder.clearContext();
        }
    }



}
