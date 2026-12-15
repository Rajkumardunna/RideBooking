import { useState } from 'react';
import { query } from '../lib/api';
import { useAuth } from '../lib/auth';
import { Modal, PageHeader, SelectField, StatusBadge, TextArea, TextField, dateTime, errorText, useAsync, useToast } from '../ui/components';
import { ActionButton, ApiTable } from '../ui/resource';
import { AdminUser, CreateStaffDialog, RolesDialog, STAFF_ROLE_LABELS } from './UsersPages';

const ADMIN_ROLE_ORDER = ['SUPER_ADMIN', 'CITY_ADMIN', 'SUPPORT_ADMIN'];

/** "City Admin" etc. for the admin roles of an account (CUSTOMER and others are left out). */
export function adminRoleNames(roles: string[]): string[] {
  return ADMIN_ROLE_ORDER.filter((r) => roles.includes(r)).map((r) => STAFF_ROLE_LABELS[r]);
}

/**
 * Admin User Management (Super Admin only; the server checks every call again). Creates City Admin and Support Admin
 * accounts, edits their details, roles and cities, and activates, deactivates, suspends or resets their access.
 * No password is ever typed or shown here: new and reset accounts set their own with Forgot password (OTP).
 */
export function AdminUsersPage() {
  const { api, user: me } = useAuth();
  const { data: cities } = useAsync(() => api.get<{ id: number; name: string }[]>('/api/admin/cities'), []);
  const cityName = (id: number) => cities?.find((c) => c.id === id)?.name ?? `City ${id}`;
  const [q, setQ] = useState('');
  const [role, setRole] = useState('');
  const [status, setStatus] = useState('');
  const [search, setSearch] = useState({ q: '', role: '', status: '' });
  const [tick, setTick] = useState(0);
  const [creating, setCreating] = useState(false);
  const [editRoles, setEditRoles] = useState<AdminUser | null>(null);
  const [editDetails, setEditDetails] = useState<AdminUser | null>(null);
  const refresh = () => setTick(tick + 1);

  return (
    <>
      <PageHeader title="Admin User Management"
        subtitle="Create and manage City Admin and Support Admin accounts. Everyone signs in on this one admin portal; the role decides what they see."
        actions={<button className="btn btn-primary" onClick={() => setCreating(true)}>Create admin account</button>} />
      <div className="card" style={{ marginBottom: 16 }}>
        <div className="card-pad small muted">
          <b>Super Admin</b>: the whole platform. <b>City Admin</b>: only the cities assigned here.
          <b> Support Admin</b>: support functions only (customers, bookings, refunds list, SOS, tickets).
          New accounts and reset accounts set their own password with <b>Forgot password</b> (an OTP to their own mobile).
          Every change needs a reason and is kept in the audit log.
        </div>
      </div>
      <div className="card">
        <form className="card-head filters" onSubmit={(e) => { e.preventDefault(); setSearch({ q, role, status }); }}>
          <TextField label="Name or mobile" value={q} onChange={setQ} />
          <SelectField label="Role" value={role} onChange={setRole} options={[{ value: '', label: 'Any admin role' },
            ...ADMIN_ROLE_ORDER.map((r) => ({ value: r, label: STAFF_ROLE_LABELS[r] }))]} />
          <SelectField label="Status" value={status} onChange={setStatus} options={[{ value: '', label: 'Any' },
            { value: 'ACTIVE', label: 'Active' }, { value: 'DEACTIVATED', label: 'Deactivated' }, { value: 'SUSPENDED', label: 'Suspended' }]} />
          <button className="btn btn-primary" type="submit">Search</button>
        </form>
        <ApiTable<AdminUser>
          caption="Admin accounts"
          refreshKey={tick + JSON.stringify(search)}
          path={(page) => '/api/admin/users/admins' + query({ ...search, page })}
          columns={[
            { key: 'name', header: 'Name', render: (r) => <><div style={{ fontWeight: 600 }}>{r.user.fullName}</div>{r.user.email && <div className="small muted">{r.user.email}</div>}</> },
            { key: 'phone', header: 'Mobile', render: (r) => r.user.phone },
            { key: 'roles', header: 'Admin role', render: (r) => <div className="row">{adminRoleNames(r.user.roles).map((x) => <span key={x} className="badge badge-accent">{x}</span>)}</div> },
            { key: 'cities', header: 'Cities', render: (r) => r.adminCityIds.length ? r.adminCityIds.map(cityName).join(', ') : (r.user.roles.includes('SUPER_ADMIN') ? 'All' : '—') },
            { key: 'status', header: 'Status', render: (r) => <><StatusBadge value={r.status} />{r.status !== 'ACTIVE' && r.suspensionReason && <div className="small muted">{r.suspensionReason}</div>}</> },
            { key: 'created', header: 'Created', render: (r) => dateTime(r.createdAt) },
            { key: 'act', header: 'Actions', render: (r) => r.status === 'DELETED' ? <span className="muted small">Deleted</span> : (
              <div className="row" style={{ gap: 6 }}>
                <button className="btn btn-sm" onClick={() => setEditDetails(r)}>Edit details</button>
                <button className="btn btn-sm" onClick={() => setEditRoles(r)}>Roles &amp; cities</button>
                {r.user.id !== me?.id && <AccountActions row={r} onDone={refresh} />}
              </div>
            ) },
          ]}
        />
      </div>
      {creating && <CreateStaffDialog onClose={() => setCreating(false)} onSaved={() => { setCreating(false); refresh(); }} />}
      {editRoles && <RolesDialog row={editRoles} onClose={() => setEditRoles(null)} onSaved={() => { setEditRoles(null); refresh(); }} />}
      {editDetails && <DetailsDialog row={editDetails} onClose={() => setEditDetails(null)} onSaved={() => { setEditDetails(null); refresh(); }} />}
    </>
  );
}

/** Activate / deactivate / suspend / reset access for one admin account (never your own). */
function AccountActions({ row, onDone }: { row: AdminUser; onDone: () => void }) {
  const { api } = useAuth();
  const id = row.user.id;
  return (
    <>
      {row.status === 'ACTIVE' ? (
        <>
          <ActionButton label="Deactivate" danger description="Switches the account off (for example, the person left). They are signed out on all devices and cannot sign in until activated."
            run={(reason) => api.post(`/api/admin/users/${id}/deactivate`, { reason })} onDone={onDone} />
          <ActionButton label="Suspend" danger description="Blocks the account while something is checked. They are signed out on all devices and cannot sign in until activated."
            run={(reason) => api.post(`/api/admin/users/${id}/suspend`, { reason })} onDone={onDone} />
          <ActionButton label="Reset access" description="Their current password stops working and they are signed out everywhere. They set a new password with Forgot password (OTP to their mobile). No password is shown to you."
            run={(reason) => api.post(`/api/admin/users/${id}/reset-access`, { reason })} onDone={onDone} />
        </>
      ) : (
        <ActionButton label="Activate" description="The account can sign in again with its existing password."
          run={(reason) => api.post(`/api/admin/users/${id}/reactivate`, { reason })} onDone={onDone} />
      )}
    </>
  );
}

/** Name and email of an admin account. The mobile number is the sign-in identity and is not changed here. */
function DetailsDialog({ row, onClose, onSaved }: { row: AdminUser; onClose: () => void; onSaved: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const [fullName, setFullName] = useState(row.user.fullName);
  const [email, setEmail] = useState(row.user.email ?? '');
  const [reason, setReason] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);
  const save = async () => {
    const e: Record<string, string> = {};
    if (fullName.trim().length < 2) e.fullName = 'Enter the full name';
    if (email && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) e.email = 'Enter a valid email';
    if (reason.trim().length < 3) e.reason = 'Please write a reason';
    setErrors(e);
    if (Object.keys(e).length || busy) return;
    setBusy(true);
    try {
      await api.put(`/api/admin/users/${row.user.id}/details`, { fullName: fullName.trim(), email: email.trim(), reason: reason.trim() });
      toast('Details updated');
      onSaved();
    } catch (err) {
      setErrors({ form: errorText(err) });
    } finally {
      setBusy(false);
    }
  };
  return (
    <Modal title={'Edit details – ' + row.user.fullName} onClose={onClose}
      footer={<><button className="btn" onClick={onClose}>Cancel</button><button className="btn btn-primary" disabled={busy} onClick={save}>{busy ? 'Saving…' : 'Save details'}</button></>}>
      <div className="stack">
        {errors.form && <div className="alert alert-bad" role="alert">{errors.form}</div>}
        <TextField label="Mobile number (sign-in, cannot be changed here)" value={row.user.phone} onChange={() => undefined} disabled />
        <TextField label="Full name" value={fullName} onChange={setFullName} autoComplete="off" error={errors.fullName} />
        <TextField label="Email (optional)" type="email" value={email} onChange={setEmail} inputMode="email" autoComplete="off" error={errors.email} />
        <TextArea label="Reason (required, kept in the audit log)" value={reason} onChange={setReason} error={errors.reason} />
      </div>
    </Modal>
  );
}
