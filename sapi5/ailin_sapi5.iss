[Setup]
AppId={{A1110001-5A91-4E2B-9C10-A11100000001}
AppName=Ailin Persian SAPI5 Voice
AppVersion=1.2.0
AppPublisher=seros shekari
DefaultDirName={autopf}\AilinSapi5
DefaultGroupName=Ailin Persian SAPI5 Voice
OutputDir=dist
OutputBaseFilename=Ailin-Sapi5-Setup
Compression=lzma2/normal
SolidCompression=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
PrivilegesRequired=admin
CloseApplications=no
RestartIfNeededByRun=no
RestartApplications=no

[Files]
Source: "build\stage\python\*"; DestDir: "{app}\python"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "build\stage\ailin_sapi_server.py"; DestDir: "{app}"; Flags: ignoreversion
Source: "build\stage\_ailin\*"; DestDir: "{app}\_ailin"; Excludes: "__pycache__\*"; Flags: ignoreversion recursesubdirs createallsubdirs
Source: "build\stage\x64\ailin_sapi5.dll"; DestDir: "{app}\x64"; Flags: ignoreversion regserver

[UninstallRun]
Filename: "{sys}\regsvr32.exe"; Parameters: "/u /s ""{app}\x64\ailin_sapi5.dll"""; Flags: runhidden

[Code]
var
  MutexGuardPid: Integer;

procedure HoldServerMutexDuringCopy();
var
  ScriptFile, DoneFlag, PidFile, PsGuard: String;
  ResultCode: Integer;
  Lines: TArrayOfString;
begin
  DoneFlag := ExpandConstant('{tmp}\ailin_copy_done.flag');
  PidFile := ExpandConstant('{tmp}\ailin_guard_pid.txt');
  ScriptFile := ExpandConstant('{tmp}\ailin_mutex_guard.ps1');
  DeleteFile(DoneFlag);
  DeleteFile(PidFile);
  MutexGuardPid := 0;

  PsGuard :=
    '$ErrorActionPreference = "SilentlyContinue"' + #13#10 +
    '$doneFlag = "' + DoneFlag + '"' + #13#10 +
    '$pidFile = "' + PidFile + '"' + #13#10 +
    '$created = $false' + #13#10 +
    '$mtx = New-Object System.Threading.Mutex($false, "Local\AilinSapi5ServerMutex", [ref]$created)' + #13#10 +
    'try { $mtx.WaitOne(2000) | Out-Null } catch {}' + #13#10 +
    '[System.IO.File]::WriteAllText($pidFile, "$PID", [System.Text.UTF8Encoding]::new($false))' + #13#10 +
    '$deadline = (Get-Date).AddSeconds(45)' + #13#10 +
    'while (-not (Test-Path $doneFlag) -and (Get-Date) -lt $deadline) { Start-Sleep -Milliseconds 50 }' + #13#10 +
    'try { $mtx.ReleaseMutex() } catch {}' + #13#10 +
    'try { $mtx.Dispose() } catch {}' + #13#10;

  SaveStringToFile(ScriptFile, PsGuard, False);
  Exec('powershell.exe',
    '-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File "' + ScriptFile + '"',
    '', SW_HIDE, ewNoWait, ResultCode);

  for ResultCode := 1 to 30 do
  begin
    if FileExists(PidFile) then break;
    Sleep(50);
  end;
  if FileExists(PidFile) and LoadStringsFromFile(PidFile, Lines) and (GetArrayLength(Lines) > 0) then
  begin
    MutexGuardPid := StrToIntDef(Trim(Lines[0]), 0);
  end;
end;

procedure ReleaseServerMutexGuard(LaunchNewServer: Boolean);
var
  DoneFlag, AppDir, PyExe, SrvPy, WaitScript: String;
  ResultCode: Integer;
begin
  DoneFlag := ExpandConstant('{tmp}\ailin_copy_done.flag');
  SaveStringToFile(DoneFlag, 'done', False);
  if MutexGuardPid > 0 then
  begin
    WaitScript := ExpandConstant('{tmp}\ailin_wait_guard.ps1');
    SaveStringToFile(WaitScript,
      'try { $p = Get-Process -Id ' + IntToStr(MutexGuardPid) + ' -EA Stop; $p.WaitForExit(3000) | Out-Null } catch {}',
      False);
    Exec('powershell.exe',
      '-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File "' + WaitScript + '"',
      '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
    DeleteFile(WaitScript);
    MutexGuardPid := 0;
  end;
  DeleteFile(ExpandConstant('{tmp}\ailin_mutex_guard.ps1'));
  DeleteFile(ExpandConstant('{tmp}\ailin_guard_pid.txt'));
  DeleteFile(DoneFlag);

  if LaunchNewServer then
  begin
    AppDir := ExpandConstant('{app}');
    PyExe := AppDir + '\python\pythonw.exe';
    SrvPy := AppDir + '\ailin_sapi_server.py';
    if FileExists(PyExe) and FileExists(SrvPy) then
    begin
      Exec(PyExe, '"' + SrvPy + '"', AppDir, SW_HIDE, ewNoWait, ResultCode);
    end;
  end;
end;

procedure EvictAilinLocks(IsInstall: Boolean);
var
  ResultCode: Integer;
  ScriptFile, AppDir, PsScript: String;
begin
  AppDir := ExpandConstant('{app}');
  ScriptFile := ExpandConstant('{tmp}\evict_ailin_locks.ps1');

  PsScript :=
    '$ErrorActionPreference = "SilentlyContinue"' + #13#10 +
    '$appDir = "' + AppDir + '"' + #13#10 +
    'foreach ($port in @(50557, 50556)) {' + #13#10 +
    '  try {' + #13#10 +
    '    $tcp = New-Object System.Net.Sockets.TcpClient' + #13#10 +
    '    $ar = $tcp.BeginConnect("127.0.0.1", $port, $null, $null)' + #13#10 +
    '    if ($ar.AsyncWaitHandle.WaitOne(180, $false) -and $tcp.Connected) {' + #13#10 +
    '      $tcp.EndConnect($ar)' + #13#10 +
    '      $bytes = [System.Text.Encoding]::UTF8.GetBytes(''{"cmd":"shutdown"}'' + "`n")' + #13#10 +
    '      $stream = $tcp.GetStream()' + #13#10 +
    '      $stream.Write($bytes, 0, $bytes.Length)' + #13#10 +
    '      $stream.Flush()' + #13#10 +
    '      Start-Sleep -Milliseconds 120' + #13#10 +
    '    }' + #13#10 +
    '    $tcp.Close()' + #13#10 +
    '  } catch {}' + #13#10 +
    '}' + #13#10 +
    'Get-CimInstance Win32_Process -Filter "Name=''pythonw.exe''" | Where-Object { $_.CommandLine -like "*ailin*sapi_server.py*" } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }' + #13#10 +
    'Get-CimInstance Win32_Process -Filter "Name=''ailin2_ort_x64.exe''" | Where-Object { $_.ExecutablePath -like "*Ailin*Sapi5*" } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }' + #13#10 +
    'Start-Sleep -Milliseconds 200' + #13#10 +
    '$root = [System.IO.Path]::GetPathRoot($appDir)' + #13#10 +
    '$trashDir = Join-Path $root "ProgramData\AilinSapi5_old"' + #13#10 +
    'if (-not (Test-Path $trashDir)) { New-Item -ItemType Directory -Force -Path $trashDir | Out-Null }' + #13#10 +
    'Get-ChildItem -Path $trashDir -File | ForEach-Object { Remove-Item -LiteralPath $_.FullName -Force }' + #13#10 +
    'if (-not ("AilinKernel32" -as [type])) {' + #13#10 +
    '  Add-Type -TypeDefinition ''using System; using System.Runtime.InteropServices; public class AilinKernel32 { [DllImport("kernel32.dll", SetLastError=true, CharSet=CharSet.Unicode)] public static extern bool MoveFileEx(string lpExistingFileName, string lpNewFileName, int dwFlags); }''' + #13#10 +
    '}' + #13#10 +
    'if (Test-Path $appDir) {' + #13#10 +
    '  Get-ChildItem -Path $appDir -Recurse -File | Where-Object { $_.Extension -in ".dll",".exe",".pyd",".onnx" } | ForEach-Object {' + #13#10 +
    '    $locked = $false' + #13#10 +
    '    try {' + #13#10 +
    '      $fs = [System.IO.File]::Open($_.FullName, [System.IO.FileMode]::Open, [System.IO.FileAccess]::ReadWrite, [System.IO.FileShare]::None)' + #13#10 +
    '      $fs.Close()' + #13#10 +
    '    } catch { $locked = $true }' + #13#10 +
    '    if ($locked) {' + #13#10 +
    '      $dest = Join-Path $trashDir ([Guid]::NewGuid().ToString("N") + "_" + $_.Name)' + #13#10 +
    '      if ([AilinKernel32]::MoveFileEx($_.FullName, $dest, 1)) {' + #13#10 +
    '        [AilinKernel32]::MoveFileEx($dest, $null, 4) | Out-Null' + #13#10 +
    '      }' + #13#10 +
    '    }' + #13#10 +
    '  }' + #13#10 +
    '}' + #13#10;

  SaveStringToFile(ScriptFile, PsScript, False);
  Exec('powershell.exe',
    '-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File "' + ScriptFile + '"',
    '', SW_HIDE, ewWaitUntilTerminated, ResultCode);
  DeleteFile(ScriptFile);

  if IsInstall then
    HoldServerMutexDuringCopy();
end;

function PrepareToInstall(var NeedsRestart: Boolean): String;
begin
  EvictAilinLocks(True);
  NeedsRestart := False;
  Result := '';
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep = ssPostInstall then
  begin
    ReleaseServerMutexGuard(True);
  end;
end;

procedure DeinitializeSetup();
begin
  ReleaseServerMutexGuard(False);
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
begin
  if CurUninstallStep = usUninstall then
  begin
    EvictAilinLocks(False);
  end;
end;
