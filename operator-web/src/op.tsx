import React, { createContext, useContext } from 'react';
import { ApiError } from './lib/api';
import { useAuth } from './lib/auth';
import { useAsync } from './ui/components';

export interface Operator {
  id: number; name: string; legalName?: string; contactPhone: string; email?: string; gstNumber?: string;
  status: string; statusReason?: string; supportsTransfer: boolean; ratingAvg: number; ratingCount: number; createdAt: string; approvedAt?: string;
}
export interface OperatorCtx { operator: Operator; staffRole: string; reload: () => void }

const Ctx = createContext<OperatorCtx | null>(null);

/** Loads GET /api/operator/me. A 403 means: not staff yet, or the operator is not approved. */
export function useOperatorMe() {
  const { api } = useAuth();
  return useAsync(async () => {
    try {
      const me = await api.get<{ operator: Operator; staffRole: string }>('/api/operator/me');
      return { me, denied: null as string | null };
    } catch (e) {
      if (e instanceof ApiError && e.status === 403) return { me: null, denied: e.message };
      throw e;
    }
  }, []);
}

export function OperatorProvider({ value, children }: { value: OperatorCtx; children: React.ReactNode }) {
  return <Ctx.Provider value={value}>{children}</Ctx.Provider>;
}

export function useOperator(): OperatorCtx {
  const v = useContext(Ctx);
  if (!v) throw new Error('useOperator outside OperatorProvider');
  return v;
}

/** True when the signed-in staff member has one of these staff roles. */
export function useStaffCan(roles: string[]) {
  const v = useContext(Ctx);
  return !!v && roles.includes(v.staffRole);
}

export function RequireStaff({ roles, children }: { roles: string[]; children: React.ReactNode }) {
  const ok = useStaffCan(roles);
  if (!ok) return <div className="card card-pad" role="alert"><h2>No permission</h2><p className="muted">Your staff role cannot open this page.</p></div>;
  return <>{children}</>;
}
