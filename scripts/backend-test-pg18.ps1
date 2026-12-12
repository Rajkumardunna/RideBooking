# Runs ALL backend tests against the PostgreSQL server installed on this PC (used where Windows
# Smart App Control blocks the embedded PostgreSQL). The test database is emptied and rebuilt
# by Flyway at the start of the run.
# One-time setup (pgAdmin): login role rb_test, database ridebokking_it owned by rb_test,
# and the role's password stored in the Windows user variable RB_TEST_DB_PASSWORD.
# The password is passed to Maven only through the process environment; it is never printed or logged.
# Usage: powershell -File scripts\backend-test-pg18.ps1 [-Port 5432] [-Database ridebokking_it] [-User rb_test]
param(
    [int]$Port = 5432,
    [string]$Database = "ridebokking_it",
    [string]$User = "rb_test",
    [string]$BuildDir = "target-pg18"
)
$root = Split-Path -Parent $PSScriptRoot
$log = Join-Path $root "builds\reports\mvn-pg18-test.log"
$pw = $env:RB_TEST_DB_PASSWORD
if (-not $pw) { $pw = [Environment]::GetEnvironmentVariable('RB_TEST_DB_PASSWORD', 'User') }
if (-not $pw) { "RB_TEST_DB_PASSWORD is not set (Windows user variable)."; exit 2 }
if ($Database -notmatch '_it$|test') { "Refusing: '$Database' does not look like a test database."; exit 2 }
$env:SPRING_DATASOURCE_PASSWORD = $pw
$env:RB_DB_EMBEDDED = "false"
$extra = "-Dspring.datasource.url=jdbc:postgresql://localhost:$Port/$Database -Dspring.datasource.username=$User " +
         "-Drb.test.clean-db=true -Dspring.flyway.clean-disabled=false"
& powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot "backend-mvn.ps1") -Goals "test" -BuildDir $BuildDir -Log $log -Extra $extra
$code = $LASTEXITCODE
Remove-Item Env:SPRING_DATASOURCE_PASSWORD -ErrorAction SilentlyContinue
"EXIT $code  (log: $log)"
exit $code
