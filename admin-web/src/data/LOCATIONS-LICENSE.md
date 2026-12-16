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
