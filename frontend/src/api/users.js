import { request } from "./client";

export const getProfile = () => request("/users/profile");
export const updateProfile = (profile) => request("/users/profile", { method: "PATCH", body: profile });

export const getGuests = () => request("/users/guests");
export const addGuest = (guest) => request("/users/guests", { method: "POST", body: guest });
export const updateGuest = (id, guest) => request(`/users/guests/${id}`, { method: "PUT", body: guest });
export const deleteGuest = (id) => request(`/users/guests/${id}`, { method: "DELETE" });
