const CLASS = {
  RESERVED: "warn", GUESTS_ADDED: "warn", PAYMENTS_PENDING: "orange",
  CONFIRMED: "ok", CANCELLED: "bad", EXPIRED: "grey",
};

export default function StatusBadge({ status }) {
  return <span className={`badge ${CLASS[status] ?? "grey"}`}>{String(status).replaceAll("_", " ")}</span>;
}
