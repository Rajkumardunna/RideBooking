import { useState } from 'react';
import { useAuth, useCan } from '../lib/auth';
import { CITY, SUPER } from '../nav';
import { BoolBadge, DataTable, PageHeader, SearchSelect, useAsync } from '../ui/components';
import { FormButton, FormField, toValues } from '../ui/resource';
import { CityFormButton } from './CityForm';

export interface City {
  id: number; name: string; state: string; country?: string; district?: string; subDistrict?: string; village?: string; code: string; latitude: number; longitude: number; defaultLanguage: string;
  popular: boolean; active: boolean; busEnabled: boolean; friendlyRideEnabled: boolean; localRideEnabled: boolean;
}

export function CitiesPage() {
  const { api } = useAuth();
  const canCreate = useCan(SUPER);
  const canEdit = useCan(SUPER, CITY);
  const { data, error, loading, reload } = useAsync(() => api.get<City[]>('/api/admin/cities'), []);
  return (
    <>
      <PageHeader title="Cities" subtitle="Turning a service off stops NEW bookings only. Confirmed trips are never cancelled silently."
        actions={canCreate && <CityFormButton label="Add city" primary title="Add city"
          onSubmit={(p, reason) => api.post('/api/admin/cities', { ...p, reason })} onDone={reload} />} />
      <div className="card">
        <DataTable<City> rows={data} loading={loading} error={error} onRetry={reload} caption="Cities" rowKey={(c) => c.id}
          columns={[
            { key: 'name', header: 'City', render: (c) => <><b>{c.name}</b> <span className="muted small">{[c.village && c.village !== c.name ? c.village : '', c.subDistrict, c.district, c.state, c.country && c.country !== 'India' ? c.country : ''].filter(Boolean).join(', ')}</span></> },
            { key: 'code', header: 'Code', render: (c) => <span className="mono">{c.code}</span> },
            { key: 'defaultLanguage', header: 'Language' },
            { key: 'active', header: 'Active', render: (c) => <BoolBadge value={c.active} /> },
            { key: 'bus', header: 'Bus', render: (c) => <BoolBadge value={c.busEnabled} yes="On" no="Off" /> },
            { key: 'fr', header: 'FriendlyRide', render: (c) => <BoolBadge value={c.friendlyRideEnabled} yes="On" no="Off" /> },
            { key: 'lr', header: 'LocalRide', render: (c) => <BoolBadge value={c.localRideEnabled} yes="On" no="Off" /> },
            { key: 'act', header: '', render: (c) => canEdit && <CityFormButton label="Edit" small title={'Edit ' + c.name} city={c}
              onSubmit={(p, reason) => api.put(`/api/admin/cities/${c.id}`, { ...p, reason })} onDone={reload} /> },
          ]} />
      </div>
    </>
  );
}

interface Area { id: number; cityId: number; name: string; centerLat: number; centerLng: number; radiusKm: number; active: boolean }

const areaFields: FormField[] = [
  { name: 'name', label: 'Area name', required: true },
  { name: 'centerLat', label: 'Centre latitude', type: 'number', required: true, step: 'any', min: -90, max: 90 },
  { name: 'centerLng', label: 'Centre longitude', type: 'number', required: true, step: 'any', min: -180, max: 180 },
  { name: 'radiusKm', label: 'Radius (km)', type: 'number', required: true, min: 0.5, max: 100, step: 'any' },
  { name: 'active', label: 'Active', type: 'checkbox' },
];

export function ServiceAreasPage() {
  const { api } = useAuth();
  const { data: cities } = useAsync(() => api.get<City[]>('/api/admin/cities'), []);
  const [cityId, setCityId] = useState('');
  const cid = cityId || (cities && cities[0] ? String(cities[0].id) : '');
  const { data, error, loading, reload } = useAsync(() => (cid ? api.get<Area[]>('/api/admin/service-areas?cityId=' + cid) : Promise.resolve([] as Area[])), [cid]);
  return (
    <>
      <PageHeader title="Service Areas" subtitle="LocalRide works only when pickup AND drop are inside an active area (a circle: centre + radius)."
        actions={cid && <FormButton label="Add area" primary title="Add service area" fields={areaFields} initial={{ active: true }} reason
          onSubmit={(p, reason) => api.post('/api/admin/service-areas', { ...p, cityId: Number(cid), reason })} onDone={reload} />} />
      <div className="card">
        <div className="card-head filters">
          <SearchSelect label="City" value={cid} onChange={setCityId} options={(cities ?? []).map((c) => ({ value: String(c.id), label: c.name }))} />
        </div>
        <DataTable<Area> rows={data} loading={loading} error={error} onRetry={reload} emptyText="No service areas in this city" rowKey={(a) => a.id}
          columns={[
            { key: 'name', header: 'Area' },
            { key: 'centre', header: 'Centre', render: (a) => <span className="mono">{a.centerLat}, {a.centerLng}</span> },
            { key: 'radiusKm', header: 'Radius km' },
            { key: 'active', header: 'Active', render: (a) => <BoolBadge value={a.active} /> },
            { key: 'act', header: '', render: (a) => <FormButton label="Edit" small title={'Edit ' + a.name} fields={areaFields}
              initial={toValues(a as unknown as Record<string, unknown>, areaFields)} reason
              onSubmit={(p, reason) => api.put(`/api/admin/service-areas/${a.id}`, { ...p, cityId: a.cityId, reason })} onDone={reload} /> },
          ]} />
      </div>
    </>
  );
}
