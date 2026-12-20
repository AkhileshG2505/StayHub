import { useEffect, useState } from "react";
import { getProfile, updateProfile } from "../api/users";
import { useAuth } from "../auth/AuthContext";
import { useAsync } from "../hooks/useAsync";
import { Loading, ErrorMessage } from "../components/AsyncState";

export default function Profile() {
  const { setUser } = useAuth();
  const { data, loading, error, reload } = useAsync(getProfile);
  const [form, setForm] = useState({ name: "", dateOfBirth: "", gender: "" });
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState(null);
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    if (data) setForm({ name: data.name ?? "", dateOfBirth: data.dateOfBirth ?? "", gender: data.gender ?? "" });
  }, [data]);

  async function handleSubmit(e) {
    e.preventDefault();
    setSaving(true);
    setSaveError(null);
    setSaved(false);
    try {
      await updateProfile({
        name: form.name,
        dateOfBirth: form.dateOfBirth || null,
        gender: form.gender || null,
      });
      setUser(await getProfile()); // keep the navbar name in sync
      setSaved(true);
    } catch (err) {
      setSaveError(err);
    } finally {
      setSaving(false);
    }
  }

  if (loading && !data) return <Loading label="Loading your profile…" />;
  if (error) return <main><ErrorMessage error={error} onRetry={reload} /></main>;

  return (
    <main className="card narrow">
      <h1>My profile</h1>
      <p className="muted">{data.email}</p>
      <form onSubmit={handleSubmit} className="stack">
        <label>Name <input required value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></label>
        <label>Date of birth <input type="date" value={form.dateOfBirth} onChange={(e) => setForm({ ...form, dateOfBirth: e.target.value })} /></label>
        <label>Gender
          <select value={form.gender} onChange={(e) => setForm({ ...form, gender: e.target.value })}>
            <option value="">Prefer not to say</option>
            <option value="MALE">Male</option>
            <option value="FEMALE">Female</option>
            <option value="OTHER">Other</option>
          </select>
        </label>
        {saveError && <ErrorMessage error={saveError} />}
        {saved && <p className="ok-text" role="status">Profile saved.</p>}
        <button className="btn" disabled={saving}>{saving ? "Saving…" : "Save changes"}</button>
      </form>
    </main>
  );
}
