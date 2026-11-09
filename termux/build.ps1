[CmdletBinding()]
param(
    [string]$Ndk, [string]$CMake, [string]$Ninja,
    [ValidateRange(1,64)][int]$Jobs = 1,
    [ValidateSet('0','1','2','3','s','z')][string]$Optimization = '1'
)
$ErrorActionPreference = 'Stop'
function Run([string]$Program, [string[]]$Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE) { throw "$Program failed ($LASTEXITCODE)" }
}
. "$PSScriptRoot/../android/toolchain.ps1"
$Ndk = Get-VtmNdk $Ndk
$CMake = Resolve-VtmTool VTM_CMAKE cmake.exe $CMake
Assert-VtmVersion $CMake @('--version') 'cmake version (\d+\.\d+\.\d+)' ([version]'3.22')
$Ninja = Resolve-VtmTool VTM_NINJA ninja.exe $Ninja
Invoke-VtmTool $Ninja @('--version') | Out-Null
$python = Get-VtmPython
$preparedSources = & $python "$PSScriptRoot/../android/prepare-deps.py"
if ($LASTEXITCODE) { throw 'Android dependency preparation failed' }
$build = Join-Path $PSScriptRoot 'build/arm64-v8a'
$dist = Join-Path $PSScriptRoot 'dist/arm64-v8a'
New-Item -ItemType Directory -Force $build,$dist | Out-Null
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
Run $CMake @('-S', $root, '-B', $build, '-G', 'Ninja', "-DCMAKE_MAKE_PROGRAM=$Ninja",
    "-DCMAKE_TOOLCHAIN_FILE=$Ndk/build/cmake/android.toolchain.cmake", '-DANDROID_ABI=arm64-v8a',
    '-DANDROID_PLATFORM=android-28', '-DANDROID_STL=c++_static', '-DCMAKE_BUILD_TYPE=Release',
    '-DVTM_TERMUX=ON', "-DVTM_TERMUX_OPT_LEVEL=$Optimization", "-DVTM_LUA_SOURCE=$preparedSources/lua")
Run $CMake @('--build', $build, '--target', 'vtm-tile', '--parallel', "$Jobs")
Copy-Item "$build/vtm-tile" "$dist/vtm-tile"
$llvm = "$Ndk/toolchains/llvm/prebuilt/windows-x86_64/bin"
Run "$llvm/llvm-strip.exe" @("$dist/vtm-tile")
$report = & "$llvm/llvm-readelf.exe" -W -h -l -d "$dist/vtm-tile"
if ($LASTEXITCODE) { throw 'ELF inspection failed' }
$report | Set-Content "$dist/elf-report.txt"
if (($report -join "`n") -notmatch 'AArch64' -or ($report -join "`n") -match 'libc\.so\.6|libstdc\+\+|libc\+\+_shared') { throw 'Unexpected ELF dependencies or architecture' }
$elfText = $report -join "`n"
if ($elfText -notmatch 'Type:\s+DYN' -or $elfText -notmatch '/system/bin/linker64' -or $elfText -notmatch 'FLAGS_1.*PIE') { throw 'Expected Android arm64 PIE executable' }
foreach ($match in [regex]::Matches($elfText, 'Shared library: \[([^\]]+)\]')) {
    if ($match.Groups[1].Value -notin @('libc.so','libm.so','libdl.so','liblog.so')) { throw "Unexpected dependency: $($match.Groups[1].Value)" }
}
$loadSegments = @($report | Where-Object { $_ -match '^\s+LOAD\s' })
if (!$loadSegments.Count) { throw 'ELF contains no LOAD segments' }
foreach ($segment in $loadSegments) {
    $alignment = ($segment.Trim() -split '\s+')[-1]
    if ([Convert]::ToInt64($alignment,16) -lt 16384) { throw "ELF segment alignment is below 16 KB: $segment" }
}
"$((Get-FileHash "$dist/vtm-tile" -Algorithm SHA256).Hash.ToLower())  vtm-tile" | Set-Content "$dist/SHA256SUMS" -Encoding ascii
Copy-Item "$root/LICENSE" "$dist/LICENSE-vtm.txt"
Copy-Item "$preparedSources/lua/lua.h" "$dist/LICENSE-lua.txt"
Copy-Item "$Ndk/NOTICE.toolchain" "$dist/LICENSE-ndk-toolchain.txt"
Get-ChildItem "$root/external/filezilla/FileZilla3/src/putty/COPYING","$root/external/filezilla/nettle/COPYING*" | Copy-Item -Destination $dist
Copy-Item "$root/external/filezilla/FileZilla3/COPYING" "$dist/LICENSE-filezilla.txt"
Copy-Item "$PSScriptRoot/THIRD-PARTY.txt" $dist
@("NDK: $Ndk", (Get-Content "$Ndk/source.properties"), "CMake: $CMake", "Ninja: $Ninja", "Optimization: -O$Optimization -g0", 'ABI: arm64-v8a; API: 28; STL: c++_static', (& $CMake --version), (& $Ninja --version), (& "$llvm/clang++.exe" --version)) | Set-Content "$dist/toolchain.txt"
Write-Host "Built $dist/vtm-tile"

