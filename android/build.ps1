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
if ('arm64-v8a' -in $Abis) {

    $nativeBuild = Join-Path $PSScriptRoot 'build/directvt-native'
    & $cmake -S "$PSScriptRoot/app/src/main/cpp" -B $nativeBuild -G Ninja "-DCMAKE_MAKE_PROGRAM=$ninja" "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static "-DVTM_LUA_SOURCE=$preparedSources/lua" -DCMAKE_BUILD_TYPE=Release
    if ($LASTEXITCODE) { throw 'DirectVT native configure failed' }
    & $cmake --build $nativeBuild --parallel 2
    if ($LASTEXITCODE) { throw 'DirectVT native library build failed' }
    New-Item -ItemType Directory -Force "$PSScriptRoot/app/src/main/jniLibs/arm64-v8a" | Out-Null
    Copy-Item "$nativeBuild/libvtm_directvt.so" "$PSScriptRoot/app/src/main/jniLibs/arm64-v8a/libvtm_directvt.so"
    Test-NativeElf "$PSScriptRoot/app/src/main/jniLibs/arm64-v8a/libvtm_directvt.so"
    $licenseDest = Join-Path $PSScriptRoot 'app/build/generated/localAssets/licenses'
    New-Item -ItemType Directory -Force $licenseDest | Out-Null
    Copy-Item "$PSScriptRoot/../LICENSE" "$licenseDest/LICENSE-vtm.txt"
    Copy-Item "$preparedSources/lua/lua.h" "$licenseDest/LICENSE-lua.txt"
    Copy-Item "$ndk/NOTICE.toolchain" "$licenseDest/LICENSE-ndk-toolchain.txt"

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
