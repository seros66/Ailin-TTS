$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$mingwBin = Join-Path $root 'tools\mingw64\bin'
if (-not (Test-Path "$mingwBin\g++.exe")) {
    throw "MinGW64 toolchain not found at $mingwBin"
}
$env:PATH = "$mingwBin;$env:PATH"

$srcDir = Join-Path $root 'sapi5\src'
$binDir = Join-Path $root 'nvda-addon\synthDrivers\_ailin\bin\x64'
$stageDir = Join-Path $root 'sapi5\build\stage'
$stageX64 = Join-Path $stageDir 'x64'
New-Item -ItemType Directory -Force -Path $binDir, $stageX64 | Out-Null

Write-Host '=== 1. Compiling C++ DSP, ORT Worker, and SAPI5 DLL ==='
& "$mingwBin\g++.exe" -O2 -shared -std=c++17 -static-libgcc -static-libstdc++ "$srcDir\ailin_dsp.cpp" -o "$binDir\ailin2_dsp.dll"
if ($LASTEXITCODE -ne 0) { throw 'ailin2_dsp.dll compile failed' }

& "$mingwBin\g++.exe" -O2 -std=c++17 -static-libgcc -static-libstdc++ "$srcDir\ailin_ort_x64.cpp" "$srcDir\ailin_dsp.cpp" -o "$binDir\ailin2_ort_x64.exe"
if ($LASTEXITCODE -ne 0) { throw 'ailin2_ort_x64.exe compile failed' }

& "$mingwBin\g++.exe" -O2 -shared -std=c++17 -static-libgcc -static-libstdc++ "$srcDir\ailin_sapi5.cpp" "$srcDir\ailin_sapi5.def" -o "$stageX64\ailin_sapi5.dll" -lole32 -luuid -lws2_32 -ladvapi32 "-Wl,--kill-at"
if ($LASTEXITCODE -ne 0) { throw 'ailin_sapi5.dll compile failed' }

Write-Host '=== 2. Running Windows Unit & Live Voice Tests ==='
python (Join-Path $root 'tests\test_ailin_windows.py')
if ($LASTEXITCODE -ne 0) { throw 'Windows tests failed' }

Write-Host '=== 3. Packaging NVDA Add-on ==='
python (Join-Path $root 'nvda-addon\build_addon.py')
if ($LASTEXITCODE -ne 0) { throw 'NVDA packaging failed' }

Write-Host '=== 4. Staging and Building SAPI5 Installer ==='
$pyZip = Join-Path $root 'tools\python-3.11.9-embed-win32.zip'
$stagePy = Join-Path $stageDir 'python'
if (-not (Test-Path "$stagePy\python.exe") -and (Test-Path $pyZip)) {
    Expand-Archive -Path $pyZip -DestinationPath $stagePy -Force
}
if (Test-Path "$stageDir\_ailin") { Remove-Item "$stageDir\_ailin" -Recurse -Force }
Copy-Item (Join-Path $root 'nvda-addon\synthDrivers\_ailin') "$stageDir\_ailin" -Recurse
Get-ChildItem "$stageDir\_ailin" -Recurse -Directory -Filter '__pycache__' | Remove-Item -Recurse -Force
Copy-Item "$srcDir\ailin_sapi_server.py" "$stageDir\ailin_sapi_server.py" -Force

$iscc = Get-Command ISCC.exe -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Source -ErrorAction SilentlyContinue
if (-not $iscc) { $iscc = "$env:LOCALAPPDATA\Programs\Inno Setup 6\ISCC.exe" }
if (-not (Test-Path $iscc)) { throw "Inno Setup 6 ISCC.exe not found" }
& $iscc (Join-Path $root 'sapi5\ailin_sapi5.iss')
if ($LASTEXITCODE -ne 0) { throw 'ISCC failed' }

Write-Host '=== 5. Updating releases/ ==='
$relDir = Join-Path $root 'releases'
New-Item -ItemType Directory -Force -Path $relDir | Out-Null
Get-ChildItem $relDir -File -Filter '*.nvda-addon' | Remove-Item -Force
Get-ChildItem $relDir -File -Filter '*Setup*.exe' | Remove-Item -Force
$addonOut = Get-ChildItem (Join-Path $root 'nvda-addon\dist') -Filter 'ailin-*.nvda-addon' | Sort-Object LastWriteTime -Descending | Select-Object -First 1
Copy-Item $addonOut.FullName (Join-Path $relDir $addonOut.Name) -Force
Copy-Item (Join-Path $root 'sapi5\dist\Ailin-Sapi5-Setup.exe') (Join-Path $relDir 'Ailin-Sapi5-Setup.exe') -Force
Write-Host 'BUILD_WINDOWS_COMPLETE'
