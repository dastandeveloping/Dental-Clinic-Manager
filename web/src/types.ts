export type UserRole = "OWNER" | "MANAGER" | "DENTIST" | "MEMBER";

export type NavSection =
  | "overview"
  | "patients"
  | "appointments"
  | "invoices"
  | "team"
  | "billing"
  | "audit"
  | "settings";

export interface Clinic {
  id: string;
  name: string;
  created_at: string;
}

export interface Membership {
  id: string;
  clinic_id: string;
  user_id?: string;
  role: "MANAGER" | "DENTIST";
  full_name: string;
  email: string;
  phone: string;
  specialty: string;
  active: boolean;
  created_at?: string;
}

export type PlanCode = "TRIAL" | "STARTER" | "PRO" | "ENTERPRISE";
export type SubscriptionStatus = "TRIALING" | "ACTIVE" | "PAST_DUE" | "READ_ONLY" | "SUSPENDED";
export type BillingCycle = "MONTHLY" | "ANNUAL" | "CUSTOM";

export interface ClinicSubscription {
  clinic_id: string;
  plan_code: PlanCode;
  status: SubscriptionStatus;
  billing_cycle: BillingCycle;
  monthly_price_usd: number;
  max_dentists: number;
  max_patients: number;
  trial_ends_at: string | null;
  current_period_end: string | null;
  payment_reference: string;
  notes: string;
  updated_at?: string;
}

export interface Patient {
  id: string;
  clinic_id: string;
  patient_code: string;
  full_name: string;
  date_of_birth: string | null;
  gender: "" | "MALE" | "FEMALE" | "OTHER";
  phone: string;
  second_phone: string;
  email: string;
  address: string;
  notes: string;
  assigned_dentist_id: string | null;
  created_at: string;
  updated_at?: string;
  archived_at: string | null;
}

export type AppointmentStatus = "SCHEDULED" | "CONFIRMED" | "COMPLETED" | "CANCELLED" | "NO_SHOW";

export interface Appointment {
  id: string;
  clinic_id: string;
  patient_id: string | null;
  patient_name: string;
  dentist_id: string | null;
  title: string;
  starts_at: string;
  duration_minutes: number;
  status: AppointmentStatus;
  notes: string;
  created_at: string;
}

export type CurrencyCode = "USD" | "IQD";
export type InvoiceStatus = "UNPAID" | "PARTIAL" | "PAID" | "VOID";

export interface Invoice {
  id: string;
  clinic_id: string;
  patient_id: string | null;
  patient_name: string;
  description: string;
  currency: CurrencyCode;
  total_amount: number;
  paid_amount: number;
  status: InvoiceStatus;
  notes: string;
  issued_at: string;
}

export interface ClinicInvitation {
  id: string;
  clinic_id: string;
  role: "MANAGER" | "DENTIST";
  email: string;
  full_name: string;
  expires_at: string;
  redeemed_at: string | null;
  revoked_at: string | null;
  created_at: string;
}

export interface JoinRequest {
  id: string;
  clinic_id: string;
  full_name: string;
  email: string;
  phone: string;
  specialty: string;
  status: "PENDING" | "APPROVED" | "REJECTED";
  decision_note: string;
  created_at: string;
}

export interface AuditEvent {
  id: string;
  clinic_id: string | null;
  actor_id: string | null;
  action: string;
  target_type: string;
  target_id: string;
  metadata: Record<string, unknown>;
  created_at: string;
}
