import { Navigate, useLocation } from "react-router-dom";
import { useAuth } from "./AuthContext";
import { Loading } from "../components/AsyncState";

export default function ProtectedRoute({ children }) {
  const { user, ready } = useAuth();
  const location = useLocation();
  if (!ready) return <Loading />;
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />;
  return children;
}
