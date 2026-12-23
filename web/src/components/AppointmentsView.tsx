import { useState } from "react";
import type { FormEvent } from "react";
import { supabase } from "../main";
import type { Appointment, AppointmentStatus, Membership, Patient } from "../types";
import { formatDateTime, toLocalDateTimeInput } from "../utils";
import { IconPlus } from "./Icons";

interface Props {
  clinicId: string;
  userId: string;
  writable: boolean;
  appointments: Appointment[];
  patients: Patient[];
  team: Membership[];
  onRefresh: () => Promise<void>;
}

const STATUSES: AppointmentStatus[] = ["SCHEDULED", "CONFIRMED", "COMPLETED", "CANCELLED", "NO_SHOW"];

export default function AppointmentsView({
  clinicId,
  userId,
  writable,
  appointments,
  patients,
  team,
  onRefresh,
}: Props) {
  const [filter, setFilter] = useState<"ALL" | AppointmentStatus>("ALL");
  const [showForm, setShowForm] = useState(false);

  const [patientId, setPatientId] = useState("");
  const [patientName, setPatientName] = useState("");
  const [dentistId, setDentistId] = useState("");
  const [title, setTitle] = useState("");
  const [startsAt, setStartsAt] = useState(toLocalDateTimeInput());
  const [duration, setDuration] = useState(30);
  const [notes, setNotes] = useState("");

  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [isError, setIsError] = useState(false);

  const activeMembers = team.filter(m => m.active && m.user_id);
  const filtered = appointments.filter(a => filter === "ALL" || a.status === filter);

  function selectPatient(id: string) {
    setPatientId(id);
    const match = patients.find(p => p.id === id);
    if (match) setPatientName(match.full_name);
  }

  async function addAppointment(e: FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    setBusy(true);
    setMessage("");
    setIsError(false);

    const { error } = await supabase.from("clinic_appointments").insert({
      clinic_id: clinicId,
      patient_id: patientId || null,
      patient_name: patientName.trim(),
      dentist_id: dentistId || null,
      title: title.trim(),
      starts_at: new Date(startsAt).toISOString(),
      duration_minutes: duration,
      status: "SCHEDULED",
      notes: notes.trim(),
      created_by: userId,
    });

    if (error) {
      setIsError(true);
      setMessage(error.message);
    } else {
      setMessage("Appointment scheduled.");
      setShowForm(false);
      setPatientId("");
      setPatientName("");
      setTitle("");
      setNotes("");
      setStartsAt(toLocalDateTimeInput());
      await onRefresh();
    }
    setBusy(false);
  }

  async function updateStatus(id: string, status: AppointmentStatus) {
    if (!supabase || !writable) return;
    const { error } = await supabase
      .from("clinic_appointments")
      .update({ status })
      .eq("id", id)
      .eq("clinic_id", clinicId);
    if (error) {
      setIsError(true);
      setMessage(error.message);
    } else {
      setIsError(false);
      setMessage(`Status updated to ${status}.`);
      await onRefresh();
    }
  }

  return (
    <div className="view-stack">
      <div className="page-heading">
        <div>
          <p className="eyebrow">SCHEDULE</p>
          <h1>Appointments</h1>
          <p className="muted">Track bookings, confirmations, completions, and follow-ups.</p>
        </div>
        <button className="primary" onClick={() => setShowForm(true)} disabled={!writable}>
          <IconPlus width={15} height={15} /> New appointment
        </button>
      </div>

      {message && <div className={`alert ${isError ? "error" : "success"}`}>{message}</div>}

      <section className="panel">
        <div className="toolbar">
          <div className="chip-row">
            {(["ALL", ...STATUSES] as const).map(item => (
              <button
                key={item}
                className={`chip ${filter === item ? "active" : ""}`}
                onClick={() => setFilter(item)}
              >
                {item}
              </button>
            ))}
          </div>
          <span className="count">{filtered.length} visits</span>
        </div>

        <div className="table-wrap">
          <table className="data-table">
            <thead>
              <tr>
                <th>Date &amp; time</th>
                <th>Patient</th>
                <th>Procedure / Title</th>
                <th>Duration</th>
                <th>Status</th>
                <th>Update</th>
              </tr>
            </thead>
            <tbody>
              {filtered.length === 0 ? (
                <tr>
                  <td colSpan={6} className="empty-cell">No appointments found for this filter.</td>
                </tr>
              ) : filtered.map(item => (
                <tr key={item.id}>
                  <td><strong>{formatDateTime(item.starts_at)}</strong></td>
                  <td>{item.patient_name}</td>
                  <td>
                    <div>{item.title}</div>
                    {item.notes && <small className="cell-sub">{item.notes}</small>}
                  </td>
                  <td>{item.duration_minutes} min</td>
                  <td><span className={`badge badge-${item.status.toLowerCase()}`}>{item.status}</span></td>
                  <td>
                    <select
                      className="inline-select"
                      value={item.status}
                      disabled={!writable}
                      onChange={e => updateStatus(item.id, e.target.value as AppointmentStatus)}
                    >
                      {STATUSES.map(s => <option key={s} value={s}>{s}</option>)}
                    </select>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      {showForm && (
        <div className="modal-backdrop" onClick={() => setShowForm(false)}>
          <div className="modal-card" onClick={e => e.stopPropagation()}>
            <div className="modal-head">
              <h2>Schedule appointment</h2>
              <button className="icon-button" onClick={() => setShowForm(false)} aria-label="Close">×</button>
            </div>
            <form onSubmit={addAppointment} className="form-grid">
              <label>
                Existing patient (optional)
                <select value={patientId} onChange={e => selectPatient(e.target.value)}>
                  <option value="">— Walk-in / Manual name —</option>
                  {patients.map(p => (
                    <option key={p.id} value={p.id}>{p.patient_code} · {p.full_name}</option>
                  ))}
                </select>
              </label>
              <label>Patient name<input value={patientName} onChange={e => setPatientName(e.target.value)} required maxLength={180} /></label>
              <label>Treatment / Title<input value={title} onChange={e => setTitle(e.target.value)} required maxLength={180} placeholder="e.g. Check-up & Cleaning" /></label>
              <label>
                Assigned clinician
                <select value={dentistId} onChange={e => setDentistId(e.target.value)}>
                  <option value="">Unassigned</option>
                  {activeMembers.map(m => (
                    <option key={m.id} value={m.user_id}>{m.full_name} ({m.role})</option>
                  ))}
                </select>
              </label>
              <label>Date &amp; time<input type="datetime-local" value={startsAt} onChange={e => setStartsAt(e.target.value)} required /></label>
              <label>Duration (minutes)<input type="number" min={5} max={480} value={duration} onChange={e => setDuration(Number(e.target.value))} required /></label>
              <label className="span-2">Notes<textarea value={notes} onChange={e => setNotes(e.target.value)} rows={2} /></label>
              <div className="span-2 row-actions right">
                <button type="button" className="outline" onClick={() => setShowForm(false)}>Cancel</button>
                <button className="primary" disabled={busy}>{busy ? "Saving…" : "Save appointment"}</button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
