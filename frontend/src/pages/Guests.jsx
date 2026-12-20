import { useState } from "react";
import { addGuest, deleteGuest, getGuests, updateGuest } from "../api/users";
import { useAsync } from "../hooks/useAsync";
import { Loading, ErrorMessage } from "../components/AsyncState";
import GuestForm from "../components/GuestForm";

export default function Guests() {
  const { data: guests, loading, error, reload } = useAsync(getGuests);
  const [editingId, setEditingId] = useState(null);
  const [actionError, setActionError] = useState(null);

  async function handleAdd(form) {
    await addGuest(form);
    reload();
  }

  async function handleUpdate(id, form) {
    await updateGuest(id, form);
    setEditingId(null);
    reload();
  }

  async function handleDelete(guest) {
    if (!window.confirm(`Remove ${guest.name} from your guests?`)) return;
    setActionError(null);
    try {
      await deleteGuest(guest.id);
      reload();
    } catch (err) {
      setActionError(err);
    }
  }

  if (loading && !guests) return <Loading label="Loading your guests…" />;
  if (error) return <main><ErrorMessage error={error} onRetry={reload} /></main>;

  return (
    <main className="narrow-wide">
      <h1>My guests</h1>
      <p className="muted">People you can add to a booking.</p>
      {actionError && <ErrorMessage error={actionError} />}

      {guests.length === 0 && <p className="muted">No guests yet.</p>}
      <div className="stack">
        {guests.map((g) => (
          <div key={g.id} className="card">
            {editingId === g.id ? (
              <GuestForm initial={g} submitLabel="Update" onSubmit={(f) => handleUpdate(g.id, f)} onCancel={() => setEditingId(null)} />
            ) : (
              <div className="between">
                <span>{g.name} <span className="muted">· {g.gender} · born {g.dateOfBirth}</span></span>
                <span>
                  <button className="btn small ghost" onClick={() => setEditingId(g.id)}>Edit</button>{" "}
                  <button className="btn small danger" onClick={() => handleDelete(g)}>Remove</button>
                </span>
              </div>
            )}
          </div>
        ))}
      </div>

      <h2>Add a guest</h2>
      <GuestForm submitLabel="Add guest" onSubmit={handleAdd} />
    </main>
  );
}
