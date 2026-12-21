# Builds the all-India place index the backend uses for the bus From / To search (GET /api/public/bus/places).
# Every town (dr5hn list in admin-web/src/data/locations.json) and every village (official LGD lists in
# admin-web/public/geo/in/<district>.json) becomes one line, so a customer can type any place in India.
# RideBooking cities (Admin > Cities and the places operators add to routes) come from the database at search time.
#
# Writes backend/src/main/resources/geo/in/places/<key>.tsv.gz, one file per first two letters of the name
# (letters and digits only, lower case), each line: name \t kind (T = town, V = village) \t mandal \t district \t state.
# Run after scripts/build-villages.py:  python3 scripts/build-place-index.py admin-web backend
import glob, gzip, json, os, re, shutil, sys
from collections import defaultdict

web, backend = sys.argv[1], sys.argv[2]
out_dir = os.path.join(backend, 'src/main/resources/geo/in/places')

def norm(s): return re.sub(r'[^a-z0-9]', '', s.lower())
def clean(s): return re.sub(r'[\t\r\n]+', ' ', re.sub(r'\s+', ' ', str(s))).strip()
def shard(n): return (n + '_')[:2]

loc = json.load(open(os.path.join(web, 'src/data/locations.json'), encoding='utf-8'))
state_name = {c: n for c, n, _ in loc['states']}
rows, seen = defaultdict(list), set()

def add(name, kind, mandal, district, state):
    name = clean(name); n = norm(name)
    if not n: return
    k = (n, kind, norm(mandal), norm(district), norm(state))
    if k in seen: return
    seen.add(k)
    rows[shard(n)].append((n, '\t'.join([name, kind, clean(mandal), clean(district), clean(state)])))

towns = villages = 0
for code, items in loc['cities'].items():
    for c in items:
        add(c[0], 'T', '', '', state_name.get(code, code)); towns += 1
for f in glob.glob(os.path.join(web, 'public/geo/in/*.json')):
    d = json.load(open(f, encoding='utf-8'))
    for mandal, names in d['mandals']:
        for v in names:
            add(v, 'V', mandal, d['district'], d['state']); villages += 1

shutil.rmtree(out_dir, ignore_errors=True)
os.makedirs(out_dir)
for key, lines in rows.items():
    lines.sort()
    with gzip.open(os.path.join(out_dir, key + '.tsv.gz'), 'wt', encoding='utf-8', compresslevel=9) as g:
        g.write('\n'.join(l for _, l in lines) + '\n')
print(f'towns {towns}, villages {villages}, lines {len(seen)}, files {len(rows)}')
