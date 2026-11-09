[CmdletBinding()]
param(
    [string]$Directory = (Join-Path $env:USERPROFILE '.vtm-tile/signing'),
    [switch]$GeneratePassword
)
$ErrorActionPreference = 'Stop'
$Directory = [IO.Path]::GetFullPath($Directory)
$repo = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..')).TrimEnd('\')
if ($Directory -eq $repo -or $Directory.StartsWith($repo + '\', [StringComparison]::OrdinalIgnoreCase)) { throw 'Signing keys must be outside the repository.' }
$store = Join-Path $Directory 'release.p12'
$passwordFile = Join-Path $Directory 'password.txt'
if ((Test-Path $store) -or (Test-Path $passwordFile)) { throw 'Signing material already exists; refusing to overwrite.' }
. "$PSScriptRoot/toolchain.ps1"
$jdk = Get-VtmJdk
New-Item -ItemType Directory -Force $Directory | Out-Null
# Restrict both the key and the password file to the current Windows user.
& icacls.exe $Directory /inheritance:r /grant:r "$([Security.Principal.WindowsIdentity]::GetCurrent().Name):(OI)(CI)F" | Out-Null
if ($LASTEXITCODE) { throw 'Could not restrict signing directory permissions.' }
$password = if ($GeneratePassword) {
    $bytes = New-Object byte[] 32
    [Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
    ConvertTo-SecureString ([Convert]::ToBase64String($bytes)) -AsPlainText -Force
} else { Read-Host 'Release keystore password (at least 6 characters)' -AsSecureString }
$credential = [PSCredential]::new('release', $password)
$previous = $env:VTM_INIT_STORE_PASSWORD
try {
    $env:VTM_INIT_STORE_PASSWORD = $credential.GetNetworkCredential().Password
    if ($env:VTM_INIT_STORE_PASSWORD.Length -lt 6) { throw 'Password must have at least 6 characters.' }
    # Persist before key creation so a successful keytool call never loses its password.
    [IO.File]::WriteAllText($passwordFile, $env:VTM_INIT_STORE_PASSWORD)
    & $jdk.Keytool -genkeypair -noprompt -storetype PKCS12 -keystore $store -alias release -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=VTM Tile Release' -storepass:env VTM_INIT_STORE_PASSWORD -keypass:env VTM_INIT_STORE_PASSWORD
    if ($LASTEXITCODE) { throw 'Release key generation failed.' }
} finally { $env:VTM_INIT_STORE_PASSWORD = $previous }
Write-Host "Release keystore: $store"
Write-Host "Password file (plaintext, restricted Windows ACL): $passwordFile"
Write-Host 'Back up the key and password securely, separately from the APK. Never publish these files.'
