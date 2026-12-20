import { useState } from "react";
import { Link } from "react-router-dom";
import { getMyBookings, cancelBooking } from "../api/bookings";
import { useAsync } from "../hooks/useAsync";
import { Loading, ErrorMessage } from "../components/AsyncState";
import StatusBadge from "../components/StatusBadge";
import { inr } from "../format";

export default function MyBookings() {
  const { data, loading, error, reload } = useAsync(getMyBookings);
  const [cancellingId, setCancellingId] = useState(null);
  const [cancelError, setCancelError] = useState(null);

  async function handleCancel(booking) {
    // Backend only allows cancelling CONFIRMED bookings and refunds asynchronously.
    const ok = window.confirm(
      `Cancel booking #${booking.id}? Your payment will be refunded to the original payment method.`
    );
    if (!ok) return;

    setCancelError(null);
    setCancellingId(booking.id);
    try {
      await cancelBooking(booking.id);
      reload(); // re-fetch so the badge reflects the server's truth
    } catch (err) {
      setCancelError(err);
    } finally {
      setCancellingId(null);
    }
  }

  if (loading && !data) return <Loading label="Loading your bookings…" />;
  if (error) return <main><ErrorMessage error={error} onRetry={reload} /></main>;

  const bookings = [...data].sort((a, b) => b.id - a.id); // newest first

  return (
    <main>
      <h1>My bookings</h1>
      {cancelError && <ErrorMessage error={cancelError} />}
      {bookings.length === 0 ? (
        <p className="muted">You have no bookings yet. <Link to="/">Find a stay</Link></p>
      ) : (
        <div className="table-wrap">
          <table>
            <thead>
              <tr><th>#</th><th>Check-in</th><th>Check-out</th><th>Rooms</th><th>Amount</th><th>Status</th><th /></tr>
            </thead>
            <tbody>
              {bookings.map((b) => (
                <tr key={b.id}>
                  <td>{b.id}</td>
                  <td>{b.checkInDate}</td>
                  <td>{b.checkOutDate}</td>
                  <td>{b.roomsCount}</td>
                  <td>{b.amount != null ? inr(b.amount) : "—"}</td>
                  <td><StatusBadge status={b.bookingStatus} /></td>
                  <td>
                    {b.bookingStatus === "CONFIRMED" && (
                      <button className="btn small danger" disabled={cancellingId === b.id} onClick={() => handleCancel(b)}>
                        {cancellingId === b.id ? "Cancelling…" : "Cancel"}
                      </button>
                    )}
                    {(b.bookingStatus === "GUESTS_ADDED" || b.bookingStatus === "RESERVED") && (
                      <Link className="btn small ghost" to={`/bookings/${b.id}/guests`}>Continue</Link>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </main>
  );
}
