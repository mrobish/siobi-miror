# Perbarui Veil Defender ke rilis terbaru dari repo mrobish/siobi-miror.
# Jalankan lewat satu baris salin-tempel di PowerShell (administrator):
#   irm raw.githubusercontent.com/mrobish/siobi-miror/main/install.ps1 | iex
$ErrorActionPreference = 'Stop'

function Tulis-Judul($teks) {
    Write-Host ''
    Write-Host '============================================================' -ForegroundColor DarkCyan
    Write-Host "  $teks" -ForegroundColor Cyan
    Write-Host '============================================================' -ForegroundColor DarkCyan
}
function Tulis-Langkah($nomor, $teks) { Write-Host "[$nomor] $teks" -ForegroundColor Yellow }
function Tulis-Beres($teks) { Write-Host "    OK  $teks" -ForegroundColor Green }

Tulis-Judul 'Veil Defender - Pembaruan Otomatis'

# --- Periksa administrator ---
$identitas = [Security.Principal.WindowsIdentity]::GetCurrent()
$principal = New-Object Security.Principal.WindowsPrincipal($identitas)
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    Write-Host 'Skrip ini harus dijalankan sebagai administrator.' -ForegroundColor Red
    Write-Host 'Tutup jendela ini, klik kanan PowerShell, pilih "Run as administrator", lalu tempel lagi perintahnya.'
    return
}
Tulis-Beres 'Berjalan sebagai administrator.'

# --- Unduh rilis terbaru (repo publik, tanpa login) ---
Tulis-Langkah '1/3' 'Mengunduh Veil Defender versi terbaru...'
$folder = Join-Path $env:TEMP 'VeilDefender-perbarui'
if (Test-Path $folder) { Remove-Item $folder -Recurse -Force }
New-Item -ItemType Directory -Path $folder | Out-Null
try {
    $rilis = Invoke-RestMethod 'https://api.github.com/repos/mrobish/siobi-miror/releases?per_page=30'
    $terbaru = $rilis | Where-Object { $_.tag_name -like 'veil-defender-*' } | Select-Object -First 1
    if (-not $terbaru) { throw 'Rilis Veil Defender tidak ditemukan.' }
    Write-Host "    Versi terbaru: $($terbaru.tag_name)"
    $aset = $terbaru.assets | Where-Object { $_.name -eq 'VeilDefender-Windows.zip' } | Select-Object -First 1
    Invoke-WebRequest $aset.browser_download_url -OutFile (Join-Path $folder 'VeilDefender-Windows.zip')
} catch {
    Write-Host "Unduhan gagal: $($_.Exception.Message)" -ForegroundColor Red
    return
}
Tulis-Beres 'Unduhan selesai.'

# --- Ekstrak ---
Tulis-Langkah '2/3' 'Mengekstrak paket...'
Expand-Archive -Path (Join-Path $folder 'VeilDefender-Windows.zip') -DestinationPath $folder -Force
$pemasang = Join-Path $folder 'VeilDefender\pasang-veil-defender.ps1'
# Selalu pakai pemasang terbaru dari repo, agar perbaikan skrip
# langsung berlaku tanpa menunggu rilis paket baru.
try {
    Invoke-WebRequest 'https://raw.githubusercontent.com/mrobish/siobi-miror/main/windows/pasang-veil-defender.ps1' -OutFile $pemasang
} catch {
    Write-Host '    Pemasang terbaru tidak terunduh, memakai bawaan paket.' -ForegroundColor Yellow
}
if (-not (Test-Path $pemasang)) {
    Write-Host 'Pemasang tidak ditemukan di dalam paket.' -ForegroundColor Red
    return
}
Tulis-Beres 'Paket siap.'

# --- Pasang (kata sandi dibuat Bos sendiri di langkah ini) ---
Tulis-Langkah '3/3' 'Memasang Veil Defender. Bos akan diminta membuat kata sandi pengaman sendiri (6-8 karakter).'
& powershell -NoProfile -ExecutionPolicy Bypass -File $pemasang

Tulis-Judul 'Selesai. Veil Defender sudah versi terbaru.'
Write-Host 'Sambungkan siobi miror ke IP laptop ini, port 5910, pakai kata sandi yang barusan Bos buat.'
