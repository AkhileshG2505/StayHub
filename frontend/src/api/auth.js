import { request, setAccessToken } from "./client";

export async function login(email, password) {
  const { accessToken } = await request("/auth/login", { method: "POST", body: { email, password } });
  setAccessToken(accessToken);
}

export const signup = (name, email, password) =>
  request("/auth/signup", { method: "POST", body: { name, email, password } });

export async function logout() {
  try {
    await request("/auth/logout", { method: "POST" });
  } finally {
    setAccessToken(null);
  }
}
