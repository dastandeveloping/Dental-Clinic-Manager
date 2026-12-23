import type { ClinicSubscription, CurrencyCode, Patient } from "./types";

export function formatCurrency(amount: number, currency: CurrencyCode = "USD"): string {
  if (currency === "IQD") {
    return `${Math.round(amount).toLocaleString("en-US")} IQD`;
  }
  return new Intl.NumberFormat("en-US", {
    style: "currency",
    currency: "USD",
    minimumFractionDigits: amount % 1 === 0 ? 0 : 2,
    maximumFractionDigits: 2,
  }).format(amount);
}

export function formatDate(value: string | null | undefined): string {
  if (!value) return "—";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return "—";
  return d.toLocaleDateString("en-US", { year: "numeric", month: "short", day: "numeric" });
}

export function formatDateTime(value: string | null | undefined): string {
  if (!value) return "—";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return "—";
  return d.toLocaleString("en-US", {
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

export function daysUntil(value: string | null | undefined): number | null {
  if (!value) return null;
  const target = new Date(value).getTime();
  if (Number.isNaN(target)) return null;
  return Math.ceil((target - Date.now()) / (24 * 60 * 60 * 1000));
}

export function isSubscriptionWritable(sub: ClinicSubscription | null, isOwner: boolean): boolean {
  if (isOwner) return true;
  if (!sub) return true;
  if (sub.status === "ACTIVE" || sub.status === "PAST_DUE") return true;
  if (sub.status === "TRIALING") {
    if (!sub.trial_ends_at) return true;
    const graceMs = 3 * 24 * 60 * 60 * 1000;
    return new Date(sub.trial_ends_at).getTime() > Date.now() - graceMs;
  }
  return false;
}

export function toLocalDateTimeInput(iso?: string): string {
  const d = iso ? new Date(iso) : new Date(Date.now() + 60 * 60 * 1000);
  if (Number.isNaN(d.getTime())) return "";
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function toDateInput(iso: string | null | undefined): string {
  if (!iso) return "";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  return d.toISOString().slice(0, 10);
}

export function exportPatientsCsv(patients: Patient[], clinicName: string): void {
  const header = ["Patient Code", "Full Name", "Phone", "Second Phone", "Email", "Gender", "DOB", "Address", "Notes", "Created"];
  const escape = (val: string | null | undefined) => {
    const s = String(val ?? "");
    return /[",\n\r]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
  };
  const rows = patients.map(p => [
    p.patient_code,
    p.full_name,
    p.phone,
    p.second_phone,
    p.email,
    p.gender,
    p.date_of_birth ?? "",
    p.address,
    p.notes,
    p.created_at,
  ].map(escape).join(","));
  const csv = [header.join(","), ...rows].join("\n");
  const blob = new Blob([csv], { type: "text/csv;charset=utf-8;" });
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = `${clinicName.toLowerCase().replace(/[^a-z0-9]+/g, "-") || "clinic"}-patients.csv`;
  link.click();
  URL.revokeObjectURL(url);
}
