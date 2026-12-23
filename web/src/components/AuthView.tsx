import { useState } from "react";
import type { FormEvent } from "react";
import { supabase } from "../main";
import { IconBrand } from "./Icons";

export default function AuthView() {
  const [mode, setMode] = useState<"signin" | "forgot">("signin");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [info, setInfo] = useState("");

  async function handleSignIn(e: FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    setBusy(true);
    setError("");
    setInfo("");
    const { error: signInError } = await supabase.auth.signInWithPassword({
      email: email.trim(),
      password,
    });
    if (signInError) setError(signInError.message);
    setBusy(false);
  }

  async function handleForgot(e: FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    setBusy(true);
    setError("");
    setInfo("");
    const { error: resetError } = await supabase.auth.resetPasswordForEmail(email.trim(), {
      redirectTo: window.location.origin + window.location.pathname,
    });
    if (resetError) setError(resetError.message);
    else setInfo("If an account exists for that email, a password reset link has been sent.");
    setBusy(false);
  }

  return (
    <main className="auth-layout">
      <section className="auth-art">
        <div className="brand">
          <span className="brand-mark"><IconBrand /></span>
          DentalClinics
        </div>
        <div className="hero-copy">
          <p className="eyebrow">MULTI-CLINIC DENTAL PLATFORM</p>
          <h1>Your clinic.<br />Online &amp; offline.</h1>
          <p>
            One secure workspace shared between your Android app and web browser —
            patients, appointments, billing in USD/IQD, and team permissions.
          </p>
          <div className="hero-highlights">
            <div><strong>Tenant-isolated</strong><span>Row-level security per clinic</span></div>
            <div><strong>Offline-ready</strong><span>Encrypted Android session store</span></div>
            <div><strong>Commercial SaaS</strong><span>Plans, trials &amp; seat limits</span></div>
          </div>
        </div>
        <div className="art-foot">DentalClinics Cloud · Secured by Supabase Auth &amp; PostgreSQL RLS</div>
      </section>

      <section className="auth-panel">
        <form className="login-card" onSubmit={mode === "signin" ? handleSignIn : handleForgot}>
          <div className="mobile-brand">
            <span className="brand-mark"><IconBrand /></span>
            DentalClinics
          </div>
          <p className="eyebrow">{mode === "signin" ? "WELCOME BACK" : "ACCOUNT RECOVERY"}</p>
          <h2>{mode === "signin" ? "Sign in to your workspace" : "Reset your password"}</h2>
          <p className="muted">
            {mode === "signin"
              ? "Use your Owner, Manager, or Dentist account credentials."
              : "Enter your account email and we will send you a reset link."}
          </p>

          <label>
            Email address
            <input
              type="email"
              autoComplete="username"
              value={email}
              onChange={e => setEmail(e.target.value)}
              placeholder="name@clinic.com"
              required
            />
          </label>

          {mode === "signin" && (
            <label>
              Password
              <div className="password-field">
                <input
                  type={showPassword ? "text" : "password"}
                  autoComplete="current-password"
                  value={password}
                  onChange={e => setPassword(e.target.value)}
                  placeholder="Enter your password"
                  required
                />
                <button
                  type="button"
                  className="ghost-toggle"
                  onClick={() => setShowPassword(v => !v)}
                >
                  {showPassword ? "Hide" : "Show"}
                </button>
              </div>
            </label>
          )}

          {error && <div className="alert error">{error}</div>}
          {info && <div className="alert success">{info}</div>}

          <button className="primary wide" disabled={busy}>
            <span>
              {busy
                ? (mode === "signin" ? "Signing in…" : "Sending…")
                : (mode === "signin" ? "Sign in" : "Send reset link")}
            </span>
            <span aria-hidden="true">→</span>
          </button>

          <div className="auth-switch">
            <button
              type="button"
              className="link-button"
              onClick={() => {
                setMode(mode === "signin" ? "forgot" : "signin");
                setError("");
                setInfo("");
              }}
            >
              {mode === "signin" ? "Forgot password?" : "Back to sign in"}
            </button>
          </div>
          <p className="fine">
            Access is restricted to authorized clinic members. Ask your clinic Manager for an invitation link.
          </p>
        </form>
      </section>
    </main>
  );
}
