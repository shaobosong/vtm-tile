# Fixtures and mocked version probes only; no VTM process or signing material.
$ErrorActionPreference = 'Stop'
$savedExitCode = $global:LASTEXITCODE
. "$PSScriptRoot/../toolchain.ps1"
$fixture = Join-Path ([IO.Path]::GetTempPath()) ("vtm toolchain " + [guid]::NewGuid().ToString('N'))
$variables = @('JAVA_HOME','ANDROID_HOME','ANDROID_SDK_ROOT','ANDROID_NDK_HOME','GRADLE_HOME','GRADLE_USER_HOME','VTM_PYTHON','VTM_BASH')
$saved = @{}
foreach ($name in $variables) { $saved[$name] = [Environment]::GetEnvironmentVariable($name); [Environment]::SetEnvironmentVariable($name, $null) }
function Check($condition, $message) { if (!$condition) { throw $message } }
function Reject($action, $pattern) {
    try { & $action; throw 'Expected rejection' } catch { if ($_.Exception.Message -notmatch $pattern) { throw } }
}
function File($relative) {
    $path = Join-Path $fixture $relative
    New-Item -ItemType Directory -Force (Split-Path $path) | Out-Null
    [IO.File]::WriteAllText($path, '')
    return $path
}
try {
    Reject { Invoke-VtmTool "$env:SystemRoot/System32/cmd.exe" @('/c','exit 7') } 'failed \(7\)'
    # Replace process probes so fake .exe files are never executed.
    function Invoke-VtmTool($Program, $Arguments) {
        if ($script:probeFailure) { throw 'Mock tool failed (1)' }
        if ($Program -match 'java.exe$') { return 'openjdk version "17.0.10"' }
        if ($Program -match 'python.exe$') { return 'Python 3.13.0' }
        if ($Program -match 'gradle.bat$') { return 'Gradle 9.3.1' }
        return ''
    }
    $script:pathTool = File 'PATH tools/python.exe'
    function Get-Command { param($Name,$CommandType,$ErrorAction) if (!$script:noPath) { [pscustomobject]@{Source=$script:pathTool} } }
    Check ((Resolve-VtmTool VTM_PYTHON python.exe) -eq $script:pathTool) 'PATH fallback'
    $explicit = File 'explicit tools/python.exe'
    $env:VTM_PYTHON = File 'environment tools/python.exe'
    Check ((Resolve-VtmTool VTM_PYTHON python.exe $explicit) -eq $explicit) 'Explicit precedence'
    Check ((Get-VtmPython) -eq $env:VTM_PYTHON) 'Environment precedence'
    $env:VTM_PYTHON = Join-Path $fixture 'missing.exe'
    Reject { Get-VtmPython } 'Invalid VTM_PYTHON'
    $env:VTM_PYTHON = $null; $script:noPath = $true
    Reject { Get-VtmPython } 'Missing python.exe'
    Reject { Get-VtmJdk } 'JAVA_HOME'
    $env:JAVA_HOME = Join-Path $fixture 'JDK'
    File 'JDK/bin/java.exe' | Out-Null; File 'JDK/bin/keytool.exe' | Out-Null
    Check ((Get-VtmJdk).Keytool -like '*keytool.exe') 'JDK-only lookup'
    Assert-VtmVersion java.exe @('-version') 'version "([0-9]+)' ([version]'17.0')
    Reject { Assert-VtmVersion java.exe @('-version') 'version "([0-9.]+)' ([version]'21.0') } 'Unsupported tool version'
    $env:ANDROID_SDK_ROOT = Join-Path $fixture 'SDK'
    File 'SDK/platforms/android-36/android.jar' | Out-Null
    File 'SDK/build-tools/36.0.0/apksigner.bat' | Out-Null; File 'SDK/build-tools/36.0.0/aapt.exe' | Out-Null
    Check ((Get-VtmSdk).Root -eq $env:ANDROID_SDK_ROOT) 'Legacy SDK fallback'
    $env:ANDROID_HOME = Join-Path $fixture 'different SDK'
    Reject { Get-VtmSdk } 'must identify the same SDK'
    $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT
    $env:GRADLE_HOME = Join-Path $fixture 'Gradle'
    File 'Gradle/bin/gradle.bat' | Out-Null
    Check ((Get-VtmGradle) -like '*gradle.bat') 'GRADLE_HOME'
    $env:GRADLE_HOME = Join-Path $fixture 'missing Gradle'
    Reject { Get-VtmGradle } 'Invalid GRADLE_HOME'
    $env:VTM_BASH = File 'MSYS2/bin/bash.exe'
    $script:probeFailure = $true
    Reject { Get-VtmBash } 'failed'
    $script:probeFailure = $false
    Reject { Get-VtmNdk } 'ANDROID_NDK_HOME'
    $ndk = Join-Path $fixture 'NDK'
    File 'NDK/build/cmake/android.toolchain.cmake' | Out-Null; File 'NDK/source.properties' | Out-Null
    foreach ($tool in @('clang.exe','clang++.exe','llvm-ar.exe','llvm-ranlib.exe','llvm-strip.exe','llvm-readelf.exe')) { File "NDK/toolchains/llvm/prebuilt/windows-x86_64/bin/$tool" | Out-Null }
    Check ((Get-VtmNdk $ndk) -eq $ndk) 'Explicit NDK'
    $env:ANDROID_NDK_HOME = Join-Path $fixture 'missing NDK'
    Check ((Get-VtmNdk $ndk) -eq $ndk) 'Explicit NDK overrides environment'
    Reject { Get-VtmNdk } 'ANDROID_NDK_HOME'
    $sources = Join-Path $fixture 'sources'; $build = Join-Path $fixture 'outputs'
    $recipe = File 'build.sh'
    File 'sources/openssl/Makefile' | Out-Null
    Reject { Assert-VtmSshCache $sources $build $ndk $recipe } 'unrecorded'
    # Fresh source tree (no configured Makefiles).
    $sources = Join-Path $fixture 'fresh sources'
    Assert-VtmSshCache $sources $build $ndk $recipe
    Assert-VtmSshCache $sources $build $ndk $recipe
    [IO.File]::WriteAllText($recipe, 'changed flags')
    Reject { Assert-VtmSshCache $sources $build $ndk $recipe } 'cache changed'
    # Guard remains before any real key generation, without requiring a toolchain.
    $keyDirectory = Join-Path $fixture 'existing signing'
    File 'existing signing/release.p12' | Out-Null
    Reject { & "$PSScriptRoot/../init-release-key.ps1" -Directory $keyDirectory } 'refusing to overwrite'
    Reject { & "$PSScriptRoot/../build.ps1" -SharedRoot $fixture } 'SharedRoot'
    Reject { & "$PSScriptRoot/../verify-release.ps1" -Player $fixture } 'Player'
    Write-Host 'Toolchain fixtures passed: resolution, spaces, missing tools, versions, SDK conflicts, failure propagation, cache identity and key overwrite protection.'
} finally {
    $global:LASTEXITCODE = $savedExitCode
    foreach ($name in $variables) { [Environment]::SetEnvironmentVariable($name, $saved[$name]) }
    $tempRoot = [IO.Path]::GetFullPath([IO.Path]::GetTempPath()).TrimEnd('\') + '\'
    if (![IO.Path]::GetFullPath($fixture).StartsWith($tempRoot)) { throw 'Fixture cleanup escaped temp directory' }
    Remove-Item -LiteralPath $fixture -Recurse -Force -ErrorAction SilentlyContinue
}
