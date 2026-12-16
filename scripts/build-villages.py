# Builds the Mandal / Village lists for the admin portal's Add / Edit city form from the official
# Local Government Directory (LGD, lgdirectory.gov.in, Government of India; Government Open Data Licence - India).
# Snapshot used: ramSeraph/opendata release "lgd-parquet-latest" (states, districts, subdistricts, villages parquet).
#
# Writes one small file per district: admin-web/public/geo/in/<LGD district code>.json
#   {"district": "...", "state": "...", "mandals": [["Mandal", ["Village", ...]], ...]}
# and adds the LGD district code as the 4th item of each district in admin-web/src/data/locations.json
# (districts that only LGD has are added too). Run scripts/build-locations.py first, then this script.
#
# Usage: python3 scripts/build-villages.py <folder with the LGD parquet files> admin-web
# Needs: pandas + pyarrow.
import glob, json, os, re, shutil, sys
import pandas as pd

src, web = sys.argv[1], sys.argv[2]
def table(name): return pd.read_parquet(glob.glob(os.path.join(src, name + '.*.parquet'))[0])
states, districts, villages = table('states'), table('districts'), table('villages')

FIX = {'Ntr': 'NTR'}
def nm(s): s = re.sub(r'\s+', ' ', str(s)).strip(); return FIX.get(s, s)
def key(s): return re.sub(r'[^a-z0-9]', '', str(s).lower().replace('district', '').replace('the ', ''))

loc_path = os.path.join(web, 'src/data/locations.json')
loc = json.load(open(loc_path, encoding='utf-8'))
lgd_state = {key(n): c for c, n in zip(states.state_code, states.state_name)}

out_dir = os.path.join(web, 'public/geo/in')
shutil.rmtree(out_dir, ignore_errors=True)
os.makedirs(out_dir)

matched = added = files = village_count = 0
unmatched_states = []
for code, sname, _ in loc['states']:
    lc = lgd_state.get(key(sname))
    if lc is None:
        unmatched_states.append(sname); continue
    ours = loc['districts'].setdefault(code, [])
    by_key = {key(d[0]): d for d in ours}
    for dc, dname in zip(districts[districts.state_code == lc].district_code, districts[districts.state_code == lc].district_name):
        d = by_key.get(key(dname))
        if d is None:
            d = [nm(dname), None, None]; ours.append(d); added += 1
        else:
            matched += 1
        d[3:] = [str(dc)]
    ours.sort(key=lambda d: d[0].lower())

for dc, df in villages.groupby('district_code'):
    mandals = {}
    for sd, x in df.groupby('subdistrict_name'):
        mandals[nm(sd)] = sorted({nm(v) for v in x.village_name if str(v).strip()}, key=str.lower)
    first = df.iloc[0]
    body = {'district': nm(first.district_name), 'state': nm(first.state_name),
            'mandals': [[m, mandals[m]] for m in sorted(mandals, key=str.lower)]}
    with open(os.path.join(out_dir, f'{dc}.json'), 'w', encoding='utf-8') as f:
        json.dump(body, f, ensure_ascii=False, separators=(',', ':'))
    files += 1; village_count += sum(len(v) for v in mandals.values())

loc['villagesSource'] = 'Local Government Directory (lgdirectory.gov.in), Government of India, GODL-India. See LOCATIONS-LICENSE.md.'
json.dump(loc, open(loc_path, 'w', encoding='utf-8'), ensure_ascii=False, separators=(',', ':'))
print(f'districts matched {matched}, added {added}, files {files}, villages {village_count}, states not matched {unmatched_states}')
