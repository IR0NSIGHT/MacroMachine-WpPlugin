# MacroMachine Windows setup

One Inno Setup script, [`MacroMachine.iss`](MacroMachine.iss), builds `MacroMachine-Setup-X.Y.Z.exe`.

## What setup does

1. Finds WorldPainter: the previous MacroMachine target, then WorldPainter's uninstall record, then the usual folders. The user can always Browse.
2. Checks the Java that WorldPainter uses: `.install4j/pref_jre.cfg`, then a bundled `jre`, then `.install4j/inst_jre.cfg`, and reads `JAVA_VERSION` from that runtime's `release` file. Below 21 it stops with a message. If the version can't be found, it asks the user whether to install anyway. It never installs or changes Java.
3. Asks the user to close that WorldPainter if it is running (Retry/Cancel). It never closes WorldPainter itself.
4. Copies the plugin to `%APPDATA%\WorldPainter\plugins\MacroMachine-Plugin\Macro-Machine-Plugin-X.Y.Z.jar` and deletes older versions from that subfolder. The subfolder matters: WorldPainter checks the signature of every `*.jar` directly in `plugins\` (not in subfolders) and rejects the unsigned plugin as "not official or has been tampered with".
5. Merges the JAR's full path into a single `-classpath/a` line in `worldpainter.vmoptions`. The Windows launcher uses only the last such line, so existing append lines are consolidated with semicolon-separated paths, for example `-classpath/a lib\plugins\OtherPlugin.jar;C:\...\Macro-Machine-Plugin-X.Y.Z.jar`. Foreign paths keep their order, including empty entries and quoted lists; obsolete MacroMachine entries are replaced. Other lines stay byte-for-byte the same. A UTF-8 byte order mark is kept (the classpath line is never written directly behind it). Files saved as UTF-16 or containing binary data are refused with instructions, before anything changes. For a non-ASCII user folder the 8.3 short folder name is written where Windows provides one; a path the file cannot represent stops setup. The plugin is unsigned, so WorldPainter only loads it from the classpath. A one-time copy is kept as `worldpainter.vmoptions.macromachine-backup`.
6. Renames known historical MacroMachine JARs directly in `plugins\` to `*.ignored`, so they are disabled but not deleted. Recognized names are `MacroMachine.jar`, `Macro-Machine-Plugin.jar`, and those prefixes with a numeric `X.Y.Z` version (optionally `-SNAPSHOT`, `_SNAPSHOT_N`, `-shaded` and a numeric browser-copy suffix). Substring matches such as `MacroMachineHelper.jar` are never treated as MacroMachine. The same rules apply to classpath edits and old-version cleanup.

Uninstall (Windows Settings → Apps → *MacroMachine for WorldPainter*) removes the JAR and only its entry in the shared classpath. Foreign plugin paths remain; the line is removed only if no paths remain. Other settings stay, including user edits made after installing. The uninstaller is kept outside the WorldPainter folder, so it still works after WorldPainter was removed.

Before removing anything it asks for confirmation, names the folder where macros are kept, warns that worlds using MacroMachine layers may need the plugin, and links to the cleanup instructions on the website. To get a single dialog, setup registers the Windows `UninstallString` with `/SILENT /MMCONFIRM=1`, which replaces Inno's generic question. `QuietUninstallString` stays silent.

Setup starts without admin rights. Only if `worldpainter.vmoptions` is not writable (for example `C:\Program Files\WorldPainter`) does it explain why and restart itself once through UAC. If the user declines, nothing changes and they can click Install again.

Rerunning setup repairs or updates the install, for example after a WorldPainter update overwrote `worldpainter.vmoptions`. A setup log is written to `%TEMP%\Setup Log *.txt`.

Settings are staged and read back before an atomic replacement. Each install verifies fresh backups of the settings and of a same-version JAR it is about to replace; an identical JAR is not rewritten. Failed or cancelled installs restore those files and renamed legacy JARs; older managed JARs are deleted only after success. If restoration fails, setup reports the retained backup directory in the `MacroMachine-backup` folder beside the uninstaller's folder. This is separate from the historical one-time `.macromachine-backup` file.

## Unsupported configurations

Multi-user operation of a shared WorldPainter installation and classpaths in files referenced by `-include-options` are not supported. Setup does not detect or block these configurations; this is a documented limitation, not a promise to merge included files or isolate different users.

## Build and test

```powershell
mvn --batch-mode --no-transfer-progress verify
$iscc = & .\installer\windows\get-inno-setup.ps1          # pinned Inno Setup 6.7.4, checksum-verified
& .\installer\windows\tests\run-tests.ps1 -IsccPath $iscc -Version 0.4.20
& .\installer\windows\build-installer.ps1 -IsccPath $iscc -PluginJar .\target\Macro-Machine-Plugin-0.4.20.jar -Version 0.4.20
```

The test installs into a temporary fake WorldPainter (per-user, with its own AppId). It checks Java 17 rejection, install/repair/uninstall, shared and legacy separate append lines, quoted paths, byte order mark, UTF-16 refusal, non-ASCII user folders, preservation of foreign paths and later user edits, rollback after injected failures and cancellation, and uninstall after WorldPainter was deleted. It takes about a minute because it installs a small stand-in JAR (setup never looks inside it); pass `-PluginJar` to test with a real build, which takes about eight minutes. The release workflow runs the same test before publishing.

Not covered by the test (check manually once): the UAC restart for `Program Files`, and that WorldPainter really loads the plugin from the classpath line.
