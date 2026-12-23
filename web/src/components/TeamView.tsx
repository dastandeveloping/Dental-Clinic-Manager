import { useState } from "react";
import type { FormEvent } from "react";
import { supabase } from "../main";
import type { ClinicInvitation, JoinRequest, Membership, UserRole } from "../types";
import { formatDateTime } from "../utils";

interface Props {
  clinicId: string;
  role: UserRole;
  isOwner: boolean;
  writable: boolean;
  team: Membership[];
  invitations: ClinicInvitation[];
  joinRequests: JoinRequest[];
  onRefresh: () => Promise<void>;
}

export default function TeamView({
  clinicId,
  role,
  isOwner,
  writable,
  team,
  invitations,
  joinRequests,
  onRefresh,
}: Props) {
  const canManage = isOwner || role === "MANAGER";

  const [inviteName, setInviteName] = useState("");
  const [inviteEmail, setInviteEmail] = useState("");
  const [invitePhone, setInvitePhone] = useState("");
  const [inviteSpecialty, setInviteSpecialty] = useState("");
  const [inviteBusy, setInviteBusy] = useState(false);

  const [linkEmail, setLinkEmail] = useState("");
  const [linkName, setLinkName] = useState("");
  const [generatedUrl, setGeneratedUrl] = useState("");
  const [linkBusy, setLinkBusy] = useState(false);

  const [editing, setEditing] = useState<Membership | null>(null);
  const [editName, setEditName] = useState("");
  const [editEmail, setEditEmail] = useState("");
  const [editPhone, setEditPhone] = useState("");
  const [editSpecialty, setEditSpecialty] = useState("");

  const [message, setMessage] = useState("");
  const [isError, setIsError] = useState(false);

  const pending = joinRequests.filter(r => r.status === "PENDING");
  const activeInvites = invitations.filter(i => !i.redeemed_at && !i.revoked_at);

  async function sendDirectInvite(e: FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    setInviteBusy(true);
    setMessage("");
    setIsError(false);

    const inviteRole = isOwner ? "MANAGER" : "DENTIST";
    const { data, error } = await supabase.functions.invoke("invite-clinic-member", {
      body: {
        clinic_id: clinicId,
        role: inviteRole,
        full_name: inviteName.trim(),
        email: inviteEmail.trim(),
        phone: invitePhone.trim(),
        specialty: inviteSpecialty.trim(),
      },
    });
    if (error || data?.error) {
      setIsError(true);
      setMessage(data?.error ?? error?.message ?? "Invitation failed");
    } else {
      setMessage(`Invitation sent to ${inviteEmail.trim()}.`);
      setInviteName("");
      setInviteEmail("");
      setInvitePhone("");
      setInviteSpecialty("");
      await onRefresh();
    }
    setInviteBusy(false);
  }

  async function createInviteLink(e: FormEvent) {
    e.preventDefault();
    if (!supabase) return;
    setLinkBusy(true);
    setMessage("");
    setIsError(false);
    setGeneratedUrl("");

    const { data, error } = await supabase.functions.invoke("create-invitation-link", {
      body: {
        clinic_id: clinicId,
        full_name: linkName.trim(),
        email: linkEmail.trim(),
        expires_hours: 72,
      },
    });
    if (error || data?.error || !data?.token) {
      setIsError(true);
      setMessage(data?.error ?? error?.message ?? "Could not create invite link");
    } else {
      const url = `${window.location.origin}${window.location.pathname}?invite=${encodeURIComponent(data.token)}`;
      setGeneratedUrl(url);
      setMessage("Single-use invitation link generated. Copy and share it securely — it is only shown once.");
      setLinkEmail("");
      setLinkName("");
      await onRefresh();
    }
    setLinkBusy(false);
  }

  async function revokeInvite(id: string) {
    if (!supabase) return;
    const { error } = await supabase.rpc("revoke_clinic_invitation", { p_invitation_id: id });
    if (error) {
      setIsError(true);
      setMessage(error.message);
    } else {
      setIsError(false);
      setMessage("Invitation revoked.");
      await onRefresh();
    }
  }

  async function reviewRequest(id: string, approve: boolean) {
    if (!supabase) return;
    const { error } = await supabase.rpc("review_clinic_join_request", {
      p_request_id: id,
      p_approve: approve,
      p_decision_note: approve ? "Approved in web portal" : "Rejected in web portal",
    });
    if (error) {
      setIsError(true);
      setMessage(error.message);
    } else {
      setIsError(false);
      setMessage(approve ? "Dentist approved and activated." : "Join request rejected.");
      await onRefresh();
    }
  }

  async function toggleActive(member: Membership) {
    if (!supabase) return;
    const { error } = await supabase.rpc("set_clinic_member_active_scoped", {
      p_membership_id: member.id,
      p_active: !member.active,
    });
    if (error) {
      setIsError(true);
      setMessage(error.message);
    } else {
      setIsError(false);
      setMessage(`${member.full_name} is now ${!member.active ? "active" : "inactive"}.`);
      await onRefresh();
    }
  }

  async function saveDentistProfile(e: FormEvent) {
    e.preventDefault();
    if (!supabase || !editing) return;
    const { error } = await supabase.rpc("update_clinic_dentist_profile", {
      p_membership_id: editing.id,
      p_full_name: editName.trim(),
      p_email: editEmail.trim(),
      p_phone: editPhone.trim(),
      p_specialty: editSpecialty.trim(),
    });
    if (error) {
      setIsError(true);
      setMessage(error.message);
    } else {
      setIsError(false);
      setMessage("Dentist profile updated.");
      setEditing(null);
      await onRefresh();
    }
  }

  return (
    <div className="view-stack">
      <div className="page-heading">
        <div>
          <p className="eyebrow">PEOPLE &amp; PERMISSIONS</p>
          <h1>Team &amp; access</h1>
          <p className="muted">Manage clinic members, secure single-use invitation links, and Dentist approvals.</p>
        </div>
        <span className="count">{team.filter(m => m.active).length} active members</span>
      </div>

      {message && <div className={`alert ${isError ? "error" : "success"}`}>{message}</div>}

      {canManage && pending.length > 0 && (
        <section className="panel">
          <div className="panel-head">
            <div>
              <h2>Pending approval requests ({pending.length})</h2>
              <p className="muted">Applicants who redeemed a single-use link wait here until approved.</p>
            </div>
          </div>
          <div className="list-stack">
            {pending.map(req => (
              <div className="list-row" key={req.id}>
                <div>
                  <strong>{req.full_name}</strong>
                  <small>{req.email} · {req.specialty || "General Dentistry"} · {formatDateTime(req.created_at)}</small>
                </div>
                <div className="cell-actions">
                  <button className="primary sm" onClick={() => reviewRequest(req.id, true)} disabled={!writable}>Approve</button>
                  <button className="outline sm danger-text" onClick={() => reviewRequest(req.id, false)}>Reject</button>
                </div>
              </div>
            ))}
          </div>
        </section>
      )}

      <section className="panel">
        <div className="panel-head">
          <div>
            <h2>Clinic members</h2>
            <p className="muted">Active Managers and Dentists authorized for this workspace.</p>
          </div>
        </div>
        <div className="team-grid">
          {team.length === 0 ? (
            <p className="empty-inline">No members found.</p>
          ) : team.map(member => (
            <article className="member-card" key={member.id}>
              <div className="member-top">
                <span className="avatar">{member.full_name?.[0]?.toUpperCase() ?? "?"}</span>
                <div className="member-info">
                  <strong>{member.full_name}</strong>
                  <small>{member.role}{member.specialty ? ` · ${member.specialty}` : ""}</small>
                </div>
                <span className={`badge ${member.active ? "badge-paid" : "badge-void"}`}>
                  {member.active ? "Active" : "Inactive"}
                </span>
              </div>
              <div className="member-meta">
                <span>{member.email || "No email"}</span>
                {member.phone && <span>{member.phone}</span>}
              </div>
              {canManage && (isOwner || member.role === "DENTIST") && (
                <div className="cell-actions">
                  {member.role === "DENTIST" && member.active && (
                    <button
                      className="outline sm"
                      onClick={() => {
                        setEditing(member);
                        setEditName(member.full_name);
                        setEditEmail(member.email);
                        setEditPhone(member.phone);
                        setEditSpecialty(member.specialty);
                      }}
                    >
                      Edit profile
                    </button>
                  )}
                  <button className="outline sm" onClick={() => toggleActive(member)}>
                    {member.active ? "Deactivate" : "Reactivate"}
                  </button>
                </div>
              )}
            </article>
          ))}
        </div>
      </section>

      {canManage && (
        <div className="two-col-grid">
          <section className="panel">
            <div className="panel-head">
              <div>
                <h2>{isOwner ? "Invite a Manager" : "Direct email invite"}</h2>
                <p className="muted">
                  {isOwner ? "Send an email invitation to a clinic Manager." : "Send a Supabase Auth email invitation to a Dentist."}
                </p>
              </div>
            </div>
            <form onSubmit={sendDirectInvite} className="form-grid">
              <label>Full name<input value={inviteName} onChange={e => setInviteName(e.target.value)} required maxLength={160} /></label>
              <label>Email<input type="email" value={inviteEmail} onChange={e => setInviteEmail(e.target.value)} required /></label>
              <label>Phone<input value={invitePhone} onChange={e => setInvitePhone(e.target.value)} maxLength={40} placeholder="Optional" /></label>
              <label>Specialty<input value={inviteSpecialty} onChange={e => setInviteSpecialty(e.target.value)} maxLength={120} placeholder="Optional" /></label>
              <div className="span-2">
                <button className="primary" disabled={inviteBusy || !writable}>
                  {inviteBusy ? "Sending…" : isOwner ? "Invite Manager" : "Invite Dentist"}
                </button>
              </div>
            </form>
          </section>

          <section className="panel">
            <div className="panel-head">
              <div>
                <h2>Secure invite link (approval required)</h2>
                <p className="muted">Creates a hashed, single-use link valid for 72 hours. Ideal for WhatsApp sharing.</p>
              </div>
            </div>
            <form onSubmit={createInviteLink} className="stack-form">
              <label>Intended Dentist name (optional)<input value={linkName} onChange={e => setLinkName(e.target.value)} maxLength={160} placeholder="Dr. ..." /></label>
              <label>Restrict to email (optional)<input type="email" value={linkEmail} onChange={e => setLinkEmail(e.target.value)} placeholder="Leave blank for any email" /></label>
              <button className="primary" disabled={linkBusy || !writable}>
                {linkBusy ? "Generating…" : "Generate single-use link"}
              </button>
            </form>
            {generatedUrl && (
              <div className="copy-box">
                <input readOnly value={generatedUrl} onFocus={e => e.target.select()} />
                <button
                  type="button"
                  className="outline sm"
                  onClick={() => navigator.clipboard?.writeText(generatedUrl)}
                >
                  Copy
                </button>
              </div>
            )}
            {activeInvites.length > 0 && (
              <div className="list-stack spaced">
                <strong className="small muted">Active unused links ({activeInvites.length})</strong>
                {activeInvites.map(inv => (
                  <div className="list-row" key={inv.id}>
                    <div>
                      <strong>{inv.full_name || inv.email || "Dentist invite"}</strong>
                      <small>Expires {formatDateTime(inv.expires_at)}</small>
                    </div>
                    <button className="outline sm danger-text" onClick={() => revokeInvite(inv.id)}>Revoke</button>
                  </div>
                ))}
              </div>
            )}
          </section>
        </div>
      )}

      {editing && (
        <div className="modal-backdrop" onClick={() => setEditing(null)}>
          <div className="modal-card narrow" onClick={e => e.stopPropagation()}>
            <div className="modal-head">
              <h2>Edit Dentist profile</h2>
              <button className="icon-button" onClick={() => setEditing(null)} aria-label="Close">×</button>
            </div>
            <form onSubmit={saveDentistProfile} className="stack-form">
              <label>Full name<input value={editName} onChange={e => setEditName(e.target.value)} required /></label>
              <label>Email<input type="email" value={editEmail} onChange={e => setEditEmail(e.target.value)} required /></label>
              <label>Phone<input value={editPhone} onChange={e => setEditPhone(e.target.value)} /></label>
              <label>Specialty<input value={editSpecialty} onChange={e => setEditSpecialty(e.target.value)} /></label>
              <div className="row-actions right">
                <button type="button" className="outline" onClick={() => setEditing(null)}>Cancel</button>
                <button className="primary">Save profile</button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
