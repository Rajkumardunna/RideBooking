# Builds admin-web/src/data/locations.json from countries-states-cities-database (dr5hn, ODbL-1.0).
# Usage: python3 scripts/build-locations.py <folder with countries.json, states.json, json-counties.json, json-cities.json> admin-web/src/data/locations.json
import json, sys
src, out = sys.argv[1], sys.argv[2]
countries = json.load(open(src+'/countries.json'))
states = json.load(open(src+'/states.json'))
counties = json.load(open(src+'/json-counties.json'))
cities = json.load(open(src+'/json-cities.json'))
FIX = {'Ntr': 'NTR'}
def nm(s): return FIX.get(s.strip(), s.strip())
def r(x): return round(float(x), 4) if x not in (None, '') else None
ins = sorted([s for s in states if s['country_code']=='IN'], key=lambda s: s['name'])
sid = {s['id']: s['iso2'] for s in ins}
dist, cit = {}, {}
for c in counties:
    if c['country_code']!='IN' or c['state_id'] not in sid: continue
    dist.setdefault(sid[c['state_id']], {})[nm(c['name'])] = [nm(c['name']), r(c['latitude']), r(c['longitude'])]
KEEP = {'city','municipality','adm1','adm2','adm3','district','capital','cities'}
for c in cities:
    if c['country_code']!='IN' or c['state_id'] not in sid or c['type'] not in KEEP: continue
    n = nm(c['name']); d = cit.setdefault(sid[c['state_id']], {})
    if n not in d or (c.get('population') or 0) > d[n][3]:
        d[n] = [n, r(c['latitude']), r(c['longitude']), c.get('population') or 0]
data = {
  'source': 'countries-states-cities-database (dr5hn), ODbL-1.0. See LOCATIONS-LICENSE.md.',
  'countries': sorted([[c['iso2'], c['name']] for c in countries], key=lambda x: x[1]),
  'states': [[s['iso2'], s['name'], 'UT' if 'union' in (s.get('type') or '') else 'STATE'] for s in ins],
  'districts': {k: sorted(v.values()) for k, v in sorted(dist.items())},
  'cities': {k: sorted([x[:3] for x in v.values()]) for k, v in sorted(cit.items())},
}
json.dump(data, open(out, 'w'), ensure_ascii=False, separators=(',', ':'))
print(len(data['countries']), len(data['states']), sum(map(len, data['districts'].values())), sum(map(len, data['cities'].values())))
print([k for k in sid.values() if k not in dist], [k for k in sid.values() if k not in cit])
