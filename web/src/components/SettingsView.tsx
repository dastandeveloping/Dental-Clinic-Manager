import type { Clinic, UserRole } from "../types";

interface Props {
  clinic: Clinic | undefined;
  userEmail: string;
  role: UserRole;
  online: boolean;
}

export default function SettingsView({ clinic, userEmail, role, online }: Props) {
  return (
    <div className="view-stack">
      <div className="page-heading">
        <div>
          <p className="eyebrow">WORKSPACE</p>
          <h1>Settings</h1>
          <p className="muted">Account identity, connectivity, and Android APK sync status.</p>
        </div>
      </div>

      <div className="two-col-grid">
        <section className="panel">
          <h2>Active account</h2>
          <dl className="detail-list">
            <div><dt>Email</dt><dd>{userEmail}</dd></div>
            <div><dt>Role</dt><dd>{role}</dd></div>
            <div><dt>Clinic</dt><dd>{clinic?.name ?? "No clinic selected"}</dd></div>
            <div><dt>Connection</dt><dd>{online ? "Online · Cloud active" : "Offline · Cached shell"}</dd></div>
          </dl>
        </section>

        <section className="panel">
          <h2>Android APK &amp; Web sync</h2>
          <p className="muted">
            Both the Android app (<code>com.dastan.dentalclinics</code>) and this web portal share the same Supabase Auth
            and PostgreSQL database protected by Row Level Security.
          </p>
          <ul className="check-list">
            <li>Encrypted Android Keystore AES/GCM session storage</li>
            <li>Offline-safe login restore (does not wipe session on timeout)</li>
            <li>Multi-role access (Owner, Manager, Dentist)</li>
            <li>Signed release APK with SHA-256 certificate verification</li>
            <li>Installable web PWA shell for desktop, tablet, and iOS</li>
          </ul>
        </section>
      </div>
    </div>
  );
}
