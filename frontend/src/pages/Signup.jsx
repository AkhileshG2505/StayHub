import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { signup } from "../api/auth";
import { useAuth } from "../auth/AuthContext";
import { ErrorMessage } from "../components/AsyncState";

export default function Signup() {
  const { login } = useAuth();
  const navigate = useNavigate();
  const [form, setForm] = useState({ name: "", email: "", password: "" });
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState(null);
  const set = (f) => (e) => setForm({ ...form, [f]: e.target.value });

  async function handleSubmit(e) {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      await signup(form.name, form.email, form.password);
      await login(form.email, form.password); // sign straight in after creating the account
      navigate("/", { replace: true });
    } catch (err) {
      setError(err);
      setSubmitting(false);
    }
  }

  return (
    <main className="card narrow">
      <h1>Create your account</h1>
      <form onSubmit={handleSubmit} className="stack">
        <label>Name <input required value={form.name} onChange={set("name")} /></label>
        <label>Email <input type="email" required value={form.email} onChange={set("email")} /></label>
        <label>Password <input type="password" required minLength={6} value={form.password} onChange={set("password")} /></label>
        {error && <ErrorMessage error={error} />}
        <button className="btn" disabled={submitting}>{submitting ? "Creating…" : "Sign up"}</button>
      </form>
      <p className="muted">Already registered? <Link to="/login">Log in</Link></p>
    </main>
  );
}
