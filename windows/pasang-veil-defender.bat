@echo off
rem Pasang Veil Defender sebagai Windows Service.
rem VeilDefender.exe harus berada di folder yang sama dengan berkas ini.
setlocal
title Pasang Veil Defender - mrobis Studio
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0pasang-veil-defender.ps1"
if errorlevel 1 (
  echo.
  echo Pemasangan gagal. Baca pesan galat di atas.
  pause
)
endlocal
