// The ONLY file that calls fetch(). Everything else goes through request().
const BASE = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080/api/v1";

let accessToken = null;
let onSessionLost = () => {};

export const setAccessToken = (token) => { accessToken = token; };
export const setSessionLostHandler = (fn) => { onSessionLost = fn; };

export class ApiError extends Error {
  constructor(message, status) {
    super(message);
    this.status = status;
  }
}

const FALLBACK = {
  0: "Cannot reach the server. Check that the backend is running.",
  401: "Your session has expired. Please log in again.",
  403: "You are not allowed to do that.",
  404: "We could not find that.",
  500: "The server could not complete that action. It may no longer be allowed (for example, the booking was already cancelled or has expired).",
};

async function send(path, { method = "GET", body } = {}) {
  let res;
  try {
    res = await fetch(`${BASE}${path}`, {
      method,
      credentials: "include", // sends the httpOnly refresh-token cookie
      headers: {
        ...(body !== undefined && { "Content-Type": "application/json" }),
        ...(accessToken && { Authorization: `Bearer ${accessToken}` }),
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw new ApiError(FALLBACK[0], 0);
  }
  return res;
}

// Several requests can hit an expired token at once: share one refresh call.
let refreshing = null;
export function refreshAccessToken() {
  if (!refreshing) {
    refreshing = send("/auth/refresh", { method: "POST" })
      .then(async (res) => {
        if (!res.ok) throw new ApiError(FALLBACK[401], res.status);
        const json = await res.json();
        accessToken = json?.data?.accessToken ?? null;
        if (!accessToken) throw new ApiError(FALLBACK[401], 401);
        return accessToken;
      })
      .finally(() => { refreshing = null; });
  }
  return refreshing;
}

export async function request(path, options = {}) {
  let res = await send(path, options);

  // Expired JWT -> 401. A request with no token at all -> Spring answers 403.
  const needsRefresh = res.status === 401 || (res.status === 403 && !accessToken);
  if (needsRefresh && !path.startsWith("/auth/")) {
    try {
      await refreshAccessToken();
      res = await send(path, options);
    } catch {
      accessToken = null;
      onSessionLost();
      throw new ApiError(FALLBACK[401], 401);
    }
  }

  // 204 No Content (cancel, profile update, delete guest): nothing to parse
  if (res.status === 204) return null;

  const json = await res.json().catch(() => null);

  if (!res.ok) {
    // Backend errors: { error: { message } }. Unhandled exceptions come back in Spring's
    // default shape ({ error: "Internal Server Error" }), which has no usable message.
    const message =
      (typeof json?.error === "object" && json.error?.message) ||
      FALLBACK[res.status] ||
      `Request failed (${res.status})`;
    throw new ApiError(message, res.status);
  }

  // Success is wrapped as { timeStamp, data, error }: unwrap once, here
  return json && "data" in json ? json.data : json;
}
