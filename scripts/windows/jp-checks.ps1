<#
 JaiPlayer DEV build checks on Windows, run as-is on the laptop (owner rule 2026-12-06: no hand tests). Prints PASS, FAIL, SKIP or
 BLOCKED per check, exits 1 when any check failed or a required case did not run.
   powershell -ExecutionPolicy Bypass -File scripts\windows\jp-checks.ps1 -Msi <new .msi> [-PreviousMsi <older .msi> | -Fresh] [-Media <a short video file>]
 Run it from a normal (non-elevated) window when the msi installs per user. If it must run elevated, the app starts elevated too (the script
 prints a NOTE on every launch), which is not a true user launch.
 Needs the DEV .msi (its app reports its state to the file named by JAIPLAYER_STATE_FILE, a DEV-only hook, StateReport.kt).
 Checks: JP-019 (the new DEV build installs over the previous one: the previous build, from -PreviousMsi or the DEV build installed, and the new
 one are each verified by ProductCode and version, one entry, exit code 0, not 1638), launch (the new version reports Home), JP-026 (a missing
 path on the command line gives the "can't be found" state), JP-025 (a non-media file gives "can't play" within 12 s and the screen stays Home),
 JP-027 (a valid clip opened by a second launch closes that message and plays: the same clip, playing, its position rising between two
 samples). JP-024 and the window minimum are covered by unit tests (SKIP here).
 Coverage (AST-031): the clip is made here (New-Clip: a silent 30 s AVI, 2 MB, checked by its SHA-256) unless -Media names another file. A run is
 an upgrade (the default) or, with -Fresh, a first install on a machine where any DEV build is removed first. Every required case (the
 JP-019 case of the run's kind, launch, JP-026, JP-025, JP-027) must run: one that did not is BLOCKED and the run FAILs, so a partial run
 never PASSes. A missing -Media file or a clip that does not match its SHA-256 is a FAIL, never a SKIP.
#>
param([Parameter(Mandatory)][string]$Msi, [string]$PreviousMsi, [switch]$Fresh, [string]$Media, [string]$Work = (Join-Path $env:TEMP 'jp-checks'), [string]$RunId = 'manual', [string]$StatusFile = (Join-Path $Work 'status.txt'))
$ErrorActionPreference = 'Stop'
$failed = 0

$lines = New-Object System.Collections.Generic.List[string]
function Log($line) { Write-Host $line; $script:lines.Add([string]$line) }
function Write-Status {
    # The run-bound final status line (AST-008): all log lines first, then {"runId":"...","result":"PASS|FAIL"} as the LAST line. The whole file is
    # written to <path>.tmp and moved into place as the last action, so a reader never sees a half-written file.
    $result = if ($script:failed -gt 0) { 'FAIL' } else { 'PASS' }
    $final = [ordered]@{ runId = $RunId; result = $result } | ConvertTo-Json -Compress
    $all = @($script:lines) + $final
    $tmp = "$StatusFile.tmp"
    New-Item -ItemType Directory -Force (Split-Path -Parent $StatusFile) | Out-Null
    [IO.File]::WriteAllLines($tmp, [string[]]$all, (New-Object Text.UTF8Encoding($true)))
    Move-Item -LiteralPath $tmp -Destination $StatusFile -Force
}
function Check($name, [scriptblock]$body) {
    try { $ok = & $body; if ($ok -is [bool] -and $ok) { Log "PASS  $name" } else { Log "FAIL  $name  ($ok)"; $script:failed++ } }
    catch { Log "FAIL  $name  ($($_.Exception.Message))"; $script:failed++ }
}
function Skip($name, $why) { Log "SKIP  $name  ($why)" }
# The cases a full acceptance needs (AST-031); each is marked when its check runs, whatever its result.
$required = [ordered]@{}
function Need($case, $why) { $script:required[$case] = $why }
function Case($case, $name, [scriptblock]$body) { $script:required.Remove($case); Check $name $body }
# A required case that never ran blocks full acceptance: the run FAILs, it is never a PASS with less coverage (AST-031).
function Close-Coverage {
    foreach ($case in @($script:required.Keys)) { Log "BLOCKED  $case  ($($script:required[$case]))"; $script:failed++ }
    $script:required.Clear()
    Log "jp-checks: $($script:failed) failed or blocked"
}
try {
New-Item -ItemType Directory -Force $Work | Out-Null
$elevated = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
$Msi = (Resolve-Path $Msi).Path
$kind = if ($Fresh) { 'fresh' } else { 'upgrade' }
Need "JP-019 $kind" $(if ($Fresh) { 'the fresh install did not run' } else { 'no previous DEV build was given or installed: pass -PreviousMsi <older DEV .msi>, or -Fresh for a first install' })
Need 'launch' 'the app was not launched'
Need 'JP-026' 'not run'
Need 'JP-025' 'not run'
Need 'JP-027' 'not run'

# ---- The clip (AST-031): made here, the same bytes every time (ClipFixture.kt in the tests makes the same file) ----
$ClipSha256 = 'EB397FA233D8C87A2EB5E25A3BFC2212A51D606F02FB59E89C8941DAD6106053'
function Put($w, [string]$fourcc) { $w.Write([byte[]][Text.Encoding]::ASCII.GetBytes($fourcc)) }
function I32($w, [int]$v) { $w.Write([int]$v) }
function I16($w, [int]$v) { $w.Write([int16]$v) }
function New-Clip($path) {
    # A silent, uncompressed AVI: 64x36, 10 frames a second, 30 s, a white bar moving over grey.
    $width = 64; $height = 36; $fps = 10; $frames = 300; $row = $width * 3; $size = $row * $height
    $hdrl = 4 + (8 + 56) + (8 + 4 + (8 + 56) + (8 + 40)); $movi = 4 + $frames * (8 + $size); $idx1 = 16 * $frames
    $base = New-Object byte[] $size
    for ($i = 0; $i -lt $size; $i++) { $base[$i] = 0x30 }
    $frame = New-Object byte[] $size
    $stream = [IO.File]::Create($path)
    $w = New-Object IO.BinaryWriter($stream)
    try {
        Put $w 'RIFF'; I32 $w (4 + (8 + $hdrl) + (8 + $movi) + (8 + $idx1)); Put $w 'AVI '
        Put $w 'LIST'; I32 $w $hdrl; Put $w 'hdrl'
        Put $w 'avih'; I32 $w 56
        foreach ($v in @(100000, ($size * $fps), 0, 0x10, $frames, 0, 1, $size, $width, $height, 0, 0, 0, 0)) { I32 $w $v }
        Put $w 'LIST'; I32 $w (4 + (8 + 56) + (8 + 40)); Put $w 'strl'
        Put $w 'strh'; I32 $w 56
        Put $w 'vids'; Put $w 'DIB '; I32 $w 0; I16 $w 0; I16 $w 0
        foreach ($v in @(0, 1, $fps, 0, $frames, $size, -1, 0)) { I32 $w $v }
        foreach ($v in @(0, 0, $width, $height)) { I16 $w $v }
        Put $w 'strf'; I32 $w 40
        I32 $w 40; I32 $w $width; I32 $w $height; I16 $w 1; I16 $w 24; I32 $w 0; I32 $w $size; I32 $w 0; I32 $w 0; I32 $w 0; I32 $w 0
        Put $w 'LIST'; I32 $w $movi; Put $w 'movi'
        for ($n = 0; $n -lt $frames; $n++) {
            [Array]::Copy($base, $frame, $size)
            $bar = ($n * 2) % $width
            for ($dx = 0; $dx -lt 4; $dx++) {
                $x = ($bar + $dx) % $width
                for ($y = 0; $y -lt $height; $y++) { $i = $y * $row + $x * 3; $frame[$i] = 0xF0; $frame[$i + 1] = 0xF0; $frame[$i + 2] = 0xF0 }
            }
            Put $w '00db'; I32 $w $size; $w.Write([byte[]]$frame)
        }
        Put $w 'idx1'; I32 $w $idx1
        for ($n = 0; $n -lt $frames; $n++) { Put $w '00db'; I32 $w 0x10; I32 $w (4 + $n * (8 + $size)); I32 $w $size }
    } finally { $w.Close() }
}
function Clip {
    if ($Media) {
        if (-not (Test-Path -LiteralPath $Media -PathType Leaf)) { throw "the clip given by -Media is missing: $Media" }
        return (Resolve-Path -LiteralPath $Media).Path
    }
    $path = Join-Path $Work 'jp-clip.avi'
    if (-not (Test-Path -LiteralPath $path) -or (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash -ne $ClipSha256) { New-Clip $path }
    $hash = (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash
    if ($hash -ne $ClipSha256) { throw "the clip made here is not the expected one: SHA-256 $hash, expected $ClipSha256" }
    return $path
}

# ---- Installs (JP-019): every build is known by its ProductCode and version, read from the .msi ----
function Invoke($obj, $name, $kind_, $args_) { $obj.GetType().InvokeMember($name, $kind_, $null, $obj, $args_) }
function MsiInfo($path) {
    $installer = New-Object -ComObject WindowsInstaller.Installer
    $db = Invoke $installer 'OpenDatabase' 'InvokeMethod' @($path, 0)
    $info = @{}
    foreach ($property in 'ProductCode', 'ProductVersion') {
        $view = Invoke $db 'OpenView' 'InvokeMethod' @("SELECT ``Value`` FROM ``Property`` WHERE ``Property``='$property'")
        Invoke $view 'Execute' 'InvokeMethod' $null | Out-Null
        $rec = Invoke $view 'Fetch' 'InvokeMethod' $null
        if ($rec) { $info[$property] = [string](Invoke $rec 'StringData' 'GetProperty' @([int]1)) }
        Invoke $view 'Close' 'InvokeMethod' $null | Out-Null
    }
    # Let go of the database, or msiexec may find the file in use.
    $db = $null; $installer = $null; [GC]::Collect(); [GC]::WaitForPendingFinalizers()
    if (-not $info['ProductCode'] -or -not $info['ProductVersion']) { throw "read the ProductCode and ProductVersion of $path" }
    return [pscustomobject]@{ Code = $info['ProductCode']; Version = $info['ProductVersion'] }
}
function Install($file, $label) {
    $log = Join-Path $Work "$label.log"
    $p = Start-Process msiexec.exe -ArgumentList "/i `"$file`" /qn /norestart /l*v `"$log`"" -Wait -PassThru
    return $p.ExitCode
}
function Uninstall($code) {
    $p = Start-Process msiexec.exe -ArgumentList "/x $code /qn /norestart /l*v `"$(Join-Path $Work 'remove.log')`"" -Wait -PassThru
    return $p.ExitCode
}
function Entries { @(Get-ItemProperty 'HKLM:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*', 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\*' -ErrorAction SilentlyContinue | Where-Object { $_.DisplayName -like '*JaiPlayer DEV*' }) }
function Installed { @(Entries | ForEach-Object { [pscustomobject]@{ Code = [string]$_.PSChildName; Version = [string]$_.DisplayVersion } }) }
# $true when exactly one DEV build is installed and it is $expected; otherwise why not.
function IsInstalled($expected) {
    $now = @(Installed)
    if ($now.Count -ne 1) { return "$($now.Count) JaiPlayer DEV entries in Apps and features" }
    if ($now[0].Code -ne $expected.Code) { return "installed $($now[0].Code), expected $($expected.Code)" }
    if ($now[0].Version -ne $expected.Version) { return "installed version $($now[0].Version), expected $($expected.Version)" }
    return $true
}
function StopApp { Get-Process -Name 'JaiPlayer DEV', 'KS JaiPlayer DEV' -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue; Start-Sleep -Milliseconds 800 }

StopApp
$new = MsiInfo $Msi
Log "RUN  kind=$kind  new build $($new.Version) $($new.Code)"
if ($Fresh) {
    foreach ($e in @(Installed)) { $c = Uninstall $e.Code; Log "NOTE  removed the installed DEV build $($e.Version) $($e.Code) for a fresh install (msiexec exit $c)" }
    Case "JP-019 fresh" "JP-019 the new DEV build installs where no DEV build is (exit 0), one entry, its own ProductCode and version" {
        $before = @(Installed).Count
        if ($before -ne 0) { return "$before DEV builds are still installed" }
        $c = Install $Msi 'new'; if ($c -ne 0) { return "msiexec exit $c, see $Work\new.log" }
        return (IsInstalled $new)
    }
} else {
    $previous = $null
    if ($PreviousMsi) {
        $older = MsiInfo (Resolve-Path $PreviousMsi).Path
        Check "JP-019 the previous DEV build $($older.Version) $($older.Code) installs and is the one installed" {
            $c = Install (Resolve-Path $PreviousMsi).Path 'previous'; if ($c -ne 0) { return "msiexec exit $c" }
            $ok = IsInstalled $older
            if ($ok -is [bool]) { $script:previous = $older }
            return $ok
        }
    } else {
        $now = @(Installed)
        if ($now.Count -eq 1) { $previous = $now[0]; Log "NOTE  previous DEV build: the one installed, $($previous.Version) $($previous.Code)" }
        elseif ($now.Count -gt 1) { Log "NOTE  $($now.Count) DEV builds are installed: no single previous build to upgrade from" }
    }
    if ($previous -and $previous.Code -eq $new.Code) { Log "NOTE  the installed DEV build is this very build: installing it again is not an upgrade"; $previous = $null }
    if ($previous) {
        Case "JP-019 upgrade" "JP-019 the new DEV build replaces the previous one ($($previous.Version) $($previous.Code) -> $($new.Version) $($new.Code)): exit 0, never 1638, one entry" {
            $c = Install $Msi 'new'; if ($c -ne 0) { return "msiexec exit $c, see $Work\new.log" }
            if (@(Installed | Where-Object { $_.Code -eq $previous.Code }).Count -gt 0) { return "the previous build $($previous.Code) is still installed" }
            return (IsInstalled $new)
        }
    } else {
        # The app checks still run on the new build; the upgrade case stays BLOCKED.
        Check 'the new DEV build installs (not an upgrade: no previous build)' { $c = Install $Msi 'new'; if ($c -ne 0) { return "msiexec exit $c" }; return (IsInstalled $new) }
    }
}

$exe = @("$env:ProgramFiles", "${env:ProgramFiles(x86)}", "$env:LOCALAPPDATA\Programs", "$env:LOCALAPPDATA") |
    ForEach-Object { Get-ChildItem -Path $_ -Filter 'JaiPlayer DEV.exe' -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1 } | Select-Object -First 1
if (-not $exe) { throw 'find the installed JaiPlayer DEV.exe' }

$state = Join-Path $Work 'state.json'
function Launch([string[]]$arguments) {
    Remove-Item $state -ErrorAction SilentlyContinue
    $env:JAIPLAYER_STATE_FILE = $state
    if ($script:elevated) { Log 'NOTE  the script is elevated, so the app starts elevated too; run it from a normal window after the install step for a true user launch' }
    # Paths with spaces are quoted; no argument list at all when there is nothing to pass (PowerShell 5.1 refuses an empty one).
    $quoted = @($arguments | Where-Object { $_ } | ForEach-Object { '"' + $_ + '"' })
    if ($quoted.Count -gt 0) { Start-Process -FilePath $exe.FullName -ArgumentList $quoted | Out-Null }
    else { Start-Process -FilePath $exe.FullName | Out-Null }
}
function State { if (Test-Path $state) { try { Get-Content $state -Raw | ConvertFrom-Json } catch { $null } } }
function Until($seconds, [scriptblock]$condition) {
    $end = (Get-Date).AddSeconds($seconds)
    while ((Get-Date) -lt $end) { $s = State; if ($s -and (& $condition $s)) { return $s }; Start-Sleep -Milliseconds 300 }
    return $null
}

StopApp
Launch @()
Case 'launch' "launch: the app starts, reports Home and runs the new version $($new.Version)" {
    $s = Until 30 { param($s) $s.screen -eq 'Home' }
    if (-not $s) { return 'no Home state in 30 s' }
    if (-not ([string]$s.version).StartsWith($new.Version)) { return "the app reports version $($s.version), expected $($new.Version)" }
    Log "NOTE  the app reports version $($s.version)"
    return $true
}
StopApp

Launch @((Join-Path $Work 'no-such-file.mkv'))
Case 'JP-026' "JP-026 a missing command-line path says it can't be found and the app stays on Home" {
    $s = Until 30 { param($s) $s.openProblem -eq 'NotFound' }
    if ($s -and $s.screen -eq 'Home' -and $s.openProblemName -like '*no-such-file*') { $true } else { 'state: ' + ($s | ConvertTo-Json -Compress) }
}
StopApp

$text = Join-Path $Work 'SHA256SUMS'; Set-Content $text 'abc  file' -Encoding ASCII
Launch @($text)
Case 'JP-025' "JP-025 a non-media file gives Can't play within 12 s and the screen stays Home" {
    $s = Until 12 { param($s) $s.openProblem -eq 'CannotPlay' }
    if ($s -and $s.screen -eq 'Home') { $true } else { 'state: ' + ($s | ConvertTo-Json -Compress) }
}
# The dialog is up: a second launch opens the clip in the running window. It must be the clip, playing, its position rising (AST-031).
Case 'JP-027' "JP-027 a valid clip opened by a second launch closes the Can't play message and plays (same clip, playing, position rising)" {
    $clip = Clip
    $name = Split-Path -Leaf $clip
    Launch @($clip)
    $first = Until 25 { param($s) $s.screen -eq 'Player' -and -not $s.openProblem -and $s.playing -eq $true -and $s.media -eq $name }
    if (-not $first) { return "the clip $name never played: " + ((State) | ConvertTo-Json -Compress) }
    Start-Sleep -Milliseconds 2000
    $second = State
    if (-not $second) { return 'no second sample' }
    if ($second.media -ne $name) { return "wrong clip: $($second.media), expected $name" }
    if ($second.openProblem) { return "a message is up: $($second.openProblem)" }
    if ($second.playing -ne $true) { return "stalled: not playing at the second sample" }
    if ([long]$second.positionMs -le [long]$first.positionMs) { return "stalled: the position went from $($first.positionMs) to $($second.positionMs) ms" }
    return $true
}
StopApp

# JP-031: the language choice is kept across a restart (the drop-down itself is unit-tested in SettingDropDownTest). The DEV
# build's settings are in its own registry node, never the production one; the value there before is put back.
$prefs = 'HKCU:\Software\JavaSoft\Prefs\com\ks\jaiplayer-dev'
$savedLanguage = (Get-ItemProperty -Path $prefs -Name language -ErrorAction SilentlyContinue).language
try {
    if (-not (Test-Path $prefs)) { New-Item -Path $prefs | Out-Null }
    Set-ItemProperty -Path $prefs -Name language -Value 'hi'
    Launch @()
    $s = Until 30 { param($s) $s.screen -eq 'Home' }
    if ($s -and $null -eq $s.language) { Skip 'JP-031 language kept across a restart' 'this build reports no language' }
    else {
        Check 'JP-031 a saved Hindi choice is shown after a restart, and English after the choice changes to English' {
            if (-not $s) { return 'no Home state in 30 s with Hindi chosen' }
            if ($s.language -ne 'hi') { return "Hindi chosen, the app shows $($s.language)" }
            StopApp
            Set-ItemProperty -Path $prefs -Name language -Value 'en'
            Launch @()
            $e = Until 30 { param($s) $s.screen -eq 'Home' }
            if (-not $e) { return 'no Home state in 30 s with English chosen' }
            if ($e.language -ne 'en') { return "English chosen, the app shows $($e.language)" }
            return $true
        }
    }
} finally {
    StopApp
    if ($null -eq $savedLanguage) { Remove-ItemProperty -Path $prefs -Name language -ErrorAction SilentlyContinue }
    else { Set-ItemProperty -Path $prefs -Name language -Value $savedLanguage }
}
Skip 'JP-024 Check for updates answer visible at 600x450' 'unit-tested in CheckForUpdatesTest; no UI driver on Windows yet'
Skip 'minimum window 480x360 dp at every scale' 'unit-tested in FullScreenMemoryTest'
Remove-Item Env:JAIPLAYER_STATE_FILE -ErrorAction SilentlyContinue
Close-Coverage
}
catch { Log "FAIL  the checks stopped early ($($_.Exception.Message))"; $failed++; Close-Coverage }
finally { Write-Status }
exit $(if ($failed -gt 0) { 1 } else { 0 })
