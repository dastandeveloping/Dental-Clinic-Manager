import { useState } from "react";
import type { FormEvent } from "react";
import { supabase } from "../main";
import { IconBrand } from "./Icons";

interface Props {
  token: string;
  onDone: () => void;
}

export default function RedeemInviteView({ token, onDone }: Props) {
  const [fullName, setFullName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [phone, setPhone] = useState("");
  const [specialty, setSpecialty] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [done, setDone] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    setBusy(true);
    setError("");
    const { data, error: invokeError } = await supabase.functions.invoke("redeem-invitation", {
      body: {
        token,
        full_name: fullName.trim(),
        email: email.trim(),
        password,
        phone: phone.trim(),
        specialty: specialty.trim(),
      },
    });
    if (invokeError || data?.error) {
      setError(data?.error ?? invokeError?.message ?? "Could not redeem invitation");
    } else {
      setDone(true);
    }
    setBusy(false);
  }

  return (
    <main className="setup-wrap">
      <div className="setup-card">
        <div className="brand">
          <span className="brand-mark"><IconBrand /></span>
          DentalClinics
        </div>
        {done ? (
          <>
            <h1>Request submitted</h1>
            <p className="muted">
              Your Dentist account request has been sent to the clinic Manager for approval.
              You will be able to sign in on web and Android as soon as it is approved.
            </p>
            <button className="primary" onClick={onDone}>Go to sign in</button>
          </>
        ) : (
          <form onSubmit={submit} className="stack-form">
            <h1>Join a clinic</h1>
            <p className="muted">
              Submit your details to request Dentist access. For security, your clinic Manager approves every new account.
            </p>
            <label>Full name<input value={fullName} onChange={e => setFullName(e.target.value)} required maxLength={160} /></label>
            <label>Email<input type="email" value={email} onChange={e => setEmail(e.target.value)} required /></label>
            <label>Password (min 8 chars)<input type="password" value={password} onChange={e => setPassword(e.target.value)} required minLength={8} /></label>
            <label>Phone<input value={phone} onChange={e => setPhone(e.target.value)} maxLength={40} placeholder="Optional" /></label>
            <label>Specialty<input value={specialty} onChange={e => setSpecialty(e.target.value)} maxLength={120} placeholder="e.g. General Dentistry" /></label>
            {error && <div className="alert error">{error}</div>}
            <div className="row-actions">
              <button type="button" className="outline" onClick={onDone}>Cancel</button>
              <button className="primary" disabled={busy}>{busy ? "Submitting…" : "Submit join request"}</button>
            </div>
          </form>
        )}
      </div>
    </main>
  );
}
