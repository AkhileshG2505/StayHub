import { useState } from "react";
import { Link, useNavigate, useParams, useSearchParams } from "react-router-dom";
import { getHotelInfo } from "../api/hotels";
import { initBooking } from "../api/bookings";
import { useAuth } from "../auth/AuthContext";
import { useAsync } from "../hooks/useAsync";
import { Loading, ErrorMessage } from "../components/AsyncState";
import { inr, nightsBetween } from "../format";

export default function HotelDetail() {
  const { hotelId } = useParams();
  const [params] = useSearchParams();
  const { user } = useAuth();
  const navigate = useNavigate();

  const startDate = params.get("startDate");
  const endDate = params.get("endDate");
  const roomsCount = params.get("rooms") ?? "1";
  const nights = startDate && endDate ? nightsBetween(startDate, endDate) : 0;

  const { data, loading, error, reload } = useAsync(
    () => getHotelInfo(hotelId, { startDate, endDate, roomsCount }),
    [hotelId, startDate, endDate, roomsCount]
  );

  const [bookingRoomId, setBookingRoomId] = useState(null);
  const [bookError, setBookError] = useState(null);

  async function handleBook(room) {
    if (!user) {
      navigate("/login", { state: { from: `/hotels/${hotelId}?startDate=${startDate}&endDate=${endDate}&rooms=${roomsCount}` } });
      return;
    }
    setBookError(null);
    setBookingRoomId(room.id);
    try {
      const booking = await initBooking({
        hotelId: Number(hotelId), roomId: room.id, checkInDate: startDate, checkOutDate: endDate, roomsCount,
      });
      navigate(`/bookings/${booking.id}/guests`, { state: { booking, hotelName: data.hotel.name, roomType: room.type } });
    } catch (err) {
      setBookError(err);
      setBookingRoomId(null);
    }
  }

  if (!startDate || !endDate) {
    return <main><p className="muted">Pick dates first. <Link to="/">Back to search</Link></p></main>;
  }
  if (loading) return <Loading label="Loading hotel…" />;
  if (error) return <main><ErrorMessage error={error} onRetry={reload} /></main>;

  const { hotel, rooms } = data;
  return (
    <main>
      <Link to={-1} className="muted">← Back to results</Link>
      <h1>{hotel.name}</h1>
      <p className="muted">{hotel.city} · {startDate} → {endDate} · {nights} night{nights === 1 ? "" : "s"} · {roomsCount} room{roomsCount === "1" ? "" : "s"}</p>

      {hotel.photos?.length > 0 && (
        <div className="photo-strip">{hotel.photos.map((p) => <img key={p} src={p} alt="" />)}</div>
      )}
      {hotel.amenities?.length > 0 && (
        <p>{hotel.amenities.map((a) => <span key={a} className="chip">{a}</span>)}</p>
      )}
      {hotel.contactInfo && (
        <p className="muted">
          {[hotel.contactInfo.address, hotel.contactInfo.phoneNumber, hotel.contactInfo.email].filter(Boolean).join(" · ")}
        </p>
      )}

      <h2>Available rooms</h2>
      {bookError && <ErrorMessage error={bookError} />}
      {rooms.length === 0 ? (
        <p className="muted">No rooms are available for these dates.</p>
      ) : (
        <div className="stack">
          {rooms.map((room) => (
            <div key={room.id} className="card room">
              <div>
                <h3>{room.type}</h3>
                {room.amenities?.length > 0 && <p>{room.amenities.map((a) => <span key={a} className="chip">{a}</span>)}</p>}
              </div>
              <div className="right">
                <p><strong>{inr(room.price)}</strong> <span className="muted">avg / night</span></p>
                <p className="muted">≈ {inr(room.price * nights * Number(roomsCount))} total</p>
                <button className="btn" disabled={bookingRoomId !== null} onClick={() => handleBook(room)}>
                  {bookingRoomId === room.id ? "Reserving…" : user ? "Reserve" : "Log in to reserve"}
                </button>
              </div>
            </div>
          ))}
        </div>
      )}
    </main>
  );
}
