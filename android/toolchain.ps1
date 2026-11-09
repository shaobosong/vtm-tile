# Shared Windows tool discovery. Importing this file has no side effects.
function Resolve-VtmTool {
    param([string]$Variable, [string]$Command, [string]$Explicit)
    $selected = if ($Explicit) { $Explicit } else { [Environment]::GetEnvironmentVariable($Variable) }
    if ($selected) {
        if (!(Test-Path -LiteralPath $selected -PathType Leaf)) { throw "Invalid $Variable tool: $selected" }
        $path = (Resolve-Path -LiteralPath $selected).Path
    } else {
        $found = Get-Command $Command -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
        if (!$found) {
            $hint = if ($Variable -eq 'GRADLE_HOME') { 'the Gradle installation directory' } else { 'its executable' }
            throw "Missing $Command. Set $Variable to $hint or add $Command to PATH."
        }
        $path = $found.Source
    }
    Write-Host "$Variable tool: $path"
    return $path
}
function Require-VtmFile([string]$Path, [string]$Setting) {
    if (!(Test-Path -LiteralPath $Path -PathType Leaf)) { throw "Missing $Path. Check $Setting." }
    return [IO.Path]::GetFullPath($Path)
}
function Invoke-VtmTool {
    param([string]$Program, [string[]]$Arguments)
    $output = & $Program @Arguments 2>&1
    if ($LASTEXITCODE) { throw "$Program failed ($LASTEXITCODE): $output" }
    return $output
}
function Assert-VtmVersion([string]$Program, [string[]]$Arguments, [string]$Pattern, [version]$Minimum) {
    $output = (Invoke-VtmTool $Program $Arguments) -join "`n"
    if ($output -notmatch $Pattern) {
        throw "Unsupported tool version: $Program; requires $Minimum or newer. $output"
    }
    $number = $Matches[1]
    if (!$number.Contains('.')) { $number += '.0' }
    if ([version]$number -lt $Minimum) {
        throw "Unsupported tool version: $Program; requires $Minimum or newer. $output"
    }
}
function Get-VtmJdk {
    if (!$env:JAVA_HOME) { throw 'Set JAVA_HOME to a JDK 17+ installation.' }
    $java = Require-VtmFile "$env:JAVA_HOME/bin/java.exe" JAVA_HOME
    $keytool = Require-VtmFile "$env:JAVA_HOME/bin/keytool.exe" JAVA_HOME
    Assert-VtmVersion $java @('-version') 'version "([0-9]+(?:\.[0-9]+){0,2})' ([version]'17.0')
    Write-Host "JAVA_HOME: $env:JAVA_HOME"
    return @{ Java = $java; Keytool = $keytool }
}
function Get-VtmSdk {
    $sdk = $env:ANDROID_HOME
    if (!$sdk) { $sdk = $env:ANDROID_SDK_ROOT }
    if (!$sdk) { throw 'Set ANDROID_HOME to the Android SDK installation.' }
    $sdk = [IO.Path]::GetFullPath($sdk).TrimEnd('\','/')
    if ($env:ANDROID_HOME -and $env:ANDROID_SDK_ROOT -and
        $sdk -ne [IO.Path]::GetFullPath($env:ANDROID_SDK_ROOT).TrimEnd('\','/')) {
        throw 'ANDROID_HOME and ANDROID_SDK_ROOT must identify the same SDK.'
    }
    Require-VtmFile "$sdk/platforms/android-36/android.jar" ANDROID_HOME | Out-Null
    $tools = Get-ChildItem "$sdk/build-tools" -Directory -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' -and [version]$_.Name -ge [version]'36.0.0' } |
        Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
    if (!$tools) { throw 'Install SDK Build Tools 36.0.0+ in ANDROID_HOME.' }
    foreach ($name in @('apksigner.bat','aapt.exe')) { Require-VtmFile (Join-Path $tools.FullName $name) ANDROID_HOME | Out-Null }
    Write-Host "Android SDK: $sdk"
    return @{ Root = $sdk; BuildTools = $tools.FullName }
}
function Get-VtmNdk([string]$Explicit) {
    $ndk = if ($Explicit) { $Explicit } else { $env:ANDROID_NDK_HOME }
    if (!$ndk) { throw 'Set ANDROID_NDK_HOME to a specific Android NDK installation.' }
    $ndk = [IO.Path]::GetFullPath($ndk).TrimEnd('\','/')
    Require-VtmFile "$ndk/build/cmake/android.toolchain.cmake" ANDROID_NDK_HOME | Out-Null
    Require-VtmFile "$ndk/source.properties" ANDROID_NDK_HOME | Out-Null
    foreach ($tool in @('clang.exe','clang++.exe','llvm-ar.exe','llvm-ranlib.exe','llvm-strip.exe','llvm-readelf.exe')) {
        Require-VtmFile "$ndk/toolchains/llvm/prebuilt/windows-x86_64/bin/$tool" ANDROID_NDK_HOME | Out-Null
    }
    Write-Host "Android NDK: $ndk"
    return $ndk
}
function Get-VtmPython {
    $python = Resolve-VtmTool VTM_PYTHON python.exe
    Assert-VtmVersion $python @('--version') 'Python (\d+\.\d+\.\d+)' ([version]'3.12')
    return $python
}
function Get-VtmGradle {
    $explicit = if ($env:GRADLE_HOME) { Join-Path $env:GRADLE_HOME 'bin/gradle.bat' } else { $null }
    $gradle = Resolve-VtmTool GRADLE_HOME gradle.bat $explicit
    Assert-VtmVersion $gradle @('--version') 'Gradle (\d+\.\d+(?:\.\d+)?)' ([version]'9.3.1')
    return $gradle
}
function Get-VtmBash {
    $bash = Resolve-VtmTool VTM_BASH bash.exe
    # Check inside the selected runtime, not Windows PATH (which may contain WSL/Git Bash).
    Invoke-VtmTool $bash @('-c', 'export PATH=/usr/bin:/bin:$PATH; test -x /usr/bin/pacman.exe || { echo "MSYS2 Bash required" >&2; exit 1; }; for tool in cygpath make perl sed awk grep; do command -v "$tool" >/dev/null || { echo "Missing MSYS2 tool: $tool" >&2; exit 1; }; done') | Out-Null
    return $bash
}
function Assert-VtmSshCache([string]$Sources, [string]$Build, [string]$Ndk, [string]$Recipe) {
    $stamp = Join-Path $Build 'toolchain.json'
    $identity = [ordered]@{ Ndk = $Ndk; Revision = (Get-Content "$Ndk/source.properties" -Raw);
                   Recipe = (Get-FileHash $Recipe -Algorithm SHA256).Hash } | ConvertTo-Json -Compress
    $configured = @('openssl/Makefile','zlib/configure.log','openssh/Makefile') |
        Where-Object { Test-Path (Join-Path $Sources $_) }
    if ((Test-Path $stamp) -and (Get-Content $stamp -Raw).Trim() -ne $identity -or
        (!(Test-Path $stamp) -and $configured.Count)) {
        throw "SSH toolchain cache changed or is unrecorded. Move aside the prepared tree $Sources and SSH outputs $Build, then rerun to prepare fresh sources. No files were deleted."
    }
    New-Item -ItemType Directory -Force $Build | Out-Null
    [IO.File]::WriteAllText($stamp, $identity)
}
