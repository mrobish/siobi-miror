# Veilmaster

Server mirror layar Windows buatan mrobis Studio untuk aplikasi tablet
siobi miror. Tahap pertama hanya mirror: mouse dan keyboard dari tablet
tidak diteruskan ke komputer.

## Jalan

Klik dua kali `Veilmaster.exe`, buat kata sandi 6-8 karakter, lalu sambungkan
siobi miror ke alamat IP komputer Windows port 5910 dengan kata sandi yang sama.

Veilmaster berjalan terlihat di jendela konsol. Tekan Ctrl+C untuk berhenti.
Gunakan hanya di jaringan lokal atau Tailscale. Jangan membuka port 5910 ke
internet publik.

## Batas tahap pertama

- Layar utama Windows saja.
- Mirror saja, belum kontrol.
- Kursor mouse komputer belum ikut tampil.
- Belum ada pemasang, layanan latar, ikon tray, dan aturan firewall otomatis.
- Gambar dikirim sebagai potongan layar yang berubah dan dipadatkan (ZRLE),
  ditujukan untuk browsing, membaca, dan scroll, bukan game.
- Ini mirror layar yang sama, belum monitor tambahan untuk memperluas desktop.
