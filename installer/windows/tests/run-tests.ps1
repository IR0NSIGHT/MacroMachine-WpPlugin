#Requires -Version 5.1
# Installs into a fake WorldPainter folder (per-user, no admin) and checks the result.
# Uses its own AppId and uninstaller folder, so a real MacroMachine install is never touched.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string] $IsccPath,
    [Parameter(Mandatory = $true)][string] $PluginJar,
    [Parameter(Mandatory = $true)][string] $Version
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest

$root = Join-Path ([IO.Path]::GetTempPath()) ('macromachine-setup-test-' + [guid]::NewGuid().ToString('N'))
$wp = Join-Path $root 'World Painter'          # space on purpose
$plugins = Join-Path $root 'plugins'
$uninstallDir = Join-Path $root 'uninstaller'
$guid = '3EA75D52-9B20-4051-A96F-71C8F76D9BF1'
$uninstallKey = "HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\{$guid}_is1"
if (Test-Path $uninstallKey) { throw "Test registration already exists: $uninstallKey. Remove it first." }

function Fail([string] $Message) { throw "$Message (diagnostics: $root)" }

function New-FakeWorldPainter([string] $JavaVersion) {
    Remove-Item -LiteralPath $wp, $plugins -Recurse -Force -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Path "$wp\.install4j", "$wp\lib", "$root\jdk\bin", $plugins -Force | Out-Null
    [IO.File]::WriteAllText("$wp\worldpainter.exe", 'fake, never executed')
    [IO.File]::WriteAllText("$root\jdk\release", "IMPLEMENTOR=`"Test`"`nJAVA_VERSION=`"$JavaVersion`"`n")
    [IO.File]::WriteAllText("$wp\.install4j\inst_jre.cfg", "$root\jdk`n")
    [IO.File]::WriteAllText("$wp\worldpainter.vmoptions", $script:originalOptions, [Text.Encoding]::ASCII)
    [IO.File]::WriteAllText("$plugins\Macro-Machine-Plugin-0.4.14.jar", 'old')
    [IO.File]::WriteAllText("$plugins\macromachine-0.4.16.jar", 'old renamed')
    [IO.File]::WriteAllText("$plugins\SomeOtherPlugin.jar", 'unrelated')
}

function Invoke-Setup([string] $Exe, [string] $Log, [string[]] $Extra = @()) {
    $argList = @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', "/LOG=`"$root\$Log.log`"") + $Extra
    $p = Start-Process -FilePath $Exe -ArgumentList $argList -PassThru
    if (-not $p.WaitForExit(120000)) { $p.Kill(); Fail "$Log timed out" }
    return $p.ExitCode
}

function Install([string] $Log, [string[]] $Extra = @()) {
    Invoke-Setup $setup $Log (@('/CURRENTUSER', "/DIR=`"$wp`"", "/MMPLUGINS=`"$plugins`"") + $Extra)
}

$script:originalOptions = "# comment kept`r`n-Xmx2G`r`n-Dsome.option=1"   # no trailing newline on purpose
$jarDir = "$plugins\MacroMachine-Plugin"
$installed = "$jarDir\Macro-Machine-Plugin-$Version.jar"
$line = "-classpath/a $installed"
$jar = (Get-Item -LiteralPath $PluginJar).FullName

New-Item -ItemType Directory -Path $root | Out-Null
& $IsccPath /Q "/DAppVersion=$Version" "/DPluginJar=$jar" "/DOutputDirectory=$root" `
    "/DAppGuid=$guid" "/DUninstallDir=$uninstallDir" /DInstallerTestFaults=1 (Join-Path $PSScriptRoot '..\MacroMachine.iss')
if ($LASTEXITCODE -ne 0) { Fail 'Compilation failed' }
$setup = Join-Path $root "MacroMachine-Setup-$Version.exe"

try {
    # --- Java too old: nothing may change ---
    New-FakeWorldPainter '17.0.2'
    if ((Install 'java17') -eq 0) { Fail 'Setup succeeded with Java 17' }
    if ([IO.File]::ReadAllText("$wp\worldpainter.vmoptions") -cne $originalOptions) { Fail 'Java 17: vmoptions changed' }
    if (Test-Path $installed) { Fail 'Java 17: plugin copied' }
    if (-not (Test-Path "$plugins\Macro-Machine-Plugin-0.4.14.jar")) { Fail 'Java 17: old JAR disabled' }

    # --- Install over an older setup version (old JAR in our subfolder) ---
    New-FakeWorldPainter '21.0.6'
    New-Item -ItemType Directory -Path $jarDir | Out-Null
    [IO.File]::WriteAllText("$jarDir\Macro-Machine-Plugin-0.0.1.jar", 'previous setup version')
    if ((Install 'install') -ne 0) { Fail 'Install failed' }
    if ((Get-FileHash $installed).Hash -ne (Get-FileHash $jar).Hash) { Fail 'Installed JAR differs' }
    $expected = $originalOptions + "`r`n" + $line + "`r`n"
    if ([IO.File]::ReadAllText("$wp\worldpainter.vmoptions") -cne $expected) { Fail 'vmoptions not as expected after install' }
    foreach ($old in 'Macro-Machine-Plugin-0.4.14.jar', 'macromachine-0.4.16.jar') {
        if ((Test-Path "$plugins\$old") -or -not (Test-Path "$plugins\$old.ignored")) { Fail "Old JAR not disabled: $old" }
    }
    if (-not (Test-Path "$plugins\SomeOtherPlugin.jar")) { Fail 'Unrelated plugin touched' }
    if (Test-Path "$jarDir\Macro-Machine-Plugin-0.0.1.jar") { Fail 'Previous version JAR not removed' }

    # --- Repair / rerun is idempotent ---
    # A stale line from an earlier location must be replaced, not duplicated.
    Remove-Item -LiteralPath $installed
    [IO.File]::WriteAllText("$wp\worldpainter.vmoptions", $originalOptions + "`r`n-classpath/a C:\old\lib\macromachine\macromachine.jar`r`n")
    if ((Install 'repair') -ne 0) { Fail 'Repair failed' }
    if (-not (Test-Path $installed)) { Fail 'Repair did not restore the JAR' }
    if ([IO.File]::ReadAllText("$wp\worldpainter.vmoptions") -cne $expected) { Fail 'Repair changed vmoptions' }

    # --- Uninstall keeps later user edits ---
    [IO.File]::AppendAllText("$wp\worldpainter.vmoptions", "-Duser.later=true`r`n")
    $uninstaller = Get-ChildItem -LiteralPath $uninstallDir -Filter 'unins*.exe' | Select-Object -First 1
    if (-not $uninstaller) { Fail 'Uninstaller missing' }
    if ((Invoke-Setup $uninstaller.FullName 'uninstall') -ne 0) { Fail 'Uninstall failed' }
    $after = [IO.File]::ReadAllText("$wp\worldpainter.vmoptions")
    if ($after -cne ($originalOptions + "`r`n-Duser.later=true`r`n")) { Fail "Uninstall left wrong vmoptions: $after" }
    if (Test-Path $installed) { Fail 'Uninstall left the JAR' }
    if (Test-Path $uninstallKey) { Fail 'Uninstall left the registration' }

    # --- Uninstall still works after WorldPainter was deleted ---
    New-FakeWorldPainter '21.0.6'
    if ((Install 'install2') -ne 0) { Fail 'Second install failed' }
    Remove-Item -LiteralPath $wp -Recurse -Force
    $uninstaller = Get-ChildItem -LiteralPath $uninstallDir -Filter 'unins*.exe' | Select-Object -First 1
    if ((Invoke-Setup $uninstaller.FullName 'uninstall2') -ne 0) { Fail 'Uninstall without WorldPainter failed' }
    if (Test-Path $uninstallKey) { Fail 'Orphaned registration after WorldPainter removal' }

    # --- Shared classpaths: install/repair/update/uninstall must keep other plugins ---
    $base = "# comment kept`r`n-Xmx2G`r`n-classpath/p lib\prepend.jar`r`n"
    $layerView = 'lib\plugins\WPLayerViewPlugin.jar'
    $other = 'C:\Program Files\Other Plugin\other.jar'
    $stale = 'C:\old\Macro-Machine-Plugin-0.0.1.jar'
    $shared = "-classpath/a $layerView;$other"
    $cases = @(
        @{
            Name = 'existing-shared-no-newline'
            Before = $base + $shared
            Installed = $base + "$shared;$installed`r`n"
            Uninstalled = $base + "$shared`r`n"
        },
        @{
            Name = 'legacy-separate-lines'
            Before = $base + "-classpath/a $layerView`n# between`r`n-classpath/a $stale;$other`n-Dlast=kept`r`n"
            Installed = $base + "# between`r`n$shared;$installed`n-Dlast=kept`r`n"
            Uninstalled = $base + "# between`r`n$shared`n-Dlast=kept`r`n"
        },
        @{
            Name = 'mm-in-shared-line'
            Before = $base + "-classpath/a $layerView;$installed;$other;$stale`r`n"
            Installed = $base + "$shared;$installed`r`n"
            Uninstalled = $base + "$shared`r`n"
        },
        @{
            Name = 'quoted-paths-and-semicolon'
            Before = $base + "-classpath/a `"C:\Plugins; extra\LayerView.jar`";`"$stale`";`"$other`"`r`n"
            Installed = $base + "-classpath/a `"C:\Plugins; extra\LayerView.jar`";`"$other`";$installed`r`n"
            Uninstalled = $base + "-classpath/a `"C:\Plugins; extra\LayerView.jar`";`"$other`"`r`n"
        },
        @{
            Name = 'tabs-and-option-prefix'
            Before = $base + "-classpath/another keep.jar`r`n `t-classpath/a`t$layerView`r`n-classpath/a $stale`r`n"
            Installed = $base + "-classpath/another keep.jar`r`n-classpath/a $layerView;$installed`r`n"
            Uninstalled = $base + "-classpath/another keep.jar`r`n-classpath/a $layerView`r`n"
        }
    )
    foreach ($case in $cases) {
        $script:originalOptions = $case.Before
        New-FakeWorldPainter '21.0.6'
        if ((Install $case.Name) -ne 0) { Fail "$($case.Name): install failed" }
        $actual = [IO.File]::ReadAllText("$wp\worldpainter.vmoptions")
        if ($actual -cne $case.Installed) { Fail "$($case.Name): wrong installed classpath: $actual" }
        if (([regex]::Matches($actual, '(?m)^-classpath/a ')).Count -ne 1) { Fail "$($case.Name): not exactly one append line" }
        if ([IO.File]::ReadAllText("$wp\worldpainter.vmoptions.macromachine-backup") -cne $case.Before) { Fail "$($case.Name): wrong original backup" }

        # A second install must neither duplicate entries nor modify the shared line.
        if ((Install "$($case.Name)-repair") -ne 0) { Fail "$($case.Name): repair failed" }
        if ([IO.File]::ReadAllText("$wp\worldpainter.vmoptions") -cne $case.Installed) { Fail "$($case.Name): repair changed classpath" }
        # A plugin added to the shared line after setup must survive uninstall, too.
        $withLaterPlugin = $case.Installed.Replace('-classpath/a ', '-classpath/a lib\plugins\LaterPlugin.jar;')
        [IO.File]::WriteAllText("$wp\worldpainter.vmoptions", $withLaterPlugin, [Text.Encoding]::ASCII)
        [IO.File]::AppendAllText("$wp\worldpainter.vmoptions", "-Duser.later=true`r`n")
        $uninstaller = Get-ChildItem -LiteralPath $uninstallDir -Filter 'unins*.exe' | Select-Object -First 1
        if ((Invoke-Setup $uninstaller.FullName "$($case.Name)-uninstall") -ne 0) { Fail "$($case.Name): uninstall failed" }
        $expectedUninstalled = $case.Uninstalled.Replace('-classpath/a ', '-classpath/a lib\plugins\LaterPlugin.jar;') + "-Duser.later=true`r`n"
        if ([IO.File]::ReadAllText("$wp\worldpainter.vmoptions") -cne $expectedUninstalled) { Fail "$($case.Name): uninstall changed foreign settings" }
        if (Test-Path $uninstallKey) { Fail "$($case.Name): uninstall left registration" }
    }

    # If the user removed MM manually, uninstall must leave foreign lines alone.
    $script:originalOptions = $base
    New-FakeWorldPainter '21.0.6'
    if ((Install 'manually-removed') -ne 0) { Fail 'Manual-removal install failed' }
    $foreignOnly = $base + "-classpath/a $layerView`r`n-classpath/a $other`r`n"
    [IO.File]::WriteAllText("$wp\worldpainter.vmoptions", $foreignOnly, [Text.Encoding]::ASCII)
    $uninstaller = Get-ChildItem -LiteralPath $uninstallDir -Filter 'unins*.exe' | Select-Object -First 1
    if ((Invoke-Setup $uninstaller.FullName 'manually-removed-uninstall') -ne 0) { Fail 'Manual-removal uninstall failed' }
    if ([IO.File]::ReadAllText("$wp\worldpainter.vmoptions") -cne $foreignOnly) { Fail 'Uninstall rewrote foreign-only classpaths' }

    # Snapshot/staging/post-copy failures must restore both settings and payload.
    foreach ($fault in 'snapshot', 'backup-blocked', 'payload-copied', 'vm-stage', 'replace-missing', 'vm-replaced', 'legacy-renamed') {
        $script:originalOptions = $base + "-classpath/a $layerView;$stale`r`n"
        New-FakeWorldPainter '21.0.6'
        New-Item -ItemType Directory -Path $jarDir | Out-Null
        [IO.File]::WriteAllText($installed, 'previous payload')
        [IO.File]::WriteAllText("$jarDir\Macro-Machine-Plugin-0.0.1.jar", 'previous version')
        $previousHash = (Get-FileHash $installed).Hash
        if ($fault -eq 'backup-blocked') {
            New-Item -ItemType Directory -Path "$wp\worldpainter.vmoptions.macromachine-backup" | Out-Null
        }
        if ((Install "rollback-$fault" @("/MMTESTFAULT=$fault")) -eq 0) { Fail "$fault`: injected failure succeeded" }
        if ([IO.File]::ReadAllText("$wp\worldpainter.vmoptions") -cne $originalOptions) { Fail "$fault`: settings not restored" }
        if ((Get-FileHash $installed).Hash -cne $previousHash) { Fail "$fault`: previous payload not restored" }
        if (-not (Test-Path "$jarDir\Macro-Machine-Plugin-0.0.1.jar")) { Fail "$fault`: old version deleted before success" }
        foreach ($old in 'Macro-Machine-Plugin-0.4.14.jar', 'macromachine-0.4.16.jar') {
            if (-not (Test-Path "$plugins\$old") -or (Test-Path "$plugins\$old.ignored")) { Fail "$fault`: legacy JAR not restored" }
        }
        if (Test-Path $uninstallKey) { Fail "$fault`: failed install left registration" }
    }

    # A native replacement failure during uninstall must not lose foreign settings.
    $script:originalOptions = $base + "-classpath/a $layerView`r`n"
    New-FakeWorldPainter '21.0.6'
    if ((Install 'uninstall-recovery') -ne 0) { Fail 'Uninstall-recovery install failed' }
    $beforeUninstallHash = (Get-FileHash "$wp\worldpainter.vmoptions").Hash
    $uninstaller = Get-ChildItem -LiteralPath $uninstallDir -Filter 'unins*.exe' | Select-Object -First 1
    if ((Invoke-Setup $uninstaller.FullName 'uninstall-recovery' @('/MMTESTFAULT=replace-missing')) -ne 0) { Fail 'Uninstall-recovery failed' }
    if ((Get-FileHash "$wp\worldpainter.vmoptions").Hash -cne $beforeUninstallHash) { Fail 'Uninstall replacement failure lost settings' }

    Write-Host 'Installer tests passed.'
    Remove-Item -LiteralPath $root -Recurse -Force -ErrorAction SilentlyContinue
}
catch {
    if (Test-Path $uninstallKey) { Remove-Item $uninstallKey -Recurse -Force }
    throw
}
