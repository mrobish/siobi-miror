# Perbarui Veil Defender ke rilis terbaru dari repo mrobish/siobi-miror.
# Jalankan lewat satu baris salin-tempel di PowerShell (administrator):
#   gh api repos/mrobish/siobi-miror/contents/windows/perbarui-veil-defender.ps1 -H "Accept: application/vnd.github.raw" | Out-String | Invoke-Expression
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

# --- Periksa GitHub CLI ---
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) {
    Write-Host 'GitHub CLI (gh) belum terpasang. Pasang dulu dengan perintah ini, lalu ulangi:' -ForegroundColor Red
    Write-Host '    winget install GitHub.cli'
    Write-Host '    gh auth login'
    return
}
Tulis-Beres 'GitHub CLI ditemukan.'

# --- Unduh rilis terbaru ---
Tulis-Langkah '1/3' 'Mengunduh Veil Defender versi terbaru...'
$folder = Join-Path $env:TEMP 'VeilDefender-perbarui'
if (Test-Path $folder) { Remove-Item $folder -Recurse -Force }
New-Item -ItemType Directory -Path $folder | Out-Null
$tag = gh release list --repo mrobish/siobi-miror --limit 30 --json tagName --jq '[.[] | select(.tagName | startswith("veil-defender-"))][0].tagName'
if (-not $tag) {
    Write-Host 'Rilis Veil Defender tidak ditemukan.' -ForegroundColor Red
    return
}
Write-Host "    Versi terbaru: $tag"
gh release download $tag --repo mrobish/siobi-miror --pattern 'VeilDefender-Windows.zip' --dir $folder --clobber
if ($LASTEXITCODE -ne 0) {
    Write-Host 'Unduhan gagal. Pastikan sudah masuk GitHub: jalankan "gh auth login" lalu ulangi.' -ForegroundColor Red
    return
}
Tulis-Beres 'Unduhan selesai.'

# --- Ekstrak ---
Tulis-Langkah '2/3' 'Mengekstrak paket...'
Expand-Archive -Path (Join-Path $folder 'VeilDefender-Windows.zip') -DestinationPath $folder -Force
$pemasang = Join-Path $folder 'VeilDefender\pasang-veil-defender.ps1'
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
