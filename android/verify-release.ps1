[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/toolchain.ps1"
$jdk = Get-VtmJdk
$sdk = Get-VtmSdk
$ndk = Get-VtmNdk
$tools = $sdk.BuildTools
$metadata = Get-Content "$PSScriptRoot/app/build/outputs/apk/release/output-metadata.json" -Raw | ConvertFrom-Json
if ($metadata.applicationId -ne 'io.vtm.tile' -or $metadata.elements.Count -ne 1) { throw 'Unexpected release metadata.' }
$element = $metadata.elements[0]
$apk = Join-Path "$PSScriptRoot/app/build/outputs/apk/release" $element.outputFile
$report = @(& "$tools/apksigner.bat" verify --verbose --print-certs $apk)
if ($LASTEXITCODE) { throw 'APK signature verification failed.' }
$work = Join-Path $PSScriptRoot "build/release-verification/$([Guid]::NewGuid().ToString('N'))"
New-Item -ItemType Directory -Force $work | Out-Null
$cert = Join-Path $work 'release.der'
& $jdk.Keytool -exportcert -keystore $env:VTM_RELEASE_STORE_FILE -alias $env:VTM_RELEASE_KEY_ALIAS -storepass:env VTM_RELEASE_STORE_PASSWORD -file $cert
if ($LASTEXITCODE) { throw 'Could not export release signing certificate.' }
$fingerprint = (Get-FileHash $cert -Algorithm SHA256).Hash.ToLowerInvariant()
if (($report -join "`n") -notmatch "Signer #1 certificate SHA-256 digest: $fingerprint" -or ($report -join "`n") -notmatch 'Number of signers: 1') { throw 'APK certificate does not match release keystore.' }
$badging = @(& "$tools/aapt.exe" dump badging $apk)
if ($LASTEXITCODE) { throw 'APK manifest inspection failed.' }
$package = "package: name='io.vtm.tile' versionCode='$($element.versionCode)' versionName='$($element.versionName)'"
if (!($badging | Where-Object { $_.StartsWith($package) }) -or
    ($badging -match '^application-debuggable') -or
    !($badging -match "^sdkVersion:'28'$") -or
    !($badging -match "^native-code: 'arm64-v8a'$")) { throw 'Unexpected APK package, version, debug flag, SDK or ABI.' }
Add-Type -AssemblyName System.IO.Compression.FileSystem
[IO.Compression.ZipFile]::ExtractToDirectory($apk, (Join-Path $work 'apk'))
$libs = Join-Path $work 'apk/lib/arm64-v8a'
foreach ($name in @('libvtm_directvt.so')) {
    if (!(Test-Path "$libs/$name")) { throw "APK is missing $name" }
}
foreach ($name in @('libvtm_tile_exec.so','libvtmclient.so','libtermux.so','libssh_exec.so','libvtm_launcher.so')) {
    if (Test-Path "$libs/$name") { throw "APK still contains the retired gateway: $name" }
}
if (!(Get-ChildItem "$work/apk/assets/licenses" -File -Recurse -ErrorAction SilentlyContinue)) { throw 'APK is missing third-party licenses.' }
foreach ($lib in Get-ChildItem $libs -Filter '*.so') {
    $elf = @(& "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-readelf.exe" -W -h -l -d $lib.FullName)
    if ($LASTEXITCODE -or ($elf -join "`n") -notmatch 'AArch64') { throw "Invalid native ELF: $($lib.Name)" }
    $loads = @($elf | Where-Object { $_ -match '^\s*LOAD\s' })
    if (!$loads.Count) { throw "Missing ELF LOAD segments: $($lib.Name)" }
    foreach ($load in $loads) {
        if ([Convert]::ToInt64(($load.Trim() -split '\s+')[-1],16) -lt 16384) { throw "ELF alignment below 16 KB: $($lib.Name)" }
    }
    foreach ($line in $elf) {
        if ($line -match '\(NEEDED\).*\[([^\]]+)\]' -and $Matches[1] -notin @('libc.so','libm.so','libdl.so','liblog.so')) { throw "Unexpected native dependency: $($lib.Name)" }
    }
    $report += @("", "ELF: $($lib.Name)") + $elf
}
# Publish only after all checks pass; retain the certificate fingerprint for upgrade checks.
$dist = Join-Path $PSScriptRoot "dist/$($element.versionName)"
New-Item -ItemType Directory -Force $dist | Out-Null
$name = "vtm-tile-$($element.versionName)-arm64-v8a-release.apk"
Copy-Item $apk (Join-Path $dist $name)
$hash = (Get-FileHash (Join-Path $dist $name) -Algorithm SHA256).Hash.ToLowerInvariant()
"$hash  $name" | Set-Content "$dist/SHA256SUMS" -Encoding ascii
$report += @('', "Package: io.vtm.tile", "Version: $($element.versionName) ($($element.versionCode))", 'Debuggable: false', "Certificate SHA256: $fingerprint", "APK SHA256: $hash", 'Device installation and SSH acceptance: not performed')
$report | Set-Content "$dist/verification.txt" -Encoding utf8
Write-Host "Verified release APK: $dist/$name"
