import { request } from "./client";

export const initBooking = ({ hotelId, roomId, checkInDate, checkOutDate, roomsCount }) =>
  request("/bookings/init", {
    method: "POST",
    body: { hotelId, roomId, checkInDate, checkOutDate, roomsCount: Number(roomsCount) },
  });

export const addGuestsToBooking = (bookingId, guestIds) =>
  request(`/bookings/${bookingId}/addGuests`, { method: "POST", body: guestIds });

// -> { sessionUrl } (Stripe Checkout)
export const startPayment = (bookingId) =>
  request(`/bookings/${bookingId}/payments`, { method: "POST" });

// -> { bookingStatus }
export const getBookingStatus = (bookingId) => request(`/bookings/${bookingId}/status`);

export const getMyBookings = () => request("/users/myBookings");

export const cancelBooking = (bookingId) =>
  request(`/bookings/${bookingId}/cancel`, { method: "POST" });
