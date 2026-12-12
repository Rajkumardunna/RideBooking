# Runs Maven for the backend with Java 21 and writes all output to a log file.
# Usage:  powershell -File scripts\backend-mvn.ps1 -Goals "test" [-BuildDir target] [-Log builds\reports\mvn.log]
param(
    [string]$Goals = "verify",
    [string]$BuildDir = "target",
    [string]$Log = "",
    [string]$Extra = ""
)
$root = Split-Path -Parent $PSScriptRoot
if (-not $Log) { $Log = Join-Path $root "builds\reports\mvn-$BuildDir.log" }
$jdk = if ($env:RB_JAVA21_HOME) { $env:RB_JAVA21_HOME } elseif (Test-Path "D:\DevTools\jdk21\bin\java.exe") { "D:\DevTools\jdk21" } else { "$env:ProgramFiles\Android\Android Studio\jbr" }
if (-not (Test-Path "$jdk\bin\java.exe")) { "Java 21 not found at $jdk. Set RB_JAVA21_HOME." | Out-File $Log -Encoding utf8; exit 2 }
$env:JAVA_HOME = $jdk
$env:Path = "$jdk\bin;$env:Path"
$mvn = (Get-Command mvn -ErrorAction SilentlyContinue).Source
if (-not $mvn) { $mvn = "D:\apache-maven-3.9.6\apache-maven-3.9.6\bin\mvn.cmd" }
Push-Location (Join-Path $root "backend")
"START $(Get-Date -Format s) goals=$Goals buildDir=$BuildDir" | Out-File $Log -Encoding ascii
$argList = @("-B", "-Drb.build.dir=$BuildDir") + ($Goals -split ' ') + ($(if ($Extra) { $Extra -split ' ' } else { @() }))
$cmdLine = "`"$mvn`" " + ($argList -join ' ') + " >> `"$Log`" 2>&1"
cmd /c $cmdLine
$code = $LASTEXITCODE
"END $(Get-Date -Format s) EXIT $code" | Out-File $Log -Append -Encoding ascii
Pop-Location
exit $code
