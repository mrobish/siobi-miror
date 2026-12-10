# Veil Defender

Server mirror layar Windows untuk aplikasi tablet **siobi miror**, buatan
mrobis Studio. Veil Defender adalah pengembangan **Veilmaster** yang
dijadikan Windows Service: berjalan di belakang layar sejak Windows hidup,
tanpa ikon tray dan tanpa jendela.

Protokolnya tetap RFB (subset VNC) seperti Veilmaster, jadi siobi miror
Android **tidak perlu diubah**. Mirror saja: mouse dan keyboard dari tablet
tidak diteruskan ke komputer. Cocok untuk membaca buku, latihan soal, dan
halaman internet di tablet; bukan untuk game.

## Cara kerja

- Service `VeilDefender` berjalan sebagai LocalSystem di Session 0.
  Session 0 tidak bisa menangkap desktop pengguna, jadi service hanya
  menjadi supervisor.
- Supervisor menjalankan `VeilDefender.exe --session-worker` secara
  tersembunyi di sesi konsol yang sedang login. Worker itulah yang
  menangkap layar utama (GDI BitBlt) dan melayani siobi miror di port 5910.
- Bila pengguna logoff atau sesi berganti, worker dihentikan dan
  dijalankan ulang di sesi aktif baru. Bila belum ada yang login, service
  menunggu dengan sabar.
- Kata sandi disimpan terenkripsi DPAPI machine-scope di
  `%ProgramData%\VeilDefender\config.dat`. Log ada di
  `%ProgramData%\VeilDefender\veildefender.log`.

## Build

Butuh Go 1.23 atau lebih baru. Tidak ada dependensi eksternal.

```powershell
cd veildefender
go test ./...
go build -o VeilDefender.exe .
```

Build dari Linux untuk Windows juga bisa:

```bash
GOOS=windows GOARCH=amd64 go build -o VeilDefender.exe .
```

## Pasang

1. Letakkan `VeilDefender.exe` satu folder dengan skrip di
   `windows-veildefender\`.
2. Klik dua kali `pasang-veil-defender.bat` (meminta hak administrator).
3. Buat kata sandi 6-8 karakter, lalu ulangi.
4. Skrip menyalin exe ke `%ProgramFiles%\VeilDefender\`, menyimpan kata
   sandi terenkripsi, membuat service `VeilDefender` yang menyala otomatis,
   membuka firewall TCP 5910 hanya untuk jaringan lokal dan Tailscale
   (profil Private), menjalankan service, dan menampilkan alamat IP
   komputer ini.

Memasang ulang aman: service lama dihentikan dan dihapus dulu.

## Pakai dari siobi miror

Di tablet, tambahkan host baru di siobi miror:

- **Alamat:** IP jaringan lokal atau IP Tailscale komputer Windows
  (ditampilkan pemasang di akhir).
- **Port:** `5910` (bukan 5900; itu port TightVNC).
- **Kata sandi:** yang dibuat saat pemasangan.

Aktifkan mode hanya-lihat di siobi miror bila mau, walaupun server ini
memang tidak meneruskan kontrol apa pun.

## Mode exe

```text
VeilDefender.exe                  Mode konsol untuk pengembangan.
VeilDefender.exe --console        Sama seperti tanpa argumen.
VeilDefender.exe --service        Jalan sebagai Windows Service (dipanggil SCM).
VeilDefender.exe --session-worker Worker tersembunyi (dipanggil service).
VeilDefender.exe --set-password   Baca kata sandi dari stdin, simpan terenkripsi DPAPI.
VeilDefender.exe --help           Bantuan.
VeilDefender.exe --addr 0.0.0.0:5910
                                  Alamat dengar lain (konsol/worker).
```

Untuk pengembangan, kata sandi bisa diberikan lewat variabel lingkungan
`VEIL_DEFENDER_PASSWORD` (atau nama lama `VEILMASTER_PASSWORD`), atau
diketik saat mode konsol mulai. Urutan pencarian kata sandi worker:
config DPAPI, lalu `VEIL_DEFENDER_PASSWORD`, lalu `VEILMASTER_PASSWORD`.

## Berhenti dan lepas

- Berhenti sementara: `Stop-Service VeilDefender` di PowerShell
  administrator, atau lewat aplikasi Services.
- Jalan lagi: `Start-Service VeilDefender`.
- Lepas sepenuhnya: jalankan `lepas-veil-defender.ps1` (meminta hak
  administrator dan konfirmasi). Service, aturan firewall, folder program,
  dan konfigurasi di ProgramData dihapus.

## Batasan dan keamanan

- **Layar utama saja**, mirror layar yang sama. Ini belum monitor tambahan
  untuk memperluas desktop (extend), dan kursor mouse komputer belum ikut
  tampil di tablet.
- Gunakan hanya di **jaringan lokal atau Tailscale**. Jangan membuka atau
  meneruskan (port-forward) port 5910 ke internet publik: protokol RFB
  tidak mengenkripsi lalu lintas layar.
- Autentikasi VNC klasik hanya memakai **8 karakter pertama** kata sandi
  (DES). Itulah sebabnya kata sandi dibatasi 6-8 karakter.
- DPAPI machine-scope melindungi kata sandi dari penyalinan ke komputer
  lain, tetapi proses lokal yang bisa membaca `config.dat` bisa membukanya.
  Pemasang membatasi ACL: SYSTEM/Administrator penuh, Users hanya baca
  (session worker berjalan sebagai pengguna yang login dan harus membacanya).
- Saat layar terkunci, UAC, atau desktop aman lain tampil, gambar bisa
  berhenti berubah atau kosong sampai desktop biasa kembali.
- Hanya sesi konsol fisik yang dilayani; sesi RDP tidak ditangani khusus.
- Gambar dikirim sebagai potongan layar yang berubah dan dipadatkan
  (ZRLE), ditujukan untuk browsing, membaca, dan scroll, bukan game.
