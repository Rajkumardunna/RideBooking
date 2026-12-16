# Location lists (locations.json)

`locations.json` holds the country list and, for India, the states / union territories, districts and cities
(with latitude and longitude) used by the Add / Edit city form. It works offline and needs no API key.

Source: **countries-states-cities-database** by Darshan Gada (dr5hn) and contributors,
https://github.com/dr5hn/countries-states-cities-database, licensed under the
**Open Database License (ODbL) v1.0** (https://opendatacommons.org/licenses/odbl/1-0/).
That database credits OpenStreetMap contributors (ODbL), Wikidata (CC0) and other sources
(see its `.github/licenses/SOURCES.txt`).

`locations.json` is an extract of that database (India only for states/districts/cities; city types such as
locality/area/section left out; coordinates rounded to 4 decimals; "Ntr" written as "NTR") and is made
available under the same ODbL v1.0 licence. Keep this notice with the file.

To refresh: download `json-cities.json.gz` and `json-counties.json.gz` from the project's latest release plus
`json/countries.json` and `json/states.json`, and rebuild with `scripts/build-locations.py`.

# Mandal / Village lists (public/geo/in/*.json)

One file per district (named by its LGD district code, which `locations.json` keeps as the 4th item of each
district) lists the sub-districts (mandals / tehsils / taluks) and their villages. The portal downloads a file
only when that district is chosen, so the first load stays small (all files together are about 9 MB; a typical
district file is about 8 KB, 3 KB compressed).

Source: **Local Government Directory (LGD)**, Ministry of Panchayati Raj, Government of India,
https://lgdirectory.gov.in, snapshot of 2026-12-08 as published in https://github.com/ramSeraph/opendata
(release `lgd-parquet-latest`). Government data, used under the **Government Open Data License - India (GODL)**,
https://data.gov.in/government-open-data-license-india, which allows free use with attribution.
Names are as in LGD (duplicates inside a mandal removed). LGD has no map points for villages.

To refresh: download `states`, `districts`, `subdistricts` and `villages` parquet files from that release
(see its `metadata.json`), run `scripts/build-locations.py`, then `scripts/build-villages.py <folder> admin-web`.
