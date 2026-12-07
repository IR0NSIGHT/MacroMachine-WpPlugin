#Requires -Version 5.1
# Installs into a fake WorldPainter folder (per-user, no admin) and checks the result.
# Uses its own AppId and uninstaller folder, so a real MacroMachine install is never touched.
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string] $IsccPath,
    [Parameter(Mandatory = $true)][string] $Version,
    # Setup never looks inside the JAR, so a small stand-in is used unless a real one is given.
    [string] $PluginJar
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
$foreignNames = @('MacroMachineHelper.jar', 'other-macromachine-plugin.jar',
    'Macro-Machine-Plugin-helper.jar', 'Macro-Machine-Plugin-1.2.3-helper.jar', 'MacroMachine-Helper.jar')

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
    foreach ($name in $foreignNames) { [IO.File]::WriteAllText("$plugins\$name", 'unrelated name fragment') }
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

New-Item -ItemType Directory -Path $root | Out-Null
if (-not $PluginJar) {
    $PluginJar = Join-Path $root 'stand-in.jar'
    $bytes = New-Object byte[] 65536
    (New-Object Random 1).NextBytes($bytes)
    [IO.File]::WriteAllBytes($PluginJar, $bytes)
}
$jar = (Get-Item -LiteralPath $PluginJar).FullName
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
    [IO.File]::WriteAllText("$jarDir\Macro-Machine-Plugin-helper.jar", 'unrelated managed-folder file')
    if ((Install 'install') -ne 0) { Fail 'Install failed' }
    if ((Get-FileHash $installed).Hash -ne (Get-FileHash $jar).Hash) { Fail 'Installed JAR differs' }
    $expected = $originalOptions + "`r`n" + $line + "`r`n"
    if ([IO.File]::ReadAllText("$wp\worldpainter.vmoptions") -cne $expected) { Fail 'vmoptions not as expected after install' }
    foreach ($old in 'Macro-Machine-Plugin-0.4.14.jar', 'macromachine-0.4.16.jar') {
        if ((Test-Path "$plugins\$old") -or -not (Test-Path "$plugins\$old.ignored")) { Fail "Old JAR not disabled: $old" }
    }
    if (-not (Test-Path "$plugins\SomeOtherPlugin.jar")) { Fail 'Unrelated plugin touched' }
    foreach ($name in $foreignNames) {
        if (-not (Test-Path "$plugins\$name") -or (Test-Path "$plugins\$name.ignored")) { Fail "Foreign plugin disabled: $name" }
    }
    if (-not (Test-Path "$jarDir\Macro-Machine-Plugin-helper.jar")) { Fail 'Foreign managed-folder JAR deleted' }
    if (Test-Path "$jarDir\Macro-Machine-Plugin-0.0.1.jar") { Fail 'Previous version JAR not removed' }

    # Windows Settings must reach our question; tools using the quiet string must not.
    $registration = Get-ItemProperty $uninstallKey
    if ($registration.UninstallString -notmatch '^".+unins\d+\.exe" /SILENT /MMCONFIRM=1$') { Fail "Wrong UninstallString: $($registration.UninstallString)" }
    if ($registration.QuietUninstallString -match 'MMCONFIRM') { Fail 'Quiet uninstall would ask' }
    if ($registration.MacroMachinePluginsDir -cne $plugins) { Fail 'Macro folder not recorded' }
    New-Item -ItemType Directory -Path "$plugins\macroMachine" | Out-Null
    [IO.File]::WriteAllText("$plugins\macroMachine\savefile.macro", 'user macros')

    # --- Repair / rerun is idempotent ---
    # A stale line from an earlier location must be replaced, not duplicated.
    Remove-Item -LiteralPath $installed
    [IO.File]::WriteAllText("$wp\worldpainter.vmoptions", $originalOptions + "`r`n-classpath/a C:\old\lib\macromachine\macromachine.jar`r`n")
    if ((Install 'repair') -ne 0) { Fail 'Repair failed' }
    if (-not (Test-Path $installed)) { Fail 'Repair did not restore the JAR' }
    if ([IO.File]::ReadAllText("$wp\worldpainter.vmoptions") -cne $expected) { Fail 'Repair changed vmoptions' }
    # An identical JAR is left alone; a damaged one is replaced.
    $stamp = New-Object datetime(2001, 2, 3, 4, 5, 6, [DateTimeKind]::Utc)
    (Get-Item -LiteralPath $installed).LastWriteTimeUtc = $stamp
    if ((Install 'repair-identical') -ne 0) { Fail 'Identical repair failed' }
    if ((Get-Item -LiteralPath $installed).LastWriteTimeUtc -ne $stamp) { Fail 'Identical JAR was rewritten' }
    [IO.File]::WriteAllText($installed, 'damaged')
    if ((Install 'repair-damaged') -ne 0) { Fail 'Damaged repair failed' }
    if ((Get-FileHash $installed).Hash -ne (Get-FileHash $jar).Hash) { Fail 'Damaged JAR not repaired' }

    # --- Uninstall keeps later user edits ---
    [IO.File]::AppendAllText("$wp\worldpainter.vmoptions", "-Duser.later=true`r`n")
    $uninstaller = Get-ChildItem -LiteralPath $uninstallDir -Filter 'unins*.exe' | Select-Object -First 1
    if (-not $uninstaller) { Fail 'Uninstaller missing' }
    if ((Invoke-Setup $uninstaller.FullName 'uninstall') -ne 0) { Fail 'Uninstall failed' }
    $after = [IO.File]::ReadAllText("$wp\worldpainter.vmoptions")
    if ($after -cne ($originalOptions + "`r`n-Duser.later=true`r`n")) { Fail "Uninstall left wrong vmoptions: $after" }
    if (Test-Path $installed) { Fail 'Uninstall left the JAR' }
    if (Test-Path $uninstallKey) { Fail 'Uninstall left the registration' }
    if ([IO.File]::ReadAllText("$plugins\macroMachine\savefile.macro") -cne 'user macros') { Fail 'Uninstall touched macros' }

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
    $foreignPaths = ($foreignNames | ForEach-Object { "lib\$_" }) -join ';'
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
            Name = 'foreign-name-fragments'
            Before = $base + "-classpath/a $foreignPaths`r`n"
            Installed = $base + "-classpath/a $foreignPaths;$installed`r`n"
            Uninstalled = $base + "-classpath/a $foreignPaths`r`n"
        },
        @{
            Name = 'known-legacy-names'
            Before = $base + "-classpath/a lib\MacroMachine.jar;lib\Macro-Machine-Plugin.jar;lib\macromachine-0.4.16.jar;lib\Macro-Machine-Plugin-0.4.13(1).jar;lib\Macro-Machine-Plugin-0.4.0-SNAPSHOT.jar;lib\Macro-Machine-Plugin-0.4.10_SNAPSHOT_1.jar;lib\Macro-Machine-Plugin-0.4.21-shaded.jar;C:/old/Macro-Machine-Plugin-0.4.2.jar;$layerView`r`n"
            Installed = $base + "-classpath/a $layerView;$installed`r`n"
            Uninstalled = $base + "-classpath/a $layerView`r`n"
        },
        @{
            Name = 'tabs-and-option-prefix'
            Before = $base + "-classpath/another keep.jar`r`n `t-classpath/a`t$layerView`r`n-classpath/a $stale`r`n"
            Installed = $base + "-classpath/another keep.jar`r`n-classpath/a $layerView;$installed`r`n"
            Uninstalled = $base + "-classpath/another keep.jar`r`n-classpath/a $layerView`r`n"
        },
        @{
            # Empty entries mean "current folder" to Java and must survive.
            Name = 'empty-entries'
            Before = $base + "-classpath/a ;$layerView;`r`n"
            Installed = $base + "-classpath/a ;$layerView;;$installed`r`n"
            Uninstalled = $base + "-classpath/a ;$layerView;`r`n"
        },
        @{
            Name = 'quoted-list'
            Before = $base + "-classpath/a `"$layerView;$stale;$other`"`r`n"
            Installed = $base + "-classpath/a `"$layerView;$other`";$installed`r`n"
            Uninstalled = $base + "-classpath/a `"$layerView;$other`"`r`n"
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

    # --- UTF-8 byte order mark: kept, and the first line is still recognised ---
    $bom = [byte[]](0xEF, 0xBB, 0xBF)
    $utf8 = New-Object Text.UTF8Encoding($false)
    $umlaut = "lib\Pl$([char]0x00FC)gin.jar"
    function Get-HexWithBom([string] $Text) { [BitConverter]::ToString([byte[]]($bom + $utf8.GetBytes($Text))) }
    function Get-HexOfSettings { [BitConverter]::ToString([IO.File]::ReadAllBytes("$wp\worldpainter.vmoptions")) }
    $script:originalOptions = $base
    New-FakeWorldPainter '21.0.6'
    [IO.File]::WriteAllBytes("$wp\worldpainter.vmoptions", [byte[]]($bom + $utf8.GetBytes("-classpath/a $umlaut`r`n-Xmx2G`r`n")))
    if ((Install 'bom') -ne 0) { Fail 'BOM: install failed' }
    if ((Get-HexOfSettings) -cne (Get-HexWithBom "`r`n-classpath/a $umlaut;$installed`r`n-Xmx2G`r`n")) { Fail 'BOM: wrong installed settings' }
    if ((Install 'bom-repair') -ne 0) { Fail 'BOM: repair failed' }
    if ((Get-HexOfSettings) -cne (Get-HexWithBom "`r`n-classpath/a $umlaut;$installed`r`n-Xmx2G`r`n")) { Fail 'BOM: repair changed settings' }
    $uninstaller = Get-ChildItem -LiteralPath $uninstallDir -Filter 'unins*.exe' | Select-Object -First 1
    if ((Invoke-Setup $uninstaller.FullName 'bom-uninstall') -ne 0) { Fail 'BOM: uninstall failed' }
    if ((Get-HexOfSettings) -cne (Get-HexWithBom "`r`n-classpath/a $umlaut`r`n-Xmx2G`r`n")) { Fail 'BOM: wrong uninstalled settings' }
    if (Test-Path $jarDir) { Fail 'Uninstall left the empty plugin subfolder' }
    # Inno removes its own folder shortly after the started process has exited.
    $deadline = (Get-Date).AddSeconds(15)
    while ((Test-Path $uninstallDir) -and (Get-Date) -lt $deadline) { Start-Sleep -Milliseconds 200 }
    if (Test-Path $uninstallDir) { Fail 'Uninstall left the uninstaller folder' }
    if (Test-Path "$uninstallDir-backup") { Fail 'Install left the backup folder' }

    # --- UTF-16 settings are refused before anything changes ---
    New-FakeWorldPainter '21.0.6'
    foreach ($encoding in [Text.Encoding]::Unicode, [Text.Encoding]::BigEndianUnicode) {
        [IO.File]::WriteAllText("$wp\worldpainter.vmoptions", "-Xmx2G`r`n", $encoding)
        $before = Get-HexOfSettings
        if ((Install "utf16-$($encoding.WebName)") -eq 0) { Fail 'UTF-16: install succeeded' }
        if ((Get-HexOfSettings) -cne $before) { Fail 'UTF-16: settings changed' }
        if (Test-Path $installed) { Fail 'UTF-16: plugin copied' }
        if (Test-Path $uninstallKey) { Fail 'UTF-16: failed install left registration' }
    }

    # --- Non-ASCII user folders: the written path must lead to the JAR, never to "?" ---
    foreach ($folder in "M$([char]0x00FC)ller", (-join [char[]](0x043F, 0x043B, 0x0430, 0x0433))) {
        $script:originalOptions = $base
        New-FakeWorldPainter '21.0.6'
        $unicodePlugins = Join-Path $root "$folder\plugins"
        New-Item -ItemType Directory -Path $unicodePlugins -Force | Out-Null
        $code = Invoke-Setup $setup "unicode-$([int]$folder[1])" @('/CURRENTUSER', "/DIR=`"$wp`"", "/MMPLUGINS=`"$unicodePlugins`"")
        $text = [IO.File]::ReadAllText("$wp\worldpainter.vmoptions", [Text.Encoding]::Default)
        if ($code -eq 0) {
            if ($text -notmatch '(?m)^-classpath/a (.+?)\r?$') { Fail "$folder`: no classpath line" }
            $written = $Matches[1]
            if (-not (Test-Path -LiteralPath $written)) { Fail "$folder`: written path does not exist: $written" }
            $uninstaller = Get-ChildItem -LiteralPath $uninstallDir -Filter 'unins*.exe' | Select-Object -First 1
            if ((Invoke-Setup $uninstaller.FullName "unicode-$([int]$folder[1])-uninstall") -ne 0) { Fail "$folder`: uninstall failed" }
            if ([IO.File]::ReadAllText("$wp\worldpainter.vmoptions") -cne $base) { Fail "$folder`: entry not removed" }
        } else {
            # Only acceptable when Windows offers no short name for characters outside its code page.
            if ($text -cne $base) { Fail "$folder`: failed install changed settings" }
        }
        Write-Host "Non-ASCII folder U+$('{0:X4}' -f [int]$folder[1]): exit $code"
    }

    # Snapshot/staging/post-copy failures must restore both settings and payload.
    foreach ($fault in 'snapshot', 'backup-blocked', 'payload-copied', 'vm-stage', 'replace-missing', 'vm-replaced', 'legacy-renamed', 'abort-install') {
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
