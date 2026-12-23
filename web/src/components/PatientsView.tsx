import { useState } from "react";
import type { FormEvent } from "react";
import { supabase } from "../main";
import type { Membership, Patient, UserRole } from "../types";
import { exportPatientsCsv, formatDate, toDateInput } from "../utils";
import { IconDownload, IconPlus, IconSearch } from "./Icons";

interface Props {
  clinicId: string;
  clinicName: string;
  userId: string;
  role: UserRole;
  writable: boolean;
  patients: Patient[];
  team: Membership[];
  onRefresh: () => Promise<void>;
}

export default function PatientsView({
  clinicId,
  clinicName,
  userId,
  role,
  writable,
  patients,
  team,
  onRefresh,
}: Props) {
  const [query, setQuery] = useState("");
  const [showForm, setShowForm] = useState(false);
  const [editing, setEditing] = useState<Patient | null>(null);

  const [code, setCode] = useState("");
  const [fullName, setFullName] = useState("");
  const [phone, setPhone] = useState("");
  const [secondPhone, setSecondPhone] = useState("");
  const [email, setEmail] = useState("");
  const [gender, setGender] = useState<"" | "MALE" | "FEMALE" | "OTHER">("");
  const [dob, setDob] = useState("");
  const [address, setAddress] = useState("");
  const [notes, setNotes] = useState("");

  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [isError, setIsError] = useState(false);

  const dentists = team.filter(m => m.active && m.role === "DENTIST");
  const dentistNameByUserId = new Map(dentists.filter(d => d.user_id).map(d => [d.user_id!, d.full_name]));

  const filtered = patients.filter(p => {
    const q = query.trim().toLowerCase();
    if (!q) return true;
    return (
      p.full_name.toLowerCase().includes(q) ||
      p.patient_code.toLowerCase().includes(q) ||
      p.phone.toLowerCase().includes(q) ||
      p.second_phone.toLowerCase().includes(q)
    );
  });

  function openNew() {
    setEditing(null);
    setCode("");
    setFullName("");
    setPhone("");
    setSecondPhone("");
    setEmail("");
    setGender("");
    setDob("");
    setAddress("");
    setNotes("");
    setShowForm(true);
    setMessage("");
  }

  function openEdit(patient: Patient) {
    setEditing(patient);
    setCode(patient.patient_code);
    setFullName(patient.full_name);
    setPhone(patient.phone);
    setSecondPhone(patient.second_phone);
    setEmail(patient.email);
    setGender(patient.gender);
    setDob(toDateInput(patient.date_of_birth));
    setAddress(patient.address);
    setNotes(patient.notes);
    setShowForm(true);
    setMessage("");
  }

  async function savePatient(e: FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    setBusy(true);
    setMessage("");
    setIsError(false);

    const payload = {
      patient_code: code.trim().toUpperCase(),
      full_name: fullName.trim(),
      phone: phone.trim(),
      second_phone: secondPhone.trim(),
      email: email.trim(),
      gender,
      date_of_birth: dob || null,
      address: address.trim(),
      notes: notes.trim(),
    };

    const { error } = editing
      ? await supabase.from("clinic_patients").update(payload).eq("id", editing.id).eq("clinic_id", clinicId)
      : await supabase.from("clinic_patients").insert({
          ...payload,
          clinic_id: clinicId,
          created_by: userId,
          assigned_dentist_id: role === "DENTIST" ? userId : null,
        });

    if (error) {
      setIsError(true);
      setMessage(error.code === "23505" ? "That patient code already exists in this clinic." : error.message);
    } else {
      setIsError(false);
      setMessage(editing ? "Patient updated." : "Patient added.");
      setShowForm(false);
      await onRefresh();
    }
    setBusy(false);
  }

  async function archivePatient(patient: Patient) {
    if (!supabase || !writable) return;
    if (!window.confirm(`Archive ${patient.full_name} (${patient.patient_code})? Data is kept safely and hidden from the active list.`)) return;
    const { error } = await supabase
      .from("clinic_patients")
      .update({ archived_at: new Date().toISOString() })
      .eq("id", patient.id)
      .eq("clinic_id", clinicId);
    if (error) {
      setIsError(true);
      setMessage(error.message);
    } else {
      setIsError(false);
      setMessage("Patient archived.");
      await onRefresh();
    }
  }

  return (
    <div className="view-stack">
      <div className="page-heading">
        <div>
          <p className="eyebrow">PATIENT RECORDS</p>
          <h1>Patients</h1>
          <p className="muted">Clinic-isolated records synced across web and Android.</p>
        </div>
        <div className="row-actions">
          <button className="outline" onClick={() => exportPatientsCsv(patients, clinicName)} disabled={patients.length === 0}>
            <IconDownload width={15} height={15} /> Export CSV
          </button>
          <button className="primary" onClick={openNew} disabled={!writable}>
            <IconPlus width={15} height={15} /> Add patient
          </button>
        </div>
      </div>

      {message && <div className={`alert ${isError ? "error" : "success"}`}>{message}</div>}

      <section className="panel">
        <div className="toolbar">
          <div className="search-box">
            <IconSearch width={15} height={15} />
            <input
              value={query}
              onChange={e => setQuery(e.target.value)}
              placeholder="Search by name, code, or phone…"
            />
          </div>
          <span className="count">{filtered.length} of {patients.length} patients</span>
        </div>

        <div className="table-wrap">
          <table className="data-table">
            <thead>
              <tr>
                <th>Code</th>
                <th>Patient</th>
                <th>Phones</th>
                <th>Gender</th>
                <th>Added</th>
                <th>Dentist</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {filtered.length === 0 ? (
                <tr>
                  <td colSpan={7} className="empty-cell">
                    {patients.length === 0 ? "No patients yet. Add your first patient above." : "No patients match your search."}
                  </td>
                </tr>
              ) : filtered.map(patient => (
                <tr key={patient.id}>
                  <td><span className="code-pill">{patient.patient_code}</span></td>
                  <td>
                    <strong>{patient.full_name}</strong>
                    {patient.email && <small className="cell-sub">{patient.email}</small>}
                  </td>
                  <td>
                    <div>{patient.phone || "—"}</div>
                    {patient.second_phone && <small className="cell-sub">{patient.second_phone}</small>}
                  </td>
                  <td>{patient.gender || "—"}</td>
                  <td>{formatDate(patient.created_at)}</td>
                  <td>{(patient.assigned_dentist_id && dentistNameByUserId.get(patient.assigned_dentist_id)) || "Unassigned"}</td>
                  <td>
                    <div className="cell-actions">
                      <button className="outline sm" onClick={() => openEdit(patient)} disabled={!writable}>Edit</button>
                      {(role === "OWNER" || role === "MANAGER") && (
                        <button className="outline sm danger-text" onClick={() => archivePatient(patient)} disabled={!writable}>Archive</button>
                      )}
                    </div>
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
              <h2>{editing ? "Edit patient" : "Register new patient"}</h2>
              <button className="icon-button" onClick={() => setShowForm(false)} aria-label="Close">×</button>
            </div>
            <form onSubmit={savePatient} className="form-grid">
              <label>Patient code<input value={code} onChange={e => setCode(e.target.value)} required maxLength={24} placeholder="e.g. A001" /></label>
              <label>Full name<input value={fullName} onChange={e => setFullName(e.target.value)} required maxLength={180} placeholder="Patient full name" /></label>
              <label>Phone<input value={phone} onChange={e => setPhone(e.target.value)} maxLength={40} placeholder="07xx..." /></label>
              <label>Second phone<input value={secondPhone} onChange={e => setSecondPhone(e.target.value)} maxLength={40} placeholder="Optional" /></label>
              <label>Email<input type="email" value={email} onChange={e => setEmail(e.target.value)} placeholder="Optional" /></label>
              <label>Date of birth<input type="date" value={dob} onChange={e => setDob(e.target.value)} /></label>
              <label>
                Gender
                <select value={gender} onChange={e => setGender(e.target.value as "" | "MALE" | "FEMALE" | "OTHER")}>
                  <option value="">Not specified</option>
                  <option value="MALE">Male</option>
                  <option value="FEMALE">Female</option>
                  <option value="OTHER">Other</option>
                </select>
              </label>
              <label>Address<input value={address} onChange={e => setAddress(e.target.value)} maxLength={240} placeholder="Optional" /></label>
              <label className="span-2">Notes<textarea value={notes} onChange={e => setNotes(e.target.value)} rows={3} placeholder="Medical alerts, allergies, preferences…" /></label>
              <div className="span-2 row-actions right">
                <button type="button" className="outline" onClick={() => setShowForm(false)}>Cancel</button>
                <button className="primary" disabled={busy}>{busy ? "Saving…" : editing ? "Save changes" : "Add patient"}</button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
