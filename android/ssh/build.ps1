[CmdletBinding()]
param()
$ErrorActionPreference='Stop'
. "$PSScriptRoot/../toolchain.ps1"
$python = Get-VtmPython
$bash = Get-VtmBash
$ndk = Get-VtmNdk
$preparedSources = & $python "$PSScriptRoot/../prepare-deps.py"
if($LASTEXITCODE){throw 'SSH source verification failed'}
Assert-VtmSshCache $preparedSources "$PSScriptRoot/../build/ssh" $ndk "$PSScriptRoot/build.sh"
& $bash "$PSScriptRoot/build.sh" $ndk $preparedSources
if($LASTEXITCODE){throw 'SSH cross build failed; see android/build/ssh logs'}

$report=Get-Content "$PSScriptRoot/../build/ssh/ssh-elf-report.txt" -Raw
if($report -notmatch '/system/bin/linker64'){throw 'SSH is not an Android PIE executable'}
foreach($dependency in [regex]::Matches($report,'Shared library: \[([^\]]+)\]')){
    if($dependency.Groups[1].Value -notin @('libc.so','libm.so','libdl.so','liblog.so')){throw "Unexpected SSH dependency: $($dependency.Groups[1].Value)"}
}
foreach($segment in ($report -split "`n" | Where-Object{$_ -match '^\s+LOAD\s'})){
    $align=($segment.Trim() -split '\s+')[-1]
    if([Convert]::ToInt64($align,16) -lt 16384){throw 'SSH LOAD segment alignment is below 16 KB'}
}
