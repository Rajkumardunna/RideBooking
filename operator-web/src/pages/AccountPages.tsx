import { EnvBadge } from '../ui/EnvBadge';
import { useAuth } from '../lib/auth';
import { OWNER } from '../nav';
import { useOperator, useStaffCan } from '../op';
import { useCities } from './FleetPages';
import { KeyValues, PageHeader, StatTile, StatusBadge, dateTime } from '../ui/components';
import { FormButton, FormField, toValues } from '../ui/resource';

const registerFields = (cities: { id: number; name: string }[]): FormField[] => [
  { name: 'name', label: 'Travels name (shown to customers)', required: true },
  { name: 'baseCityId', label: 'City your travels is based in', type: 'select', searchable: true, required: true,
    options: cities.map((c) => ({ value: String(c.id), label: c.name })), hint: 'The City Admin of this city checks and approves your registration.' },
  { name: 'legalName', label: 'Legal / company name' },
  { name: 'contactPhone', label: 'Contact phone', required: true, pattern: /^[6-9][0-9]{9}$/, patternMessage: 'Enter a 10-digit mobile number' },
  { name: 'email', label: 'Email', pattern: /^[^@\s]+@[^@\s]+\.[^@\s]+$/, patternMessage: 'Enter a valid email' },
  { name: 'gstNumber', label: 'GST number', pattern: /^[0-9A-Z]{15}$/, patternMessage: '15 letters/digits' },
  { name: 'supportsTransfer', label: 'Allow passengers to resell / transfer tickets', type: 'checkbox' },
];

/** Shown when GET /api/operator/me is refused: not registered yet, or registration pending / rejected / suspended. */
export function RegistrationPage({ denied, onChanged }: { denied: string; onChanged: () => void }) {
  const { api, user, logout } = useAuth();
  const notStaff = /not staff/i.test(denied);
  const pending = /pending/i.test(denied);
  const { data: cities } = useCities();
  return (
    <div className="content" style={{ maxWidth: 760, margin: '40px auto' }}>
      <div className="row" style={{ justifyContent: 'space-between', marginBottom: 16 }}>
        <EnvBadge api={api} />
        <span className="small muted">{user?.fullName} · <button className="btn btn-sm" onClick={() => logout()}>Log out</button></span>
      </div>
      <div className="card card-pad stack">
        <h1>Operator registration</h1>
        {notStaff
          ? <div className="alert alert-info" role="status">Your account is ready. Last step: register your travels.</div>
          : <div className={'alert ' + (pending ? 'alert-info' : 'alert-bad')} role="status">{denied || 'Your operator account is not available.'}</div>}
        {notStaff ? (
          <>
            <p>To sell bus tickets on RideBooking, register your travels. RideBooking Admin checks the details and approves the account.
              Until then you cannot add buses or trips.</p>
            <div><FormButton label="Register my travels" primary title="Register bus operator" fields={registerFields(cities ?? [])}
              initial={{ supportsTransfer: false }} onSubmit={(p) => api.post('/api/bus/operators/register', { ...p, baseCityId: Number(p.baseCityId) })} onDone={onChanged} /></div>
            <p className="small muted">If you are staff of an operator, ask the owner or manager to add your mobile number in Staff.</p>
          </>
        ) : pending ? (
          <p>Your registration is waiting for Admin approval. You will get a notification when it is approved.
            <button className="btn btn-sm" style={{ marginLeft: 8 }} onClick={onChanged}>Check again</button></p>
        ) : (
          <p>Please contact RideBooking support for help with your operator account.</p>
        )}
      </div>
    </div>
  );
}

const profileFields: FormField[] = [
  { name: 'contactPhone', label: 'Contact phone', required: true, pattern: /^[6-9][0-9]{9}$/, patternMessage: 'Enter a 10-digit mobile number' },
  { name: 'email', label: 'Email', pattern: /^[^@\s]+@[^@\s]+\.[^@\s]+$/, patternMessage: 'Enter a valid email' },
  { name: 'supportsTransfer', label: 'Allow ticket resale / transfer', type: 'checkbox' },
];

export function AccountPage() {
  const { api } = useAuth();
  const { operator, staffRole, reload } = useOperator();
  const isOwner = useStaffCan([OWNER]);
  return (
    <>
      <PageHeader title={operator.name} subtitle="Your operator account and registration status."
        actions={isOwner && <FormButton label="Edit profile" title="Edit operator profile" fields={profileFields}
          initial={toValues(operator as unknown as Record<string, unknown>, profileFields)}
          onSubmit={(p) => api.put('/api/operator/profile', p)} onDone={reload} />} />
      <div className="grid grid-4" style={{ marginBottom: 16 }}>
        <StatTile label="Registration" value={<StatusBadge value={operator.status} />} hint={operator.approvedAt ? 'Approved ' + dateTime(operator.approvedAt) : undefined} />
        <StatTile label="Your role" value={staffRole.replace('_', ' ')} />
        <StatTile label="Rating" value={operator.ratingCount ? Number(operator.ratingAvg ?? 0).toFixed(1) : 'New'} hint={operator.ratingCount ? operator.ratingCount + ' ratings' : 'No ratings yet'} />
        <StatTile label="Ticket resale" value={operator.supportsTransfer ? 'Allowed' : 'Not allowed'} />
      </div>
      <div className="card card-pad">
        <KeyValues data={{ 'Legal name': operator.legalName, 'Contact phone': operator.contactPhone, Email: operator.email, GST: operator.gstNumber,
          'Registered on': dateTime(operator.createdAt), 'Status note': operator.statusReason }} />
      </div>
    </>
  );
}
