import { useEffect, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { getBookingStatus } from "../api/bookings";
import { ErrorMessage } from "../components/AsyncState";
import StatusBadge from "../components/StatusBadge";

const POLL_MS = 3000;
const MAX_POLLS = 20; // ~1 minute, then stop and let the person check manually

// Stripe sends the browser here after checkout (success AND cancel use the same URL).
// The booking only becomes CONFIRMED when Stripe's webhook reaches the backend, which can lag
// a few seconds, so we poll the status.
export default function PaymentStatus() {
  const { bookingId } = useParams();
  const [status, setStatus] = useState(null);
  const [error, setError] = useState(null);
  const [gaveUp, setGaveUp] = useState(false);
  const polls = useRef(0);

  async function check() {
    try {
      const { bookingStatus } = await getBookingStatus(bookingId);
      setStatus(bookingStatus);
      setError(null);
      return bookingStatus;
    } catch (err) {
      setError(err);
      return null;
    }
  }

  useEffect(() => {
    let timer;
    let stopped = false;
    polls.current = 0;
    setGaveUp(false);

    async function tick() {
      const s = await check();
      if (stopped) return;
      const settled = s === "CONFIRMED" || s === "CANCELLED" || s === "EXPIRED";
      if (settled) return;
      if (++polls.current >= MAX_POLLS) { setGaveUp(true); return; }
      timer = setTimeout(tick, POLL_MS);
    }
    tick();
    return () => { stopped = true; clearTimeout(timer); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [bookingId]);

  return (
    <main className="card narrow center">
      <h1>Payment</h1>
      <p className="muted">Booking #{bookingId}</p>
      {error && <ErrorMessage error={error} onRetry={check} />}

      {!error && status === null && <p className="muted" role="status">Checking your payment…</p>}
      {status && <p><StatusBadge status={status} /></p>}

      {status === "CONFIRMED" && <p>🎉 Payment received. Your booking is confirmed.</p>}
      {(status === "PAYMENTS_PENDING" || status === "GUESTS_ADDED" || status === "RESERVED") && !gaveUp && (
        <p className="muted" role="status">Waiting for the payment to be confirmed…</p>
      )}
      {(status === "PAYMENTS_PENDING" || status === "GUESTS_ADDED" || status === "RESERVED") && gaveUp && (
        <>
          <p className="muted">
            We have not received a confirmation yet. If you cancelled the payment, nothing was charged.
            If you paid, it can take a minute more.
          </p>
          <button className="btn small" onClick={() => { polls.current = 0; setGaveUp(false); check(); }}>Check again</button>
        </>
      )}
      {status === "EXPIRED" && <p>This reservation expired before payment. Please search and book again.</p>}
      {status === "CANCELLED" && <p>This booking was cancelled.</p>}

      <p><Link to="/my-bookings">Go to my bookings</Link></p>
    </main>
  );
}
