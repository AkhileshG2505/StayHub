import { Route, Routes } from "react-router-dom";
import Navbar from "./components/Navbar";
import ProtectedRoute from "./auth/ProtectedRoute";
import Search from "./pages/Search";
import HotelDetail from "./pages/HotelDetail";
import Login from "./pages/Login";
import Signup from "./pages/Signup";
import BookingGuests from "./pages/BookingGuests";
import PaymentStatus from "./pages/PaymentStatus";
import MyBookings from "./pages/MyBookings";
import Guests from "./pages/Guests";
import Profile from "./pages/Profile";
import NotFound from "./pages/NotFound";

const guard = (el) => <ProtectedRoute>{el}</ProtectedRoute>;

export default function App() {
  return (
    <>
      <Navbar />
      <div className="container">
        <Routes>
          <Route path="/" element={<Search />} />
          <Route path="/hotels/:hotelId" element={<HotelDetail />} />
          <Route path="/login" element={<Login />} />
          <Route path="/signup" element={<Signup />} />
          <Route path="/bookings/:bookingId/guests" element={guard(<BookingGuests />)} />
          {/* Stripe redirects here after checkout (backend sets this URL) */}
          <Route path="/payments/:bookingId/status" element={guard(<PaymentStatus />)} />
          <Route path="/my-bookings" element={guard(<MyBookings />)} />
          <Route path="/guests" element={guard(<Guests />)} />
          <Route path="/profile" element={guard(<Profile />)} />
          <Route path="*" element={<NotFound />} />
        </Routes>
      </div>
    </>
  );
}
