; MacroMachine for WorldPainter - Windows setup.
;
; What it does:
;   1. Find WorldPainter (or let the user browse to it).
;   2. Check the Java version WorldPainter uses (block if < 21, warn if unknown).
;   3. Copy the plugin to %APPDATA%\WorldPainter\plugins\MacroMachine-Plugin\Macro-Machine-Plugin-X.Y.Z.jar.
;      The subfolder matters: WorldPainter checks the signature of every *.jar
;      directly in plugins\ and rejects this unsigned one ("not official").
;   4. Merge that JAR into one shared -classpath/a line in worldpainter.vmoptions.
;      (the plugin is unsigned, so WorldPainter only loads it from the classpath).
;   5. Rename other/old MacroMachine JARs in the plugins folder to *.ignored.
; Uninstall removes our JAR and its classpath entry, keeping other plugins.
;
; Setup runs without admin rights. Only if worldpainter.vmoptions is not
; writable (e.g. Program Files) does it restart itself once with UAC.

#ifndef AppVersion
  #error AppVersion must be supplied by build-installer.ps1
#endif
#ifndef PluginJar
  #error PluginJar must be supplied by build-installer.ps1
#endif
#ifndef OutputDirectory
  #define OutputDirectory "."
#endif
; Tests override these so they never touch a real MacroMachine registration.
#ifndef AppGuid
  #define AppGuid "50D4657B-C92A-4C2A-9D6D-C136EB0B42A9"
#endif
#ifndef UninstallDir
  #define UninstallDir "{autoappdata}\MacroMachine"
#endif
#define CleanupUrl "https://ir0nsight.github.io/MacroMachine-WpPlugin/documentation.html#remove"

[Setup]
AppId={{{#AppGuid}}
AppName=MacroMachine
AppVersion={#AppVersion}
AppPublisher=IR0NSIGHT
AppPublisherURL=https://github.com/IR0NSIGHT/MacroMachine-WpPlugin
UninstallDisplayName=MacroMachine for WorldPainter
VersionInfoVersion={#AppVersion}.0
VersionInfoProductVersion={#AppVersion}.0
; {app} is the WorldPainter folder itself.
DefaultDirName={code:DefaultWorldPainterDir}
UsePreviousAppDir=no
AppendDefaultDirName=no
DirExistsWarning=no
DisableDirPage=no
DisableWelcomePage=yes
DisableProgramGroupPage=yes
DisableReadyPage=yes
; Keep the uninstaller outside WorldPainter's folder so it survives a
; WorldPainter reinstall/removal and can always clean up its registration.
UninstallFilesDir={#UninstallDir}
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=commandline
; Always start without admin rights, even when updating an install that needed them.
; Otherwise setup could start elevated as another account and use that account's plugins folder.
UsePreviousPrivileges=no
; Never offer to close WorldPainter for the user (unsaved worlds).
CloseApplications=no
SetupLogging=yes
WizardStyle=modern
; Generated from imgs/MacroMachine_Icon.png by make-icons.ps1.
SetupIconFile=MacroMachine.ico
WizardSmallImageFile=wizard-small.png
WizardImageFile=wizard-large.png
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir={#OutputDirectory}
OutputBaseFilename=MacroMachine-Setup-{#AppVersion}
Compression=lzma2
SolidCompression=yes

[Messages]
WizardSelectDir=WorldPainter
SelectDirDesc=Where is WorldPainter installed?
SelectDirBrowseLabel=WorldPainter folder. If this is wrong, click Browse and select the folder that contains worldpainter.exe. Then click Install.
FinishedLabel=MacroMachine is installed. Start WorldPainter as usual; MacroMachine is loaded automatically.
FinishedLabelNoIcons=MacroMachine is installed. Start WorldPainter as usual; MacroMachine is loaded automatically.

[Files]
; Extracted and atomically installed by PrepareToInstall, not copied by native setup.
Source: "{#PluginJar}"; DestName: "Macro-Machine-Plugin-{#AppVersion}.jar"; Flags: dontcopy

[UninstallDelete]
; Inno expands and records this exact path during installation, including after UAC.
Type: files; Name: "{code:GetJarDir}\Macro-Machine-Plugin-{#AppVersion}.jar"
Type: dirifempty; Name: "{code:GetJarDir}"

[Run]
Filename: "{app}\worldpainter.exe"; Description: "Open WorldPainter"; Flags: postinstall nowait skipifsilent runasoriginaluser; Check: not IsElevatedRelaunch
; After the UAC restart, let the (unelevated) Explorer start WorldPainter so it
; does not run as administrator.
Filename: "{win}\explorer.exe"; Parameters: """{app}\worldpainter.exe"""; Description: "Open WorldPainter"; Flags: postinstall nowait skipifsilent; Check: IsElevatedRelaunch

[Code]
const
  RequiredJava = 21;
  VmOptionsName = 'worldpainter.vmoptions';
  JarSubfolder = 'MacroMachine-Plugin';
  JarName = 'Macro-Machine-Plugin-{#AppVersion}.jar';

type
  TLegacyRename = record
    Source, Target: String;
  end;
  TInstallTransaction = record
    Active, VmExisted, JarExisted, VmChanged, JarChanged: Boolean;
    SnapshotDir, VmFile, JarFile, VmHash, JarHash, PayloadHash, WrittenVmHash: String;
    LegacyRenames: array of TLegacyRename;
  end;

var
  ElevatedRelaunch: Boolean;
  ClosingForRelaunch: Boolean;
  PluginsDir: String;
  Transaction: TInstallTransaction;

function ShellExecute(Wnd: HWND; Operation, FileName, Parameters, Directory: String;
  ShowCmd: Integer): Integer;
  external 'ShellExecuteW@shell32.dll stdcall';

function ReplaceFileW(const ReplacedFileName, ReplacementFileName: String;
  BackupFileName, Flags, Exclude, Reserved: LongWord): Integer;
  external 'ReplaceFileW@kernel32.dll stdcall';

function MoveFileExW(const ExistingFileName, NewFileName: String; Flags: LongWord): Integer;
  external 'MoveFileExW@kernel32.dll stdcall';

function GetTempFileNameW(const PathName, Prefix: String; Unique: LongWord; Buffer: String): LongWord;
  external 'GetTempFileNameW@kernel32.dll stdcall';

function CreateTempFile(const Dir: String): String;
var
  Buffer: String;
begin
  Buffer := StringOfChar(#0, 260);
  if GetTempFileNameW(Dir, 'mm', 0, Buffer) = 0 then
    RaiseException('Cannot stage a file in ' + Dir + ': ' + SysErrorMessage(DLLGetLastError));
  Result := Copy(Buffer, 1, Pos(#0, Buffer) - 1);
end;

{ Fault injection is compiled into test installers only, never release installers. }
procedure TestFault(const Stage: String);
begin
#ifdef InstallerTestFaults
  if ExpandConstant('{param:MMTESTFAULT|}') = Stage then
    RaiseException('Injected installer failure: ' + Stage);
#endif
end;

function GetJarDir(Param: String): String;
begin
  Result := AddBackslash(PluginsDir) + JarSubfolder;
end;

function IsDigits(const Text: String): Boolean;
var
  I: Integer;
begin
  Result := Text <> '';
  for I := 1 to Length(Text) do
    if (Text[I] < '0') or (Text[I] > '9') then Result := False;
end;

procedure DeleteSuffix(var Text: String; const Suffix: String);
begin
  if Copy(Text, Length(Text) - Length(Suffix) + 1, Length(Suffix)) = Suffix then
    Delete(Text, Length(Text) - Length(Suffix) + 1, Length(Suffix));
end;

{ Lowercase version part of a JAR name: X.Y.Z plus the suffixes our builds have used. }
function IsMacroMachineVersion(Version: String): Boolean;
var
  I, Open, Dots: Integer;
  Digit: Boolean;
begin
  Result := False;
  { Browser download copies of known versions, e.g. 0.4.13(1) or 0.4.13 (2). }
  Open := Pos('(', Version);
  if Open > 0 then begin
    if (Version[Length(Version)] <> ')') or not IsDigits(Copy(Version, Open + 1, Length(Version) - Open - 1)) then Exit;
    Version := Trim(Copy(Version, 1, Open - 1));
  end;
  { Pre-releases like 0.4.10_SNAPSHOT_1. }
  Open := Pos('_snapshot_', Version);
  if Open > 0 then begin
    if not IsDigits(Copy(Version, Open + Length('_snapshot_'), Length(Version))) then Exit;
    Delete(Version, Open, Length(Version));
  end;
  DeleteSuffix(Version, '-shaded');
  DeleteSuffix(Version, '-snapshot');
  Dots := 0;
  Digit := False;
  for I := 1 to Length(Version) do begin
    if (Version[I] >= '0') and (Version[I] <= '9') then
      Digit := True
    else if (Version[I] = '.') and Digit then begin
      Dots := Dots + 1;
      Digit := False;
    end else Exit;
  end;
  Result := Digit and (Dots = 2);
end;

{ Exact historical names only; a foreign helper/extension is not ours. }
function IsMacroMachineJarName(const FileName: String): Boolean;
var
  Name: String;
begin
  Name := Lowercase(FileName);
  Result := False;
  if ExtractFileExt(Name) <> '.jar' then Exit;
  Name := Copy(Name, 1, Length(Name) - Length('.jar'));
  if (Name = 'macromachine') or (Name = 'macro-machine-plugin') then begin
    Result := True;
    Exit;
  end;
  if Pos('macro-machine-plugin-', Name) = 1 then
    Result := IsMacroMachineVersion(Copy(Name, Length('macro-machine-plugin-') + 1, Length(Name)))
  else if Pos('macromachine-', Name) = 1 then
    Result := IsMacroMachineVersion(Copy(Name, Length('macromachine-') + 1, Length(Name)));
end;

function IsElevatedRelaunch: Boolean;
begin
  Result := ElevatedRelaunch;
end;

{ ---------- WorldPainter detection ---------- }

function IsWorldPainterDir(const Dir: String): Boolean;
begin
  Result := (Dir <> '') and FileExists(AddBackslash(Dir) + 'worldpainter.exe');
end;

function FromRegistry(const Root: Integer; const Key, Value: String): String;
begin
  if not RegQueryStringValue(Root, Key, Value, Result) then Result := '';
  Result := RemoveBackslashUnlessRoot(Trim(Result));
  if not IsWorldPainterDir(Result) then Result := '';
end;

function FromUninstallRecords(const Root: Integer): String;
var
  Names: TArrayOfString;
  I: Integer;
  Base, Name: String;
begin
  Result := '';
  Base := 'Software\Microsoft\Windows\CurrentVersion\Uninstall';
  if not RegGetSubkeyNames(Root, Base, Names) then Exit;
  for I := 0 to GetArrayLength(Names) - 1 do
    if RegQueryStringValue(Root, Base + '\' + Names[I], 'DisplayName', Name) and
       (Pos('worldpainter', Lowercase(Trim(Name))) = 1) then begin
      Result := FromRegistry(Root, Base + '\' + Names[I], 'InstallLocation');
      if Result <> '' then Exit;
    end;
end;

function OwnUninstallKey: String;
begin
  Result := 'Software\Microsoft\Windows\CurrentVersion\Uninstall\{' + '{#AppGuid}' + '}_is1';
end;

function DefaultWorldPainterDir(Param: String): String;
begin
  { 1. Where MacroMachine was installed before. }
  Result := FromRegistry(HKCU, OwnUninstallKey, 'Inno Setup: App Path');
  if Result = '' then Result := FromRegistry(HKLM64, OwnUninstallKey, 'Inno Setup: App Path');
  { 2. WorldPainter's own uninstall record. }
  if Result = '' then Result := FromUninstallRecords(HKLM64);
  if Result = '' then Result := FromUninstallRecords(HKLM32);
  if Result = '' then Result := FromUninstallRecords(HKCU);
  { 3. Usual locations. The fallback does not need to exist; Next validates it. }
  if Result = '' then begin
    Result := ExpandConstant('{localappdata}\Programs\WorldPainter');
    if not IsWorldPainterDir(Result) then Result := ExpandConstant('{commonpf64}\WorldPainter');
  end;
end;

{ ---------- Java check ---------- }

function FirstLine(const FileName: String): String;
var
  Lines: TArrayOfString;
begin
  Result := '';
  if LoadStringsFromFile(FileName, Lines) and (GetArrayLength(Lines) > 0) then
    Result := RemoveBackslashUnlessRoot(RemoveQuotes(Trim(Lines[0])));
end;

{ Same order the install4j launcher uses: preferred JRE, bundled JRE, JRE found at install time. }
function WorldPainterJavaHome(const Dir: String): String;
begin
  Result := FirstLine(AddBackslash(Dir) + '.install4j\pref_jre.cfg');
  if (Result = '') and FileExists(AddBackslash(Dir) + 'jre\release') then
    Result := AddBackslash(Dir) + 'jre';
  if Result = '' then Result := FirstLine(AddBackslash(Dir) + '.install4j\inst_jre.cfg');
end;

function JavaVersionOf(const Home: String): String;
var
  Lines: TArrayOfString;
  I: Integer;
  Line: String;
begin
  Result := '';
  if (Home = '') or not LoadStringsFromFile(AddBackslash(Home) + 'release', Lines) then Exit;
  for I := 0 to GetArrayLength(Lines) - 1 do begin
    Line := Trim(Lines[I]);
    if Pos('JAVA_VERSION=', Line) = 1 then begin
      Result := RemoveQuotes(Copy(Line, 14, Length(Line)));
      Exit;
    end;
  end;
end;

{ '21.0.6' -> 21, '1.8.0_402' -> 8, '' -> 0 }
function JavaMajor(Version: String): Integer;
var
  I: Integer;
begin
  if Copy(Version, 1, 2) = '1.' then Delete(Version, 1, 2);
  I := 1;
  while (I <= Length(Version)) and (Version[I] >= '0') and (Version[I] <= '9') do I := I + 1;
  Result := StrToIntDef(Copy(Version, 1, I - 1), 0);
end;

{ Returns an error message if WorldPainter uses Java older than 21.
  Unknown is set when the version could not be determined. }
function JavaProblem(const Dir: String; var Unknown: Boolean): String;
var
  Home, Version: String;
begin
  Result := '';
  Home := WorldPainterJavaHome(Dir);
  Version := JavaVersionOf(Home);
  Unknown := JavaMajor(Version) = 0;
  Log('WorldPainter Java: home="' + Home + '" version="' + Version + '"');
  if not Unknown and (JavaMajor(Version) < RequiredJava) then
    Result := 'WorldPainter uses Java ' + Version + ':' + #13#10 + Home + #13#10#13#10 +
      'MacroMachine needs Java 21 or newer. Install a newer Java (for example from adoptium.net), ' +
      'then run this setup again. If WorldPainter still uses the old Java afterwards, reinstall WorldPainter.';
end;

{ ---------- Environment checks ---------- }

{ True if worldpainter.exe from Dir is running. A process whose path Windows
  will not tell us (e.g. elevated) counts as running, to be safe. }
function WorldPainterRunning(const Dir: String): Boolean;
var
  Locator, Service, Found: Variant;
  I: Integer;
  Path: String;
begin
  Result := False;
  try
    Locator := CreateOleObject('WbemScripting.SWbemLocator');
    Service := Locator.ConnectServer('.', 'root\CIMV2');
    Found := Service.ExecQuery('SELECT ExecutablePath FROM Win32_Process WHERE Name = ''worldpainter.exe''');
    for I := 0 to Found.Count - 1 do begin
      Path := '';
      if not VarIsNull(Found.ItemIndex(I).ExecutablePath) then Path := Found.ItemIndex(I).ExecutablePath;
      if (Path = '') or (CompareText(Path, AddBackslash(Dir) + 'worldpainter.exe') = 0) then begin
        Result := True;
        Exit;
      end;
    end;
  except
    Log('Could not check whether WorldPainter is running: ' + GetExceptionMessage);
  end;
end;

function CanWrite(const Dir: String): Boolean;
var
  Probe: String;
begin
  Probe := AddBackslash(Dir) + 'macromachine-setup.tmp';
  Result := SaveStringToFile(Probe, '', False) and DeleteFile(Probe);
  { Appending nothing checks write access without changing the file. }
  if Result and FileExists(AddBackslash(Dir) + VmOptionsName) then
    Result := SaveStringToFile(AddBackslash(Dir) + VmOptionsName, '', True);
end;

{ Admin rights did not help, so asking for them again would loop. }
function CannotWriteAsAdmin(const Dir: String): String;
begin
  Result := 'Setup cannot change ' + AddBackslash(Dir) + VmOptionsName + '.' + #13#10#13#10 +
    'The file is read-only or open in another program. Close programs that may use it, ' +
    'or clear "Read-only" in the file''s Properties, then click Install again.';
end;

{ ---------- worldpainter.vmoptions ---------- }

{ Keep untouched lines as raw bytes, including their original line endings. }
function TrimBytes(const Text: AnsiString): AnsiString;
var
  First, Last: Integer;
begin
  First := 1;
  Last := Length(Text);
  while (First <= Last) and (Text[First] <= #32) do First := First + 1;
  while (Last >= First) and (Text[Last] <= #32) do Last := Last - 1;
  Result := Copy(Text, First, Last - First + 1);
end;

function AppendClassPathValue(const Line: AnsiString; var Value: AnsiString): Boolean;
var
  S: AnsiString;
  PrefixLength: Integer;
begin
  S := TrimBytes(Line);
  PrefixLength := Length('-classpath/a');
  Result := (Length(S) > PrefixLength) and
    (Lowercase(String(Copy(S, 1, PrefixLength))) = '-classpath/a') and
    ((S[PrefixLength + 1] = ' ') or (S[PrefixLength + 1] = #9));
  if Result then Value := TrimBytes(Copy(S, PrefixLength + 1, Length(S)));
end;

{ Empty entries are kept: Java reads them as "current folder", so they are the user's. }
procedure AddClassPath(var Paths: AnsiString; var Count: Integer; const Entry: AnsiString);
begin
  if Count > 0 then Paths := Paths + ';';
  Paths := Paths + Entry;
  Count := Count + 1;
end;

{ True for a hand-written "a.jar;b.jar" with quotes around the whole list, as opposed
  to one quoted path that merely contains a semicolon. }
function IsQuotedJarList(const Entry: String; var Inner: String): Boolean;
var
  Rest, Part: String;
  I: Integer;
begin
  Result := False;
  Inner := Trim(Entry);
  if (Length(Inner) < 2) or (Inner[1] <> '"') or (Inner[Length(Inner)] <> '"') then Exit;
  Inner := Copy(Inner, 2, Length(Inner) - 2);
  if (Pos(';', Inner) = 0) or (Pos('"', Inner) > 0) then Exit;
  Rest := Inner + ';';
  while Rest <> '' do begin
    I := Pos(';', Rest);
    Part := Lowercase(Trim(Copy(Rest, 1, I - 1)));
    Delete(Rest, 1, I);
    if (Part <> '') and (ExtractFileExt(Part) <> '.jar') then Exit;
  end;
  Result := True;
end;

{ Split only on unquoted semicolons. Foreign entries retain their bytes and order. }
procedure CollectForeignClassPaths(const Value: AnsiString; var Paths: AnsiString;
  var Count: Integer; var FoundOurEntry: Boolean);
var
  Start, I, InnerCount: Integer;
  Quoted, Boundary, InnerFound: Boolean;
  Entry, InnerPaths: AnsiString;
  Inner: String;
begin
  Start := 1;
  Quoted := False;
  for I := 1 to Length(Value) + 1 do begin
    Boundary := I > Length(Value);
    if not Boundary then begin
      if Value[I] = '"' then Quoted := not Quoted;
      Boundary := (Value[I] = ';') and not Quoted;
    end;
    if Boundary then begin
      Entry := Copy(Value, Start, I - Start);
      Start := I + 1;
      if Pos(';', String(Entry)) = 0 then begin
        if IsMacroMachineJarName(ExtractFileName(RemoveQuotes(Trim(String(Entry))))) then
          FoundOurEntry := True
        else
          AddClassPath(Paths, Count, Entry);
      end else if IsQuotedJarList(String(Entry), Inner) then begin
        InnerPaths := '';
        InnerCount := 0;
        InnerFound := False;
        { Cut the original bytes, not the converted string, so non-ASCII paths survive. }
        CollectForeignClassPaths(Copy(TrimBytes(Entry), 2, Length(TrimBytes(Entry)) - 2),
          InnerPaths, InnerCount, InnerFound);
        if not InnerFound then
          AddClassPath(Paths, Count, Entry)
        else begin
          FoundOurEntry := True;
          if InnerPaths <> '' then AddClassPath(Paths, Count, '"' + InnerPaths + '"');
        end;
      end else
        AddClassPath(Paths, Count, Entry);
    end;
  end;
end;

{ UTF-16 or binary content would be corrupted by adding single-byte text. }
function EncodingProblem(const FileName: String; const Text: AnsiString): String;
var
  I: Integer;
  Bad: Boolean;
begin
  Result := '';
  Bad := (Length(Text) >= 2) and (((Ord(Text[1]) = $FF) and (Ord(Text[2]) = $FE)) or
    ((Ord(Text[1]) = $FE) and (Ord(Text[2]) = $FF)));
  for I := 1 to Length(Text) do
    if Ord(Text[I]) = 0 then Bad := True;
  if Bad then
    Result := 'Setup cannot safely edit this file because it is saved as UTF-16 or contains binary data:' + #13#10 +
      FileName + #13#10#13#10 +
      'Open it in Notepad, choose File > Save as, set Encoding to UTF-8, save, then run setup again. ' +
      'Nothing was changed.';
end;

function VmOptionsProblem(const Dir: String): String;
var
  FileName: String;
  Text: AnsiString;
begin
  Result := '';
  FileName := AddBackslash(Dir) + VmOptionsName;
  if not FileExists(FileName) then Exit;
  if not LoadStringFromFile(FileName, Text) then
    Result := 'Setup cannot read ' + FileName + '. Close programs that may use it, then try again.'
  else
    Result := EncodingProblem(FileName, Text);
end;

{ The Windows launcher uses only the last -classpath/a line, not all of them.
  Merge existing lines at the last one's position. An empty JarPath means uninstall. }
function RewriteAppendClassPath(const Original: AnsiString; const JarPath: String): AnsiString;
var
  Start, I, LastClassPath, Count: Integer;
  Text, Bom, Line, Value, Paths, Ending: AnsiString;
  FoundOurEntry: Boolean;
begin
  { Parse behind a UTF-8 byte order mark, which would hide the first line. }
  Text := Original;
  Bom := '';
  if (Length(Text) >= 3) and (Ord(Text[1]) = $EF) and (Ord(Text[2]) = $BB) and (Ord(Text[3]) = $BF) then begin
    Bom := Copy(Text, 1, 3);
    Delete(Text, 1, 3);
  end;
  Paths := '';
  Count := 0;
  LastClassPath := 0;
  FoundOurEntry := False;
  Start := 1;
  while Start <= Length(Text) do begin
    I := Start;
    while (I <= Length(Text)) and (Text[I] <> #10) do I := I + 1;
    Line := Copy(Text, Start, I - Start + 1);
    if AppendClassPathValue(Line, Value) then begin
      LastClassPath := Start;
      CollectForeignClassPaths(Value, Paths, Count, FoundOurEntry);
    end;
    Start := I + 1;
  end;
  { If the user already removed MM, uninstall must not rewrite foreign settings. }
  if (JarPath = '') and not FoundOurEntry then begin
    Result := Original;
    Exit;
  end;
  if JarPath <> '' then AddClassPath(Paths, Count, AnsiString(JarPath));

  Result := '';
  Start := 1;
  while Start <= Length(Text) do begin
    I := Start;
    while (I <= Length(Text)) and (Text[I] <> #10) do I := I + 1;
    Line := Copy(Text, Start, I - Start + 1);
    if not AppendClassPathValue(Line, Value) then
      Result := Result + Line
    else if (Start = LastClassPath) and (Paths <> '') then begin
      Ending := #13#10;
      if (Length(Line) > 0) and (Line[Length(Line)] = #10) then begin
        Ending := #10;
        if (Length(Line) > 1) and (Line[Length(Line) - 1] = #13) then Ending := #13#10;
      end;
      { Never leave the classpath line glued to a byte order mark. }
      if (Bom <> '') and (Result = '') then Result := #13#10;
      Result := Result + '-classpath/a ' + Paths + Ending;
    end;
    Start := I + 1;
  end;
  if (LastClassPath = 0) and (Paths <> '') then begin
    if (Result <> '') and (Result[Length(Result)] <> #10) then Result := Result + #13#10;
    if (Bom <> '') and (Result = '') then Result := #13#10;
    Result := Result + '-classpath/a ' + Paths + #13#10;
  end;
  Result := Bom + Result;
end;

function IsAscii(const Text: String): Boolean;
var
  I: Integer;
begin
  Result := True;
  for I := 1 to Length(Text) do
    if Ord(Text[I]) > 127 then Result := False;
end;

{ The path written to the settings. For non-ASCII user folders prefer the 8.3 folder
  name, which reads the same in every encoding. The file name stays long, so we
  recognise our entry again. }
function JarClassPath: String;
var
  Dir: String;
begin
  Dir := GetJarDir('');
  if not IsAscii(Dir) and IsAscii(GetShortName(Dir)) then Dir := GetShortName(Dir);
  Result := AddBackslash(Dir) + JarName;
end;

{ ---------- Verified backups and atomic file replacement ---------- }

{ Hash receives the verified content hash, so callers need not read large files again. }
function CopyVerified(const Source, Destination: String; var Hash: String): String;
begin
  Result := '';
  try
    if not CopyFile(Source, Destination, False) then
      RaiseException('Cannot back up ' + Source + ' to ' + Destination);
    Hash := GetSHA256OfFile(Destination);
    if GetSHA256OfFile(Source) <> Hash then
      RaiseException('Copy verification failed for ' + Source);
  except
    Result := GetExceptionMessage;
  end;
end;

{ KeepRecovery is off only when the caller already holds a verified snapshot. }
procedure ReplaceWithStagedFile(const FileName, Stage: String; KeepRecovery: Boolean);
var
  Replaced: Integer;
  Recovery, Problem, OriginalHash: String;
begin
  Recovery := '';
  if FileExists(FileName) then begin
    { ReplaceFileW can remove its target on a partial native failure. Keep a
      verified independent recovery copy, including when called by uninstall. }
    if KeepRecovery then begin
      Recovery := CreateTempFile(ExtractFileDir(FileName));
      Problem := CopyVerified(FileName, Recovery, OriginalHash);
      if Problem <> '' then begin
        DeleteFile(Recovery);
        RaiseException(Problem);
      end;
    end;
#ifdef InstallerTestFaults
    if (ExpandConstant('{param:MMTESTFAULT|}') = 'replace-missing') and
       (ExtractFileName(FileName) = VmOptionsName) then
      if not DeleteFile(FileName) then RaiseException('Cannot inject missing replacement target');
#endif
    Replaced := ReplaceFileW(FileName, Stage, 0, 0, 0, 0);
  end else
    { MOVEFILE_WRITE_THROUGH; do not overwrite a file created concurrently. }
    Replaced := MoveFileExW(Stage, FileName, 8);
  if Replaced = 0 then begin
    Problem := 'Cannot replace ' + FileName + ': ' + SysErrorMessage(DLLGetLastError);
    if Recovery <> '' then begin
      try
        if not FileExists(FileName) then begin
          if MoveFileExW(Recovery, FileName, 8) <> 0 then Recovery := '';
        end else if GetSHA256OfFile(FileName) = OriginalHash then begin
          DeleteFile(Recovery);
          Recovery := '';
        end;
      except
        Log('Native replacement recovery failed: ' + GetExceptionMessage);
      end;
      if Recovery <> '' then Problem := Problem + '. Recovery backup retained at ' + Recovery;
    end;
    RaiseException(Problem);
  end;
  if Recovery <> '' then DeleteFile(Recovery);
end;

function AtomicWriteFile(const FileName: String; const Text: AnsiString): String;
var
  Stage: String;
  ReadBack: AnsiString;
begin
  Result := '';
  Stage := '';
  try
    try
      Stage := CreateTempFile(ExtractFileDir(FileName));
      if not SaveStringToFile(Stage, Text, False) then RaiseException('Cannot stage ' + FileName);
      if not LoadStringFromFile(Stage, ReadBack) or (ReadBack <> Text) then
        RaiseException('Staged settings verification failed for ' + FileName);
      TestFault('vm-stage');
      ReplaceWithStagedFile(FileName, Stage, True);
    except
      Result := GetExceptionMessage;
    end;
  finally
    if (Stage <> '') and FileExists(Stage) then DeleteFile(Stage);
  end;
end;

procedure InstallPayload;
var
  Stage: String;
begin
  { Repairing the same version: the JAR is already right. }
  if Transaction.JarExisted and (Transaction.JarHash = Transaction.PayloadHash) then Exit;
  if not ForceDirectories(GetJarDir('')) then RaiseException('Cannot create plugin folder');
  Stage := CreateTempFile(GetJarDir(''));
  try
    if not CopyFile(ExpandConstant('{tmp}\') + JarName, Stage, False) or
       (GetSHA256OfFile(Stage) <> Transaction.PayloadHash) then
      RaiseException('Cannot copy the plugin to ' + GetJarDir('') + '. Check free disk space and try again.');
    TestFault('payload-stage');
    Transaction.JarChanged := True;
    ReplaceWithStagedFile(Transaction.JarFile, Stage, False);
    TestFault('payload-copied');
  finally
    if FileExists(Stage) then DeleteFile(Stage);
  end;
end;

function RestoreSnapshot(const FileName, Snapshot, OriginalHash: String; Existed: Boolean): String;
var
  Stage, Hash: String;
begin
  Result := '';
  Stage := '';
  try
    try
      if not Existed then begin
        if FileExists(FileName) and not DeleteFile(FileName) then
          RaiseException('Cannot remove newly installed ' + FileName);
        Exit;
      end;
      if FileExists(FileName) and (GetSHA256OfFile(FileName) = OriginalHash) then Exit;
      if not ForceDirectories(ExtractFileDir(FileName)) then RaiseException('Cannot restore ' + FileName);
      Stage := CreateTempFile(ExtractFileDir(FileName));
      Result := CopyVerified(Snapshot, Stage, Hash);
      if Result <> '' then Exit;
      if Hash <> OriginalHash then RaiseException('Snapshot changed: ' + Snapshot);
      ReplaceWithStagedFile(FileName, Stage, True);
      Result := '';
    except
      Result := GetExceptionMessage;
    end;
  finally
    if (Stage <> '') and FileExists(Stage) then DeleteFile(Stage);
  end;
end;

procedure DeleteTransactionSnapshots;
begin
  if Transaction.SnapshotDir = '' then Exit;
  DeleteFile(AddBackslash(Transaction.SnapshotDir) + 'worldpainter.vmoptions');
  DeleteFile(AddBackslash(Transaction.SnapshotDir) + 'plugin.jar');
  RemoveDir(Transaction.SnapshotDir);
  { Only succeeds when no retained backups are left. }
  RemoveDir(ExtractFileDir(Transaction.SnapshotDir));
end;

function BeginInstallTransaction(const Dir: String): String;
var
  BackupRoot, Probe: String;
begin
  Result := '';
  if Transaction.Active then Exit;
  try
    Transaction.VmFile := AddBackslash(Dir) + VmOptionsName;
    Transaction.JarFile := AddBackslash(GetJarDir('')) + JarName;
    Transaction.VmExisted := FileExists(Transaction.VmFile);
    Transaction.JarExisted := FileExists(Transaction.JarFile);
    { Never let a failing retry delete backups retained from an earlier attempt. }
    Transaction.SnapshotDir := '';
    Transaction.VmChanged := False;
    Transaction.JarChanged := False;
    Transaction.WrittenVmHash := '';
    Transaction.JarHash := '';
    ExtractTemporaryFile(JarName);
    Transaction.PayloadHash := GetSHA256OfFile(ExpandConstant('{tmp}\') + JarName);
    if Transaction.JarExisted then Transaction.JarHash := GetSHA256OfFile(Transaction.JarFile);
    SetArrayLength(Transaction.LegacyRenames, 0);
    { Beside the uninstaller folder, not inside it: Inno removes that folder on
      uninstall only if Inno itself created it. }
    BackupRoot := ExpandConstant('{#UninstallDir}-backup');
    if not ForceDirectories(BackupRoot) then RaiseException('Cannot create backup folder ' + BackupRoot);
    Probe := CreateTempFile(BackupRoot);
    Transaction.SnapshotDir := Probe + '.dir';
    if not DeleteFile(Probe) or not CreateDir(Transaction.SnapshotDir) then
      RaiseException('Cannot create transaction backup folder');
    TestFault('snapshot');
    if Transaction.VmExisted then begin
      Result := CopyVerified(Transaction.VmFile, AddBackslash(Transaction.SnapshotDir) + 'worldpainter.vmoptions',
        Transaction.VmHash);
      if Result <> '' then RaiseException(Result);
    end;
    if Transaction.JarExisted and (Transaction.JarHash <> Transaction.PayloadHash) then begin
      Result := CopyVerified(Transaction.JarFile, AddBackslash(Transaction.SnapshotDir) + 'plugin.jar',
        Transaction.JarHash);
      if Result <> '' then RaiseException(Result);
    end;
    Transaction.Active := True;
  except
    Result := GetExceptionMessage;
    DeleteTransactionSnapshots;
  end;
end;

procedure RollbackInstallTransaction;
var
  I: Integer;
  Problem, Errors: String;
begin
  if not Transaction.Active then Exit;
  Errors := '';
  for I := GetArrayLength(Transaction.LegacyRenames) - 1 downto 0 do
    if not RenameFile(Transaction.LegacyRenames[I].Target, Transaction.LegacyRenames[I].Source) then
      Errors := Errors + #13#10 + 'Cannot restore ' + Transaction.LegacyRenames[I].Source;
  if Transaction.VmChanged then begin
    try
      if (Transaction.WrittenVmHash <> '') and FileExists(Transaction.VmFile) and
         (GetSHA256OfFile(Transaction.VmFile) <> Transaction.WrittenVmHash) and
         (GetSHA256OfFile(Transaction.VmFile) <> Transaction.VmHash) then
        Problem := 'Settings changed after setup wrote them; refusing to overwrite newer edits'
      else
        Problem := RestoreSnapshot(Transaction.VmFile,
          AddBackslash(Transaction.SnapshotDir) + 'worldpainter.vmoptions', Transaction.VmHash, Transaction.VmExisted);
    except
      Problem := 'Cannot restore settings: ' + GetExceptionMessage;
    end;
    if Problem <> '' then Errors := Errors + #13#10 + Problem;
  end;
  if Transaction.JarChanged then begin
    Problem := RestoreSnapshot(Transaction.JarFile,
      AddBackslash(Transaction.SnapshotDir) + 'plugin.jar', Transaction.JarHash, Transaction.JarExisted);
    if Problem <> '' then Errors := Errors + #13#10 + Problem;
  end;
  Transaction.Active := False;
  if Errors = '' then begin
    Log('Rolled back MacroMachine installation');
    DeleteTransactionSnapshots;
  end else begin
    Log('Rollback incomplete; backups retained in ' + Transaction.SnapshotDir + Errors);
    SuppressibleMsgBox('Setup could not restore every file. Backups are retained in:' + #13#10 +
      Transaction.SnapshotDir + #13#10 + Errors, mbError, MB_OK, IDOK);
  end;
end;

function EnableInVmOptions(const Dir: String): String;
var
  FileName, JarPath, Hash: String;
  Text, Updated: AnsiString;
begin
  Result := '';
  FileName := AddBackslash(Dir) + VmOptionsName;
  if FileExists(FileName) <> Transaction.VmExisted then begin
    Result := 'WorldPainter settings changed during setup. Run setup again.';
    Exit;
  end;
  if Transaction.VmExisted and (GetSHA256OfFile(FileName) <> Transaction.VmHash) then begin
    Result := 'WorldPainter settings changed during setup. Run setup again.';
    Exit;
  end;
  Text := '';
  if FileExists(FileName) and not LoadStringFromFile(FileName, Text) then begin
    Result := 'Setup cannot read ' + FileName + '. Nothing was changed.';
    Exit;
  end;
  JarPath := JarClassPath;
  if String(AnsiString(JarPath)) <> JarPath then begin
    Result := 'WorldPainter''s settings file cannot store this folder name:' + #13#10 + GetJarDir('') + #13#10#13#10 +
      'It contains characters outside the Windows language for non-Unicode programs. Nothing was changed.';
    Exit;
  end;
  Updated := RewriteAppendClassPath(Text, JarPath);
  if Updated = Text then Exit;
  { One-time copy of the file as it was before MacroMachine ever touched it. }
  if FileExists(FileName) and not FileExists(FileName + '.macromachine-backup') then begin
    Result := CopyVerified(FileName, FileName + '.macromachine-backup', Hash);
    if Result <> '' then Exit;
  end;
  Transaction.VmChanged := True;
  Result := AtomicWriteFile(FileName, Updated);
  if Result = '' then begin
    Transaction.WrittenVmHash := GetSHA256OfFile(FileName);
    Log('Added MacroMachine to ' + FileName);
  end;
end;

{ ---------- Old plugin JARs ---------- }

function DisableOldJars: String;
var
  Find: TFindRec;
  Path, Target: String;
  N: Integer;
begin
  Result := '';
  if not DirExists(PluginsDir) then Exit;
  if FindFirst(AddBackslash(PluginsDir) + '*.jar', Find) then
    try
      repeat
        if ((Find.Attributes and FILE_ATTRIBUTE_DIRECTORY) = 0) and IsMacroMachineJarName(Find.Name) then begin
          Path := AddBackslash(PluginsDir) + Find.Name;
          Target := Path + '.ignored';
          N := 1;
          while FileExists(Target) do begin
            Target := Path + '.' + IntToStr(N) + '.ignored';
            N := N + 1;
          end;
          if RenameFile(Path, Target) then begin
            N := GetArrayLength(Transaction.LegacyRenames);
            SetArrayLength(Transaction.LegacyRenames, N + 1);
            Transaction.LegacyRenames[N].Source := Path;
            Transaction.LegacyRenames[N].Target := Target;
            Log('Disabled ' + Path);
          end
          else Result := Result + #13#10 + Path;
        end;
      until not FindNext(Find);
    finally
      FindClose(Find);
    end;
end;

procedure FinishInstallTransaction;
var
  Find: TFindRec;
  Path: String;
begin
  Transaction.Active := False;
  DeleteTransactionSnapshots;
  { Old versions were kept intact until the new payload and settings succeeded. }
  if FindFirst(AddBackslash(GetJarDir('')) + '*.jar', Find) then
    try
      repeat
        Path := AddBackslash(GetJarDir('')) + Find.Name;
        if IsMacroMachineJarName(Find.Name) and (CompareText(Find.Name, JarName) <> 0) and
           ((Find.Attributes and FILE_ATTRIBUTE_DIRECTORY) = 0) and not DeleteFile(Path) then
          Log('Could not remove inactive old plugin: ' + Path);
      until not FindNext(Find);
    finally
      FindClose(Find);
    end;
end;

{ ---------- Elevation (only when the WorldPainter folder is protected) ---------- }

procedure RelaunchElevated(const Dir: String);
var
  Params: String;
begin
  if MsgBox('WorldPainter is installed in a protected folder:' + #13#10 + Dir + #13#10#13#10 +
      'To enable MacroMachine, Setup must update the classpath in WorldPainter''s settings file ' +
     '(worldpainter.vmoptions) there. Windows will now ask for administrator permission.',
     mbInformation, MB_OKCANCEL) <> IDOK then Exit;
  Params := '/ALLUSERS /MMELEVATED=1 /DIR="' + Dir + '" /MMPLUGINS="' + PluginsDir + '"';
  if ShellExecute(WizardForm.Handle, 'runas', ExpandConstant('{srcexe}'), Params, '', SW_SHOWNORMAL) > 32 then begin
    ClosingForRelaunch := True;
    WizardForm.Close;
  end else
    MsgBox('Administrator permission was not given. Nothing was changed.' + #13#10 +
      'Click Install to try again.', mbError, MB_OK);
end;

{ ---------- Setup event functions ---------- }

function InitializeSetup: Boolean;
begin
  ElevatedRelaunch := ExpandConstant('{param:MMELEVATED|0}') = '1';
  { The elevated copy may run as a different (admin) account; it gets the
    original user's plugin folder from the unelevated copy. }
  PluginsDir := ExpandConstant('{param:MMPLUGINS|}');
  if PluginsDir = '' then PluginsDir := ExpandConstant('{userappdata}\WorldPainter\plugins');
  Result := True;
end;

procedure InitializeWizard;
var
  Delta: Integer;
begin
  WizardForm.SelectDirLabel.Caption :=
    'MacroMachine will be copied to your WorldPainter plugins folder:' + #13#10 + GetJarDir('') + #13#10#13#10 +
    'It will be enabled for the WorldPainter installed in the folder below. ' +
    'Older MacroMachine plugin files will be disabled.';
  { Grow the labels to fit and move the controls below them down. }
  Delta := WizardForm.AdjustLabelHeight(WizardForm.SelectDirLabel);
  WizardForm.SelectDirBrowseLabel.Top := WizardForm.SelectDirBrowseLabel.Top + Delta;
  Delta := Delta + WizardForm.AdjustLabelHeight(WizardForm.SelectDirBrowseLabel);
  WizardForm.DirEdit.Top := WizardForm.DirEdit.Top + Delta;
  WizardForm.DirBrowseButton.Top := WizardForm.DirBrowseButton.Top + Delta;
  { Inno's free-space note refers to the folder below, which gets no files. }
  WizardForm.DiskSpaceLabel.Visible := False;
end;

function ShouldSkipPage(PageID: Integer): Boolean;
begin
  { The elevated copy already got the folder (and the user's OK) from the first copy. }
  Result := ElevatedRelaunch and (PageID = wpSelectDir);
end;

procedure CancelButtonClick(CurPageID: Integer; var Cancel, Confirm: Boolean);
begin
  if ClosingForRelaunch then Confirm := False;
end;

function NextButtonClick(CurPageID: Integer): Boolean;
var
  Dir, Problem: String;
  Unknown: Boolean;
begin
  Result := True;
  if CurPageID <> wpSelectDir then Exit;
  Result := False;
  Dir := RemoveBackslashUnlessRoot(WizardDirValue);
  if not IsWorldPainterDir(Dir) then begin
    SuppressibleMsgBox('WorldPainter was not found in this folder:' + #13#10 + Dir + #13#10#13#10 +
      'Click Browse and select the folder that contains worldpainter.exe.', mbError, MB_OK, IDOK);
    Exit;
  end;
  while WorldPainterRunning(Dir) do
    if SuppressibleMsgBox('WorldPainter is running. Save your worlds, close WorldPainter, then click Retry.',
       mbInformation, MB_RETRYCANCEL, IDCANCEL) <> IDRETRY then Exit;
  Problem := JavaProblem(Dir, Unknown);
  if Problem <> '' then begin
    SuppressibleMsgBox(Problem, mbError, MB_OK, IDOK);
    Exit;
  end;
  if Unknown and (SuppressibleMsgBox('Setup could not find out which Java version WorldPainter uses. ' +
     'MacroMachine needs Java 21 or newer.' + #13#10#13#10 + 'Install anyway?',
     mbConfirmation, MB_YESNO, IDYES) <> IDYES) then Exit;
  { Before CanWrite, so nobody grants admin rights only to be told the file is unusable. }
  Problem := VmOptionsProblem(Dir);
  if Problem <> '' then begin
    SuppressibleMsgBox(Problem, mbError, MB_OK, IDOK);
    Exit;
  end;
  if not CanWrite(Dir) then begin
    if IsAdmin then
      SuppressibleMsgBox(CannotWriteAsAdmin(Dir), mbError, MB_OK, IDOK)
    else
      RelaunchElevated(Dir);
    Exit;
  end;
  Result := True;
end;

{ Last check before anything changes. A message here stops setup with nothing installed. }
function PrepareToInstall(var NeedsRestart: Boolean): String;
var
  Dir: String;
  Unknown: Boolean;
begin
  Dir := RemoveBackslashUnlessRoot(ExpandConstant('{app}'));
  if not IsWorldPainterDir(Dir) then
    Result := 'WorldPainter was not found in ' + Dir + '. Run setup again and select the folder that contains worldpainter.exe.'
  else if WorldPainterRunning(Dir) then
    Result := 'WorldPainter is running. Close WorldPainter, then run setup again.'
  else begin
    Result := JavaProblem(Dir, Unknown);
    if Result = '' then Result := VmOptionsProblem(Dir);
    if (Result = '') and not CanWrite(Dir) then
      if IsAdmin then
        Result := CannotWriteAsAdmin(Dir)
      else
        Result := 'Setup cannot write to ' + Dir + '. Run setup again and allow administrator permission when Windows asks.';
    if Result = '' then begin
      { Copying the plugin takes a few seconds; do not leave the page blank. }
      WizardForm.PreparingLabel.Caption := 'Installing the MacroMachine plugin. This takes a few seconds...';
      WizardForm.PreparingLabel.Visible := True;
      WizardForm.Refresh;
      Result := BeginInstallTransaction(Dir);
      if Result = '' then
        try
          InstallPayload;
          Result := EnableInVmOptions(Dir);
          if Result <> '' then RaiseException(Result);
          TestFault('vm-replaced');
          Result := DisableOldJars;
          if Result <> '' then RaiseException('Could not disable old MacroMachine files:' + Result);
          TestFault('legacy-renamed');
        except
          Result := GetExceptionMessage;
          RollbackInstallTransaction;
        end;
    end;
  end;
  if Result <> '' then Log('Stopped: ' + Result);
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
#ifdef InstallerTestFaults
  { A cancel after our files changed; DeinitializeSetup must restore them. }
  if (CurStep = ssInstall) and (ExpandConstant('{param:MMTESTFAULT|}') = 'abort-install') then Abort;
#endif
  if CurStep = ssPostInstall then begin
    { For the uninstaller's question: the folder of the user who installed, even
      when it runs as another (admin) account. }
    RegWriteStringValue(HKA, OwnUninstallKey, 'MacroMachinePluginsDir', PluginsDir);
    { /SILENT drops Inno's generic "all of its components" question, which sounds
      like macros are deleted. /MMCONFIRM shows ours instead. }
    RegWriteStringValue(HKA, OwnUninstallKey, 'UninstallString',
      '"' + ExpandConstant('{uninstallexe}') + '" /SILENT /MMCONFIRM=1');
  end;
  if (CurStep = ssDone) and Transaction.Active then
    FinishInstallTransaction;
end;

procedure DeinitializeSetup;
begin
  RollbackInstallTransaction;
end;

{ ---------- Uninstall ---------- }

procedure OpenLink(Sender: TObject; const Link: String; LinkType: TSysLinkType);
var
  ErrorCode: Integer;
begin
  { Through Explorer, so the browser does not run as administrator. }
  Exec(ExpandConstant('{win}\explorer.exe'), '"{#CleanupUrl}"', '', SW_SHOWNORMAL, ewNoWait, ErrorCode);
end;

function MacroFolder: String;
var
  Dir: String;
begin
  if not RegQueryStringValue(HKA, OwnUninstallKey, 'MacroMachinePluginsDir', Dir) then
    Dir := ExpandConstant('{userappdata}\WorldPainter\plugins');
  Result := AddBackslash(Dir) + 'macroMachine';
end;

function ConfirmRemoval: Boolean;
var
  Form: TSetupForm;
  Text: TNewStaticText;
  Link: TNewLinkLabel;
  YesButton, NoButton: TNewButton;
  Margin, ButtonWidth: Integer;
begin
  Form := CreateCustomForm(ScaleX(440), ScaleY(200), True, True);
  try
    Form.Caption := 'Uninstall MacroMachine';
    Margin := ScaleX(16);

    Text := TNewStaticText.Create(Form);
    Text.Parent := Form;
    Text.Left := Margin;
    Text.Top := Margin;
    Text.AutoSize := False;
    Text.WordWrap := True;
    Text.Width := Form.ClientWidth - 2 * Margin;
    Text.Caption := 'Remove MacroMachine from WorldPainter?' + #13#10#13#10 +
      'Macros are kept in ' + MacroFolder + #13#10#13#10 +
      'Worlds that use MacroMachine layers (such as City layers) may need the plugin to open.';
    Text.AdjustHeight;

    Link := TNewLinkLabel.Create(Form);
    Link.Parent := Form;
    Link.Left := Margin;
    Link.Top := Text.Top + Text.Height + ScaleY(6);
    Link.AutoSize := False;
    Link.Width := Text.Width;
    Link.Caption := 'To remove those layers first, click No and follow the uninstall instructions on the ' +
      '<a href="{#CleanupUrl}">MacroMachine website</a>.';
    Link.OnLinkClick := @OpenLink;
    Link.AdjustHeight;

    NoButton := TNewButton.Create(Form);
    NoButton.Parent := Form;
    NoButton.Caption := '&No';
    NoButton.ModalResult := mrNo;
    NoButton.Cancel := True;
    NoButton.Default := True;
    YesButton := TNewButton.Create(Form);
    YesButton.Parent := Form;
    YesButton.Caption := '&Yes';
    YesButton.ModalResult := mrYes;

    ButtonWidth := Form.CalculateButtonWidth([YesButton.Caption, NoButton.Caption]);
    Form.ClientHeight := Link.Top + Link.Height + ScaleY(23) + 2 * Margin;
    NoButton.SetBounds(Form.ClientWidth - Margin - ButtonWidth, Form.ClientHeight - Margin - ScaleY(23),
      ButtonWidth, ScaleY(23));
    YesButton.SetBounds(NoButton.Left - ScaleX(8) - ButtonWidth, NoButton.Top, ButtonWidth, ScaleY(23));
    Form.ActiveControl := NoButton;

    Result := Form.ShowModal = mrYes;
  finally
    Form.Free;
  end;
end;

{ True for the uninstall a person started from Windows Settings. }
function AskedByUs: Boolean;
begin
  Result := ExpandConstant('{param:MMCONFIRM|0}') = '1';
end;

function InitializeUninstall: Boolean;
begin
  Result := True;
  if (AskedByUs or not UninstallSilent) and not ConfirmRemoval then begin
    Result := False;
    Exit;
  end;
  while WorldPainterRunning(RemoveBackslashUnlessRoot(ExpandConstant('{app}'))) do
    if SuppressibleMsgBox('WorldPainter is running. Save your worlds, close WorldPainter, then click Retry.',
       mbInformation, MB_RETRYCANCEL, IDCANCEL) <> IDRETRY then begin
      Result := False;
      Exit;
    end;
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
var
  FileName, Problem: String;
  Text, Updated: AnsiString;
begin
  { /SILENT also hides Inno's closing message. }
  if (CurUninstallStep = usDone) and AskedByUs then
    MsgBox(FmtMessage(SetupMessage(msgUninstalledAll), ['MacroMachine']), mbInformation, MB_OK);
  if CurUninstallStep <> usUninstall then Exit;
  { If WorldPainter is gone, there is nothing to clean; uninstall still succeeds. }
  FileName := ExpandConstant('{app}\') + VmOptionsName;
  if not FileExists(FileName) or not LoadStringFromFile(FileName, Text) then Exit;
  if EncodingProblem(FileName, Text) <> '' then begin
    SuppressibleMsgBox('MacroMachine will be removed, but Setup cannot safely edit ' + FileName +
      ' because it is saved as UTF-16 or contains binary data.' + #13#10#13#10 +
      'Remove the MacroMachine path from its -classpath/a line yourself.', mbInformation, MB_OK, IDOK);
    Exit;
  end;
  Updated := RewriteAppendClassPath(Text, '');
  if Updated = Text then Exit;
  Problem := AtomicWriteFile(FileName, Updated);
  if Problem = '' then
    Log('Removed MacroMachine from ' + FileName)
  else
    SuppressibleMsgBox('Could not remove MacroMachine from ' + FileName + '.' + #13#10 +
      Problem + #13#10 + 'Check the settings and any reported recovery backup before starting WorldPainter.',
      mbInformation, MB_OK, IDOK);
end;
