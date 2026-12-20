import { useState } from "react";
import { Link, useLocation, useParams } from "react-router-dom";
import { addGuestsToBooking, startPayment } from "../api/bookings";
import { addGuest, getGuests } from "../api/users";
import { useAsync } from "../hooks/useAsync";
import { Loading, ErrorMessage } from "../components/AsyncState";
import GuestForm from "../components/GuestForm";
import { inr } from "../format";

// Step 2 of the booking: pick guests -> POST addGuests -> POST payments -> redirect to Stripe.
export default function BookingGuests() {
  const { bookingId } = useParams();
  const { state } = useLocation(); // { booking, hotelName, roomType } when we arrive from the hotel page
  const booking = state?.booking;

  const { data: guests, loading, error, reload } = useAsync(getGuests);
  const [selected, setSelected] = useState(new Set());
  const [paying, setPaying] = useState(false);
  const [payError, setPayError] = useState(null);

  const toggle = (id) => {
    const next = new Set(selected);
    next.has(id) ? next.delete(id) : next.add(id);
    setSelected(next);
  };

  async function handleAddGuest(form) {
    const created = await addGuest(form);
    reload(); // refresh the list, and tick the guest we just added
    setSelected((s) => new Set(s).add(created.id));
  }

  async function handlePay() {
    setPayError(null);
    setPaying(true);
    try {
      await addGuestsToBooking(bookingId, [...selected]);
      const { sessionUrl } = await startPayment(bookingId);
      window.location.assign(sessionUrl); // leave the app: Stripe Checkout takes over
    } catch (err) {
      setPayError(err);
      setPaying(false);
    }
  }

  if (loading && !guests) return <Loading label="Loading your guests…" />;
  if (error) return <main><ErrorMessage error={error} onRetry={reload} /></main>;

  return (
    <main className="narrow-wide">
      <h1>Who is staying?</h1>

      <div className="card">
        <p><strong>Booking #{bookingId}</strong></p>
        {booking ? (
          <p className="muted">
            {state.hotelName} · {state.roomType}<br />
            {booking.checkInDate} → {booking.checkOutDate} · {booking.roomsCount} room(s)<br />
            Total: <strong>{inr(booking.amount)}</strong>
          </p>
        ) : (
          <p className="muted">Details are on the <Link to="/my-bookings">My bookings</Link> page.</p>
        )}
        <p className="muted small-text">Unpaid reservations are released automatically after about 30 minutes.</p>
      </div>

      <h2>Select guests</h2>
      {guests.length === 0 && <p className="muted">You have no saved guests yet. Add at least one below.</p>}
      <div className="stack">
        {guests.map((g) => (
          <label key={g.id} className="card check">
            <input type="checkbox" checked={selected.has(g.id)} onChange={() => toggle(g.id)} />
            <span>{g.name} <span className="muted">· {g.gender} · born {g.dateOfBirth}</span></span>
          </label>
        ))}
      </div>

      <h3>Add a new guest</h3>
      <GuestForm submitLabel="Add guest" onSubmit={handleAddGuest} />

      {payError && <ErrorMessage error={payError} />}
      <button className="btn big" disabled={selected.size === 0 || paying} onClick={handlePay}>
        {paying ? "Redirecting to payment…" : `Continue to payment (${selected.size} guest${selected.size === 1 ? "" : "s"})`}
      </button>
    </main>
  );
}
