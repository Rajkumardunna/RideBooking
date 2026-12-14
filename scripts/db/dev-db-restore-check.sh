#!/usr/bin/env bash
# Prove a backup can be restored: load it into an EMPTY scratch database and compare row counts with the source.
#
#   RB_RESTORE_DB_URL='postgresql://user@localhost:5432/rb_restore_check' scripts/db/dev-db-restore-check.sh backups/<file>.dump
#   (optional) RB_BACKUP_DB_URL=<source>  – also compare row counts with the live database
#
# Never point RB_RESTORE_DB_URL at the live DEV or any production database: the script refuses a database that
# already has tables.
set -euo pipefail
file="${1:?Give the .dump file to check}"
: "${RB_RESTORE_DB_URL:?Set RB_RESTORE_DB_URL to an empty scratch database}"
existing="$(psql "$RB_RESTORE_DB_URL" -Atc "select count(*) from information_schema.tables where table_schema='public'")"
if [ "$existing" != "0" ]; then echo "Refusing: the restore database is not empty ($existing tables)." >&2; exit 1; fi

pg_restore --no-owner --no-privileges --exit-on-error --dbname="$RB_RESTORE_DB_URL" "$file"

count_rows() { psql "$1" -Atc "select 'users',count(*) from users union all select 'payments',count(*) from payments union all select 'bus_bookings',count(*) from bus_bookings union all select 'local_rides',count(*) from local_rides union all select 'flyway_version',max(version::int) from flyway_schema_history where version ~ '^[0-9]+\$' order by 1"; }
echo "Restored copy:"; count_rows "$RB_RESTORE_DB_URL" | sed 's/^/  /'
if [ -n "${RB_BACKUP_DB_URL:-}" ]; then
  echo "Live database (rows added after the backup are expected):"; count_rows "$RB_BACKUP_DB_URL" | sed 's/^/  /'
fi
echo "Restore check finished. Drop the scratch database when done."
