@echo off
cd /d %~dp0
where node >nul 2>nul
if errorlevel 1 (
  echo Node.js belum terpasang. Install dari https://nodejs.org lalu jalankan lagi.
  pause
  exit /b 1
)
if not exist node_modules (
  echo Menginstall dependensi...
  call npm install --omit=dev
)
set ROOM_NAME=MGOnAir
node server.js
pause
