# Starts the RideBooking backend (TESTING profile: sandbox payments, log-only SMS/email, test accounts)
# against the PostgreSQL server installed on this PC, for phone testing over the local Wi-Fi.
# Used where Windows Smart App Control blocks the embedded PostgreSQL of scripts\run-backend.ps1.
# One-time setup: database ridebokking_dev owned by rb_test (NOT ridebokking_it: the tests wipe that one),
# the rb_test password in the Windows user variable RB_TEST_DB_PASSWORD, and an inbound firewall rule for TCP 8080.
# The password is passed only through this process's environment; it is never printed or logged.
# Usage: powershell -File scripts\run-backend-pg18.ps1 [-Port 8080] [-Database ridebokking_dev] [-SkipBuild]
param(
    [int]$Port = 8080,
    [int]$DbPort = 5432,
    [string]$Database = "ridebokking_dev",
    [string]$User = "rb_test",
    [switch]$SkipBuild
)
$root = Split-Path -Parent $PSScriptRoot
$log = Join-Path $root "builds\reports\backend-run-pg18.log"
if ($Database -eq "ridebokking_it") { "Refusing: ridebokking_it is the automated-test database and is wiped by every test run."; exit 2 }
$pw = $env:RB_TEST_DB_PASSWORD
if (-not $pw) { $pw = [Environment]::GetEnvironmentVariable('RB_TEST_DB_PASSWORD', 'User') }
if (-not $pw) { "RB_TEST_DB_PASSWORD is not set (Windows user variable)."; exit 2 }

$jdk = if ($env:RB_JAVA21_HOME) { $env:RB_JAVA21_HOME } elseif (Test-Path "D:\DevTools\jdk21\bin\java.exe") { "D:\DevTools\jdk21" } else { "$env:ProgramFiles\Android\Android Studio\jbr" }
if (-not (Test-Path "$jdk\bin\java.exe")) { "Java 21 not found at $jdk. Set RB_JAVA21_HOME."; exit 2 }
$jar = Join-Path $root "backend\target-run\ridebokking-backend-0.1.0-TESTING.jar"
if (-not $SkipBuild -or -not (Test-Path $jar)) {
    & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot "backend-mvn.ps1") -Goals "package" -BuildDir "target-run" -Extra "-DskipTests"
    if (-not (Test-Path $jar)) { "Build failed - see builds\reports\mvn-target-run.log"; exit 1 }
}

$env:RB_DB_EMBEDDED = "false"
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:$DbPort/$Database"
$env:SPRING_DATASOURCE_USERNAME = $User
$env:SPRING_DATASOURCE_PASSWORD = $pw
$ips = (Get-NetIPConfiguration | Where-Object { $_.IPv4DefaultGateway } | ForEach-Object { $_.IPv4Address.IPAddress }) -join ', '
"Starting backend on port $Port, database $Database (log: $log)"
"Phone server URL: http://<PC address>:$Port   PC address(es): $ips"
& "$jdk\bin\java.exe" -jar $jar --spring.profiles.active=testing --server.port=$Port *> $log
$code = $LASTEXITCODE
Remove-Item Env:SPRING_DATASOURCE_PASSWORD -ErrorAction SilentlyContinue
"Backend stopped (exit $code)"
exit $code
