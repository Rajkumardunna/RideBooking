# START-RIDEBOKKING.ps1 - starts the whole RideBokking TESTING platform on this PC with one command.
#
#   powershell -ExecutionPolicy Bypass -File .\START-RIDEBOKKING.ps1            start everything (reuses what is already running)
#   powershell -ExecutionPolicy Bypass -File .\START-RIDEBOKKING.ps1 -Status    only check what is running
#   powershell -ExecutionPolicy Bypass -File .\START-RIDEBOKKING.ps1 -Stop      stop only what this script started
#   add -Rebuild to rebuild the backend first (needed after backend code changes)
#
# What it does:
#   1. Checks PostgreSQL (port 5432) and that the database password variable RB_TEST_DB_PASSWORD exists.
#      It never prints the password. It never creates, resets or wipes a database.
#   2. Starts the backend (TESTING profile, database ridebokking_dev) unless it already answers on port 8080.
#   3. Starts the Super/City/Support admin portal (5173), operator portal (5174) and customer website (5175),
#      each only if its port is free, so nothing runs twice.
#   4. Waits for each health check and prints the addresses for this laptop and for a phone on the same Wi-Fi.
# Logs: builds\reports\start-*.log.  Process ids it started: builds\reports\start-ridebokking.json
param([switch]$Stop, [switch]$Status, [switch]$Rebuild)

$ErrorActionPreference = 'Continue'
$root = $PSScriptRoot
$reports = Join-Path $root 'builds\reports'
New-Item -ItemType Directory -Force $reports | Out-Null
$pidFile = Join-Path $reports 'start-ridebokking.json'

function Test-Port([int]$port) {
    $c = New-Object Net.Sockets.TcpClient
    try { $ok = $c.ConnectAsync('127.0.0.1', $port).Wait(800); return ($ok -and $c.Connected) } catch { return $false } finally { $c.Dispose() }
}
function Test-Url([string]$url) {
    try { $r = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 5; return $r.StatusCode -lt 500 } catch { return $false }
}
function Wait-Until([scriptblock]$check, [int]$seconds, [string]$what) {
    $t = [Diagnostics.Stopwatch]::StartNew()
    while ($t.Elapsed.TotalSeconds -lt $seconds) {
        if (& $check) { return $true }
        Start-Sleep -Seconds 2
        Write-Host -NoNewline '.'
    }
    Write-Host ''
    Write-Host "  $what did not become ready within $seconds seconds." -ForegroundColor Yellow
    return $false
}
# Entries in builds\\reports\\start-ridebokking.json, one per program (Windows PowerShell returns a JSON array as one object).
function Read-StartedList {
    $raw = Get-Content $pidFile -Raw | ConvertFrom-Json
    foreach ($x in @($raw)) { foreach ($y in @($x)) { if ($y.pid) { $y } } }
}
function Get-LanAddresses {
    try {
        Get-NetIPConfiguration -ErrorAction Stop | Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } |
            ForEach-Object { $_.IPv4Address.IPAddress } | Where-Object { $_ -and $_ -notlike '169.254.*' }
    } catch { @() }
}

$apps = @(
    @{ Name = 'Admin portal (Super / City / Support)'; Dir = 'admin-web'; Port = 5173 },
    @{ Name = 'Operator portal'; Dir = 'operator-web'; Port = 5174 },
    @{ Name = 'Customer website'; Dir = 'customer-web'; Port = 5175 }
)

# ---------------------------------------------------------------- stop
if ($Stop) {
    if (-not (Test-Path $pidFile)) { 'Nothing to stop: this script has not started anything (no builds\reports\start-ridebokking.json).'; exit 0 }
    $started = Read-StartedList
    foreach ($p in $started) {
        $proc = Get-Process -Id $p.pid -ErrorAction SilentlyContinue
        if ($proc) {
            # Stops the window this script opened and the programs inside it (java / node), nothing else.
            & taskkill.exe /PID $p.pid /T /F | Out-Null
            "Stopped $($p.name) (process $($p.pid))"
        } else { "$($p.name) was already stopped" }
    }
    Remove-Item $pidFile -Force
    exit 0
}

# ---------------------------------------------------------------- checks
Write-Host ''
Write-Host 'RideBokking TESTING platform' -ForegroundColor Cyan
Write-Host '============================'
$problems = 0

$pgUp = Test-Port 5432
$pgService = Get-Service -Name 'postgresql*' -ErrorAction SilentlyContinue | Select-Object -First 1
if ($pgUp) { Write-Host '[ OK ] PostgreSQL is running on port 5432' -ForegroundColor Green }
else {
    $problems++
    Write-Host '[FAIL] PostgreSQL is not answering on port 5432.' -ForegroundColor Red
    if ($pgService) { Write-Host "       Start the Windows service '$($pgService.Name)' (Services app, or: Start-Service $($pgService.Name) in an administrator PowerShell)." }
}
$pwSet = [bool]($env:RB_TEST_DB_PASSWORD -or [Environment]::GetEnvironmentVariable('RB_TEST_DB_PASSWORD', 'User'))
if ($pwSet) { Write-Host '[ OK ] Database password variable RB_TEST_DB_PASSWORD is set (value not shown)' -ForegroundColor Green }
else { $problems++; Write-Host '[FAIL] Windows user variable RB_TEST_DB_PASSWORD is not set. See docs\20 section 2.' -ForegroundColor Red }
if (-not (Get-Command npm.cmd -ErrorAction SilentlyContinue)) { $problems++; Write-Host '[FAIL] Node.js (npm) is not installed or not on PATH.' -ForegroundColor Red }

$backendUp = Test-Url 'http://localhost:8080/actuator/health'
if ($Status) {
    Write-Host ("[{0}] Backend http://localhost:8080" -f ($(if ($backendUp) { ' OK ' } else { 'DOWN' })))
    foreach ($a in $apps) { Write-Host ("[{0}] {1} http://localhost:{2}" -f ($(if (Test-Port $a.Port) { ' OK ' } else { 'DOWN' })), $a.Name, $a.Port) }
    exit 0
}

$started = @()
if (Test-Path $pidFile) { $started = @(Read-StartedList | Where-Object { Get-Process -Id $_.pid -ErrorAction SilentlyContinue }) }

# ---------------------------------------------------------------- backend
if ($backendUp) {
    Write-Host '[ OK ] Backend already running on port 8080 (reused)' -ForegroundColor Green
} elseif (Test-Port 8080) {
    $problems++
    Write-Host '[FAIL] Port 8080 is used by another program that is not the RideBokking backend. Close it and run again.' -ForegroundColor Red
} elseif ($pgUp -and $pwSet) {
    Write-Host -NoNewline '[....] Starting backend (database ridebokking_dev)'
    $backendArgs = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', (Join-Path $root 'scripts\run-backend-pg18.ps1'))
    if (-not $Rebuild) { $backendArgs += '-SkipBuild' }
    $proc = Start-Process powershell.exe -ArgumentList $backendArgs -WindowStyle Minimized -PassThru
    $started += [pscustomobject]@{ name = 'Backend'; pid = $proc.Id }
    if (Wait-Until { Test-Url 'http://localhost:8080/actuator/health' } 240 'Backend') {
        Write-Host ''
        Write-Host '[ OK ] Backend is up (health: UP)' -ForegroundColor Green
    } else { $problems++; Write-Host '       See builds\reports\backend-run-pg18.log' }
} else {
    $problems++
    Write-Host '[SKIP] Backend not started because PostgreSQL or the password variable is missing.' -ForegroundColor Yellow
}

# ---------------------------------------------------------------- web apps
foreach ($a in $apps) {
    if (Test-Port $a.Port) { Write-Host "[ OK ] $($a.Name) already running on port $($a.Port) (reused)" -ForegroundColor Green; continue }
    $dir = Join-Path $root $a.Dir
    if (-not (Test-Path (Join-Path $dir 'node_modules'))) {
        $problems++
        Write-Host "[FAIL] $($a.Name): packages are not installed. Run once: cd $($a.Dir); npm ci" -ForegroundColor Red
        continue
    }
    Write-Host -NoNewline "[....] Starting $($a.Name)"
    $log = Join-Path $reports "start-$($a.Dir).log"
    $proc = Start-Process cmd.exe -ArgumentList '/c', "npm run dev > `"$log`" 2>&1" -WorkingDirectory $dir -WindowStyle Minimized -PassThru
    $started += [pscustomobject]@{ name = $a.Name; pid = $proc.Id }
    $port = $a.Port
    if (Wait-Until { Test-Port $port } 60 $a.Name) { Write-Host ''; Write-Host "[ OK ] $($a.Name) is up" -ForegroundColor Green }
    else { $problems++; Write-Host "       See $log" }
}

if ($started.Count) { ConvertTo-Json -InputObject @($started) | Set-Content -Encoding utf8 $pidFile }

# ---------------------------------------------------------------- addresses
$lan = @(Get-LanAddresses)
Write-Host ''
Write-Host 'On this laptop' -ForegroundColor Cyan
Write-Host '  Customer website      http://localhost:5175'
Write-Host '  Operator portal       http://localhost:5174'
Write-Host '  Super Admin portal    http://localhost:5173/super-admin'
Write-Host '  City Admin portal     http://localhost:5173/city-admin'
Write-Host '  Support Admin portal  http://localhost:5173/support-admin'
Write-Host '  Backend health        http://localhost:8080/actuator/health'
if ($lan.Count) {
    foreach ($ip in $lan) {
        Write-Host ''
        Write-Host "On a phone on the same Wi-Fi (this PC is $ip)" -ForegroundColor Cyan
        Write-Host "  Customer website      http://${ip}:5175"
        Write-Host "  Operator portal       http://${ip}:5174"
        Write-Host "  Admin portals         http://${ip}:5173/super-admin  (or /city-admin, /support-admin)"
        Write-Host "  Android app server    http://${ip}:8080   (Profile > Server address)"
    }
    Write-Host '  If the phone cannot open these, allow Node.js and Java on Private networks in Windows Firewall.'
} else {
    Write-Host ''
    Write-Host 'No Wi-Fi/LAN address found: phone access needs this PC on the same Wi-Fi as the phone.' -ForegroundColor Yellow
}
Write-Host ''
Write-Host 'Android emulator: server address http://10.0.2.2:8080'
Write-Host 'Test accounts: see README.md (testing build only).'
Write-Host 'Stop what this script started:  powershell -ExecutionPolicy Bypass -File .\START-RIDEBOKKING.ps1 -Stop'
Write-Host ''
if ($problems) { Write-Host "$problems problem(s) found - see the messages above." -ForegroundColor Yellow; exit 1 }
Write-Host 'Everything is running.' -ForegroundColor Green
exit 0
