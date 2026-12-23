import type {
  Appointment,
  ClinicSubscription,
  Invoice,
  Membership,
  NavSection,
  Patient,
  UserRole,
} from "../types";
import { daysUntil, formatCurrency, formatDate, formatDateTime } from "../utils";

interface Props {
  clinicName: string;
  role: UserRole;
  subscription: ClinicSubscription | null;
  patients: Patient[];
  appointments: Appointment[];
  invoices: Invoice[];
  team: Membership[];
  pendingRequestsCount: number;
  writable: boolean;
  onNavigate: (section: NavSection) => void;
}

export default function OverviewView({
  clinicName,
  role,
  subscription,
  patients,
  appointments,
  invoices,
  team,
  pendingRequestsCount,
  writable,
  onNavigate,
}: Props) {
  const now = Date.now();
  const upcoming = appointments
    .filter(a => a.status !== "CANCELLED" && a.status !== "COMPLETED" && new Date(a.starts_at).getTime() >= now - 3600_000)
    .sort((a, b) => new Date(a.starts_at).getTime() - new Date(b.starts_at).getTime());

  const activeMembers = team.filter(m => m.active).length;

  const usdOutstanding = invoices
    .filter(i => i.currency === "USD" && i.status !== "VOID")
    .reduce((sum, i) => sum + Math.max(0, Number(i.total_amount) - Number(i.paid_amount)), 0);

  const iqdOutstanding = invoices
    .filter(i => i.currency === "IQD" && i.status !== "VOID")
    .reduce((sum, i) => sum + Math.max(0, Number(i.total_amount) - Number(i.paid_amount)), 0);

  const endRef = subscription?.status === "TRIALING"
    ? subscription.trial_ends_at
    : subscription?.current_period_end;
  const remainingDays = daysUntil(endRef);

  return (
    <div className="view-stack">
      <div className="page-heading">
        <div>
          <p className="eyebrow">CLINIC OVERVIEW</p>
          <h1>{clinicName}</h1>
          <p className="muted">Live workspace synced with Supabase cloud for web and Android.</p>
        </div>
        <span className="role-chip">{role} ACCESS</span>
      </div>

      {!writable && (
        <div className="banner danger">
          <div>
            <strong>Read-only mode — subscription inactive</strong>
            <p>
              All clinic records remain safe and exportable, but creating or editing records is paused until the plan is renewed.
            </p>
          </div>
          <button className="outline" onClick={() => onNavigate("billing")}>View billing</button>
        </div>
      )}

      {subscription && writable && subscription.status === "TRIALING" && remainingDays !== null && (
        <div className="banner info">
          <div>
            <strong>Free trial active · {remainingDays > 0 ? `${remainingDays} days remaining` : "Grace period"}</strong>
            <p>
              Plan: {subscription.plan_code} · Ends {formatDate(subscription.trial_ends_at)}. Upgrade anytime without losing data.
            </p>
          </div>
          <button className="outline" onClick={() => onNavigate("billing")}>Manage plan</button>
        </div>
      )}

      {pendingRequestsCount > 0 && (role === "OWNER" || role === "MANAGER") && (
        <div className="banner warn">
          <div>
            <strong>{pendingRequestsCount} Dentist join {pendingRequestsCount === 1 ? "request" : "requests"} waiting for approval</strong>
            <p>Review applicant details before activating clinic access.</p>
          </div>
          <button className="primary sm" onClick={() => onNavigate("team")}>Review requests</button>
        </div>
      )}

      <div className="kpi-grid">
        <article className="kpi-card" onClick={() => onNavigate("patients")}>
          <span className="kpi-label">Active Patients</span>
          <strong className="kpi-value">{patients.length}</strong>
          <small className="kpi-meta">
            {subscription ? `${patients.length} / ${subscription.max_patients.toLocaleString()} plan limit` : "Clinic-scoped records"}
          </small>
        </article>
        <article className="kpi-card" onClick={() => onNavigate("appointments")}>
          <span className="kpi-label">Upcoming Appointments</span>
          <strong className="kpi-value">{upcoming.length}</strong>
          <small className="kpi-meta">
            {upcoming[0] ? `Next: ${formatDateTime(upcoming[0].starts_at)}` : "No upcoming visits"}
          </small>
        </article>
        <article className="kpi-card" onClick={() => onNavigate("team")}>
          <span className="kpi-label">Active Team</span>
          <strong className="kpi-value">{activeMembers}</strong>
          <small className="kpi-meta">
            {subscription ? `Max ${subscription.max_dentists} dentist seats` : "Managers & dentists"}
          </small>
        </article>
        <article className="kpi-card" onClick={() => onNavigate("invoices")}>
          <span className="kpi-label">Outstanding Balance</span>
          <strong className="kpi-value">{formatCurrency(usdOutstanding, "USD")}</strong>
          <small className="kpi-meta">
            {iqdOutstanding > 0 ? `+ ${formatCurrency(iqdOutstanding, "IQD")}` : "Across unpaid/partial invoices"}
          </small>
        </article>
      </div>

      <div className="two-col-grid">
        <section className="panel">
          <div className="panel-head">
            <div>
              <h2>Upcoming appointments</h2>
              <p className="muted">Next scheduled patient visits.</p>
            </div>
            <button className="outline sm" onClick={() => onNavigate("appointments")}>Open schedule</button>
          </div>
          {upcoming.length === 0 ? (
            <p className="empty-inline">No upcoming appointments yet.</p>
          ) : (
            <div className="list-stack">
              {upcoming.slice(0, 6).map(item => (
                <div className="list-row" key={item.id}>
                  <div>
                    <strong>{item.patient_name} — {item.title}</strong>
                    <small>{formatDateTime(item.starts_at)} · {item.duration_minutes} min</small>
                  </div>
                  <span className={`badge badge-${item.status.toLowerCase()}`}>{item.status}</span>
                </div>
              ))}
            </div>
          )}
        </section>

        <section className="panel">
          <div className="panel-head">
            <div>
              <h2>Recent patients</h2>
              <p className="muted">Latest patients registered in this clinic.</p>
            </div>
            <button className="outline sm" onClick={() => onNavigate("patients")}>View all</button>
          </div>
          {patients.length === 0 ? (
            <p className="empty-inline">No patients registered yet.</p>
          ) : (
            <div className="list-stack">
              {patients.slice(0, 6).map(patient => (
                <div className="list-row" key={patient.id}>
                  <div>
                    <strong>{patient.full_name}</strong>
                    <small>{patient.patient_code} · {patient.phone || "No phone"}</small>
                  </div>
                  <span className="muted small">{formatDate(patient.created_at)}</span>
                </div>
              ))}
            </div>
          )}
        </section>
      </div>
    </div>
  );
}
