import { request } from "./client";

// POST /hotels/search -> Spring Page<HotelPriceResponseDto>
export const searchHotels = ({ city, startDate, endDate, roomsCount, page = 0, size = 6 }) =>
  request("/hotels/search", {
    method: "POST",
    body: { city, startDate, endDate, roomsCount: Number(roomsCount), page, size },
  });

// POST /hotels/{id}/info -> { hotel, rooms: [{ id, type, photos, amenities, price }] }
export const getHotelInfo = (hotelId, { startDate, endDate, roomsCount }) =>
  request(`/hotels/${hotelId}/info`, {
    method: "POST",
    body: { startDate, endDate, roomsCount: Number(roomsCount) },
  });
