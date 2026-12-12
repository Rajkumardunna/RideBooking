#!/usr/bin/env bash
# Runs the full backend test suite inside WSL Ubuntu with Java 21 and a real (embedded) PostgreSQL.
# The PostgreSQL test cluster lives in the Linux home folder (PostgreSQL needs a Linux file system
# for its data folder; /mnt/d does not keep Linux file permissions).
# Usage: bash scripts/wsl/backend-test.sh [extra maven args, e.g. -Dtest=BusRouteTripAdminIT]
set -uo pipefail
. "$HOME/.ridebokking-env"
LOG="$RB_PROJECT/builds/reports/mvn-wsl-test.log"
PGDIR="$HOME/rb-runtime/pgtest-$(date +%s)"
mkdir -p "$(dirname "$PGDIR")"
cd "$RB_PROJECT/backend"
echo "START $(date -Is) mvn test (WSL Ubuntu, Java 21, pgdir=$PGDIR)" > "$LOG"
mvn -B -Drb.build.dir=target-wsl -Drb.test.pgdir="$PGDIR" -Drb.test.pgtemplate= test "$@" >> "$LOG" 2>&1
code=$?
echo "END $(date -Is) EXIT $code" >> "$LOG"
rm -rf "$PGDIR"
grep -E "Tests run:|BUILD|FAIL" "$LOG" | tail -25
exit $code
