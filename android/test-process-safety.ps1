# Shared identity checks. Dot-source this file; it never kills a process by itself.
if (-not ('VtmTestCommandLine' -as [type])) {
    Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public static class VtmTestCommandLine {
    [DllImport("shell32.dll", CharSet=CharSet.Unicode, SetLastError=true)]
    static extern IntPtr CommandLineToArgvW(string command, out int count);
    [DllImport("kernel32.dll")] static extern IntPtr LocalFree(IntPtr memory);
    public static string[] Parse(string command) {
        if (String.IsNullOrWhiteSpace(command)) return new string[0];
        int count; var memory=CommandLineToArgvW(command, out count);
        if(memory==IntPtr.Zero) return new string[0];
        try {
            var args=new string[count];
            for(int i=0;i<count;i++) args[i]=Marshal.PtrToStringUni(Marshal.ReadIntPtr(memory,i*IntPtr.Size));
            return args;
        } finally { LocalFree(memory); }
    }
}
"@
}
function Select-VtmTestRoots {
    param([object[]]$Processes,[string]$Executable,[string[]]$Pins)
    foreach($pin in $Pins){if($pin -notmatch '^codex-test-[a-z0-9-]+$'){throw "Invalid test pin: $pin"}}
    foreach($proc in $Processes){
        if(!$proc.ExecutablePath -or ![string]::Equals($proc.ExecutablePath,$Executable,[StringComparison]::OrdinalIgnoreCase)){continue}
        $arguments=[VtmTestCommandLine]::Parse($proc.CommandLine)
        $actualPin=$null
        for($i=1;$i -lt $arguments.Length;$i++){
            if($arguments[$i] -cin @('-r','--run','--')){break}
            if($arguments[$i] -ceq '-p' -or $arguments[$i] -ceq '--pin'){
                $i++;if($i -lt $arguments.Length){$actualPin=$arguments[$i]}
            } elseif($arguments[$i] -cin @('-c','--config','-x','--script','--cwd','--env','--title')) {
                $i++ # A value containing '-p' is not a pin option.
            } elseif($arguments[$i] -cnotin @('-s','--server','-d','--daemon','-m','--monitor','-q','--quiet')) {
                break # Do not scan positional application arguments as VTM options.
            }
        }
        foreach($pin in $Pins){
            if($actualPin -ceq $pin -or $actualPin -ceq "$pin-tile"){$proc;break}
        }
    }
}
function Stop-VtmTestProcesses {
    [CmdletBinding(SupportsShouldProcess)]
    param([string]$Executable,[string[]]$Pins)
    $snapshot=@(Get-CimInstance Win32_Process)
    $roots=@(Select-VtmTestRoots -Processes $snapshot -Executable $Executable -Pins $Pins)
    function Test-SameProcess($saved){
        $live=Get-CimInstance Win32_Process -Filter "ProcessId=$($saved.ProcessId)" -ErrorAction SilentlyContinue
        if($live -and $live.CreationDate -eq $saved.CreationDate -and $live.ExecutablePath -eq $saved.ExecutablePath -and $live.CommandLine -ceq $saved.CommandLine){return $live}
        return $null
    }
    function Stop-OwnedTree($saved){
        if(!(Test-SameProcess $saved)){Write-Warning "Skip unverified test PID $($saved.ProcessId)";return}
        foreach($child in $snapshot){
            if($child.ParentProcessId -eq $saved.ProcessId -and $child.CreationDate -ge $saved.CreationDate){
                if(!(Test-SameProcess $saved)){Write-Warning "Test ancestry changed; skipping descendants";return}
                Stop-OwnedTree $child
            }
        }
        $live=Test-SameProcess $saved
        if($live -and $PSCmdlet.ShouldProcess("PID $($saved.ProcessId) $($saved.ExecutablePath)",'Stop verified test process')){
            # Acquire a Process object and validate its creation time before terminating it.
            $handle=Get-Process -Id $saved.ProcessId -ErrorAction SilentlyContinue
            if($handle -and $handle.StartTime.ToUniversalTime() -eq $saved.CreationDate.ToUniversalTime() -and (Test-SameProcess $saved)){
                $handle.Kill()
            }else{Write-Warning "Skip changed test PID $($saved.ProcessId)"}
        }
    }
    foreach($root in $roots){
        # Revalidate the full root identity immediately before following its descendants.
        if(@(Select-VtmTestRoots -Processes @(Test-SameProcess $root) -Executable $Executable -Pins $Pins).Count){Stop-OwnedTree $root}
    }
}
