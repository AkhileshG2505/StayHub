import { Link, NavLink, useNavigate } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";

export default function Navbar() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();

  async function handleLogout() {
    await logout();
    navigate("/");
  }

  return (
    <header className="nav">
      <Link to="/" className="brand">StayHub</Link>
      <nav>
        {user ? (
          <>
            <NavLink to="/my-bookings">My bookings</NavLink>
            <NavLink to="/guests">Guests</NavLink>
            <NavLink to="/profile">{user.name || "Profile"}</NavLink>
            <button className="btn small ghost" onClick={handleLogout}>Log out</button>
          </>
        ) : (
          <>
            <NavLink to="/login">Log in</NavLink>
            <NavLink to="/signup" className="btn small">Sign up</NavLink>
          </>
        )}
      </nav>
    </header>
  );
}
