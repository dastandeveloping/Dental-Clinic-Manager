import { useState } from "react";
import type { FormEvent } from "react";
import { supabase } from "../main";
import type { BillingCycle, Clinic, ClinicSubscription, PlanCode, SubscriptionStatus } from "../types";
import { daysUntil, formatCurrency, formatDate } from "../utils";

interface Props {
  clinics: Clinic[];
  activeClinicId: string;
  activeSubscription: ClinicSubscription | null;
  allSubscriptions: ClinicSubscription[];
  activeDentistsCount: number;
  activePatientsCount: number;
  isOwner: boolean;
  onRefresh: () => Promise<void>;
  onClinicCreated: (clinicId: string) => Promise<void>;
}

const PLAN_PRESETS: Array<{
  code: PlanCode;
  name: string;
  price: number;
  maxDentists: number;
  maxPatients: number;
  desc: string;
}> = [
  { code: "TRIAL", name: "Free Trial", price: 0, maxDentists: 3, maxPatients: 500, desc: "14-day full evaluation" },
  { code: "STARTER", name: "Starter", price: 29, maxDentists: 3, maxPatients: 1500, desc: "Solo & small dental clinics" },
  { code: "PRO", name: "Pro", price: 69, maxDentists: 10, maxPatients: 10000, desc: "Growing multi-dentist practices" },
  { code: "ENTERPRISE", name: "Enterprise", price: 149, maxDentists: 50, maxPatients: 100000, desc: "Large centers & clinic chains" },
];

export default function BillingView({
  clinics,
  activeClinicId,
  activeSubscription,
  allSubscriptions,
  activeDentistsCount,
  activePatientsCount,
  isOwner,
  onRefresh,
  onClinicCreated,
}: Props) {
  // Owner create-clinic form
  const [clinicName, setClinicName] = useState("");
  const [managerName, setManagerName] = useState("");
  const [managerEmail, setManagerEmail] = useState("");
  const [managerPhone, setManagerPhone] = useState("");
  const [managerSpecialty, setManagerSpecialty] = useState("");
  const [newPlan, setNewPlan] = useState<PlanCode>("TRIAL");
  const [trialDays, setTrialDays] = useState(14);
  const [creating, setCreating] = useState(false);

  // Owner subscription editor
  const [editClinic, setEditClinic] = useState<Clinic | null>(null);
  const [editPlan, setEditPlan] = useState<PlanCode>("STARTER");
  const [editStatus, setEditStatus] = useState<SubscriptionStatus>("ACTIVE");
  const [editCycle, setEditCycle] = useState<BillingCycle>("MONTHLY");
  const [editPrice, setEditPrice] = useState("29");
  const [editDentists, setEditDentists] = useState("3");
  const [editPatients, setEditPatients] = useState("1500");
  const [editExpiry, setEditExpiry] = useState("");
  const [editRef, setEditRef] = useState("");
  const [editNotes, setEditNotes] = useState("");
  const [savingSub, setSavingSub] = useState(false);

  const [message, setMessage] = useState("");
  const [isError, setIsError] = useState(false);

  const subByClinic = new Map(allSubscriptions.map(s => [s.clinic_id, s]));
  const totalMrr = allSubscriptions
    .filter(s => s.status === "ACTIVE")
    .reduce((sum, s) => sum + Number(s.monthly_price_usd), 0);

  async function createClinic(e: FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    setCreating(true);
    setMessage("");
    setIsError(false);

    const { data, error } = await supabase.functions.invoke("create-clinic", {
      body: {
        clinic_name: clinicName.trim(),
        manager_full_name: managerName.trim(),
        manager_email: managerEmail.trim(),
        manager_phone: managerPhone.trim(),
        manager_specialty: managerSpecialty.trim(),
        plan_code: newPlan,
        trial_days: trialDays,
      },
    });
    if (error || data?.error) {
      setIsError(true);
      setMessage(data?.error ?? error?.message ?? "Clinic creation failed");
    } else {
      setMessage(`Clinic "${clinicName.trim()}" created and Manager invitation sent.`);
      setClinicName("");
      setManagerName("");
      setManagerEmail("");
      setManagerPhone("");
      setManagerSpecialty("");
      await onClinicCreated(data.clinic.id);
    }
    setCreating(false);
  }

  function openEditor(clinic: Clinic) {
    const existing = subByClinic.get(clinic.id);
    setEditClinic(clinic);
    setEditPlan(existing?.plan_code ?? "TRIAL");
    setEditStatus(existing?.status ?? "TRIALING");
    setEditCycle(existing?.billing_cycle ?? "MONTHLY");
    setEditPrice(String(existing?.monthly_price_usd ?? 0));
    setEditDentists(String(existing?.max_dentists ?? 3));
    setEditPatients(String(existing?.max_patients ?? 500));
    const dateVal = existing?.status === "TRIALING" ? existing.trial_ends_at : existing?.current_period_end;
    setEditExpiry(dateVal ? dateVal.slice(0, 10) : new Date(Date.now() + 30 * 86400000).toISOString().slice(0, 10));
    setEditRef(existing?.payment_reference ?? "");
    setEditNotes(existing?.notes ?? "");
  }

  function applyPreset(code: PlanCode) {
    const preset = PLAN_PRESETS.find(p => p.code === code);
    if (!preset) return;
    setEditPlan(code);
    setEditPrice(String(preset.price));
    setEditDentists(String(preset.maxDentists));
    setEditPatients(String(preset.maxPatients));
    setEditStatus(code === "TRIAL" ? "TRIALING" : "ACTIVE");
  }

  async function saveSubscription(e: FormEvent) {
    e.preventDefault();
    if (!supabase || !editClinic) return;
    setSavingSub(true);
    setMessage("");
    setIsError(false);

    const endIso = editExpiry ? new Date(`${editExpiry}T23:59:59Z`).toISOString() : null;
    const { error } = await supabase.rpc("owner_update_clinic_subscription", {
      p_clinic_id: editClinic.id,
      p_plan_code: editPlan,
      p_status: editStatus,
      p_billing_cycle: editCycle,
      p_monthly_price_usd: Number(editPrice || 0),
      p_max_dentists: Number(editDentists || 1),
      p_max_patients: Number(editPatients || 1),
      p_trial_ends_at: editStatus === "TRIALING" ? endIso : null,
      p_current_period_end: editStatus !== "TRIALING" ? endIso : null,
      p_payment_reference: editRef.trim(),
      p_notes: editNotes.trim(),
    });
    if (error) {
      setIsError(true);
      setMessage(error.message);
    } else {
      setMessage(`Subscription updated for ${editClinic.name}.`);
      setEditClinic(null);
      await onRefresh();
    }
    setSavingSub(false);
  }

  const endDate = activeSubscription?.status === "TRIALING"
    ? activeSubscription.trial_ends_at
    : activeSubscription?.current_period_end;
  const remaining = daysUntil(endDate);

  return (
    <div className="view-stack">
      <div className="page-heading">
        <div>
          <p className="eyebrow">SUBSCRIPTION &amp; REVENUE</p>
          <h1>{isOwner ? "Commercial Console & Billing" : "Clinic Plan & Usage"}</h1>
          <p className="muted">
            {isOwner
              ? "Manage clinic trials, paid plans, seat limits, and manual payment activations (cash, ZainCash, QiCard, bank transfer)."
              : "Track your active DentalClinics subscription, seat usage, and renewal status."}
          </p>
        </div>
        {isOwner && (
          <div className="mrr-pill">
            <span>Est. Monthly Revenue</span>
            <strong>{formatCurrency(totalMrr, "USD")}</strong>
          </div>
        )}
      </div>

      {message && <div className={`alert ${isError ? "error" : "success"}`}>{message}</div>}

      {activeClinicId && (
        <section className="panel">
          <div className="panel-head">
            <div>
              <h2>Current workspace plan</h2>
              <p className="muted">Data is never deleted when a trial or paid period ends.</p>
            </div>
            <span className={`badge badge-${(activeSubscription?.status ?? "trialing").toLowerCase()}`}>
              {activeSubscription?.status ?? "TRIALING"}
            </span>
          </div>
          <div className="kpi-grid">
            <article className="kpi-card">
              <span className="kpi-label">Plan</span>
              <strong className="kpi-value">{activeSubscription?.plan_code ?? "TRIAL"}</strong>
              <small className="kpi-meta">{formatCurrency(Number(activeSubscription?.monthly_price_usd ?? 0), "USD")} / month</small>
            </article>
            <article className="kpi-card">
              <span className="kpi-label">Dentist Seats</span>
              <strong className="kpi-value">{activeDentistsCount} / {activeSubscription?.max_dentists ?? 3}</strong>
              <small className="kpi-meta">Active dentist accounts</small>
            </article>
            <article className="kpi-card">
              <span className="kpi-label">Patient Capacity</span>
              <strong className="kpi-value">{activePatientsCount} / {(activeSubscription?.max_patients ?? 500).toLocaleString()}</strong>
              <small className="kpi-meta">Active patient records</small>
            </article>
            <article className="kpi-card">
              <span className="kpi-label">Renewal / Trial End</span>
              <strong className="kpi-value sm-text">{formatDate(endDate)}</strong>
              <small className="kpi-meta">{remaining !== null ? (remaining >= 0 ? `${remaining} days left` : `${Math.abs(remaining)} days past`) : "No expiry set"}</small>
            </article>
          </div>
        </section>
      )}

      <div className="plan-grid">
        {PLAN_PRESETS.filter(p => p.code !== "TRIAL").map(plan => (
          <article className={`plan-card ${activeSubscription?.plan_code === plan.code ? "current" : ""}`} key={plan.code}>
            <div className="plan-name">{plan.name}</div>
            <div className="plan-price">{formatCurrency(plan.price, "USD")}<span>/month</span></div>
            <p className="muted">{plan.desc}</p>
            <ul>
              <li>Up to {plan.maxDentists} dentist seats</li>
              <li>Up to {plan.maxPatients.toLocaleString()} patients</li>
              <li>Android APK + Web Portal sync</li>
              <li>USD &amp; IQD invoicing + CSV export</li>
            </ul>
            {activeSubscription?.plan_code === plan.code && (
              <span className="badge badge-paid">Current plan</span>
            )}
          </article>
        ))}
      </div>

      {isOwner && (
        <>
          <section className="panel">
            <div className="panel-head">
              <div>
                <h2>All clinic subscriptions ({clinics.length})</h2>
                <p className="muted">Activate paid clinics directly after verifying payment.</p>
              </div>
            </div>
            <div className="table-wrap">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Clinic</th>
                    <th>Plan</th>
                    <th>Status</th>
                    <th>Price/mo</th>
                    <th>Limits</th>
                    <th>Expiry</th>
                    <th>Payment ref</th>
                    <th>Manage</th>
                  </tr>
                </thead>
                <tbody>
                  {clinics.length === 0 ? (
                    <tr><td colSpan={8} className="empty-cell">No clinics created yet.</td></tr>
                  ) : clinics.map(clinic => {
                    const sub = subByClinic.get(clinic.id);
                    const refDate = sub?.status === "TRIALING" ? sub.trial_ends_at : sub?.current_period_end;
                    return (
                      <tr key={clinic.id}>
                        <td><strong>{clinic.name}</strong></td>
                        <td>{sub?.plan_code ?? "TRIAL"}</td>
                        <td><span className={`badge badge-${(sub?.status ?? "trialing").toLowerCase()}`}>{sub?.status ?? "TRIALING"}</span></td>
                        <td>{formatCurrency(Number(sub?.monthly_price_usd ?? 0), "USD")}</td>
                        <td>{sub?.max_dentists ?? 3} dentists · {(sub?.max_patients ?? 500).toLocaleString()} pts</td>
                        <td>{formatDate(refDate)}</td>
                        <td>{sub?.payment_reference || "—"}</td>
                        <td><button className="outline sm" onClick={() => openEditor(clinic)}>Edit plan</button></td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </section>

          <section className="panel">
            <div className="panel-head">
              <div>
                <h2>Create a new clinic</h2>
                <p className="muted">Onboards a tenant clinic, sets its trial or paid plan, and emails the Manager invitation.</p>
              </div>
            </div>
            <form onSubmit={createClinic} className="form-grid">
              <label>Clinic name<input value={clinicName} onChange={e => setClinicName(e.target.value)} required maxLength={160} /></label>
              <label>Manager full name<input value={managerName} onChange={e => setManagerName(e.target.value)} required maxLength={160} /></label>
              <label>Manager email<input type="email" value={managerEmail} onChange={e => setManagerEmail(e.target.value)} required /></label>
              <label>Manager phone<input value={managerPhone} onChange={e => setManagerPhone(e.target.value)} maxLength={40} placeholder="Optional" /></label>
              <label>Specialty<input value={managerSpecialty} onChange={e => setManagerSpecialty(e.target.value)} maxLength={120} placeholder="Optional" /></label>
              <label>
                Starting plan
                <select value={newPlan} onChange={e => setNewPlan(e.target.value as PlanCode)}>
                  {PLAN_PRESETS.map(p => <option key={p.code} value={p.code}>{p.name} ({formatCurrency(p.price)}/mo)</option>)}
                </select>
              </label>
              {newPlan === "TRIAL" && (
                <label>Trial duration (days)<input type="number" min={1} max={365} value={trialDays} onChange={e => setTrialDays(Number(e.target.value))} /></label>
              )}
              <div className="span-2">
                <button className="primary" disabled={creating}>{creating ? "Creating…" : "Create clinic & invite Manager"}</button>
              </div>
            </form>
          </section>
        </>
      )}

      {editClinic && (
        <div className="modal-backdrop" onClick={() => setEditClinic(null)}>
          <div className="modal-card" onClick={e => e.stopPropagation()}>
            <div className="modal-head">
              <h2>Manage subscription — {editClinic.name}</h2>
              <button className="icon-button" onClick={() => setEditClinic(null)} aria-label="Close">×</button>
            </div>
            <div className="chip-row spaced-bottom">
              {PLAN_PRESETS.map(p => (
                <button type="button" key={p.code} className={`chip ${editPlan === p.code ? "active" : ""}`} onClick={() => applyPreset(p.code)}>
                  {p.name}
                </button>
              ))}
            </div>
            <form onSubmit={saveSubscription} className="form-grid">
              <label>
                Status
                <select value={editStatus} onChange={e => setEditStatus(e.target.value as SubscriptionStatus)}>
                  <option value="TRIALING">TRIALING</option>
                  <option value="ACTIVE">ACTIVE</option>
                  <option value="PAST_DUE">PAST_DUE (grace period)</option>
                  <option value="READ_ONLY">READ_ONLY (expired, export allowed)</option>
                  <option value="SUSPENDED">SUSPENDED</option>
                </select>
              </label>
              <label>
                Billing cycle
                <select value={editCycle} onChange={e => setEditCycle(e.target.value as BillingCycle)}>
                  <option value="MONTHLY">MONTHLY</option>
                  <option value="ANNUAL">ANNUAL</option>
                  <option value="CUSTOM">CUSTOM</option>
                </select>
              </label>
              <label>Monthly price (USD)<input type="number" min="0" step="0.01" value={editPrice} onChange={e => setEditPrice(e.target.value)} /></label>
              <label>Expiry / Renewal date<input type="date" value={editExpiry} onChange={e => setEditExpiry(e.target.value)} /></label>
              <label>Max Dentists<input type="number" min="1" max="500" value={editDentists} onChange={e => setEditDentists(e.target.value)} /></label>
              <label>Max Patients<input type="number" min="1" max="1000000" value={editPatients} onChange={e => setEditPatients(e.target.value)} /></label>
              <label className="span-2">Payment reference (ZainCash / QiCard / Cash receipt)<input value={editRef} onChange={e => setEditRef(e.target.value)} placeholder="e.g. ZC-2026-1042" /></label>
              <label className="span-2">Notes<textarea value={editNotes} onChange={e => setEditNotes(e.target.value)} rows={2} /></label>
              <div className="span-2 row-actions right">
                <button type="button" className="outline" onClick={() => setEditClinic(null)}>Cancel</button>
                <button className="primary" disabled={savingSub}>{savingSub ? "Saving…" : "Save subscription"}</button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
