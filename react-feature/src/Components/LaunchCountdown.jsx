import { useEffect, useState } from "react";
import "../Styling/LaunchCountdown.css";

const pad = (n) => String(n).padStart(2, "0");

/** "FeatureMe opens in 2d 14h 03m 22s", shown to everyone but admins before launch */
function LaunchCountdown({ launchAt, offset = 0, message, reservedName }) {
  const [now, setNow] = useState(() => Date.now() + offset);

  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now() + offset), 1000);
    return () => clearInterval(timer);
  }, [offset]);

  const left = Math.max(0, launchAt - now);
  // At zero, load again: the server has opened by then
  useEffect(() => {
    if (left > 0) return undefined;
    const timer = setTimeout(() => window.location.reload(), 1500);
    return () => clearTimeout(timer);
  }, [left]);

  const s = Math.floor(left / 1000);
  const parts = [
    { value: Math.floor(s / 86400), label: "days" },
    { value: pad(Math.floor((s % 86400) / 3600)), label: "hours" },
    { value: pad(Math.floor((s % 3600) / 60)), label: "minutes" },
    { value: pad(s % 60), label: "seconds" },
  ];
  const when = new Date(launchAt).toLocaleString(undefined, {
    weekday: "long", month: "long", day: "numeric", hour: "numeric", minute: "2-digit", timeZoneName: "short",
  });

  return (
    <main className="fm-launch">
      <div className="fm-launch__glow" aria-hidden="true" />
      <img className="fm-launch__logo" src="/SVGs/Logo Lockup Gradient.svg" alt="FeatureMe" />
      {!reservedName && <p className="fm-launch__eyebrow">Make music with people who get it</p>}
      {reservedName ? (
        <>
          <span className="fm-launch__badge">You&apos;re on the list</span>
          <h1 className="fm-launch__title">@{reservedName} is yours</h1>
          <p className="fm-launch__eyebrow">We&apos;ll email you the moment FeatureMe opens. Log in then to get started.</p>
        </>
      ) : (
        <h1 className="fm-launch__title">{left > 0 ? "Opening soon" : "Opening now…"}</h1>
      )}
      <div className="fm-launch__clock" role="timer" aria-label={message || `FeatureMe opens ${when}`}>
        {parts.map((p) => (
          <div key={p.label} className="fm-launch__unit">
            <span className="fm-launch__num">{p.value}</span>
            <span className="fm-launch__label">{p.label}</span>
          </div>
        ))}
      </div>
      <p className="fm-launch__when">Opens {when}</p>
      {!reservedName && (
        <a className="fm-btn fm-btn--primary fm-launch__cta" href="/signup">Reserve your username</a>
      )}
      <a className="fm-launch__login" href="/login">{reservedName ? "Have early access? Log in" : "Already have an account or early access? Log in"}</a>
    </main>
  );
}

export default LaunchCountdown;
