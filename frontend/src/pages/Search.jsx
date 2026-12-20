import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { searchHotels } from "../api/hotels";
import { useAsync } from "../hooks/useAsync";
import { Loading, ErrorMessage } from "../components/AsyncState";
import { inr, nightsBetween, todayPlus } from "../format";

export default function Search() {
  // The search lives in the URL, so results survive refresh and the back button.
  const [params, setParams] = useSearchParams();
  const city = params.get("city");
  const startDate = params.get("startDate");
  const endDate = params.get("endDate");
  const roomsCount = params.get("rooms") ?? "1";
  const page = Number(params.get("page") ?? 0);
  const hasSearch = Boolean(city && startDate && endDate);

  const [form, setForm] = useState({
    city: city ?? "",
    startDate: startDate ?? todayPlus(1),
    endDate: endDate ?? todayPlus(2),
    rooms: roomsCount,
  });

  const { data, loading, error, reload } = useAsync(
    () => (hasSearch ? searchHotels({ city, startDate, endDate, roomsCount, page }) : Promise.resolve(null)),
    [city, startDate, endDate, roomsCount, page]
  );

  function handleSubmit(e) {
    e.preventDefault();
    setParams({ city: form.city.trim(), startDate: form.startDate, endDate: form.endDate, rooms: form.rooms, page: 0 });
  }

  const goToPage = (p) => setParams({ city, startDate, endDate, rooms: roomsCount, page: p });
  const nights = hasSearch ? nightsBetween(startDate, endDate) : 0;

  return (
    <main>
      <section className="hero">
        <h1>Find your next stay</h1>
        <form className="search-bar" onSubmit={handleSubmit}>
          <input placeholder="City (e.g. Pune)" required value={form.city} onChange={(e) => setForm({ ...form, city: e.target.value })} />
          <input type="date" required min={todayPlus(0)} value={form.startDate} onChange={(e) => setForm({ ...form, startDate: e.target.value })} />
          <input type="date" required min={form.startDate} value={form.endDate} onChange={(e) => setForm({ ...form, endDate: e.target.value })} />
          <input type="number" min="1" max="10" required value={form.rooms} onChange={(e) => setForm({ ...form, rooms: e.target.value })} title="Rooms" />
          <button className="btn">Search</button>
        </form>
      </section>

      {!hasSearch && <p className="muted center">Enter a city and dates to see available hotels.</p>}
      {hasSearch && loading && <Loading label="Searching hotels…" />}
      {hasSearch && error && <ErrorMessage error={error} onRetry={reload} />}

      {data && (
        <>
          {data.content.length === 0 ? (
            <p className="muted center">No hotels available in {city} for those dates.</p>
          ) : (
            <div className="grid">
              {data.content.map((h) => (
                <Link
                  key={h.id}
                  className="hotel-card"
                  to={`/hotels/${h.id}?startDate=${startDate}&endDate=${endDate}&rooms=${roomsCount}`}
                >
                  {h.photos?.[0] ? <img src={h.photos[0]} alt={h.name} /> : <div className="img-placeholder">No photo</div>}
                  <div className="hotel-card-body">
                    <h3>{h.name}</h3>
                    <p className="muted">{h.city}</p>
                    <p><strong>{inr(h.price)}</strong> <span className="muted">avg / night · {nights} night{nights === 1 ? "" : "s"}</span></p>
                  </div>
                </Link>
              ))}
            </div>
          )}
          {data.totalPages > 1 && (
            <div className="pager">
              <button className="btn small ghost" disabled={data.first} onClick={() => goToPage(page - 1)}>Previous</button>
              <span className="muted">Page {data.number + 1} of {data.totalPages}</span>
              <button className="btn small ghost" disabled={data.last} onClick={() => goToPage(page + 1)}>Next</button>
            </div>
          )}
        </>
      )}
    </main>
  );
}
