#!/usr/bin/env bash
# Back up the RideBooking DEV PostgreSQL database to a local file (custom format, compressed).
#
#   RB_BACKUP_DB_URL='postgresql://user@host:5432/dbname?sslmode=require' PGPASSWORD=... scripts/db/dev-db-backup.sh [out-dir]
#
# Use the *external* connection string from the database host's dashboard. Put the password in PGPASSWORD
# (or ~/.pgpass), never in the URL in shared notes. The file holds real test data: keep it private and off GitHub.
# Needs pg_dump/pg_restore of the same major version as the server (or newer).
set -euo pipefail
: "${RB_BACKUP_DB_URL:?Set RB_BACKUP_DB_URL to the database connection string}"
out_dir="${1:-./backups}"
mkdir -p "$out_dir"
chmod 700 "$out_dir"
stamp="$(date -u +%Y%m%dT%H%M%SZ)"
file="$out_dir/ridebokking-dev-$stamp.dump"

pg_dump --format=custom --compress=6 --no-owner --no-privileges --file="$file" "$RB_BACKUP_DB_URL"
chmod 600 "$file"

# A backup is only useful if it can be read back: list its contents and check the key tables are in it.
toc="$(pg_restore --list "$file")"
for t in users flyway_schema_history payments bus_bookings local_rides; do
  if ! grep -q "TABLE DATA public $t " <<<"$toc"; then echo "Backup check FAILED: table $t missing in $file" >&2; exit 1; fi
done
size="$(du -h "$file" | cut -f1)"
echo "Backup OK: $file ($size). Copy it to private storage outside the database host."
