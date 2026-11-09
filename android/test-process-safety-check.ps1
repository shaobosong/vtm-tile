# Simulation only: no real process discovery, spawning or termination.
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'test-process-safety.ps1')
$exe='C:\fake\vtm-tile.exe'
$pin='codex-test-safety-123'
$epoch=[datetime]'2026-01-01T00:00:00Z'
function Record($id,$parent,$path,$command){
    [pscustomobject]@{ProcessId=$id;ParentProcessId=$parent;ExecutablePath=$path;CommandLine=$command;CreationDate=$epoch.AddSeconds($id)}
}
$records=@(
    (Record 1 99 $exe "vtm-tile -p $pin -s"),
    (Record 2 1 'C:\fake\shell.exe' 'shell'),
    (Record 3 99 $exe 'vtm-tile -p normal-user-session'),
    (Record 4 99 $exe "vtm-tile --title $pin"),
    (Record 5 99 $exe "vtm-tile -p $pin-extra"),
    (Record 6 99 'C:\other\vtm-tile.exe' "vtm-tile -p $pin"),
    (Record 7 99 $exe "vtm-tile -s -p $pin-tile"),
    (Record 8 99 $exe "vtm-tile -p `"$pin`""),
    (Record 9 99 $exe "vtm-tile --title `" -p $pin `""),
    (Record 10 99 $exe "vtm-tile -p $pin -p normal-user-session"),
    (Record 11 99 $exe "vtm-tile -c -p $pin"),
    (Record 12 99 $exe "vtm-tile -r term -p $pin")
)
$selected=@(Select-VtmTestRoots -Processes $records -Executable $exe -Pins @($pin))
if(($selected.ProcessId -join ',') -ne '1,7,8'){throw 'Exact pin/path selection failed'}
try {Select-VtmTestRoots -Processes $records -Executable $exe -Pins @('normal-user-session');throw 'Accepted user pin'}catch{if($_.Exception.Message -eq 'Accepted user pin'){throw}}
$script:terminated=[Collections.Generic.List[int]]::new()
$script:reused=@()
# Shadow OS functions: every process record and handle below is simulated.
function Get-CimInstance {
    param($ClassName,$Filter,$ErrorAction)
    if(!$Filter){return $records}
    $id=[int]($Filter -replace 'ProcessId=','')
    $record=$records | Where-Object ProcessId -eq $id | Select-Object -First 1
    if($id -in $script:reused){$record=$record.PSObject.Copy();$record.CreationDate=$record.CreationDate.AddMinutes(1)}
    return $record
}
function Get-Process {
    param($Id,$ErrorAction)
    $record=$records | Where-Object ProcessId -eq $Id | Select-Object -First 1
    $handle=[pscustomobject]@{Id=$Id;StartTime=$record.CreationDate}
    $handle | Add-Member ScriptMethod Kill {$script:terminated.Add($this.Id)}
    return $handle
}
Stop-VtmTestProcesses -Executable $exe -Pins @($pin) -Confirm:$false
if(($script:terminated -join ',') -ne '2,1,7,8'){throw "Unexpected simulated victims: $script:terminated"}
$script:terminated.Clear();$script:reused=@(1,7,8)
Stop-VtmTestProcesses -Executable $exe -Pins @($pin) -Confirm:$false
if($script:terminated.Count){throw 'Reused root PID or descendants were terminated'}
$script:terminated.Clear();$script:reused=@(2)
Stop-VtmTestProcesses -Executable $exe -Pins @($pin) -Confirm:$false
if($script:terminated.Contains(2) -or $script:terminated.Contains(3)){throw 'Reused child or normal session was terminated'}
Write-Host 'Simulation passed: exact pins, executable path, verified descendants and PID reuse guards; no real processes touched.'
