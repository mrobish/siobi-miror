# siobi miror

Aplikasi Android VNC client pribadi milik Bos untuk menampilkan dan mengendalikan layar laptop **Windows** maupun **Linux** dari tablet Android melalui jaringan lokal (**LAN / Wi-Fi**) atau **Tailscale**.

- **Nama aplikasi:** `siobi miror`
- **Versi:** `1.9.3` (`versionCode = 19`)
- **Package / Application ID:** `id.mrobis.siobi.miror`
- **Teknologi:** Kotlin + Jetpack Compose (Material 3), Gradle multi-modul (`:rfb-core` + `:app`)
- **Target Android:** `minSdk 26` (Android 8.0+), `compileSdk 34`, `targetSdk 34`, JDK 17

---

## Fitur Utama (v1.3.0)

1. **Daftar Host Tersimpan & Tata Letak Rapi (Portrait 360dp & Landscape Tablet)**:
   - Tambah, ubah, dan hapus host (nama, IP/hostname, port bawaan `5900`, platform Windows / Linux Wayland / Linux X11 / Lainnya, dan catatan).
   - Kartu host menampilkan label sandi ringkas (`Sandi tersimpan` / `Tanpa sandi`), ikon ubah/hapus terpisah di bagian atas kartu, dan tombol **Sambung** lebar penuh di bagian bawah agar tidak pernah terjepit pada layar portrait sempit.
   - Keadaan kosong yang jelas dengan akses langsung ke **Pindai Jaringan**, **Tambah Host**, dan **Panduan Server**.
2. **Pindai Jaringan Lokal (Wi-Fi)**:
   - Tombol **Pindai Jaringan** membaca alamat IPv4 lokal Wi-Fi tablet lalu memindai subnet lokalnya (maksimal `/24`, maksimal 254 alamat; prefix yang lebih lebar dibatasi otomatis ke `/24` di sekitar alamat tablet).
   - Hanya memindai alamat privat **RFC1918** (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`) pada port **`5900`**, dengan batas konkurensi 32 dan timeout 400 ms serta tombol **Batal**.
   - Validasi perangkat VNC hanya dengan membaca banner RFB sah (mis. `RFB 003.008\n`) lalu segera menutup koneksi — **tidak pernah** mencoba login atau menebak kata sandi.
   - Mengetuk hasil pindai langsung membuka editor host dengan alamat IP dan port yang sudah terisi.
   - Hanya memakai izin `INTERNET`, `ACCESS_NETWORK_STATE`, dan `ACCESS_WIFI_STATE` (tanpa izin lokasi).
3. **Penyimpanan Kata Sandi Terenkripsi**:
   - Kata sandi VNC disimpan memakai **Android Keystore (`AES/GCM/NoPadding` 256-bit)**. Kata sandi tidak pernah ditulis sebagai teks biasa ke disk maupun ke log.
4. **Klien VNC RFB Sungguhan (`:rfb-core`)**:
   - Ditulis sendiri mengacu pada spesifikasi publik RFC 6143 — handshake protokol RFB **3.3 / 3.7 / 3.8**, keamanan **None (1)** dan **VNC Authentication (2)** (DES bit-reversed key), sesi **shared**, format piksel **32bpp**, dan pembaruan framebuffer **incremental**.
   - Encoding teruji: **Raw (0)**, **CopyRect (1)**, **ZRLE (16)** (Raw, Solid, Packed Palette, Plain RLE, Palette RLE, stateful zlib stream), pseudo-encoding **DesktopSize (-223)**, dan pseudo-encoding **Cursor (-239)**.
5. **Kursor Mouse Terlihat**:
   - Meminta pseudo-encoding **Cursor (-239)** dan mem-parse piksel + bitmask + hotspot kursor sesuai RFC 6143 untuk digambar sebagai overlay mengikuti skala dan pan layar.
   - Bila server tidak mengirim bentuk kursor, aplikasi menampilkan penanda pointer lokal yang jelas (panah putih bertepi hitam) di posisi pointer terakhir yang dikirim ke server, dan meredup wajar saat diam pada mode Sentuh/Gulir.
6. **Multi-Touch 2 Jari (Semua Mode), Tiga Mode Gestur, Scroll Vertikal/Horizontal & Bantuan**:
   - **Multi-touch 2 jari seragam di semua mode (`Sentuh`, `Mouse`, `Gulir`):**
     - **Cubit 2 jari** (jarak antar jari berubah): zoom tampilan (`1x–5x`) berfokus di titik jari dan geser tampilan saat zoom — skala dipertahankan saat cubit berulang maupun saat ganti mode.
     - **Ketuk 2 jari cepat:** klik kanan (di titik tengah kedua jari pada mode Sentuh/Gulir, atau di posisi kursor pada mode Mouse).
     - **Geser 2 jari sejajar:** scroll vertikal (atas/bawah, bit 3 = `8` / bit 4 = `16`) dan scroll horizontal (kiri/kanan, bit 5 = `32` / bit 6 = `64`), ditekan lalu dilepas per takik dengan ambang 48 px.
     - Saat tampilan sedang zoom (`> 100%`), tombol **Geser** di bilah atas juga tersedia untuk menggeser area tampilan dengan 1 atau 2 jari.
     - Tidak ada gestur 3 jari; jari tambahan tidak memicu klik kiri, drag, atau scroll tak sengaja, dan sistem menunggu semua jari terangkat sebelum menerima gestur baru.
   - **Tiga mode input 1 jari:**
     - **Mode Sentuh (bawaan):** ketuk = klik kiri di titik sentuh; tahan (±450 ms) = klik kanan; seret 1 jari = drag klik kiri.
     - **Mode Mouse (trackpad):** seret 1 jari = gerakkan kursor relatif; ketuk 1 jari = klik kiri di posisi kursor; tahan 1 jari atau ketuk 2 jari = klik kanan di posisi kursor.
     - **Mode Gulir:** seret 1 jari vertikal = scroll wheel di titik sentuh dengan arah alami layar sentuh (jari ke atas = konten naik / scroll ke bawah); ketuk = klik kiri; tahan = klik kanan.
   - Tombol **?** di layar mirror membuka ringkasan gestur dan catatan batas protokol VNC berbahasa Indonesia; petunjuk cepat juga tampil saat pertama masuk layar mirror.
   - Tetap mendukung **keyboard Android** dan bilah tombol khusus (`Esc`, `Tab`, `Ctrl`, `Alt`, panah, `Enter`, `Backspace`).
7. **Ikon Aplikasi Modern (Adaptive Icon + Monochrome Android 13+)**:
   - Ikon vektor modern dengan konsep dua layar mirror bertumpuk (laptop dan tablet) dan penanda kursor dalam zona aman adaptive icon, palet teal gelap tenang selaras aplikasi, serta ikon monokrom untuk ikon bertema Android 13+.
8. **Layar Tetap Menyala Selama Terhubung**:
   - Selama layar mirror tampil dan status `Terhubung`, jendela aktivitas memakai `FLAG_KEEP_SCREEN_ON` (tanpa izin `WAKE_LOCK`) agar tablet tidak padam/terkunci otomatis. Begitu koneksi terputus atau keluar dari layar mirror, perilaku layar kembali normal.
9. **Status Koneksi Jelas & Panduan Server**:
   - Menampilkan status `Menghubungkan`, `Terhubung` (resolusi & versi RFB), `Terputus`, atau `Galat`, lengkap dengan tombol **Putus** dan **Sambung Ulang**, serta layar **Panduan Server** untuk Windows, Linux Wayland/Hyprland (`wayvnc`), dan Linux X11 (`x11vnc`).

---

## Cara Build & Menjalankan Tes

Prasyarat pada mesin build (misalnya laptop `siobi-x13`):
- **Java 17** (`JAVA_HOME` mengarah ke JDK 17)
- **Android SDK** dengan platform `android-34` dan Build-Tools terkait (`ANDROID_HOME` atau `local.properties`)

### 1. Menjalankan Unit Test & Uji Integrasi Protokol RFB

```bash
cd /path/ke/siobi-miror
./gradlew :rfb-core:test
```

Untuk menjalankan seluruh unit test termasuk modul Android `:app`:

```bash
./gradlew testDebugUnitTest
```

### 2. Membangun APK Debug

```bash
./gradlew :app:assembleDebug
```

Hasil APK debug berada di:

```text
app/build/outputs/apk/debug/app-debug.apk
```

---

## Cara Memasang APK ke Tablet Android

### Opsi A — Memakai ADB (USB / Wireless Debugging)

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Opsi B — Pasang Langsung di Tablet

1. Salin berkas `app-debug.apk` ke tablet (via kabel USB atau transfer LAN/Tailscale).
2. Buka berkas APK di pengelola berkas tablet.
3. Izinkan pemasangan dari sumber tersebut bila diminta, lalu pilih **Pasang**.

---

## Cara Menyiapkan Server VNC

> **Peringatan Keamanan:** Gunakan VNC **hanya melalui LAN lokal atau jaringan privat Tailscale**. **Jangan pernah membuka atau meneruskan (port-forward) port VNC 5900 ke internet publik**, karena protokol VNC standar tidak mengenkripsi seluruh lalu lintas layar.

### Windows (TightVNC Server atau UltraVNC Server)

1. Pasang **TightVNC Server** atau **UltraVNC Server**.
2. Tetapkan kata sandi VNC (Primary Password, maksimal 8 karakter dipakai oleh VNC Authentication standar).
3. Pastikan port bawaan **5900** aktif dan opsi sesi *shared* diizinkan.
4. Pada Windows Firewall, izinkan port TCP `5900` **hanya** untuk jaringan **Private** atau antarmuka **Tailscale**.
5. Gunakan fitur **Pindai Jaringan** pada Wi-Fi yang sama, atau masukkan IP LAN (`ipconfig`) / IP Tailscale (`100.x.y.z`) secara manual di `siobi miror`.

### Linux Wayland / Hyprland (`wayvnc`)

1. Pasang `wayvnc`.
2. Buat konfigurasi di `~/.config/wayvnc/config`:

```ini
enable_auth=true
username=bos
password=sandianda
```

3. Jalankan `wayvnc` dengan mengikat ke IP LAN Wi-Fi atau Tailscale Anda:

```bash
wayvnc 192.168.1.20 5900
```

### Linux X11 (`x11vnc`)

1. Pasang `x11vnc` lalu buat kata sandi VNC sekali saja:

```bash
x11vnc -storepasswd
```

2. Jalankan `x11vnc` hanya pada antarmuka Tailscale atau LAN:

```bash
x11vnc -display :0 -usepw -forever -shared -rfbport 5900 -listen 100.x.y.z
```

---

## Batas Versi Saat Ini (v1.3.0)

- **Batas multi-touch pada protokol VNC/RFB:** protokol VNC/RFB standar hanya membawa **satu pointer mouse**, sehingga multi-touch asli ke dalam laptop (misalnya cubit zoom di dalam aplikasi PC/browser, atau gestur 3–4 jari Windows/Hyprland) **tidak dapat** diteruskan lewat VNC. Multi-touch 2 jari di `siobi miror` bekerja di sisi tablet untuk mengendalikan tampilan layar (cubit zoom & geser tampilan) serta tombol/roda mouse (ketuk 2 jari klik kanan, geser 2 jari scroll vertikal & horizontal). Gestur 3 jari belum/tidak dipakai.

- **Pindai jaringan lokal:** hanya memindai subnet Wi-Fi privat RFC1918 maksimal `/24` pada port `5900`. Tidak memindai rentang Tailscale (`100.64.0.0/10`), subnet publik, atau port selain `5900`; bila router Wi-Fi mengaktifkan isolasi klien (*AP Isolation*) atau firewall laptop memblokir port 5900, perangkat tidak akan terdeteksi.
- **Kursor mouse:** mendukung pseudo-encoding RFB `Cursor (-239)` dengan fallback penanda lokal pada posisi pointer terakhir yang dikirim klien. Jika mouse fisik laptop digerakkan langsung dari laptop, posisi kursor overlay di tablet baru tersinkron lagi ketika klien mengirim event pointer (karena protokol RFB standar tidak selalu mengirim posisi pointer server-ke-klien).
- **Keamanan transport:** mendukung keamanan RFB standar `None (1)` dan `VNC Authentication (2)`. Enkripsi tingkat transport seperti VeNCrypt/TLS atau SSH tunnel bawaan belum disertakan; enkripsi jaringan diandalkan melalui **Tailscale** atau **LAN privat**.
- **Encoding:** mendukung `Raw`, `CopyRect`, `ZRLE`, `DesktopSize`, dan `Cursor (-239)`. Encoding `Tight` / `TightJPEG` dan `Hextile` belum disertakan.
- **Audio & Clipboard dua arah:** belum ada penerusan audio; pesan `ServerCutText` dari server dibaca aman namun sinkronisasi clipboard dua arah otomatis belum diaktifkan di UI.
- **Kata sandi VNC Authentication:** sesuai spesifikasi RFC 6143 Section 7.2.2, autentikasi VNC klasik hanya memakai 8 byte pertama kata sandi.


## Pembaruan v1.3.0

- Mode fullscreen immersive di layar mirror (tombol Penuh, keluar lewat tombol melayang).
- Cek pembaruan dari repo rilis publik mrobis Studio, otomatis paling sering sekali sehari
  plus tombol manual, dengan verifikasi sidik jari SHA-256 berkas unduhan.
- Build rilis bertanda tangan kunci mrobis Studio, kode diacak R8, mode debug mati.
- Pengguna 1.2.0 harus menghapus aplikasi lama sekali sebelum memasang 1.3.0 karena
  tanda tangan berubah.

Hak Cipta © 2026 mrobis Studio (Muhamad Robi Shaeri). Lihat LICENSE.


## Pembaruan v1.3.1

- Scroll dua jari tidak lagi salah baca jadi zoom/geser tampilan: ambang cubit
  diperbesar, geseran sejajar diprioritaskan sebagai scroll, dan di mode Gulir
  dua jari selalu scroll.


## Pembaruan v1.4.0

- Polish desain: palet warna lebih segar, sudut membulat besar, bayangan lembut,
  logo mark di header, kartu host dengan avatar inisial, banner pindai gradien,
  bilah kontrol mirror melayang membulat.


## Pembaruan v1.5.0

- Status host online (titik hijau/merah di kartu host).
- Wake-on-LAN dari kartu host (alamat MAC diisi di editor host).
- Clipboard dua arah antara tablet dan laptop.
- Mode hanya lihat, tombol pintasan Ctrl+Alt+Del / Alt+Tab / Super, tangkap layar.
- Sambung ulang otomatis sampai 5 kali saat koneksi terputus.
- Kunci aplikasi PIN dan sidik jari/wajah.


## Pembaruan v1.5.1

- Perbaikan force close saat membuka aplikasi: tema AppCompat untuk kunci biometrik.


## Pembaruan v1.5.2

- Perbaikan force close sebenarnya: urutan inisialisasi ViewModel (sambung ulang
  otomatis membaca state koneksi sebelum terisi). Terverifikasi di emulator.


## Pembaruan v1.6.0

- Widget sambung cepat di layar utama.
- Kualitas gambar Jernih/Seimbang/Hemat data.
- Statistik frame per detik di bilah mirror.
- Rekam sesi menjadi video MP4 di Movies/siobi miror.
- Sematan host favorit, ekspor/impor daftar host tanpa kata sandi.
- Tombol Bangunkan lalu Sambung otomatis.


## Pembaruan v1.6.1

- Bilah atas mirror diringkas: mode, Penuh, Keyboard, Lainnya, Putus.
  Aksi lain pindah ke menu bawah berbentuk petak, tanpa geser horizontal.


## Pembaruan v1.7.0

- Menu melayang transparan ala AssistiveTouch di layar mirror: seret untuk
  pindah dan menempel ke tepi, ketuk untuk membuka petak aksi.


## Pembaruan v1.7.1

- Perbaikan tombol menu melayang tidak bisa diketuk.


## Pembaruan v1.7.2

- Perbaikan hasil rekaman bergaris ungu (penulisan YUV mengikuti stride encoder).
- Clipboard dari laptop diterima diam-diam tanpa notifikasi.


## Pembaruan v1.8.0

- Putus sambungan wajib konfirmasi dulu agar tidak terklik tanpa sengaja.
- Durasi koneksi tampil di bilah atas layar mirror.
- Terakhir login tampil di kartu host.


## Pembaruan v1.9.0

- Mode Sentuh seperti HP: ketuk 1 jari klik, geser 1 jari scroll,
  tahan lalu geser untuk memblok teks. Klik kanan ketuk 2 jari.

## Pembaruan v1.9.1

- Tombol keluar layar penuh pindah ke pojok kiri atas, lebih kecil dan lebih transparan, tidak lagi menutupi tombol X tutup jendela di kanan atas.
- Posisi awal menu melayang turun ke tengah kanan layar.

## Pembaruan v1.9.2

- Tombol Esc, Tab, Ctrl, Alt, Enter, Hapus, dan panah masuk ke drawer menu melayang; panel tetap terbuka saat tombol khusus ditekan.
- Bilah tombol khusus kini tampil juga di mode layar penuh.
- Keyboard tetap satu ketuk dari drawer melayang yang bisa diseret dan transparan.

## Pembaruan v1.9.3

- Bilah tombol khusus tidak lagi tampil sendiri menutupi taskbar; bawaan sembunyi, dibuka lewat tombol Tombol di drawer melayang, tampil melayang di atas taskbar dan transparan.
