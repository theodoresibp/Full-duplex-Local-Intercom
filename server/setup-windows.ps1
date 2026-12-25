# MGOnAir PC Host - setup sekali jalan untuk Windows.
#
# Yang dilakukan script ini:
#   1. Memastikan Node.js terpasang (install lewat winget bila belum).
#   2. Memastikan mkcert terpasang (install lewat winget bila belum).
#   3. npm install untuk dependensi server.
#   4. Membuat CA lokal mkcert + sertifikat HTTPS untuk IP LAN PC ini.
#   5. Menyalin rootCA.pem ke folder certs\ untuk dipasang di iPhone.
#   6. Membuka firewall Windows untuk port 8788/8789 (jaringan private).
#
# Jalankan lewat setup-windows.bat (klik kanan > Run as administrator
# disarankan, supaya langkah CA dan firewall tidak gagal).
# Ulangi script ini kalau IP LAN PC berubah.
#
# PENTING: rootCA.pem aman dibagikan ke iPhone tim. File rootCA-key.pem
# di folder CAROOT mkcert TIDAK BOLEH keluar dari PC ini.

param(
    [string]$IpAddress = "",
    [switch]$Start
)

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

function Write-Step($text) {
    Write-Host ""
    Write-Host "==> $text" -ForegroundColor Cyan
}

function Test-Admin {
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent()
    $principal = New-Object Security.Principal.WindowsPrincipal($identity)
    return $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)
}

function Ensure-Command($name, $wingetId, $label) {
    if (Get-Command $name -ErrorAction SilentlyContinue) {
        Write-Host "$label sudah terpasang."
        return
    }
    if (-not (Get-Command winget -ErrorAction SilentlyContinue)) {
        throw "$label belum terpasang dan winget tidak ditemukan. Install $label manual, lalu jalankan script ini lagi."
    }
    Write-Host "Menginstall $label lewat winget..."
    winget install --id $wingetId --exact --accept-source-agreements --accept-package-agreements
    # Refresh PATH supaya perintah yang baru terinstall langsung ketemu.
    $env:Path = [Environment]::GetEnvironmentVariable("Path", "Machine") + ";" +
                [Environment]::GetEnvironmentVariable("Path", "User")
    if (-not (Get-Command $name -ErrorAction SilentlyContinue)) {
        throw "$label selesai diinstall tapi belum ketemu di PATH. Tutup terminal ini, buka lagi, lalu jalankan script ini lagi."
    }
}

$isAdmin = Test-Admin
if (-not $isAdmin) {
    Write-Warning "Script tidak jalan sebagai administrator. Langkah CA dan firewall mungkin gagal; ulangi dengan klik kanan setup-windows.bat > Run as administrator bila itu terjadi."
}

Write-Step "Memastikan Node.js"
Ensure-Command "node" "OpenJS.NodeJS.LTS" "Node.js"
node --version

Write-Step "Memastikan mkcert"
Ensure-Command "mkcert" "FiloSottile.mkcert" "mkcert"

Write-Step "Install dependensi server (npm install)"
npm install --omit=dev
if ($LASTEXITCODE -ne 0) { throw "npm install gagal." }

if (-not $IpAddress) {
    $route = Get-NetRoute -DestinationPrefix "0.0.0.0/0" -ErrorAction SilentlyContinue |
        Sort-Object RouteMetric | Select-Object -First 1
    if ($route) {
        $IpAddress = (Get-NetIPAddress -InterfaceIndex $route.InterfaceIndex `
            -AddressFamily IPv4 -ErrorAction SilentlyContinue |
            Select-Object -First 1).IPAddress
    }
}
if (-not $IpAddress) {
    throw "IP LAN PC tidak terdeteksi. Sambungkan PC ke Wi-Fi/LAN gereja, atau jalankan: .\setup-windows.ps1 -IpAddress 192.168.1.10"
}
Write-Step "IP LAN PC: $IpAddress"
Write-Host "Sebaiknya IP ini direservasi di router supaya sertifikat tidak perlu dibuat ulang."

Write-Step "Membuat CA lokal dan sertifikat HTTPS"
mkcert -install
if ($LASTEXITCODE -ne 0) {
    Write-Warning "mkcert -install gagal (biasanya karena bukan administrator). Sertifikat tetap dibuat, tapi browser di PC ini mungkin menampilkan peringatan."
}
New-Item -ItemType Directory -Force -Path "certs" | Out-Null
mkcert -cert-file certs/cert.pem -key-file certs/key.pem $IpAddress localhost 127.0.0.1
if ($LASTEXITCODE -ne 0) { throw "Pembuatan sertifikat gagal." }

$caroot = (mkcert -CAROOT).Trim()
Copy-Item (Join-Path $caroot "rootCA.pem") "certs/rootCA.pem" -Force
Write-Host "Sertifikat server : certs\cert.pem + certs\key.pem (untuk $IpAddress)"
Write-Host "CA untuk iPhone   : certs\rootCA.pem"
Write-Warning "Jangan pernah membagikan rootCA-key.pem dari $caroot ke siapa pun."

Write-Step "Membuka firewall Windows (port 8788 dan 8789, jaringan private)"
foreach ($port in 8788, 8789) {
    $ruleName = "MGOnAir PC Host $port"
    if (Get-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue) {
        Write-Host "Rule $ruleName sudah ada."
    } elseif ($isAdmin) {
        New-NetFirewallRule -DisplayName $ruleName -Direction Inbound -Action Allow `
            -Protocol TCP -LocalPort $port -Profile Private | Out-Null
        Write-Host "Rule $ruleName dibuat."
    } else {
        Write-Warning "Lewati firewall port $port (bukan administrator). Izinkan manual saat Windows bertanya, pilih jaringan Private."
    }
}

Write-Step "Selesai. Langkah berikutnya"
Write-Host "1. Pasang CA di tiap iPhone (sekali saja):"
Write-Host "   - Kirim file certs\rootCA.pem ke iPhone (AirDrop/email/chat), buka file-nya, install profilnya."
Write-Host "   - Aktifkan kepercayaan penuh: Pengaturan > Umum > Mengenai > Pengaturan Kepercayaan Sertifikat."
Write-Host "2. Jalankan server: double-click start-windows.bat"
Write-Host "3. Buka halaman operator di PC: http://${IpAddress}:8788/host"
Write-Host "   QR iPhone dan QR Android ada di halaman itu. Jangan bagikan QR/link ke luar tim."
Write-Host "4. Android bisa juga menemukan room-nya otomatis di aplikasi MGOnAir (Wi-Fi yang sama)."

if ($Start) {
    Write-Step "Menjalankan server"
    node server.js
}
