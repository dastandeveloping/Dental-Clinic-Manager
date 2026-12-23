import { useCallback, useEffect, useState } from "react";
import type { Session } from "@supabase/supabase-js";
import { supabase } from "./main";
import type {
  Appointment,
  AuditEvent,
  Clinic,
  ClinicInvitation,
  ClinicSubscription,
  Invoice,
  JoinRequest,
  Membership,
  NavSection,
  Patient,
  UserRole,
} from "./types";
import { isSubscriptionWritable } from "./utils";
import AuthView from "./components/AuthView";
import RedeemInviteView from "./components/RedeemInviteView";
import OverviewView from "./components/OverviewView";
import PatientsView from "./components/PatientsView";
import AppointmentsView from "./components/AppointmentsView";
import InvoicesView from "./components/InvoicesView";
import TeamView from "./components/TeamView";
import BillingView from "./components/BillingView";
import AuditView from "./components/AuditView";
import SettingsView from "./components/SettingsView";
import {
  IconAudit,
  IconBilling,
  IconBrand,
  IconCalendar,
  IconInvoice,
  IconLogout,
  IconMenu,
  IconOverview,
  IconPatients,
  IconSettings,
  IconTeam,
} from "./components/Icons";

export default function App() {
  const [inviteToken, setInviteToken] = useState<string | null>(() => {
    const params = new URLSearchParams(window.location.search);
    const t = params.get("invite")?.trim();
    return t ? t : null;
  });

  const [session, setSession] = useState<Session | null>(null);
  const [online, setOnline] = useState<boolean>(navigator.onLine);
  const [mobileMenu, setMobileMenu] = useState(false);

  const [owner, setOwner] = useState(false);
  const [clinics, setClinics] = useState<Clinic[]>([]);
  const [memberships, setMemberships] = useState<Membership[]>([]);
  const [activeClinic, setActiveClinic] = useState("");
  const [section, setSection] = useState<NavSection>("overview");

  const [team, setTeam] = useState<Membership[]>([]);
  const [patients, setPatients] = useState<Patient[]>([]);
  const [appointments, setAppointments] = useState<Appointment[]>([]);
  const [invoices, setInvoices] = useState<Invoice[]>([]);
  const [invitations, setInvitations] = useState<ClinicInvitation[]>([]);
  const [joinRequests, setJoinRequests] = useState<JoinRequest[]>([]);
  const [auditEvents, setAuditEvents] = useState<AuditEvent[]>([]);
  const [allSubscriptions, setAllSubscriptions] = useState<ClinicSubscription[]>([]);

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    const goOnline = () => setOnline(true);
    const goOffline = () => setOnline(false);
    window.addEventListener("online", goOnline);
    window.addEventListener("offline", goOffline);
    return () => {
      window.removeEventListener("online", goOnline);
      window.removeEventListener("offline", goOffline);
    };
  }, []);

  useEffect(() => {
    if (!supabase) {
      setLoading(false);
      return;
    }
    supabase.auth.getSession().then(({ data }) => setSession(data.session));
    const { data: listener } = supabase.auth.onAuthStateChange((_event, next) => {
      setSession(next);
    });
    return () => listener.subscription.unsubscribe();
  }, []);

  const loadAccess = useCallback(async (preferClinicId?: string) => {
    if (!supabase || !session) {
      setOwner(false);
      setClinics([]);
      setMemberships([]);
      setAllSubscriptions([]);
      setLoading(false);
      return;
    }
    setLoading(true);
    setError("");

    const [
      { data: ownerRow, error: ownerErr },
      { data: clinicRows, error: clinicErr },
      { data: memberRows, error: memberErr },
      { data: subRows },
    ] = await Promise.all([
      supabase.from("app_owners").select("user_id").eq("user_id", session.user.id).maybeSingle(),
      supabase.from("clinics").select("id,name,created_at").order("created_at", { ascending: true }),
      supabase.from("clinic_memberships")
        .select("id,clinic_id,user_id,role,full_name,email,phone,specialty,active,created_at")
        .eq("user_id", session.user.id)
        .eq("active", true),
      supabase.from("clinic_subscriptions").select("*"),
    ]);

    const errors = [ownerErr?.message, clinicErr?.message, memberErr?.message].filter(Boolean);
    if (errors.length) setError(errors.join(" · "));

    const isOwner = !!ownerRow;
    const allClinics = clinicRows ?? [];
    const activeMemberships = memberRows ?? [];
    // Fix: populate clinics for Managers/Dentists too, not only Platform Owners.
    const allowedClinics = isOwner
      ? allClinics
      : allClinics.filter(c => activeMemberships.some(m => m.clinic_id === c.id));

    setOwner(isOwner);
    setClinics(allowedClinics);
    setMemberships(activeMemberships);
    setAllSubscriptions((subRows as ClinicSubscription[] | null) ?? []);
    setActiveClinic(current => {
      if (preferClinicId && allowedClinics.some(c => c.id === preferClinicId)) return preferClinicId;
      return allowedClinics.some(c => c.id === current) ? current : (allowedClinics[0]?.id ?? "");
    });
    setLoading(false);
  }, [session]);

  useEffect(() => {
    loadAccess();
  }, [loadAccess]);

  const loadClinicData = useCallback(async () => {
    if (!supabase || !session || !activeClinic) {
      setTeam([]);
      setPatients([]);
      setAppointments([]);
      setInvoices([]);
      setInvitations([]);
      setJoinRequests([]);
      setAuditEvents([]);
      return;
    }

    const [
      teamRes,
      patientsRes,
      apptsRes,
      invoicesRes,
      invitesRes,
      requestsRes,
      auditRes,
    ] = await Promise.all([
      supabase.from("clinic_memberships")
        .select("id,clinic_id,user_id,role,full_name,email,phone,specialty,active,created_at")
        .eq("clinic_id", activeClinic)
        .order("created_at", { ascending: true }),
      supabase.from("clinic_patients")
        .select("id,clinic_id,patient_code,full_name,date_of_birth,gender,phone,second_phone,email,address,notes,assigned_dentist_id,created_at,updated_at,archived_at")
        .eq("clinic_id", activeClinic)
        .is("archived_at", null)
        .order("created_at", { ascending: false })
        .limit(500),
      supabase.from("clinic_appointments")
        .select("id,clinic_id,patient_id,patient_name,dentist_id,title,starts_at,duration_minutes,status,notes,created_at")
        .eq("clinic_id", activeClinic)
        .is("deleted_at", null)
        .order("starts_at", { ascending: true })
        .limit(300),
      supabase.from("clinic_invoices")
        .select("id,clinic_id,patient_id,patient_name,description,currency,total_amount,paid_amount,status,notes,issued_at")
        .eq("clinic_id", activeClinic)
        .is("deleted_at", null)
        .order("issued_at", { ascending: false })
        .limit(300),
      supabase.from("clinic_invitations")
        .select("id,clinic_id,role,email,full_name,expires_at,redeemed_at,revoked_at,created_at")
        .eq("clinic_id", activeClinic)
        .order("created_at", { ascending: false })
        .limit(50),
      supabase.from("clinic_join_requests")
        .select("id,clinic_id,full_name,email,phone,specialty,status,decision_note,created_at")
        .eq("clinic_id", activeClinic)
        .order("created_at", { ascending: false })
        .limit(50),
      supabase.from("audit_events")
        .select("id,clinic_id,actor_id,action,target_type,target_id,metadata,created_at")
        .eq("clinic_id", activeClinic)
        .order("created_at", { ascending: false })
        .limit(100),
    ]);

    setTeam((teamRes.data as Membership[] | null) ?? []);
    setPatients((patientsRes.data as Patient[] | null) ?? []);
    setAppointments((apptsRes.data as Appointment[] | null) ?? []);
    setInvoices((invoicesRes.data as Invoice[] | null) ?? []);
    setInvitations((invitesRes.data as ClinicInvitation[] | null) ?? []);
    setJoinRequests((requestsRes.data as JoinRequest[] | null) ?? []);
    setAuditEvents((auditRes.data as AuditEvent[] | null) ?? []);
  }, [session, activeClinic]);

  useEffect(() => {
    loadClinicData();
  }, [loadClinicData]);

  async function refreshAll() {
    await Promise.all([loadAccess(activeClinic), loadClinicData()]);
  }

  async function signOut() {
    await supabase?.auth.signOut();
    setSession(null);
    setActiveClinic("");
    setSection("overview");
  }

  if (!supabase) return <SetupRequired />;

  if (inviteToken) {
    return (
      <RedeemInviteView
        token={inviteToken}
        onDone={() => {
          setInviteToken(null);
          window.history.replaceState({}, "", window.location.pathname);
        }}
      />
    );
  }

  if (!session) return <AuthView />;

  const currentClinic = clinics.find(c => c.id === activeClinic);
  const role: UserRole = owner
    ? "OWNER"
    : memberships.find(m => m.clinic_id === activeClinic)?.role ?? "MEMBER";
  const activeSubscription = allSubscriptions.find(s => s.clinic_id === activeClinic) ?? null;
  const writable = isSubscriptionWritable(activeSubscription, owner);
  const pendingRequestsCount = joinRequests.filter(r => r.status === "PENDING").length;
  const activeDentistsCount = team.filter(m => m.active && m.role === "DENTIST").length;

  const navItems: Array<{ id: NavSection; label: string; icon: typeof IconOverview; badge?: number; hidden?: boolean }> = [
    { id: "overview", label: "Overview", icon: IconOverview },
    { id: "patients", label: "Patients", icon: IconPatients },
    { id: "appointments", label: "Appointments", icon: IconCalendar },
    { id: "invoices", label: "Invoices", icon: IconInvoice },
    { id: "team", label: "Team & access", icon: IconTeam, badge: pendingRequestsCount || undefined },
    { id: "billing", label: owner ? "Plans & Clinics" : "Billing & Plan", icon: IconBilling },
    { id: "audit", label: "Audit log", icon: IconAudit, hidden: role !== "OWNER" && role !== "MANAGER" },
    { id: "settings", label: "Settings", icon: IconSettings },
  ];

  function goTo(next: NavSection) {
    setSection(next);
    setMobileMenu(false);
  }

  return (
    <div className="app-shell">
      <div className={`sidebar-overlay ${mobileMenu ? "open" : ""}`} onClick={() => setMobileMenu(false)} />
      <aside className={`sidebar ${mobileMenu ? "open" : ""}`}>
        <div className="brand">
          <span className="brand-mark"><IconBrand /></span>
          DentalClinics
        </div>

        <div className="clinic-switch">
          <span className="switch-label">ACTIVE CLINIC</span>
          <select
            value={activeClinic}
            onChange={e => setActiveClinic(e.target.value)}
            aria-label="Select clinic"
          >
            {clinics.length === 0 && <option value="">No clinic yet</option>}
            {clinics.map(c => (
              <option key={c.id} value={c.id}>{c.name}</option>
            ))}
          </select>
        </div>

        <nav>
          <span className="nav-label">CLINIC</span>
          {navItems.slice(0, 4).filter(i => !i.hidden).map(item => {
            const Icon = item.icon;
            return (
              <button
                key={item.id}
                className={`nav-btn ${section === item.id ? "active" : ""}`}
                onClick={() => goTo(item.id)}
              >
                <Icon />
                <span>{item.label}</span>
              </button>
            );
          })}
          <span className="nav-label second">MANAGEMENT</span>
          {navItems.slice(4).filter(i => !i.hidden).map(item => {
            const Icon = item.icon;
            return (
              <button
                key={item.id}
                className={`nav-btn ${section === item.id ? "active" : ""}`}
                onClick={() => goTo(item.id)}
              >
                <Icon />
                <span>{item.label}</span>
                {item.badge ? <span className="nav-badge">{item.badge}</span> : null}
              </button>
            );
          })}
        </nav>

        <div className="side-user">
          <div className="avatar">{(session.user.email?.[0] ?? "U").toUpperCase()}</div>
          <div className="user-meta">
            <strong>{session.user.email}</strong>
            <small>{role}</small>
          </div>
          <button className="icon-button" onClick={signOut} title="Sign out" aria-label="Sign out">
            <IconLogout />
          </button>
        </div>
      </aside>

      <main className="main-area">
        <header className="topbar">
          <div className="topbar-left">
            <button className="menu-trigger" onClick={() => setMobileMenu(v => !v)} aria-label="Toggle menu">
              <IconMenu />
            </button>
            <span className="crumb">Workspace</span>
            <span className="crumb-sep">/</span>
            <strong>{currentClinic?.name ?? (owner ? "Platform Owner" : "No clinic")}</strong>
          </div>
          <div className="top-actions">
            <span className={`conn-pill ${online ? "online" : "offline"}`}>
              <i /> {online ? "Online" : "Offline"}
            </span>
            <button className="outline sm" onClick={signOut}>Sign out</button>
          </div>
        </header>

        <div className="content">
          {error && <div className="alert error spaced-bottom">{error}</div>}

          {loading ? (
            <section className="empty-state">
              <h2>Loading clinic workspace…</h2>
              <p className="muted">Verifying your authorized clinics and subscription status.</p>
            </section>
          ) : section === "billing" ? (
            <BillingView
              clinics={clinics}
              activeClinicId={activeClinic}
              activeSubscription={activeSubscription}
              allSubscriptions={allSubscriptions}
              activeDentistsCount={activeDentistsCount}
              activePatientsCount={patients.length}
              isOwner={owner}
              onRefresh={refreshAll}
              onClinicCreated={async id => {
                await loadAccess(id);
                setSection("overview");
              }}
            />
          ) : !activeClinic ? (
            <section className="empty-state">
              <div className="empty-icon"><IconBrand width={36} height={36} /></div>
              <h2>{owner ? "Create your first clinic" : "No clinic assigned yet"}</h2>
              <p className="muted">
                {owner
                  ? "Open Plans & Clinics to onboard a clinic, assign a Manager, and choose a trial or paid plan."
                  : "Your account is signed in, but no active clinic membership is assigned yet. Contact your clinic Manager."}
              </p>
              {owner && (
                <button className="primary" onClick={() => setSection("billing")}>
                  Open Plans &amp; Clinics
                </button>
              )}
            </section>
          ) : section === "overview" ? (
            <OverviewView
              clinicName={currentClinic?.name ?? "Clinic"}
              role={role}
              subscription={activeSubscription}
              patients={patients}
              appointments={appointments}
              invoices={invoices}
              team={team}
              pendingRequestsCount={pendingRequestsCount}
              writable={writable}
              onNavigate={setSection}
            />
          ) : section === "patients" ? (
            <PatientsView
              clinicId={activeClinic}
              clinicName={currentClinic?.name ?? "clinic"}
              userId={session.user.id}
              role={role}
              writable={writable}
              patients={patients}
              team={team}
              onRefresh={loadClinicData}
            />
          ) : section === "appointments" ? (
            <AppointmentsView
              clinicId={activeClinic}
              userId={session.user.id}
              writable={writable}
              appointments={appointments}
              patients={patients}
              team={team}
              onRefresh={loadClinicData}
            />
          ) : section === "invoices" ? (
            <InvoicesView
              clinicId={activeClinic}
              userId={session.user.id}
              writable={writable}
              invoices={invoices}
              patients={patients}
              onRefresh={loadClinicData}
            />
          ) : section === "team" ? (
            <TeamView
              clinicId={activeClinic}
              role={role}
              isOwner={owner}
              writable={writable}
              team={team}
              invitations={invitations}
              joinRequests={joinRequests}
              onRefresh={loadClinicData}
            />
          ) : section === "audit" ? (
            <AuditView events={auditEvents} />
          ) : (
            <SettingsView
              clinic={currentClinic}
              userEmail={session.user.email ?? ""}
              role={role}
              online={online}
            />
          )}
        </div>
      </main>
    </div>
  );
}

function SetupRequired() {
  return (
    <main className="setup-wrap">
      <div className="setup-card">
        <div className="brand">
          <span className="brand-mark"><IconBrand /></span>
          DentalClinics
        </div>
        <h1>Connect your Supabase project</h1>
        <p className="muted">Add these environment variables to enable secure cloud sign-in and multi-clinic sync:</p>
        <code className="env-code">VITE_SUPABASE_URL</code>
        <code className="env-code">VITE_SUPABASE_PUBLISHABLE_KEY</code>
        <p className="muted small">Use the publishable/anon key only. Never put a service-role key in the browser.</p>
      </div>
    </main>
  );
}