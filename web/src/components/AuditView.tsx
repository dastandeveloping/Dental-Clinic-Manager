import type { AuditEvent } from "../types";
import { formatDateTime } from "../utils";

interface Props {
  events: AuditEvent[];
}

export default function AuditView({ events }: Props) {
  return (
    <div className="view-stack">
      <div className="page-heading">
        <div>
          <p className="eyebrow">SECURITY &amp; COMPLIANCE</p>
          <h1>Audit log</h1>
          <p className="muted">Append-only trail of clinic creation, invitations, approvals, team changes, and billing updates.</p>
        </div>
        <span className="count">{events.length} recent events</span>
      </div>

      <section className="panel">
        <div className="table-wrap">
          <table className="data-table">
            <thead>
              <tr>
                <th>Time</th>
                <th>Action</th>
                <th>Target</th>
                <th>Details</th>
              </tr>
            </thead>
            <tbody>
              {events.length === 0 ? (
                <tr><td colSpan={4} className="empty-cell">No audit events recorded yet.</td></tr>
              ) : events.map(ev => (
                <tr key={ev.id}>
                  <td>{formatDateTime(ev.created_at)}</td>
                  <td><span className="code-pill">{ev.action}</span></td>
                  <td>{ev.target_type || "—"}</td>
                  <td>
                    <code className="json-preview">{JSON.stringify(ev.metadata ?? {})}</code>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}
