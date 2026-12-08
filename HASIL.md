# HASIL — siobi miror

## Ringkasan Hasil

Proyek aplikasi Android VNC client **`siobi miror`** (`id.mrobis.siobi.miror`) telah selesai dibangun dari nol di `/home/ubuntu/siobi-miror` menggunakan **Kotlin + Jetpack Compose (Material 3)** dengan arsitektur Gradle dua modul:

- **`:rfb-core`** (pure Kotlin/JVM): implementasi protokol VNC RFB sendiri sesuai spesifikasi publik RFC 6143 — handshake RFB 3.3 / 3.7 / 3.8, autentikasi `None` dan `VNC Authentication` (pure-Kotlin FIPS 46-3 DES ECB dengan bit-reversed key), sesi shared, format piksel 32bpp (`RGB888_32BPP_LE`), pembaruan framebuffer incremental, encoding **Raw**, **CopyRect**, **ZRLE** (seluruh subencoding standar + stateful zlib stream), pseudo-encoding **DesktopSize**, pemetaan sentuh ke koordinat framebuffer (`CoordinateMapper`), serta tabel X11 keysym (`X11KeySyms`).
- **`:app`** (Android Jetpack Compose): antarmuka tenang berbahasa Indonesia yang adaptif untuk tablet landscape (dua panel) dan portrait (satu panel), manajemen daftar host tersimpan (tambah, ubah, hapus), penyimpanan kata sandi terenkripsi memakai **Android Keystore (`AES/GCM/NoPadding` 256-bit)** tanpa plaintext di disk maupun di log, layar mirror penuh dengan gestur sentuh lengkap (tap klik kiri, tahan klik kanan, seret 1 jari, pinch zoom + pan 2 jari, mode geser saat zoom), dukungan keyboard Android dan tombol khusus (`Esc`, `Tab`, `Ctrl`, `Alt`, panah, `Enter`, `Backspace`), status koneksi jelas beserta tombol Putus & Sambung Ulang, serta layar Panduan Server untuk Windows (`TightVNC`/`UltraVNC`), Linux Wayland/Hyprland (`wayvnc`), dan Linux X11 (`x11vnc`).

Tidak ada kode yang disalin dari bVNC, androidVNC, atau proyek GPL lain, dan tidak ada proyek lain di server Oracle yang diubah.

---

## Berkas yang Dibuat

### Konfigurasi Gradle & Dokumentasi
- `settings.gradle.kts`
- `build.gradle.kts`
- `gradle.properties`
- `.gitignore`
- `gradle/libs.versions.toml`
- `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/wrapper/gradle-wrapper.properties` (Gradle 8.9)
- `README.md`
- `HASIL.md`

### Modul `:rfb-core` (Protokol RFB & Pengujian)
- `rfb-core/build.gradle.kts`
- `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/RfbModels.kt`
- `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/VncDesAuth.kt`
- `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/RfbFramebuffer.kt`
- `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/RfbProtocolCodec.kt`
- `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/RfbClient.kt`
- `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/CoordinateMapper.kt`
- `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/X11KeySyms.kt`
- `rfb-core/src/test/kotlin/id/mrobis/siobi/miror/rfb/RfbHandshakeAndAuthTest.kt`
- `rfb-core/src/test/kotlin/id/mrobis/siobi/miror/rfb/RfbFramebufferAndEncodingTest.kt`
- `rfb-core/src/test/kotlin/id/mrobis/siobi/miror/rfb/CoordinateMapperTest.kt`
- `rfb-core/src/test/kotlin/id/mrobis/siobi/miror/rfb/FakeRfbServer.kt`
- `rfb-core/src/test/kotlin/id/mrobis/siobi/miror/rfb/RfbIntegrationTest.kt`

### Modul `:app` (Aplikasi Android Jetpack Compose)
- `app/build.gradle.kts`
- `app/proguard-rules.pro`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/res/values/strings.xml` (`siobi miror`)
- `app/src/main/res/values/themes.xml`
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`
- `app/src/main/res/drawable/ic_launcher_background.xml`
- `app/src/main/res/drawable/ic_launcher_foreground.xml`
- `app/src/main/java/id/mrobis/siobi/miror/MainActivity.kt`
- `app/src/main/java/id/mrobis/siobi/miror/data/HostProfile.kt`
- `app/src/main/java/id/mrobis/siobi/miror/data/KeystorePasswordVault.kt`
- `app/src/main/java/id/mrobis/siobi/miror/data/HostRepository.kt`
- `app/src/main/java/id/mrobis/siobi/miror/ui/MainViewModel.kt`
- `app/src/main/java/id/mrobis/siobi/miror/ui/theme/Theme.kt`
- `app/src/main/java/id/mrobis/siobi/miror/ui/screens/HostListScreen.kt`
- `app/src/main/java/id/mrobis/siobi/miror/ui/screens/HostEditorDialog.kt`
- `app/src/main/java/id/mrobis/siobi/miror/ui/screens/MirrorScreen.kt`
- `app/src/main/java/id/mrobis/siobi/miror/ui/screens/ServerGuideScreen.kt`
- `app/src/test/java/id/mrobis/siobi/miror/HostProfileTest.kt`

---

## Hasil Pengujian

### 1. Evaluasi Konfigurasi Gradle & Pembuatan Wrapper
- Konfigurasi proyek (`settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `:app`, `:rfb-core`) terverifikasi sukses saat membangun Gradle Wrapper 8.9 (`BUILD SUCCESSFUL`).

### 2. Unit Test & Uji Integrasi `:rfb-core` (Dijalankan Nyata)
Dijalankan dengan `./gradlew :rfb-core:test --rerun-tasks` memakai JDK 17 portable sementara di direktori scratch (yang sudah dibersihkan kembali setelah tes selesai):

- **Total: 19 tes dijalankan — 19 LULUS, 0 gagal, 0 dilewati (`BUILD SUCCESSFUL`)**:
  - `RfbHandshakeAndAuthTest` (**8/8 lulus**):
    - Parsing & negosiasi versi RFB `3.3`, `3.7`, `3.8`, serta penolakan format/versi tidak didukung.
    - Verifikasi pure-Kotlin DES terhadap test vector resmi FIPS 46-3 (`key=133457799BBCDFF1`, `plain=0123456789ABCDEF` -> `85E813540F0AB405`).
    - Cross-verification `VncDesAuth.encryptChallenge` terhadap `javax.crypto.Cipher("DES/ECB/NoPadding")` dengan kunci bit-reversed untuk berbagai panjang sandi + pemotongan 8 byte sesuai RFC 6143.
    - Handshake keamanan RFB 3.3 (`VNC_AUTH`) dan RFB 3.8 (`None` dan penolakan dengan reason string).
    - `RfbConfig.toString()` dipastikan tidak membocorkan kata sandi.
  - `RfbFramebufferAndEncodingTest` (**3/3 lulus**):
    - Encoding `Raw` 32bpp little-endian.
    - Encoding `CopyRect` termasuk area saling tumpang-tindih (overlap) ke kanan-bawah maupun kiri-atas.
    - Encoding `ZRLE` untuk semua subencoding (Raw tile, Solid tile, Packed Palette 1-bit, Plain RLE dengan run > 255, Palette RLE) pada rectangle multi-tile `70x70` serta kesinambungan stream zlib stateful antar frame.
  - `CoordinateMapperTest` (**4/4 lulus**):
    - Pemetaan sentuh portrait (letterbox atas-bawah), landscape (pillarbox kiri-kanan), pinch zoom 2x + pan + clamping pan berlebih, serta penanganan dimensi invalid.
  - `RfbIntegrationTest` melawan **`FakeRfbServer`** TCP loopback lokal (**4/4 lulus**):
    - Sesi penuh RFB 3.8 + VNC Authentication sukses + sesi shared + 32bpp + request non-incremental awal & incremental berikutnya + `Raw` + `CopyRect` + `ZRLE` + `PointerEvent` + `KeyEvent`.
    - Kata sandi salah menghasilkan `RfbConnectionState.Error` dengan pesan alasan dari server.
    - Sesi RFB 3.7 + keamanan `None` + `Raw` + `CopyRect`.
    - Sesi RFB 3.3 + `VNC Authentication` + perubahan resolusi dinamis `DesktopSize` (`32x32` -> `64x48`).

### 3. Audit Log Kata Sandi
- Pemeriksaan grep pada seluruh `app/src` dan `rfb-core/src` memastikan tidak ada pemanggilan `Log.*` maupun `println` yang mencatat kata sandi.

---

## Hal yang Belum Teruji (dan Status Build APK)

1. **Build APK Debug (`./gradlew :app:assembleDebug`) & Kompilasi Modul Android `:app`:**
   - Java/JDK sistem dan **Android SDK tidak tersedia di server Oracle** ini.
   - Oleh karena itu, build APK debug **tidak dijalankan di Oracle** dan tidak diklaim berhasil. **Build APK debug (serta `./gradlew :app:testDebugUnitTest`) dilakukan mandor di laptop `siobi-x13` yang memiliki Android SDK dan Java 17.**
2. **Pengujian Android Keystore & UI di Perangkat Tablet Fisik / Emulator:**
   - Enkripsi/dekripsi `KeystorePasswordVault` menggunakan `AndroidKeyStore` (AES-256-GCM) baru dapat diuji secara nyata pada perangkat Android / emulator (`minSdk 26+`).
   - Interaksi gestur sentuh langsung (tap, tahan klik kanan, seret, pinch zoom & geser) dan soft keyboard Android pada layar tablet landscape/portrait belum diuji di perangkat fisik.
3. **Uji Interoperabilitas Melawan Server VNC Produksi Nyata:**
   - Uji integrasi telah lulus melawan `FakeRfbServer` lokal (RFB 3.3/3.7/3.8), namun koneksi langsung ke **TightVNC/UltraVNC Server** di Windows, **wayvnc** di Hyprland/Wayland, dan **x11vnc** di Linux X11 melalui LAN/Tailscale perlu diverifikasi setelah APK dipasang di tablet Bos.

---

## Putaran Perbaikan v1.1.0 (`versionCode = 2`)

### Ringkasan Perubahan

1. **Perbaikan UI Daftar Host, Editor Host, dan Panduan (Portrait 360dp & Landscape Tablet):**
   - `HostCard` dirombak agar tidak pernah menjepit teks tombol di lebar sempit (~360dp): nama + `alamat:port` di kiri, ikon Ubah/Hapus terpisah di kanan header, baris metadata memakai `FlowRow` berisi chip platform dan label sandi pendek (`Sandi tersimpan` / `Tanpa sandi`), catatan opsional, serta tombol utama **Sambung** lebar penuh (`fillMaxWidth`) di bagian bawah kartu.
   - Menambahkan tombol **Pindai Jaringan** yang mudah ditemukan di atas daftar host maupun pada keadaan kosong (`EmptyHostsView`) yang kini tertata vertikal lebar penuh agar tidak saling jepit.
   - `HostEditorDialog` memakai `BoxWithConstraints` untuk menumpuk kolom `IP / Hostname` dan `Port` secara vertikal pada dialog sempit (`< 340dp`), menyingkat label kata sandi, dan mendukung pra-isi alamat & port dari hasil pindai jaringan.
   - `ServerGuideScreen` diperbaiki padding dan potongan kode memakai `horizontalScroll`, serta panduan diperbarui untuk 3 mode gestur, kursor, pindai jaringan, dan layar tetap menyala.
   - `ConnectionOverlay` di layar mirror juga menumpuk tombol aksi secara lebar penuh agar tidak terjepit di portrait.
2. **Layar Tidak Padam Selama Terhubung:**
   - Menambahkan `KeepScreenOnEffect` pada `MainActivity` yang memasang `WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON` **hanya** saat `screen == AppScreen.MIRROR` dan `connectionState is RfbConnectionState.Connected`, lalu langsung membersihkannya saat terputus, galat, atau keluar dari layar mirror (tanpa izin `WAKE_LOCK`).
3. **Pindai Jaringan Lokal (Wi-Fi):**
   - Menambahkan logika murni `VncNetworkScanner` di `:rfb-core`: validasi ketat alamat privat RFC1918 (menolak subnet publik, loopback, CGNAT, link-local), pembatasan otomatis prefix lebih lebar ke `/24` di sekitar IP tablet (maks. 254 alamat, mengecualikan IP perangkat sendiri), hanya port `5900`, batas konkurensi 32, timeout 400 ms, serta `parseRfbBanner` & `probeHost` yang hanya membaca banner RFB 12 byte lalu segera menutup socket tanpa mencoba login/autentikasi.
   - Menambahkan `LocalWifiNetworkInfo` di `:app` memakai `ConnectivityManager` (dan fallback `NetworkInterface`) hanya dengan izin `INTERNET`, `ACCESS_NETWORK_STATE`, dan `ACCESS_WIFI_STATE` (tanpa izin lokasi).
   - Menambahkan `NetworkScanDialog` lengkap dengan info subnet, progress bar kemajuan pindai, tombol **Batal**, daftar hasil real-time (IP + versi RFB) yang bila diketuk membuka editor host terisi alamat & port, serta pesan jelas saat tidak ada Wi-Fi lokal atau hasil kosong.
4. **Kursor Mouse Terlihat (Pseudo-encoding Cursor `-239` + Penanda Lokal):**
   - Menambahkan `RfbEncoding.CURSOR = -239` pada `SetEncodings` di `RfbClient`, `RfbCursorShape.decode(...)` sesuai RFC 6143 Section 7.8.1 (piksel + bitmask MSB-first per baris + hotspot + penanganan 0x0), serta parsing rect `-239` di `RfbProtocolCodec`.
   - Menambahkan `CoordinateMapper.framebufferToViewport(...)` dan overlay kursor pada `MirrorScreen` yang menggambar bentuk kursor dari server (mengikuti skala/pan dan posisi hotspot) atau penanda pointer lokal (panah putih bertepi hitam) bila server tidak mengirim bentuk kursor, dengan peredupan wajar saat idle pada mode Sentuh/Gulir.
5. **Tiga Mode Gestur, Scroll Wheel RFB, dan Bantuan Gestur:**
   - Menambahkan `ScrollWheelMapper` murni di `:rfb-core` (ambang bawaan 48 px, arah alami layar sentuh: jari ke atas = `SCROLL_DOWN` bit 4 / nilai 16, jari ke bawah = `SCROLL_UP` bit 3 / nilai 8) dan `RfbClient.sendScrollWheel(...)` (tekan lalu lepas per takik secara atomik) serta `RfbClient.sendPointerClick(...)`.
   - Menambahkan pemilih mode **Sentuh** (bawaan), **Mouse** (trackpad relatif + ketuk 1 jari klik kiri + ketuk 2 jari/tahan klik kanan + seret 2 jari vertikal scroll + cubit zoom), dan **Gulir** (seret 1 jari vertikal scroll + ketuk klik kiri + tahan klik kanan + cubit zoom) pada `MirrorTopBar`.
   - Menambahkan tombol bantuan **?** dengan `MirrorGestureHelpDialog` berbahasa Indonesia serta banner petunjuk singkat saat pertama kali masuk layar mirror (disimpan di `SharedPreferences`). Keyboard Android dan bilah tombol khusus (`Esc`, `Tab`, `Ctrl`, `Alt`, panah, `Enter`, `Backspace`) tetap utuh.
6. **Versi & Dokumentasi:**
   - Menaikkan `versionCode` menjadi `2` dan `versionName` menjadi `"1.1.0"` di `app/build.gradle.kts`, serta memperbarui `README.md` dan `HASIL.md`.

### Berkas yang Berubah / Ditambahkan (Putaran v1.1.0)

- **Modul `:rfb-core`:**
  - Diubah: `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/RfbModels.kt` (`RfbEncoding.CURSOR`, `RfbCursorShape`)
  - Diubah: `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/RfbProtocolCodec.kt` (parsing rect `Cursor -239`)
  - Diubah: `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/RfbClient.kt` (permintaan encoding `-239`, state/callback kursor, `sendPointerClick`, `sendScrollWheel`)
  - Diubah: `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/CoordinateMapper.kt` (`framebufferToViewport`)
  - Baru: `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/ScrollWheelMapper.kt`
  - Baru: `rfb-core/src/main/kotlin/id/mrobis/siobi/miror/rfb/VncNetworkScanner.kt`
  - Baru: `rfb-core/src/test/kotlin/id/mrobis/siobi/miror/rfb/RfbCursorEncodingTest.kt`
  - Baru: `rfb-core/src/test/kotlin/id/mrobis/siobi/miror/rfb/ScrollWheelMapperTest.kt`
  - Baru: `rfb-core/src/test/kotlin/id/mrobis/siobi/miror/rfb/VncNetworkScannerTest.kt`
  - Diubah: `rfb-core/src/test/kotlin/id/mrobis/siobi/miror/rfb/CoordinateMapperTest.kt`
  - Diubah: `rfb-core/src/test/kotlin/id/mrobis/siobi/miror/rfb/FakeRfbServer.kt`
  - Diubah: `rfb-core/src/test/kotlin/id/mrobis/siobi/miror/rfb/RfbIntegrationTest.kt`
- **Modul `:app`:**
  - Diubah: `app/build.gradle.kts` (`versionCode = 2`, `versionName = "1.1.0"`)
  - Diubah: `app/src/main/AndroidManifest.xml` (`ACCESS_WIFI_STATE`)
  - Baru: `app/src/main/java/id/mrobis/siobi/miror/network/LocalWifiNetworkInfo.kt`
  - Baru: `app/src/main/java/id/mrobis/siobi/miror/ui/screens/NetworkScanDialog.kt`
  - Diubah: `app/src/main/java/id/mrobis/siobi/miror/MainActivity.kt` (`KeepScreenOnEffect` + koneksi state baru)
  - Diubah: `app/src/main/java/id/mrobis/siobi/miror/ui/MainViewModel.kt` (pindai jaringan, kursor, pointer state, scroll wheel, intro mirror)
  - Diubah: `app/src/main/java/id/mrobis/siobi/miror/ui/screens/HostListScreen.kt`
  - Diubah: `app/src/main/java/id/mrobis/siobi/miror/ui/screens/HostEditorDialog.kt`
  - Diubah: `app/src/main/java/id/mrobis/siobi/miror/ui/screens/MirrorScreen.kt`
  - Diubah: `app/src/main/java/id/mrobis/siobi/miror/ui/screens/ServerGuideScreen.kt`
- **Dokumentasi:**
  - Diubah: `README.md`
  - Diubah: `HASIL.md`

### Hasil Tes Nyata (Putaran v1.1.0)

1. **Unit Test & Uji Integrasi `:rfb-core`:**
   Dijalankan nyata dengan `./gradlew :rfb-core:test --rerun-tasks --no-daemon --console=plain` memakai JDK 17 portable sementara (`OpenJDK 17.0.21.1+2` aarch64 di direktori scratch yang sudah dibersihkan setelah tes selesai):
   - **Total: 37 tes dijalankan — 37 LULUS, 0 gagal, 0 error, 0 dilewati (`BUILD SUCCESSFUL in 3m 7s`)**:
     - `CoordinateMapperTest`: **5/5 lulus** (termasuk `framebufferToViewportFollowsScaleAndPanForCursorOverlay`).
     - `RfbCursorEncodingTest`: **5/5 lulus** (parsing piksel + bitmask non-kelipatan-8 `5x3`, kursor multi-byte mask `10x2`, kursor kosong `0x0`, validasi bitmask terpotong, serta parsing rect `Cursor -239` lewat `RfbProtocolCodec.readNextServerMessage`).
     - `RfbFramebufferAndEncodingTest`: **3/3 lulus** (`Raw`, `CopyRect`, `ZRLE`).
     - `RfbHandshakeAndAuthTest`: **8/8 lulus** (RFB 3.3/3.7/3.8, FIPS DES, `VncDesAuth`, keamanan `None`/`VNC_AUTH`, audit `RfbConfig.toString()`).
     - `RfbIntegrationTest`: **5/5 lulus** (termasuk tes baru `clientRequestsCursorEncodingReceivesCursorShapeAndSendsScrollWheelEvents` melawan `FakeRfbServer` RFB 3.8 + VNC Auth untuk verifikasi `SetEncodings` berisi `-239`, penerimaan bentuk kursor, dan pengiriman `PointerEvent` wheel bit 3 = 8 dan bit 4 = 16 tekan-lepas per takik).
     - `ScrollWheelMapperTest`: **5/5 lulus** (arah alami layar sentuh naik/turun, akumulasi delta kecil, multi-takik & balik arah, validasi ambang <= 0).
     - `VncNetworkScannerTest`: **6/6 lulus** (daftar target `/24`, pembatasan prefix `/8`, `/16`, `/20` ke `/24`, prefix sempit `/26`, penolakan IP publik/loopback/CGNAT/link-local, parsing banner RFB sah & tidak sah, serta uji `probeHost` ke `FakeRfbServer` memastikan koneksi ditutup setelah banner tanpa percobaan login/autentikasi).
2. **Audit Keamanan Log & Izin:**
   - Pemeriksaan `grep` pada seluruh `app/src` dan `rfb-core/src` memastikan tidak ada pemanggilan `Log.*`, `println`, `System.out`, atau `System.err` (tidak ada kata sandi ditulis ke log di mana pun).
   - `AndroidManifest.xml` terverifikasi hanya meminta `INTERNET`, `ACCESS_NETWORK_STATE`, dan `ACCESS_WIFI_STATE` (tanpa `WAKE_LOCK` dan tanpa izin lokasi).

### Hal yang Belum Teruji (Putaran v1.1.0)

1. **Build APK Debug (`./gradlew :app:assembleDebug`) & Unit Test Modul Android (`:app:testDebugUnitTest`):**
   - Android SDK tidak tersedia di server ini sehingga kompilasi modul `:app` dan build APK debug **tidak dijalankan di server ini** dan tidak diklaim berhasil. Build APK debug dilakukan mandor di laptop yang memiliki Android SDK dan Java 17.
2. **Pengujian UI, Keep-Screen-On, Pindai Wi-Fi, Kursor & Gestur di Tablet Fisik:**
   - Tampilan portrait (~360dp) dan landscape tablet untuk daftar host, dialog editor, dialog pindai jaringan, dan layar mirror perlu diverifikasi langsung di tablet.
   - Perilaku `FLAG_KEEP_SCREEN_ON`, deteksi IPv4 Wi-Fi lewat `ConnectivityManager`, pemindaian jaringan Wi-Fi nyata terhadap `wayvnc` di laptop Linux Wayland/Hyprland (RFB 3.8 + VNC Auth), tampilan overlay kursor `-239` / penanda lokal, dan sensasi gestur 3 mode (`Sentuh`, `Mouse`, `Gulir`) + scroll wheel perlu diuji langsung setelah APK v1.1.0 dipasang di tablet.

TAHAP SELESAI


---

## Putaran 1.3.0 (8 Desember 2026)

agy berhenti kuota 429 sebelum selesai; logika cek pembaruan murni karyanya
(AppUpdateLogic, MinimalJsonParser, tes) dipakai, sisanya diselesaikan mandor:
fullscreen immersive, UI cek pembaruan + unduh/pasang FileProvider, verifikasi
digest SHA-256, build rilis minify/shrink/debuggable mati, signing config dari
keystore.properties lokal ter-gitignore, versionCode 4 versionName 1.3.0.
Build rilis bertanda tangan dan tes dijalankan di laptop siobi-x13.
