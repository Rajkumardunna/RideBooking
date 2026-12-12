# Creates the ONE permanent signing key for RideBokking TESTING APKs (com.ridebokking.test) and stores it
# as GitHub Actions secrets, so every testing APK has the same signature and updates the installed app in place.
#
# Never use this key for a Live / production app: production must have its own separate key.
#
# Where things go (all outside the project folder, never committed):
#   %USERPROFILE%\.ridebokking-signing\ridebokking-testing.jks   the keystore (PKCS12)
#   %USERPROFILE%\.ridebokking-signing\password.dpapi            its password, encrypted with Windows DPAPI
#                                                                 (only this Windows user on this PC can read it)
# The password is random, is never shown and never written in plain text. The script refuses to replace an existing key.
param(
    [string]$Repo = "Rajkumardunna/RideBokking",
    [string]$Alias = "ridebokking-testing"
)
# Native tools write progress to stderr; failures are checked explicitly below.
$ErrorActionPreference = "Continue"
$dir = Join-Path $env:USERPROFILE ".ridebokking-signing"
$ks = Join-Path $dir "ridebokking-testing.jks"
$pwFile = Join-Path $dir "password.dpapi"
$keytool = "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe"
if (Test-Path "D:\DevTools\jdk21\bin\keytool.exe") { $keytool = "D:\DevTools\jdk21\bin\keytool.exe" }
$gh = "C:\Program Files\GitHub CLI\gh.exe"

if (Test-Path $ks) { "Refusing: $ks already exists. The testing key must never be replaced."; exit 2 }
New-Item -ItemType Directory -Force $dir | Out-Null
# Only the current user may open this folder.
& icacls $dir /inheritance:r /grant:r "$($env:USERNAME):(OI)(CI)F" | Out-Null

# 32 random bytes -> 43-character password (letters and digits only, safe for keytool and Gradle).
$bytes = New-Object byte[] 32
$rng = New-Object System.Security.Cryptography.RNGCryptoServiceProvider
$rng.GetBytes($bytes)
$pw = ([Convert]::ToBase64String($bytes) -replace '[^A-Za-z0-9]', '')
$env:RB_KS_PW = $pw
try {
    & $keytool -genkeypair -keystore $ks -storetype PKCS12 -alias $Alias -keyalg RSA -keysize 4096 -validity 10950 `
        -dname "CN=RideBokking Testing APK, OU=Testing, O=RideBokking, C=IN" -storepass:env RB_KS_PW -keypass:env RB_KS_PW 2>&1 | Out-Null
    if (-not (Test-Path $ks)) { "keytool did not create the keystore"; exit 1 }
    ConvertTo-SecureString $pw -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -Path $pwFile -Encoding ascii

    # GitHub secrets: values go through files in the protected folder (never on a command line), then the files are removed.
    function Set-RbSecret([string]$name, [string]$value) {
        $tmp = Join-Path $dir ("tmp-" + [guid]::NewGuid().ToString("N"))
        [IO.File]::WriteAllText($tmp, $value)
        try {
            cmd /c "`"$gh`" secret set $name -R $Repo < `"$tmp`"" | Out-Null
            if ($LASTEXITCODE -ne 0) { throw "gh secret set $name failed" }
        } finally { Remove-Item $tmp -Force -ErrorAction SilentlyContinue }
        "Secret set: $name"
    }
    Set-RbSecret "RB_KEYSTORE_BASE64" ([Convert]::ToBase64String([IO.File]::ReadAllBytes($ks)))
    Set-RbSecret "RB_KEYSTORE_PASSWORD" $pw
    Set-RbSecret "RB_KEY_PASSWORD" $pw
    Set-RbSecret "RB_KEY_ALIAS" $Alias

    "Keystore: $ks"
    "Certificate (public, safe to share):"
    & $keytool -list -v -keystore $ks -storetype PKCS12 -storepass:env RB_KS_PW -alias $Alias 2>&1 |
        Select-String -Pattern '^(Owner|Valid from|\s+SHA1:|\s+SHA256:)' | ForEach-Object { "  " + $_.Line.Trim() }
} finally {
    Remove-Item Env:RB_KS_PW -ErrorAction SilentlyContinue
    $pw = $null
}
