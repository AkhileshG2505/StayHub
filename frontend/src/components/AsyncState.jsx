export function Loading({ label = "Loading…" }) {
  return <p className="muted" role="status" aria-live="polite">{label}</p>;
}

export function ErrorMessage({ error, onRetry }) {
  return (
    <div className="alert" role="alert">
      <p>{error?.message || "Something went wrong."}</p>
      {onRetry && <button className="btn small" onClick={onRetry}>Try again</button>}
    </div>
  );
}
