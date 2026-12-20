import { useState } from "react";
import { ErrorMessage } from "./AsyncState";

// Shared by the Guests page (add/edit) and the booking flow (add).
export default function GuestForm({ initial, submitLabel = "Save guest", onSubmit, onCancel }) {
  const [form, setForm] = useState({
    name: initial?.name ?? "",
    gender: initial?.gender ?? "MALE",
    dateOfBirth: initial?.dateOfBirth ?? "",
  });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);

  const set = (field) => (e) => setForm({ ...form, [field]: e.target.value });

  async function handleSubmit(e) {
    e.preventDefault();
    setSaving(true);
    setError(null);
    try {
      await onSubmit(form);
      if (!initial) setForm({ name: "", gender: "MALE", dateOfBirth: "" });
    } catch (err) {
      setError(err);
    } finally {
      setSaving(false);
    }
  }

  return (
    <form className="row-form" onSubmit={handleSubmit}>
      <input placeholder="Full name" required value={form.name} onChange={set("name")} />
      <select value={form.gender} onChange={set("gender")}>
        <option value="MALE">Male</option>
        <option value="FEMALE">Female</option>
        <option value="OTHER">Other</option>
      </select>
      <input type="date" required value={form.dateOfBirth} onChange={set("dateOfBirth")} />
      <button className="btn small" disabled={saving}>{saving ? "Saving…" : submitLabel}</button>
      {onCancel && <button type="button" className="btn small ghost" onClick={onCancel}>Cancel</button>}
      {error && <ErrorMessage error={error} />}
    </form>
  );
}
