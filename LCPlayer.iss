
[Setup]
AppId=LCPlayer.Windows.Beta
AppName=LC Player
AppVersion=0.1.0
AppVerName=LC Player Windows Beta 0.1.0
DefaultDirName={autopf}\LCPlayer
DefaultGroupName=LC Player
DisableProgramGroupPage=yes
OutputDir=desktopApp\build\inno
OutputBaseFilename=LCPlayer-Windows-Beta-0.1.0-Setup
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
PrivilegesRequired=admin
UsePreviousTasks=no

[Files]
Source: "desktopApp\build\compose\binaries\main\app\LCPlayer\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Tasks]
Name: "desktopicon"; Description: "Criar atalho na área de trabalho"; GroupDescription: "Atalhos adicionais:"; Flags: unchecked

[Icons]
Name: "{autoprograms}\LC Player"; Filename: "{app}\LCPlayer.exe"; WorkingDir: "{app}"
Name: "{autodesktop}\LC Player"; Filename: "{app}\LCPlayer.exe"; WorkingDir: "{app}"; Tasks: desktopicon
