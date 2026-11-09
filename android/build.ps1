[CmdletBinding()]
param(
    [string[]]$Abis = @('arm64-v8a'),
    [ValidateSet('Debug','Release')][string]$Configuration = 'Debug'
)
$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/toolchain.ps1"
$jdk = Get-VtmJdk
$sdk = Get-VtmSdk
$ndk = Get-VtmNdk
$gradle = Get-VtmGradle
$env:VTM_PYTHON = Get-VtmPython
Get-VtmBash | Out-Null
$cmake = Resolve-VtmTool VTM_CMAKE cmake.exe
Assert-VtmVersion $cmake @('--version') 'cmake version (\d+\.\d+\.\d+)' ([version]'3.22')
$ninja = Resolve-VtmTool VTM_NINJA ninja.exe
Invoke-VtmTool $ninja @('--version') | Out-Null

if ($Configuration -eq 'Release') {
    if ($Abis.Count -ne 1 -or $Abis[0] -ne 'arm64-v8a') { throw 'Release supports arm64-v8a only.' }
    # Environment variables override the local ACL-restricted signing files.
    if (!$env:VTM_RELEASE_STORE_FILE) {
        $signingDirectory = Join-Path $env:USERPROFILE '.vtm-tile/signing'
        $env:VTM_RELEASE_STORE_FILE = Join-Path $signingDirectory 'release.p12'
        if (Test-Path "$signingDirectory/password.txt") {
            $localPassword = [IO.File]::ReadAllText("$signingDirectory/password.txt")
            if (!$env:VTM_RELEASE_STORE_PASSWORD) { $env:VTM_RELEASE_STORE_PASSWORD = $localPassword }
            if (!$env:VTM_RELEASE_KEY_PASSWORD) { $env:VTM_RELEASE_KEY_PASSWORD = $localPassword }
        }
    }
    if (!$env:VTM_RELEASE_KEY_ALIAS) { $env:VTM_RELEASE_KEY_ALIAS = 'release' }
    if (!(Test-Path -LiteralPath $env:VTM_RELEASE_STORE_FILE -PathType Leaf) -or
        !$env:VTM_RELEASE_STORE_PASSWORD -or !$env:VTM_RELEASE_KEY_PASSWORD) {
        throw 'Release signing credentials missing. Run init-release-key.ps1 or set VTM_RELEASE_* environment variables.'
    }
    $env:VTM_RELEASE_STORE_FILE = [IO.Path]::GetFullPath($env:VTM_RELEASE_STORE_FILE)
}
$preparedSources = & $env:VTM_PYTHON "$PSScriptRoot/prepare-deps.py"
if ($LASTEXITCODE) { throw 'Android dependency preparation failed' }
$clang = Join-Path $ndk 'toolchains/llvm/prebuilt/windows-x86_64/bin/clang++.exe'
$clangC = Join-Path $ndk 'toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe'
$readelf = Join-Path $ndk 'toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-readelf.exe'
function Test-NativeElf([string]$Path) {
    $report = & $readelf -W -l -d $Path
    if ($LASTEXITCODE) { throw "ELF inspection failed: $Path" }
    $loads = @($report | Where-Object { $_ -match '^\s*LOAD\s' })
    if (!$loads.Count -or @($loads | Where-Object { $_ -notmatch '0x4000\s*$' }).Count) { throw "ELF is not 16 KB aligned: $Path" }
    foreach ($line in $report) {
        if ($line -match '\(NEEDED\).*\[([^\]]+)\]' -and $Matches[1] -notin @('libc.so','libm.so','libdl.so','liblog.so')) { throw "Unexpected dependency in ${Path}: $line" }
    }
    $report | Set-Content "$Path.elf-report.txt"
}
foreach ($abi in $Abis) {
    $triple = if ($abi -eq 'arm64-v8a') {'aarch64-linux-android26'} elseif ($abi -eq 'x86_64') {'x86_64-linux-android26'} else {throw "Unsupported ABI $abi"}
    $dest = Join-Path $PSScriptRoot "app/src/main/jniLibs/$abi"
    New-Item -ItemType Directory -Force $dest | Out-Null
    & $clangC "--target=$triple" -x c -std=c11 -O2 -fPIC -shared '-Wl,-z,max-page-size=16384' "$preparedSources/termux/terminal-emulator/src/main/jni/termux.c" -o "$dest/libtermux.so"
    if ($LASTEXITCODE) { throw 'Termux PTY native build failed' }
    Test-NativeElf "$dest/libtermux.so"
}
# Reuse the existing Termux build, installed as executable native resources.
if ('arm64-v8a' -in $Abis) {
    & "$PSScriptRoot/ssh/build.ps1"
    & "$PSScriptRoot/../termux/build.ps1"
    if ($LASTEXITCODE) { throw 'Local VTM build failed' }
    $localDist = Join-Path $PSScriptRoot '../termux/dist/arm64-v8a'
    Copy-Item "$localDist/vtm-tile" "$PSScriptRoot/app/src/main/jniLibs/arm64-v8a/libvtm_tile_exec.so"
    & $clang '--target=aarch64-linux-android26' -std=c++17 -O2 -fPIE -pie -static-libstdc++ '-Wl,-z,max-page-size=16384' "$PSScriptRoot/app/src/main/cpp/local_launcher.cpp" -o "$PSScriptRoot/app/src/main/jniLibs/arm64-v8a/libvtm_launcher.so"
    if ($LASTEXITCODE) { throw 'Local launcher build failed' }
    Test-NativeElf "$PSScriptRoot/app/src/main/jniLibs/arm64-v8a/libvtm_launcher.so"
    $licenseDest = Join-Path $PSScriptRoot 'app/build/generated/localAssets/licenses'
    New-Item -ItemType Directory -Force $licenseDest | Out-Null
    Get-ChildItem "$localDist/LICENSE*","$localDist/COPYING*","$localDist/THIRD-PARTY.txt" | Copy-Item -Destination $licenseDest
}
Push-Location $PSScriptRoot
try {
    $tasks = if ($Configuration -eq 'Release') {
        @(':app:assembleRelease', ':app:testReleaseUnitTest', ':terminal-emulator:testReleaseUnitTest', ':app:lintRelease')
    } else { @('assembleDebug', 'assembleDebugAndroidTest', 'testDebugUnitTest', 'lintDebug') }
    & $gradle @tasks
    if ($LASTEXITCODE) { throw 'Android build failed' }
} finally { Pop-Location }
if ($Configuration -eq 'Release') {
    & "$PSScriptRoot/verify-release.ps1"
}
