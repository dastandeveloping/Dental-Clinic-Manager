import { useState } from "react";
import type { FormEvent } from "react";
import { supabase } from "../main";
import type { CurrencyCode, Invoice, InvoiceStatus, Patient } from "../types";
import { formatCurrency, formatDate } from "../utils";
import { IconPlus } from "./Icons";

interface Props {
  clinicId: string;
  userId: string;
  writable: boolean;
  invoices: Invoice[];
  patients: Patient[];
  onRefresh: () => Promise<void>;
}

export default function InvoicesView({
  clinicId,
  userId,
  writable,
  invoices,
  patients,
  onRefresh,
}: Props) {
  const [showForm, setShowForm] = useState(false);
  const [payModal, setPayModal] = useState<Invoice | null>(null);
  const [payAmount, setPayAmount] = useState("");

  const [patientId, setPatientId] = useState("");
  const [patientName, setPatientName] = useState("");
  const [description, setDescription] = useState("");
  const [currency, setCurrency] = useState<CurrencyCode>("USD");
  const [totalAmount, setTotalAmount] = useState("");
  const [paidAmount, setPaidAmount] = useState("0");
  const [notes, setNotes] = useState("");

  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [isError, setIsError] = useState(false);

  const usdCollected = invoices
    .filter(i => i.currency === "USD" && i.status !== "VOID")
    .reduce((s, i) => s + Number(i.paid_amount), 0);
  const iqdCollected = invoices
    .filter(i => i.currency === "IQD" && i.status !== "VOID")
    .reduce((s, i) => s + Number(i.paid_amount), 0);
  const usdBalance = invoices
    .filter(i => i.currency === "USD" && i.status !== "VOID")
    .reduce((s, i) => s + Math.max(0, Number(i.total_amount) - Number(i.paid_amount)), 0);
  const iqdBalance = invoices
    .filter(i => i.currency === "IQD" && i.status !== "VOID")
    .reduce((s, i) => s + Math.max(0, Number(i.total_amount) - Number(i.paid_amount)), 0);

  function computeStatus(total: number, paid: number): InvoiceStatus {
    if (paid <= 0) return "UNPAID";
    if (paid >= total) return "PAID";
    return "PARTIAL";
  }

  function selectPatient(id: string) {
    setPatientId(id);
    const match = patients.find(p => p.id === id);
    if (match) setPatientName(match.full_name);
  }

  async function createInvoice(e: FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    const total = Number(totalAmount);
    const paid = Number(paidAmount || 0);
    if (Number.isNaN(total) || total < 0 || Number.isNaN(paid) || paid < 0 || paid > total) {
      setIsError(true);
      setMessage("Paid amount must be between 0 and the total amount.");
      return;
    }
    setBusy(true);
    setMessage("");
    setIsError(false);

    const { error } = await supabase.from("clinic_invoices").insert({
      clinic_id: clinicId,
      patient_id: patientId || null,
      patient_name: patientName.trim(),
      description: description.trim(),
      currency,
      total_amount: total,
      paid_amount: paid,
      status: computeStatus(total, paid),
      notes: notes.trim(),
      created_by: userId,
    });

    if (error) {
      setIsError(true);
      setMessage(error.message);
    } else {
      setMessage("Invoice created.");
      setShowForm(false);
      setPatientId("");
      setPatientName("");
      setDescription("");
      setTotalAmount("");
      setPaidAmount("0");
      setNotes("");
      await onRefresh();
    }
    setBusy(false);
  }

  async function recordPayment(e: FormEvent) {
    e.preventDefault();
    if (!supabase || !payModal) return;
    const add = Number(payAmount);
    const nextPaid = Number(payModal.paid_amount) + add;
    if (Number.isNaN(add) || add <= 0 || nextPaid > Number(payModal.total_amount)) {
      setIsError(true);
      setMessage("Enter a valid payment up to the remaining balance.");
      return;
    }
    setBusy(true);
    setMessage("");
    setIsError(false);

    const { error } = await supabase
      .from("clinic_invoices")
      .update({
        paid_amount: nextPaid,
        status: computeStatus(Number(payModal.total_amount), nextPaid),
      })
      .eq("id", payModal.id)
      .eq("clinic_id", clinicId);

    if (error) {
      setIsError(true);
      setMessage(error.message);
    } else {
      setMessage("Payment recorded.");
      setPayModal(null);
      setPayAmount("");
      await onRefresh();
    }
    setBusy(false);
  }

  return (
    <div className="view-stack">
      <div className="page-heading">
        <div>
          <p className="eyebrow">FINANCE</p>
          <h1>Invoices &amp; payments</h1>
          <p className="muted">Supports both USD and IQD billing with installment tracking.</p>
        </div>
        <button className="primary" onClick={() => setShowForm(true)} disabled={!writable}>
          <IconPlus width={15} height={15} /> New invoice
        </button>
      </div>

      {message && <div className={`alert ${isError ? "error" : "success"}`}>{message}</div>}

      <div className="kpi-grid">
        <article className="kpi-card">
          <span className="kpi-label">Collected (USD)</span>
          <strong className="kpi-value">{formatCurrency(usdCollected, "USD")}</strong>
          <small className="kpi-meta">Paid installments</small>
        </article>
        <article className="kpi-card">
          <span className="kpi-label">Balance Due (USD)</span>
          <strong className="kpi-value">{formatCurrency(usdBalance, "USD")}</strong>
          <small className="kpi-meta">Open invoices</small>
        </article>
        <article className="kpi-card">
          <span className="kpi-label">Collected (IQD)</span>
          <strong className="kpi-value">{formatCurrency(iqdCollected, "IQD")}</strong>
          <small className="kpi-meta">Iraqi Dinar receipts</small>
        </article>
        <article className="kpi-card">
          <span className="kpi-label">Balance Due (IQD)</span>
          <strong className="kpi-value">{formatCurrency(iqdBalance, "IQD")}</strong>
          <small className="kpi-meta">Open IQD invoices</small>
        </article>
      </div>

      <section className="panel">
        <div className="table-wrap">
          <table className="data-table">
            <thead>
              <tr>
                <th>Date</th>
                <th>Patient</th>
                <th>Description</th>
                <th>Total</th>
                <th>Paid</th>
                <th>Balance</th>
                <th>Status</th>
                <th>Action</th>
              </tr>
            </thead>
            <tbody>
              {invoices.length === 0 ? (
                <tr>
                  <td colSpan={8} className="empty-cell">No invoices recorded yet.</td>
                </tr>
              ) : invoices.map(inv => {
                const balance = Math.max(0, Number(inv.total_amount) - Number(inv.paid_amount));
                return (
                  <tr key={inv.id}>
                    <td>{formatDate(inv.issued_at)}</td>
                    <td><strong>{inv.patient_name}</strong></td>
                    <td>{inv.description}</td>
                    <td>{formatCurrency(Number(inv.total_amount), inv.currency)}</td>
                    <td>{formatCurrency(Number(inv.paid_amount), inv.currency)}</td>
                    <td>{formatCurrency(balance, inv.currency)}</td>
                    <td><span className={`badge badge-${inv.status.toLowerCase()}`}>{inv.status}</span></td>
                    <td>
                      {balance > 0 && inv.status !== "VOID" ? (
                        <button
                          className="outline sm"
                          disabled={!writable}
                          onClick={() => {
                            setPayModal(inv);
                            setPayAmount(String(balance));
                          }}
                        >
                          Record payment
                        </button>
                      ) : (
                        <span className="muted small">Settled</span>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      </section>

      {showForm && (
        <div className="modal-backdrop" onClick={() => setShowForm(false)}>
          <div className="modal-card" onClick={e => e.stopPropagation()}>
            <div className="modal-head">
              <h2>New invoice</h2>
              <button className="icon-button" onClick={() => setShowForm(false)} aria-label="Close">×</button>
            </div>
            <form onSubmit={createInvoice} className="form-grid">
              <label>
                Patient record (optional)
                <select value={patientId} onChange={e => selectPatient(e.target.value)}>
                  <option value="">— Manual patient name —</option>
                  {patients.map(p => <option key={p.id} value={p.id}>{p.patient_code} · {p.full_name}</option>)}
                </select>
              </label>
              <label>Patient name<input value={patientName} onChange={e => setPatientName(e.target.value)} required /></label>
              <label className="span-2">Treatment / Description<input value={description} onChange={e => setDescription(e.target.value)} required placeholder="e.g. Root canal + Zirconia crown" /></label>
              <label>
                Currency
                <select value={currency} onChange={e => setCurrency(e.target.value as CurrencyCode)}>
                  <option value="USD">USD ($)</option>
                  <option value="IQD">IQD (Iraqi Dinar)</option>
                </select>
              </label>
              <label>Total amount<input type="number" step="0.01" min="0" value={totalAmount} onChange={e => setTotalAmount(e.target.value)} required /></label>
              <label>Initial payment<input type="number" step="0.01" min="0" value={paidAmount} onChange={e => setPaidAmount(e.target.value)} /></label>
              <label>Notes<input value={notes} onChange={e => setNotes(e.target.value)} placeholder="Optional" /></label>
              <div className="span-2 row-actions right">
                <button type="button" className="outline" onClick={() => setShowForm(false)}>Cancel</button>
                <button className="primary" disabled={busy}>{busy ? "Saving…" : "Create invoice"}</button>
              </div>
            </form>
          </div>
        </div>
      )}

      {payModal && (
        <div className="modal-backdrop" onClick={() => setPayModal(null)}>
          <div className="modal-card narrow" onClick={e => e.stopPropagation()}>
            <div className="modal-head">
              <h2>Record payment</h2>
              <button className="icon-button" onClick={() => setPayModal(null)} aria-label="Close">×</button>
            </div>
            <p className="muted">
              {payModal.patient_name} · Remaining:{" "}
              <strong>{formatCurrency(Math.max(0, Number(payModal.total_amount) - Number(payModal.paid_amount)), payModal.currency)}</strong>
            </p>
            <form onSubmit={recordPayment} className="stack-form">
              <label>
                Payment amount ({payModal.currency})
                <input type="number" step="0.01" min="0.01" value={payAmount} onChange={e => setPayAmount(e.target.value)} required />
              </label>
              <div className="row-actions right">
                <button type="button" className="outline" onClick={() => setPayModal(null)}>Cancel</button>
                <button className="primary" disabled={busy}>{busy ? "Saving…" : "Confirm payment"}</button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
