# Starts the RideBokking backend in the TESTING environment (embedded PostgreSQL, sandbox payments).
# Usage: powershell -File scripts\run-backend.ps1 [-Port 8080] [-DataDir D:\DevTools\pgdata\app]
# The database folder is kept between runs. On this PC it must NOT be under C:\Users
# (security software removes PostgreSQL files there), so the default is on D:.
param([int]$Port = 8080, [string]$DataDir = "D:\DevTools\pgdata\app", [switch]$SkipBuild)
$root = Split-Path -Parent $PSScriptRoot
$log = Join-Path $root "builds\reports\backend-run.log"
$jdk = if ($env:RB_JAVA21_HOME) { $env:RB_JAVA21_HOME } elseif (Test-Path "D:\DevTools\jdk21\bin\java.exe") { "D:\DevTools\jdk21" } else { "$env:ProgramFiles\Android\Android Studio\jbr" }
$env:JAVA_HOME = $jdk
$env:Path = "$jdk\bin;$env:Path"
$jar = Join-Path $root "backend\target-run\ridebokking-backend-0.1.0-TESTING.jar"
if (-not $SkipBuild -or -not (Test-Path $jar)) {
    & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot "backend-mvn.ps1") -Goals "package" -BuildDir "target-run" -Extra "-DskipTests"
    if (-not (Test-Path $jar)) { "Build failed - see builds\reports\mvn-target-run.log"; exit 1 }
}
New-Item -ItemType Directory -Force $DataDir | Out-Null
if (-not $env:RB_PG_TEMPLATE -and (Test-Path "D:\DevTools\pgdata\template\PG_VERSION")) { $env:RB_PG_TEMPLATE = "D:\DevTools\pgdata\template" }
"Starting backend on port $Port (log: $log)"
cmd /c "`"$jdk\bin\java.exe`" -jar `"$jar`" --spring.profiles.active=testing --server.port=$Port `"--rb.db.embedded-data-dir=$DataDir`" > `"$log`" 2>&1"
