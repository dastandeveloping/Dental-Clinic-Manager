import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import type { Session } from "@supabase/supabase-js";
import { supabase } from "./main";

type Clinic = { id: string; name: string; created_at: string };
type Membership = { id: string; clinic_id: string; role: "MANAGER" | "DENTIST"; full_name: string; active: boolean };

export default function App() {
  const [session, setSession] = useState<Session | null>(null);
  const [owner, setOwner] = useState(false);
  const [clinics, setClinics] = useState<Clinic[]>([]);
  const [memberships, setMemberships] = useState<Membership[]>([]);
  const [activeClinic, setActiveClinic] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    if (!supabase) { setLoading(false); return; }
    supabase.auth.getSession().then(({ data }) => setSession(data.session));
    const { data: listener } = supabase.auth.onAuthStateChange((_event, next) => setSession(next));
    return () => listener.subscription.unsubscribe();
  }, []);

  useEffect(() => {
    let alive = true;
    async function loadAccess() {
      if (!supabase || !session) { setOwner(false); setClinics([]); setMemberships([]); setLoading(false); return; }
      setLoading(true); setError("");
      const [{ data: ownerRow, error: ownerError }, { data: clinicRows, error: clinicError }, { data: memberRows, error: memberError }] = await Promise.all([
        supabase.from("app_owners").select("user_id").eq("user_id", session.user.id).maybeSingle(),
        supabase.from("clinics").select("id,name,created_at").order("created_at", { ascending: true }),
        supabase.from("clinic_memberships").select("id,clinic_id,role,full_name,active").eq("user_id", session.user.id).eq("active", true)
      ]);
      if (!alive) return;
      if (ownerError || clinicError || memberError) setError([ownerError?.message, clinicError?.message, memberError?.message].filter(Boolean).join(" · "));
      const isOwner = !!ownerRow;
      setOwner(isOwner);
      setClinics(isOwner ? (clinicRows ?? []) : []);
      setMemberships(memberRows ?? []);
      const allowed = isOwner ? (clinicRows ?? []) : (clinicRows ?? []).filter(c => (memberRows ?? []).some(m => m.clinic_id === c.id));
      setActiveClinic(current => allowed.some(c => c.id === current) ? current : (allowed[0]?.id ?? ""));
      setLoading(false);
    }
    loadAccess();
    return () => { alive = false; };
  }, [session]);

  async function signIn(e: FormEvent) {
    e.preventDefault(); if (!supabase) return;
    setBusy(true); setError("");
    const { error } = await supabase.auth.signInWithPassword({ email: email.trim(), password });
    if (error) setError(error.message);
    setBusy(false);
  }
  async function signOut() { await supabase?.auth.signOut(); setSession(null); }

  if (!supabase) return <SetupRequired />;
  if (!session) return <main className="auth-layout"><section className="auth-art"><div className="brand"><span className="brand-mark">✦</span> DentalClinics</div><div className="hero-copy"><p className="eyebrow">PRACTICE MANAGEMENT, CONNECTED</p><h1>Your clinic.<br/>In perfect sync.</h1><p>One workspace for patients, appointments, treatment and clinic operations.</p></div><div className="art-foot">Secure access · Multi-clinic workspace</div></section><section className="auth-panel"><form className="login-card" onSubmit={signIn}><div className="mobile-brand">✦ DentalClinics</div><p className="eyebrow">WELCOME BACK</p><h2>Sign in to your workspace</h2><p className="muted">Use your clinic account credentials to continue.</p><label>Email address<input type="email" autoComplete="username" value={email} onChange={e=>setEmail(e.target.value)} placeholder="name@clinic.com" required/></label><label>Password<input type="password" autoComplete="current-password" value={password} onChange={e=>setPassword(e.target.value)} placeholder="Enter your password" required/></label>{error && <div className="alert">{error}</div>}<button className="primary wide" disabled={busy}>{busy ? "Signing in…" : "Sign in"} <span>→</span></button><p className="fine">Access is restricted to authorized clinic members.</p></form></section></main>;

  const current = clinics.find(c => c.id === activeClinic);
  const role = owner ? "OWNER" : memberships.find(m => m.clinic_id === activeClinic)?.role ?? "MEMBER";
  return <div className="app-shell"><aside className="sidebar"><div className="brand"><span className="brand-mark">✦</span> DentalClinics</div><div className="clinic-switch"><span className="switch-label">WORKSPACE</span><select value={activeClinic} onChange={e=>setActiveClinic(e.target.value)} aria-label="Select clinic"><option value="">Select clinic</option>{clinics.map(c=><option key={c.id} value={c.id}>{c.name}</option>)}</select></div><nav><span className="nav-label">OVERVIEW</span><a className="active" href="#overview">▦ <span>Overview</span></a><a href="#patients">♙ <span>Patients</span></a><a href="#appointments">▣ <span>Appointments</span></a><a href="#treatments">✚ <span>Treatments</span></a><a href="#invoices">▤ <span>Invoices & payments</span></a><a href="#reports">⌁ <span>Reports</span></a><span className="nav-label second">MANAGEMENT</span><a href="#team">♧ <span>Team & access</span></a><a href="#settings">⚙ <span>Settings</span></a></nav><div className="side-user"><div className="avatar">{(session.user.email?.[0] ?? "U").toUpperCase()}</div><div className="user-meta"><strong>{session.user.email}</strong><small>{role} ACCESS</small></div><button className="icon-button" onClick={signOut} title="Sign out">↪</button></div></aside><main className="main-area"><header className="topbar"><div><span className="crumb">Workspace</span><span className="crumb-sep">/</span><strong>{current?.name ?? "No clinic selected"}</strong></div><div className="top-actions"><span className="secure"><i/> Secure session</span><button className="outline" onClick={signOut}>Sign out</button></div></header><div className="content"><div className="page-heading"><div><p className="eyebrow">CLINIC OVERVIEW</p><h1>{current?.name ?? "Welcome to DentalClinics"}</h1><p className="muted">Your clinic workspace at a glance.</p></div>{owner && <span className="role-chip">Application owner</span>}</div>{error && <div className="alert">{error}</div>}{loading ? <section className="empty-state"><h2>Loading clinic access…</h2><p className="muted">Checking your authorized workspaces.</p></section> : !activeClinic ? <section className="empty-state"><div className="empty-icon">⌂</div><h2>No clinic workspace yet</h2><p>Your account is authenticated, but no clinic is currently available to this account.</p><p className="muted">Clinic creation and assignment will be enabled after the multi-clinic workflow is connected.</p></section> : <><div className="notice"><span>ⓘ</span><div><strong>Cloud workspace foundation</strong><p>Authentication, clinic access checks and workspace selection are connected. Patient and clinical records are not yet synced to the cloud, so this dashboard does not display invented statistics.</p></div></div><div className="section-title"><div><h2>Workspace modules</h2><p className="muted">Feature areas planned for the shared web and Android platform.</p></div><span className="count">{clinics.length} {clinics.length === 1 ? "clinic" : "clinics"} available</span></div><div className="module-grid">{[["♙","Patients","Patient records and profiles"],["▣","Appointments","Daily, weekly and calendar views"],["✚","Treatments","Treatment plans and odontograms"],["▤","Invoices & payments","Installments, balances and receipts"],["⌁","Reports","Clinic performance and finance"],["♧","Team & access","Managers, dentists and permissions"]].map(([icon,title,desc])=><article className="module-card" key={title}><div className="module-icon">{icon}</div><h3>{title}</h3><p>{desc}</p><span className="coming">Cloud integration in progress</span></article>)}</div></>}</div></main></div>;
}

function SetupRequired() { return <main className="setup"><div className="brand"><span className="brand-mark">✦</span> DentalClinics</div><h1>Connect your Supabase project</h1><p>Add the web environment variables to enable secure sign-in.</p><code>VITE_SUPABASE_URL</code><code>VITE_SUPABASE_PUBLISHABLE_KEY</code><p className="muted">Use the publishable key only. Never put a service-role key in the browser.</p></main>;}