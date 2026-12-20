import { createContext, useCallback, useContext, useEffect, useState } from "react";
import * as authApi from "../api/auth";
import { getProfile } from "../api/users";
import { refreshAccessToken, setSessionLostHandler } from "../api/client";

const AuthContext = createContext(null);
export const useAuth = () => useContext(AuthContext);

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  const [ready, setReady] = useState(false); // false until the first session check finishes

  // On page load the access token is gone (it lives in memory), but the refresh cookie may
  // still be valid: try to restore the session silently.
  useEffect(() => {
    setSessionLostHandler(() => setUser(null));
    refreshAccessToken()
      .then(getProfile)
      .then(setUser)
      .catch(() => setUser(null))
      .finally(() => setReady(true));
  }, []);

  const login = useCallback(async (email, password) => {
    await authApi.login(email, password);
    setUser(await getProfile());
  }, []);

  const logout = useCallback(async () => {
    try { await authApi.logout(); } finally { setUser(null); }
  }, []);

  return (
    <AuthContext.Provider value={{ user, ready, login, logout, setUser }}>
      {children}
    </AuthContext.Provider>
  );
}
