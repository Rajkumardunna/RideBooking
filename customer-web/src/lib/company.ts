import type { AppConfig } from './auth';

/**
 * Business details for the website footer, About, Contact and policy pages. They come from app-config
 * (Admin > Settings: company.legal_name, company.address, support.email, support.phone, support.hours,
 * company.refund_days, company.grievance_officer). A value that is not set yet is returned with missing = true,
 * so the page shows a clearly marked placeholder instead of a made-up value.
 */
export interface CompanyField { value: string; missing: boolean }

export interface Company {
  legalName: CompanyField;
  address: CompanyField;
  email: CompanyField;
  phone: CompanyField;
  hours: CompanyField;
  refundDays: string;
  grievanceOfficer: CompanyField;
}

const PLACEHOLDER: Record<string, string> = {
  legalName: 'Business legal name (to be added)',
  address: 'Registered business address (to be added)',
  email: 'Support email (to be added)',
  phone: 'Support phone number (to be added)',
  hours: 'Support hours (to be added)',
  grievanceOfficer: 'Grievance officer name (to be added)',
};

function field(v: string | undefined, key: string): CompanyField {
  const value = (v ?? '').trim();
  return value ? { value, missing: false } : { value: PLACEHOLDER[key], missing: true };
}

export function companyFrom(config: AppConfig): Company {
  const c = config.company ?? {};
  return {
    legalName: field(c.legalName, 'legalName'),
    address: field(c.address, 'address'),
    email: field(c.email, 'email'),
    phone: field(c.phone ?? config.supportPhone, 'phone'),
    hours: field(c.hours, 'hours'),
    refundDays: (c.refundDays ?? '').trim() || '5-7',
    grievanceOfficer: field(c.grievanceOfficer, 'grievanceOfficer'),
  };
}

export interface RefundTier { hoursBeforeMin: number; refundPercent: number }

/** Platform defaults (V2_1__bus_defaults.sql), used only until the server's list has loaded or when it fails. */
export const DEFAULT_REFUND_TIERS: RefundTier[] = [
  { hoursBeforeMin: 48, refundPercent: 90 }, { hoursBeforeMin: 24, refundPercent: 75 },
  { hoursBeforeMin: 12, refundPercent: 50 }, { hoursBeforeMin: 4, refundPercent: 25 }, { hoursBeforeMin: 0, refundPercent: 0 },
];

/** "48 hours or more", "24 to 48 hours", ..., "Less than 4 hours". Tiers are sorted from most hours to least. */
export function tierRows(tiers: RefundTier[]): { label: string; short: string; refundPercent: number }[] {
  const sorted = [...tiers].sort((a, b) => b.hoursBeforeMin - a.hoursBeforeMin);
  return sorted.map((t, i) => {
    const upper = i === 0 ? null : sorted[i - 1].hoursBeforeMin;
    if (upper === null) return { label: `${t.hoursBeforeMin} hours or more`, short: `${t.hoursBeforeMin} h+`, refundPercent: t.refundPercent };
    if (t.hoursBeforeMin === 0) return { label: `Less than ${upper} hours`, short: `Under ${upper} h`, refundPercent: t.refundPercent };
    return { label: `${t.hoursBeforeMin} to ${upper} hours`, short: `${t.hoursBeforeMin}–${upper} h`, refundPercent: t.refundPercent };
  });
}
