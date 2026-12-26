# MGOnAir PC Host + Web Guest

Server room MGOnAir di PC lokal, supaya:

- **Android** (aplikasi MGOnAir) join sebagai guest lewat Wi-Fi LAN — ditemukan
  otomatis lewat mDNS, atau manual IP/port/token.
- **iPhone/iPad** join sebagai *web guest* lewat Safari, tanpa install aplikasi.
  Audio tetap WebRTC peer-to-peer antar peserta; PC hanya mengoordinasikan room
  (signaling), tidak meneruskan atau merekam audio.

Protokolnya sama persis dengan host Android (`docs/NETWORK_PROTOCOL.md`), jadi
aplikasi Android tidak perlu diubah. PC tidak masuk daftar peserta; kalau PC
mati, peserta Android tetap bisa menjalankan host election seperti biasa.

## Menjalankan di PC Windows

Cara tercepat: klik kanan **`setup-windows.bat` → Run as administrator**.
Script itu memasang Node.js dan mkcert bila belum ada, menjalankan
`npm install`, membuat sertifikat HTTPS untuk IP LAN PC, menyalin
`rootCA.pem` ke `certs\` untuk dipasang di iPhone, dan membuka firewall
port 8788/8789. Ulangi script ini kalau IP LAN PC berubah. Setelah itu
double-click `start-windows.bat` untuk menjalankan server.

Manual, kalau mau langkah demi langkah:

1. Install [Node.js](https://nodejs.org) (versi 18+).
2. Siapkan sertifikat HTTPS (wajib supaya mikrofon Safari jalan, lihat di bawah).
3. Double-click `start-windows.bat`, atau dari terminal:

   ```powershell
   cd server
   npm install
   node server.js
   ```

4. Buka halaman operator yang tercetak di terminal, misalnya
   `http://192.168.1.10:8788/host`. Di sana ada dua QR:
   - QR **iPhone/iPad** → link web guest HTTPS berisi token room.
   - QR **Android** → link undangan `localintercom://join?...`.

   Token room dibuat baru setiap server start. Halaman operator dan QR jangan
   dibagikan ke luar tim.

## Sertifikat HTTPS untuk iPhone

Safari hanya mengizinkan mikrofon di halaman HTTPS dengan sertifikat tepercaya.
Cara yang sama seperti Local Production Bridge, memakai mkcert:

1. Di PC, install mkcert lalu buat CA lokal dan sertifikat untuk IP PC:

   ```powershell
   mkcert -install
   mkdir certs
   mkcert -cert-file certs/cert.pem -key-file certs/key.pem 192.168.1.10 localhost
   ```

   Ganti `192.168.1.10` dengan IP LAN PC (sebaiknya IP PC direservasi di router
   supaya tidak berubah). File `certs/` tidak masuk Git.

2. Di tiap iPhone, install `rootCA.pem` dari folder CAROOT mkcert
   (`mkcert -CAROOT`), lalu aktifkan kepercayaan penuh di
   **Pengaturan → Umum → Mengenai → Pengaturan Kepercayaan Sertifikat**.
   Ini sekali saja per iPhone, selama CA yang sama dipakai.

3. Anggota iOS scan QR dari halaman operator, isi nama, Join, izinkan mikrofon.
   Halaman harus tetap terbuka dan layar menyala selama bertugas (Safari tidak
   bisa jalan di background seperti aplikasi Android). Tombol **TAHAN** untuk
   bicara, atau **Kunci mic** untuk mic selalu nyala.

Tanpa sertifikat, server tetap jalan untuk Android, tapi web guest iOS tidak
bisa memakai mikrofon.

## Konfigurasi (environment variable)

| Variable | Default | Keterangan |
| --- | --- | --- |
| `PORT` | `8788` | HTTP + WebSocket untuk Android dan halaman operator |
| `HTTPS_PORT` | `8789` | HTTPS + WSS untuk web guest |
| `ROOM_NAME` | `MGOnAir` | Nama room |
| `HOST_NAME` | `PC Host` | Nama host yang tampil di aplikasi |
| `SESSION_TOKEN` | acak | Token room; kosongkan supaya acak tiap start |
| `CERT_FILE` / `KEY_FILE` | `certs/cert.pem` / `certs/key.pem` | Sertifikat HTTPS |

Firewall Windows biasanya minta izin saat pertama jalan; izinkan untuk jaringan
private. Router harus mengizinkan trafik antar-client (matikan AP/client
isolation), sama seperti host Android.

## Test

```bash
npm test
```

Menjalankan simulasi guest Android + web guest: join, token salah ditolak,
relay signaling, ganti channel, heartbeat, dan leave.
