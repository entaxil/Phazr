; ISCC /DVersion=1.0.6 /DApp=folder /DCpu=x64|arm64 /DName=file-name /O<out> phazr.iss
[Setup]
AppId={{3C6F0C52-9E0B-4A57-8E1D-6B1B0E7A5F21}
AppName=Phazr
AppVersion={#Version}
AppVerName=Phazr {#Version}
AppPublisher=Entax
VersionInfoVersion={#Version}
DefaultDirName={autopf}\Phazr
DisableProgramGroupPage=yes
DisableDirPage=auto
; No administrator needed: it installs for the person who runs it.
PrivilegesRequired=lowest
MinVersion=10.0.17763
#if Cpu == "arm64"
ArchitecturesAllowed=arm64
ArchitecturesInstallIn64BitMode=arm64
#else
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
#endif
UninstallDisplayIcon={app}\Phazr.exe
UninstallDisplayName=Phazr
SetupIconFile=..\desktop\icons\phazr.ico
WizardStyle=modern
Compression=lzma2/ultra64
SolidCompression=yes
CloseApplications=force
OutputBaseFilename={#Name}
LicenseFile=..\LICENSE

[Tasks]
Name: desktopicon; Description: "Put Phazr on the desktop"

[InstallDelete]
; libraries of an older version must not stay beside the new ones
Type: filesandordirs; Name: "{app}\app"
Type: filesandordirs; Name: "{app}\runtime"

[Files]
Source: "{#App}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs

[Icons]
Name: "{autoprograms}\Phazr"; Filename: "{app}\Phazr.exe"; AppUserModelID: "JasonNguyen.Phazr"
Name: "{autodesktop}\Phazr"; Filename: "{app}\Phazr.exe"; AppUserModelID: "JasonNguyen.Phazr"; Tasks: desktopicon

[Run]
Filename: "{app}\Phazr.exe"; Description: "Open Phazr"; Flags: nowait postinstall skipifsilent
; an update from inside the app opens it again
Filename: "{app}\Phazr.exe"; Flags: nowait; Check: Relaunch

[UninstallDelete]
Type: files; Name: "{app}\crash-*.txt"

[UninstallRun]
; the app may still be playing in the tray
Filename: "{sys}\taskkill.exe"; Parameters: "/f /im Phazr.exe"; Flags: runhidden; RunOnceId: "CloseApp"

[Code]
function Relaunch: Boolean;
begin
  Result := ExpandConstant('{param:RELAUNCH|0}') = '1';
end;
