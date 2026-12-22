import { useState } from 'react';
import { Link } from 'react-router-dom';
import { query } from '../lib/api';
import { useAuth, useCan } from '../lib/auth';
import { SUPER, SUPPORT } from '../nav';
import { Check, Modal, PageHeader, ReasonDialog, SelectField, TextArea, TextField, StatusBadge, dateTime, errorText, useAsync, useToast } from '../ui/components';
import { ActionButton, ApiTable } from '../ui/resource';

export interface AdminUser {
  user: { id: number; phone: string; email?: string; fullName: string; gender?: string; dateOfBirth?: string | null; roles: string[]; testAccount?: boolean };
  status: string; suspensionReason?: string; createdAt: string; adminCityIds: number[];
}

/** Customers (and any user) list with suspend / reactivate. */
export function CustomersPage({ role = 'CUSTOMER', title = 'Customers' }: { role?: string; title?: string }) {
  const { api } = useAuth();
  const canSuspend = useCan(SUPER, SUPPORT);
  const canChangePhone = useCan(SUPER);
  const [changePhone, setChangePhone] = useState<AdminUser | null>(null);
  const [changeDob, setChangeDob] = useState<AdminUser | null>(null);
  const [q, setQ] = useState('');
  const [status, setStatus] = useState('');
  const [search, setSearch] = useState({ q: '', status: '' });
  const [tick, setTick] = useState(0);
  // Platform-wide counts are for Super and Support Admin; a City Admin sees only people of their cities.
  const { data: stats } = useAsync(() => (canSuspend ? api.get<Record<string, number>>('/api/admin/users/stats') : Promise.resolve(null)), [tick]);
  return (
    <>
      <PageHeader title={title} subtitle={canSuspend ? 'Search accounts, see status, suspend or reactivate. Suspension logs the user out at once.' : 'Drivers and riders of your cities. Ask Support or Super Admin to suspend an account.'} />
      {stats && (
        <div className="row" style={{ marginBottom: 14 }}>
          <span className="badge">Total {stats.total}</span>
          <span className="badge badge-ok">Active {stats.active}</span>
          <span className="badge badge-bad">Suspended {stats.suspended}</span>
          <span className="badge">Deleted {stats.deleted}</span>
        </div>
      )}
      <div className="card">
        <form className="card-head filters" onSubmit={(e) => { e.preventDefault(); setSearch({ q, status }); }}>
          <TextField label="Name or mobile" value={q} onChange={setQ} />
          <SelectField label="Status" value={status} onChange={setStatus} options={[
            { value: '', label: 'Any' }, { value: 'ACTIVE', label: 'Active' }, { value: 'SUSPENDED', label: 'Suspended' }, { value: 'DELETED', label: 'Deleted' }]} />
          <button className="btn btn-primary" type="submit">Search</button>
        </form>
        <ApiTable<AdminUser>
          caption={title}
          refreshKey={tick}
          path={(page) => '/api/admin/users' + query({ q: search.q, status: search.status, role, page })}
          columns={[
            { key: 'name', header: 'Name', render: (r) => <><div style={{ fontWeight: 600 }}>{r.user.fullName}</div>{r.user.testAccount && <span className="badge badge-warn">test account</span>}</> },
            { key: 'phone', header: 'Mobile', render: (r) => r.user.phone },
            { key: 'roles', header: 'Roles', render: (r) => <div className="row">{r.user.roles.map((x) => <span key={x} className="badge">{x.replace('_', ' ')}</span>)}</div> },
            { key: 'status', header: 'Status', render: (r) => <><StatusBadge value={r.status} />{r.suspensionReason && <div className="small muted">{r.suspensionReason}</div>}</> },
            { key: 'created', header: 'Joined', render: (r) => dateTime(r.createdAt) },
            { key: 'act', header: '', render: (r) => canSuspend && r.status !== 'DELETED' && (
              <div className="row" style={{ gap: 6 }}>
                {r.status === 'SUSPENDED'
                  ? <ActionButton label="Reactivate" run={(reason) => api.post(`/api/admin/users/${r.user.id}/reactivate`, { reason })} onDone={() => setTick(tick + 1)} />
                  : <ActionButton label="Suspend" danger description="The user is logged out on all devices and cannot log in until reactivated. Confirmed bookings are not cancelled."
                      run={(reason) => api.post(`/api/admin/users/${r.user.id}/suspend`, { reason })} onDone={() => setTick(tick + 1)} />}
                <button className="btn btn-sm" onClick={() => setChangeDob(r)}>Date of birth</button>
                {canChangePhone && <button className="btn btn-sm" onClick={() => setChangePhone(r)}>Change mobile</button>}
              </div>
            ) },
          ]}
        />
      </div>
      {changeDob && <DateOfBirthDialog row={changeDob} onClose={() => setChangeDob(null)} onSaved={() => { setChangeDob(null); setTick(tick + 1); }} />}
      {changePhone && <ChangePhoneDialog row={changePhone} onClose={() => setChangePhone(null)} onSaved={() => { setChangePhone(null); setTick(tick + 1); }} />}
    </>
  );
}

/** Correct a date of birth: customers cannot change it themselves once it is saved, because the birthday offer uses it. */
export function DateOfBirthDialog({ row, onClose, onSaved }: { row: AdminUser; onClose: () => void; onSaved: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const [dob, setDob] = useState(row.user.dateOfBirth ?? '');
  return (
    <ReasonDialog title={'Date of birth – ' + row.user.fullName} onCancel={onClose}
      description="Check a proof of age before you change it. Leave the date empty to let the person enter it again. A birthday offer already used this year stays used."
      onConfirm={async (reason) => {
        await api.put(`/api/admin/users/${row.user.id}/date-of-birth`, { dateOfBirth: dob || null, reason });
        toast('Date of birth saved');
        onSaved();
      }}>
      <TextField label="Date of birth" type="date" value={dob} onChange={setDob} />
      <div className="small muted">Saved now: {row.user.dateOfBirth ? row.user.dateOfBirth.split('-').reverse().join('-') : 'not given'}</div>
    </ReasonDialog>
  );
}

const ADMIN_ROLES = ['SUPER_ADMIN', 'CITY_ADMIN', 'SUPPORT_ADMIN'];

/** Roles & permissions: give admin roles and City Admin cities. DRIVER/OPERATOR come from approval flows. */
export function RolesPage() {
  const { api } = useAuth();
  const { data: cities } = useAsync(() => api.get<{ id: number; name: string }[]>('/api/admin/cities'), []);
  const cityName = (id: number) => cities?.find((c) => c.id === id)?.name ?? `City ${id}`;
  const [q, setQ] = useState('');
  const [search, setSearch] = useState('');
  const [tick, setTick] = useState(0);
  const [edit, setEdit] = useState<AdminUser | null>(null);
  return (
    <>
      <PageHeader title="Roles & Permissions" subtitle="Give or remove admin roles on any account. New admin accounts are created in Admin User Management. City Admins only see their cities. Driver and Operator roles are given by their approval screens."
        actions={<Link className="btn btn-primary" to="/admin-users">Admin User Management</Link>} />
      <div className="card" style={{ marginBottom: 16 }}>
        <div className="card-pad small muted">
          <b>Super Admin</b>: everything. <b>City Admin</b>: only assigned cities (drivers, rides, service areas, local pricing).
          <b> Support Admin</b>: customers, bookings, payments (read), refunds list, SOS, support tickets; only in the cities ticked for them, or all cities when none is ticked.
        </div>
      </div>
      <div className="card">
        <form className="card-head filters" onSubmit={(e) => { e.preventDefault(); setSearch(q); }}>
          <TextField label="Name or mobile" value={q} onChange={setQ} />
          <button className="btn btn-primary" type="submit">Search</button>
        </form>
        <ApiTable<AdminUser>
          refreshKey={tick + search}
          path={(page) => '/api/admin/users' + query({ q: search, page })}
          columns={[
            { key: 'name', header: 'Name', render: (r) => r.user.fullName },
            { key: 'phone', header: 'Mobile', render: (r) => r.user.phone },
            { key: 'roles', header: 'Roles', render: (r) => <div className="row">{r.user.roles.map((x) => <span key={x} className={'badge' + (ADMIN_ROLES.includes(x) ? ' badge-accent' : '')}>{x.replace('_', ' ')}</span>)}</div> },
            { key: 'cities', header: 'Admin cities', render: (r) => ADMIN_ROLES.some((x) => r.user.roles.includes(x)) ? staffCitiesText(r.user.roles, r.adminCityIds, cityName) : '—' },
            { key: 'act', header: '', render: (r) => <button className="btn btn-sm" onClick={() => setEdit(r)}>Edit roles</button> },
          ]}
        />
      </div>
      {edit && <RolesDialog row={edit} onClose={() => setEdit(null)} onSaved={() => { setEdit(null); setTick(tick + 1); }} />}
    </>
  );
}

export function RolesDialog({ row, onClose, onSaved }: { row: AdminUser; onClose: () => void; onSaved: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const { data: cities } = useAsync(() => api.get<{ id: number; name: string }[]>('/api/admin/cities'), []);
  const [roles, setRoles] = useState<string[]>(row.user.roles);
  const [cityIds, setCityIds] = useState<number[]>(row.adminCityIds);
  const [reason, setReason] = useState('');
  const [err, setErr] = useState('');
  const toggle = (r: string, on: boolean) => setRoles(on ? [...roles, r] : roles.filter((x) => x !== r));
  const save = async () => {
    if (reason.trim().length < 3) { setErr('Please write a reason'); return; }
    if (roles.includes('CITY_ADMIN') && cityIds.length === 0) { setErr('City Admin needs at least one city'); return; }
    try {
      await api.put(`/api/admin/users/${row.user.id}/roles`, { roles, cityIds: staffCityIds(roles, cityIds), reason: reason.trim() });
      toast('Roles updated');
      onSaved();
    } catch (e) { setErr(errorText(e)); }
  };
  return (
    <Modal title={'Roles – ' + row.user.fullName} onClose={onClose} footer={<><button className="btn" onClick={onClose}>Cancel</button><button className="btn btn-primary" onClick={save}>Save roles</button></>}>
      <div className="stack">
        {err && <div className="alert alert-bad" role="alert">{err}</div>}
        <div className="row">
          {ADMIN_ROLES.map((r) => <Check key={r} label={r.replace('_', ' ')} checked={roles.includes(r)} onChange={(on) => toggle(r, on)} />)}
        </div>
        <div className="small muted">Customer role is always kept. Driver / Operator: {['DRIVER', 'OPERATOR'].filter((r) => roles.includes(r)).join(', ') || 'none'} (changed only through approvals).</div>
        <StaffCitiesField roles={roles} cities={cities} cityIds={cityIds} onChange={setCityIds} />
        <TextArea label="Reason (required)" value={reason} onChange={setReason} />
      </div>
    </Modal>
  );
}

export const STAFF_ROLE_LABELS: Record<string, string> = { SUPER_ADMIN: 'Super Admin', CITY_ADMIN: 'City Admin', SUPPORT_ADMIN: 'Support Admin' };

/**
 * Which city list an admin keeps (server rule): Super Admin works on all cities (no list); City Admin needs at least
 * one city; Support Admin may get cities (only those cities) or none (all cities).
 */
export function staffCityMode(roles: string[]): 'none' | 'required' | 'optional' {
  if (roles.includes('SUPER_ADMIN')) return 'none';
  if (roles.includes('CITY_ADMIN')) return 'required';
  if (roles.includes('SUPPORT_ADMIN')) return 'optional';
  return 'none';
}

/** The cities to send for these roles: none for Super Admin or non-admin roles. */
export function staffCityIds(roles: string[], cityIds: number[]): number[] {
  return staffCityMode(roles) === 'none' ? [] : cityIds;
}

/** "Hyderabad, Vijayawada", "All cities" or "—" for the Cities column. */
export function staffCitiesText(roles: string[], cityIds: number[], cityName: (id: number) => string): string {
  if (roles.includes('SUPER_ADMIN')) return 'All cities';
  if (cityIds.length) return cityIds.map(cityName).join(', ');
  return roles.includes('SUPPORT_ADMIN') && !roles.includes('CITY_ADMIN') ? 'All cities' : '—';
}

/** City checkboxes for City Admin (required) and Support Admin (optional: none = all cities). Hidden for Super Admin. */
export function StaffCitiesField({ roles, cities, cityIds, onChange, error }: {
  roles: string[]; cities: { id: number; name: string }[] | null | undefined; cityIds: number[];
  onChange: (ids: number[]) => void; error?: string;
}) {
  const mode = staffCityMode(roles);
  if (mode === 'none') return null;
  const both = roles.includes('CITY_ADMIN') && roles.includes('SUPPORT_ADMIN');
  const legend = mode === 'required' ? (both ? 'Cities this City Admin / Support Admin manages' : 'Cities this City Admin manages')
    : 'Cities this Support Admin works on';
  return (
    <fieldset className="card card-pad" style={{ border: '1px solid var(--border)' }}>
      <legend className="small">{legend}</legend>
      <div className="row">
        {(cities ?? []).map((c) => <Check key={c.id} label={c.name} checked={cityIds.includes(c.id)}
          onChange={(on) => onChange(on ? [...cityIds, c.id] : cityIds.filter((x) => x !== c.id))} />)}
      </div>
      {mode === 'optional' && <div className="small muted">{cityIds.length
        ? 'This Support Admin sees tickets, SOS, reports, payments and people of these cities only.'
        : 'No city ticked: this Support Admin works on all cities.'}</div>}
      {error && <div className="alert alert-bad small" role="alert">{error}</div>}
    </fieldset>
  );
}

/** Super Admin creates an account for new admin staff. No password is set here: the person sets their own with Forgot password. */
export function CreateStaffDialog({ onClose, onSaved }: { onClose: () => void; onSaved: () => void }) {
  const { api } = useAuth();
  const toast = useToast();
  const { data: cities } = useAsync(() => api.get<{ id: number; name: string }[]>('/api/admin/cities'), []);
  const [phone, setPhone] = useState('');
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [role, setRole] = useState('CITY_ADMIN');
  const [cityIds, setCityIds] = useState<number[]>([]);
  const [reason, setReason] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);
  const save = async () => {
    const e: Record<string, string> = {};
    if (!/^[6-9][0-9]{9}$/.test(phone)) e.phone = 'Enter a valid 10-digit mobile number';
    if (fullName.trim().length < 2) e.fullName = 'Enter the full name';
    if (email && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) e.email = 'Enter a valid email';
    if (role === 'CITY_ADMIN' && cityIds.length === 0) e.cities = 'City Admin needs at least one city';
    if (reason.trim().length < 3) e.reason = 'Please write a reason';
    setErrors(e);
    if (Object.keys(e).length || busy) return;
    setBusy(true);
    try {
      await api.post('/api/admin/users/staff', { phone, fullName: fullName.trim(), email: email.trim(), roles: [role],
        cityIds: staffCityIds([role], cityIds), reason: reason.trim() });
      toast(`${STAFF_ROLE_LABELS[role]} account created. They set their own password with Forgot password on this admin portal.`);
      onSaved();
    } catch (err) {
      setErrors({ form: errorText(err) });
    } finally {
      setBusy(false);
    }
  };
  return (
    <Modal title="Create staff account" onClose={onClose}
      footer={<><button className="btn" onClick={onClose}>Cancel</button><button className="btn btn-primary" disabled={busy} onClick={save}>{busy ? 'Creating…' : 'Create account'}</button></>}>
      <div className="stack">
        {errors.form && <div className="alert alert-bad" role="alert">{errors.form}</div>}
        <div className="small muted">For a new City Admin, Support Admin or Super Admin. No password is created or shown: the person opens this admin portal,
          chooses <b>Forgot password</b> and sets their own with an OTP sent to this mobile number. Someone who already has a RideBooking
          account gets the role with <b>Roles &amp; cities</b>.</div>
        <TextField label="Mobile number" value={phone} onChange={(v) => setPhone(v.replace(/[^0-9]/g, '').slice(0, 10))} inputMode="numeric" autoComplete="off" error={errors.phone} />
        <TextField label="Full name" value={fullName} onChange={setFullName} autoComplete="off" error={errors.fullName} />
        <TextField label="Email (optional)" type="email" value={email} onChange={setEmail} inputMode="email" autoComplete="off" error={errors.email} />
        <SelectField label="Role" value={role} onChange={setRole} options={Object.entries(STAFF_ROLE_LABELS).map(([value, label]) => ({ value, label }))} />
        <StaffCitiesField roles={[role]} cities={cities} cityIds={cityIds} onChange={setCityIds} error={errors.cities} />
        <TextArea label="Reason (required, kept in the audit log)" value={reason} onChange={setReason} error={errors.reason} />
      </div>
    </Modal>
  );
}

/**
 * Change the sign-in mobile number of an account (Super Admin only; the server checks again). A code goes to the NEW
 * number and must be entered here, so a mistyped number can never lock anyone out. The old number stops working at
 * once and the person is signed out everywhere. Changing your own number also needs your current password, and you
 * are signed out afterwards to sign in again with the new number.
 */
export function ChangePhoneDialog({ row, onClose, onSaved }: { row: AdminUser; onClose: () => void; onSaved: () => void }) {
  const { api, user: me, logout } = useAuth();
  const toast = useToast();
  const self = row.user.id === me?.id;
  const [newPhone, setNewPhone] = useState('');
  const [sentTo, setSentTo] = useState('');
  const [testOtp, setTestOtp] = useState<string | null>(null);
  const [otp, setOtp] = useState('');
  const [reason, setReason] = useState('');
  const [password, setPassword] = useState('');
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);
  const phone = newPhone.trim();

  const sendCode = async () => {
    if (!/^[6-9][0-9]{9}$/.test(phone)) { setErrors({ newPhone: 'Enter a valid 10-digit mobile number' }); return; }
    if (phone === row.user.phone) { setErrors({ newPhone: 'This is already their mobile number' }); return; }
    if (busy) return;
    setBusy(true);
    setErrors({});
    try {
      const r = await api.post<{ testOtp?: string | null; validMinutes?: number }>(`/api/admin/users/${row.user.id}/phone/send-otp`, { newPhone: phone });
      setSentTo(phone);
      setTestOtp(r?.testOtp ?? null);
      setOtp('');
      toast('Code sent to the new number');
    } catch (err) {
      setErrors({ form: errorText(err) });
    } finally {
      setBusy(false);
    }
  };

  const change = async () => {
    const e: Record<string, string> = {};
    if (!/^[0-9]{4,8}$/.test(otp.trim())) e.otp = 'Enter the code sent to the new number';
    if (reason.trim().length < 3) e.reason = 'Please write a reason';
    if (self && !password) e.password = 'Enter your current password';
    setErrors(e);
    if (Object.keys(e).length || busy) return;
    setBusy(true);
    try {
      await api.put(`/api/admin/users/${row.user.id}/phone`, { newPhone: sentTo, otp: otp.trim(), reason: reason.trim(),
        ...(self ? { currentPassword: password } : {}) });
      if (self) {
        toast('Your mobile number is changed. Sign in again with the new number.');
        await logout();
        return;
      }
      toast('Mobile number changed. They are signed out and sign in with the new number.');
      onSaved();
    } catch (err) {
      setErrors({ form: errorText(err) });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal title={'Change mobile number – ' + row.user.fullName} onClose={onClose}
      footer={<>
        <button className="btn" onClick={onClose}>Cancel</button>
        {sentTo
          ? <button className="btn btn-primary" disabled={busy} onClick={change}>{busy ? 'Saving…' : 'Change number'}</button>
          : <button className="btn btn-primary" disabled={busy} onClick={sendCode}>{busy ? 'Sending…' : 'Send code to new number'}</button>}
      </>}>
      <div className="stack">
        {errors.form && <div className="alert alert-bad" role="alert">{errors.form}</div>}
        <div className="small muted">
          The mobile number is how {self ? 'you sign' : 'this person signs'} in. A code goes to the new number to check it. After the change the old
          number stops working, {self ? 'you are' : 'they are'} signed out on all devices, and the old number gets an SMS notice. The password stays the same.
        </div>
        <TextField label="Current mobile number" value={row.user.phone} onChange={() => undefined} disabled />
        <TextField label="New mobile number" value={newPhone} onChange={(v) => { setNewPhone(v); if (sentTo && v.trim() !== sentTo) { setSentTo(''); setTestOtp(null); } }}
          inputMode="tel" autoComplete="off" error={errors.newPhone} />
        {sentTo && (
          <>
            {testOtp && <div className="alert alert-info" role="status">Code on screen (no SMS on this server): <b className="mono">{testOtp}</b></div>}
            <div className="row">
              <TextField label={'Code sent to ' + sentTo} value={otp} onChange={setOtp} inputMode="numeric" autoComplete="one-time-code" error={errors.otp} />
              <button className="btn btn-sm" type="button" disabled={busy} onClick={sendCode}>Send again</button>
            </div>
            {self && <TextField label="Your current password" type="password" value={password} onChange={setPassword} autoComplete="current-password" error={errors.password} />}
            <TextArea label="Reason (required, kept in the audit log)" value={reason} onChange={setReason} error={errors.reason} />
          </>
        )}
      </div>
    </Modal>
  );
}
