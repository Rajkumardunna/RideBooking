# Prepares the Flutter environment on this PC and runs a flutter command with a log.
# Usage: powershell -File scripts\flutter-env.ps1 -Cmd "doctor -v" [-Log builds\reports\flutter.log]
# Why the git helper: Flutter needs "git" to know its own version. Git for Windows could not be
# downloaded here (GitHub is blocked), so D:\DevTools\gitshim\git.exe (a tiny read-only helper)
# answers those version questions. If real Git is installed, it is used instead.
param([string]$Cmd = "--version", [string]$Log = "", [string]$WorkDir = "")
$root = Split-Path -Parent $PSScriptRoot
if (-not $Log) { $Log = Join-Path $root "builds\reports\flutter.log" }
if (-not $WorkDir) { $WorkDir = Join-Path $root "mobile-app" }
$flutter = if ($env:RB_FLUTTER_HOME) { $env:RB_FLUTTER_HOME } else { "D:\DevTools\flutter" }
$shim = "D:\DevTools\gitshim"
"START $(Get-Date -Format s) flutter $Cmd" | Out-File $Log -Encoding ascii

$realGit = Get-Command git.exe -ErrorAction SilentlyContinue
if (-not $realGit) {
    if (-not (Test-Path "$shim\git.exe")) {
        & "C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe" /nologo /out:"$shim\git.exe" "$shim\GitShim.cs" >> $Log
    }
    $env:Path = "$shim;$env:Path"
}

# Version file from the official releases list (only if missing)
$vf = "$flutter\bin\cache\flutter.version.json"
if (-not (Test-Path $vf)) {
    New-Item -ItemType Directory -Force "$flutter\bin\cache" | Out-Null
    $ProgressPreference = 'SilentlyContinue'
    $j = Invoke-RestMethod 'https://storage.googleapis.com/flutter_infra_release/releases/releases_windows.json'
    $rel = $j.releases | Where-Object { $_.hash -eq $j.current_release.stable } | Select-Object -First 1
    $engine = (Get-Content "$flutter\bin\internal\engine.version" -Raw).Trim()
    $date = ([datetime]$rel.release_date).ToUniversalTime().ToString("yyyy-MM-dd HH:mm:ss") + " +0000"
    $obj = [ordered]@{
        frameworkVersion = $rel.version; channel = "stable"; repositoryUrl = "https://github.com/flutter/flutter.git";
        frameworkRevision = $rel.hash; frameworkCommitDate = $date; engineRevision = $engine; engineCommitDate = $date;
        dartSdkVersion = $rel.dart_sdk_version; devToolsVersion = "unknown"; flutterVersion = $rel.version
    }
    ($obj | ConvertTo-Json) | Out-File $vf -Encoding ascii
}
$env:FLUTTER_PREBUILT_ENGINE_VERSION = (Get-Content "$flutter\bin\internal\engine.version" -Raw).Trim()

$jdk = if ($env:RB_JAVA_FOR_ANDROID) { $env:RB_JAVA_FOR_ANDROID } elseif (Test-Path "D:\DevTools\jdk21\bin\java.exe") { "D:\DevTools\jdk21" } else { "$env:ProgramFiles\Android\Android Studio\jbr" }
$env:JAVA_HOME = $jdk
$env:ANDROID_HOME = if ($env:RB_ANDROID_SDK) { $env:RB_ANDROID_SDK } elseif (Test-Path "D:\DevTools\android-sdk\platforms") { "D:\DevTools\android-sdk" } else { "$env:LOCALAPPDATA\Android\Sdk" }
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:Path = "$flutter\bin;$jdk\bin;$env:Path"
$env:FLUTTER_SUPPRESS_ANALYTICS = "true"
$env:CI = "true"

Push-Location $WorkDir
cmd /c "flutter $Cmd >> `"$Log`" 2>&1"
$code = $LASTEXITCODE
Pop-Location
"END $(Get-Date -Format s) EXIT $code" | Out-File $Log -Append -Encoding ascii
exit $code
