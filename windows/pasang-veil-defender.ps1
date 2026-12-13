# pasang-veil-defender.ps1
# Memasang Veil Defender sebagai Windows Service (tanpa tray) untuk siobi miror.
# VeilDefender.exe harus berada di folder yang sama dengan skrip ini.
# Jalankan lewat pasang-veil-defender.bat atau klik kanan > Run with PowerShell.
# Hak Cipta (c) 2026 mrobis Studio.

$ErrorActionPreference = 'Stop'
$Host.UI.RawUI.WindowTitle = 'Veil Defender - mrobis Studio'

$ServiceName = 'VeilDefender'
$DisplayName = 'Veil Defender'
$Port = 5910
$FirewallRule = 'Veil Defender'
$ScriptDir = Split-Path -Parent $PSCommandPath
$SourceExe = Join-Path $ScriptDir 'VeilDefender.exe'
$InstallDir = Join-Path $env:ProgramFiles 'VeilDefender'
$InstalledExe = Join-Path $InstallDir 'VeilDefender.exe'
$DataDir = Join-Path $env:ProgramData 'VeilDefender'
$ConfigFile = Join-Path $DataDir 'config.dat'
$LogFile = Join-Path $DataDir 'veildefender.log'

function Write-Bilah([int]$Selesai, [int]$Total) {
    $lebar = 40
    $isi = [int]($lebar * $Selesai / $Total)
    $bilah = ('█' * $isi) + ('░' * ($lebar - $isi))
    Write-Host "  [$bilah] $Selesai/$Total" -ForegroundColor DarkCyan
}
function Write-Step([string]$Number, [string]$Text) {
    Write-Host ''
    $bagian = $Number -split '/'
    Write-Bilah ([int]$bagian[0]) ([int]$bagian[1])
    Write-Host "  ◆ Langkah $Number  " -ForegroundColor Cyan -NoNewline
    Write-Host $Text -ForegroundColor White
}
function Write-Ok([string]$Text) {
    Write-Host '    ✓ ' -ForegroundColor Green -NoNewline
    Write-Host $Text -ForegroundColor Gray
}
function Write-Warn([string]$Text) {
    Write-Host '    ⚠ ' -ForegroundColor Yellow -NoNewline
    Write-Host $Text -ForegroundColor Yellow
}
function Write-Kotak([string[]]$Baris, [string]$Warna = 'Cyan') {
    $lebar = 58
    Write-Host ("  ╔" + ('═' * $lebar) + '╗') -ForegroundColor $Warna
    foreach ($b in $Baris) {
        Write-Host ("  ║ " + $b.PadRight($lebar - 1) + '║') -ForegroundColor $Warna
    }
    Write-Host ("  ╚" + ('═' * $lebar) + '╝') -ForegroundColor $Warna
}
function Ukur-Kekuatan([string]$Sandi) {
    $skor = 0
    if ($Sandi.Length -ge 6) { $skor++ }
    if ($Sandi.Length -ge 8) { $skor++ }
    if ($Sandi -cmatch '[a-z]' -and $Sandi -cmatch '[A-Z]') { $skor++ }
    if ($Sandi -match '[0-9]') { $skor++ }
    if ($Sandi -match '[^A-Za-z0-9]') { $skor++ }
    return $skor
}

# --- Minta hak administrator bila belum ---
$identity = [Security.Principal.WindowsIdentity]::GetCurrent()
$principal = New-Object Security.Principal.WindowsPrincipal($identity)
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    Write-Host 'Meminta hak administrator...'
    Start-Process powershell.exe -Verb RunAs -ArgumentList @(
        '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', "`"$PSCommandPath`""
    )
    exit
}

Clear-Host
Write-Host ''
Write-Kotak @(
    '',
    '   m r o b i s   S t u d i o',
    '   V E I L   D E F E N D E R',
    '',
    '   Server mirror layar Windows untuk siobi miror.',
    '   Tanpa tray · Port 5910 · Jaringan lokal & Tailscale',
    '   Mirror saja, tanpa kontrol dari tablet.',
    ''
)
Write-Host ''
Write-Host '  Menu utama' -ForegroundColor White
Write-Host '    [1] Pasang / perbarui Veil Defender' -ForegroundColor Cyan
Write-Host '    [2] Lihat status service' -ForegroundColor Cyan
Write-Host '    [3] Lepas Veil Defender' -ForegroundColor Cyan
Write-Host '    [4] Keluar' -ForegroundColor Cyan
Write-Host ''
$pilihan = Read-Host '  Pilih menu (1-4)'
switch ($pilihan) {
    '2' {
        $svc = Get-Service -Name $ServiceName -ErrorAction SilentlyContinue
        if ($svc) {
            Write-Ok "Service $ServiceName : $($svc.Status), mulai $($svc.StartType)"
        } else {
            Write-Warn "Service $ServiceName belum terpasang."
        }
        $dengar = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
        if ($dengar) { Write-Ok "Port $Port mendengarkan." } else { Write-Warn "Port $Port belum mendengarkan." }
        Read-Host '  Tekan Enter untuk menutup'
        exit
    }
    '3' {
        $lepas = Join-Path $ScriptDir 'lepas-veil-defender.ps1'
        if (Test-Path $lepas) {
            & powershell -NoProfile -ExecutionPolicy Bypass -File $lepas
        } else {
            Write-Warn 'Berkas lepas-veil-defender.ps1 tidak ditemukan di folder ini.'
            Read-Host '  Tekan Enter untuk menutup'
        }
        exit
    }
    '4' { exit }
    default {
        if ($pilihan -ne '1' -and $pilihan -ne '') {
            Write-Warn 'Pilihan tidak dikenal, lanjut memasang.'
        }
    }
}


# --- Gerbang kata sandi instalasi ---
# Hanya hash yang disimpan di sini, bukan kata sandinya.
$HashInstalasi = 'c6bfcaffcab6cd19e238c824f19e33f631bb28d0410ccac29372c16ec1da87d6'
Write-Host ''
Write-Host '  Veil Defender dilindungi kata sandi instalasi.' -ForegroundColor White
Write-Host '  Hanya yang tahu kata sandinya yang boleh memasang.' -ForegroundColor Gray
$lolos = $false
for ($percobaan = 1; $percobaan -le 3; $percobaan++) {
    $aman = Read-Host '  Kata sandi instalasi' -AsSecureString
    $teks = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
        [Runtime.InteropServices.Marshal]::SecureStringToBSTR($aman))
    $sha = [Security.Cryptography.SHA256]::Create()
    $hash = ($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes("veil-defender:$teks")) |
        ForEach-Object { $_.ToString('x2') }) -join ''
    $teks = $null
    if ($hash -eq $HashInstalasi) { $lolos = $true; break }
    Write-Warn "Kata sandi instalasi salah ($percobaan/3)."
}
if (-not $lolos) {
    Write-Host '  Pemasangan dibatalkan.' -ForegroundColor Red
    Read-Host '  Tekan Enter untuk menutup'
    exit 1
}
Write-Ok 'Kata sandi instalasi diterima.'

if (-not (Test-Path $SourceExe)) {
    throw "VeilDefender.exe tidak ditemukan di folder skrip ini: $ScriptDir"
}

# --- Kata sandi dulu, sebelum menyentuh service lama ---
Write-Step '1/6' 'Buat kata sandi pengaman Veil Defender'
Write-Host '      Kata sandi ini hanya untuk Bos sendiri, dipakai siobi miror' -ForegroundColor Gray
Write-Host '      saat menyambung. Tersimpan terenkripsi, tidak terlihat siapa pun.' -ForegroundColor Gray
$password = $null
while ($true) {
    $secure1 = Read-Host 'Buat kata sandi (6-8 karakter)' -AsSecureString
    $secure2 = Read-Host 'Ulangi kata sandi' -AsSecureString
    $pass1 = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
        [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure1))
    $pass2 = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
        [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure2))
    if ($pass1 -ne $pass2) {
        Write-Warn 'Kata sandi tidak sama, coba lagi.'
        continue
    }
    if ($pass1.Length -lt 6 -or $pass1.Length -gt 8) {
        Write-Warn 'Kata sandi harus 6-8 karakter (batas autentikasi VNC).'
        continue
    }
    $skor = Ukur-Kekuatan $pass1
    $label = @('sangat lemah', 'lemah', 'cukup', 'kuat', 'sangat kuat', 'sangat kuat')[$skor]
    $meter = ('█' * $skor) + ('░' * (5 - $skor))
    Write-Host "      Kekuatan kata sandi: [$meter] $label" -ForegroundColor Cyan
    if ($skor -lt 3) {
        $lanjut = Read-Host '      Kata sandi lemah. Tetap pakai? (y/n)'
        if ($lanjut -ne 'y') { continue }
    }
    $password = $pass1
    break
}

# --- Hak kontrol: mati secara bawaan, Bos yang memutuskan ---
Write-Host ''
Write-Host '  Hak kontrol dari tablet?' -ForegroundColor White
Write-Host '    [1] Mati  - hanya lihat layar (bawaan, paling aman)' -ForegroundColor Gray
Write-Host '    [2] Hidup - mouse + keyboard dari tablet bisa mengendalikan laptop' -ForegroundColor Gray
$pilihanKontrol = Read-Host '  Pilih (1/2, Enter = 1)'
$hakKontrol = ($pilihanKontrol -eq '2')
if ($hakKontrol) {
    Write-Warn 'Hak kontrol HIDUP. Siapa pun yang tahu kata sandi sambungan bisa mengendalikan laptop ini.'
} else {
    Write-Ok 'Hak kontrol mati, hanya lihat.'
}

# --- Akses file: mati secara bawaan, Bos yang memutuskan ---
Write-Host ''
Write-Host '  Akses file dari siobi miror?' -ForegroundColor White
Write-Host '    [1] Mati  - tidak ada transfer berkas (bawaan, paling aman)' -ForegroundColor Gray
Write-Host '    [2] Hidup - unduh/unggah berkas folder Dokumen, Unduhan, Desktop, Gambar' -ForegroundColor Gray
$pilihanFile = Read-Host '  Pilih (1/2, Enter = 1)'
$aksesFile = ($pilihanFile -eq '2')
if ($aksesFile) {
    Write-Warn 'Akses file HIDUP di port 5911. Siapa pun yang tahu kata sandi sambungan bisa mengunduh dan mengunggah berkas.'
} else {
    Write-Ok 'Akses file mati.'
}

# --- Hentikan dan hapus service lama bila ada (idempoten) ---
Write-Step '2/6' 'Siapkan pemasangan'
$oldService = Get-Service -Name $ServiceName -ErrorAction SilentlyContinue
if ($oldService) {
    if ($oldService.Status -ne 'Stopped') {
        Stop-Service -Name $ServiceName -Force -ErrorAction SilentlyContinue
        $deadline = (Get-Date).AddSeconds(20)
        while ((Get-Date) -lt $deadline) {
            $oldService.Refresh()
            if ($oldService.Status -eq 'Stopped') { break }
            Start-Sleep -Milliseconds 500
        }
    }
    & sc.exe delete $ServiceName | Out-Null
    $deadline = (Get-Date).AddSeconds(15)
    while ((Get-Date) -lt $deadline) {
        if (-not (Get-Service -Name $ServiceName -ErrorAction SilentlyContinue)) { break }
        Start-Sleep -Milliseconds 500
    }
    if (Get-Service -Name $ServiceName -ErrorAction SilentlyContinue) {
        throw "Service lama $ServiceName belum bisa dihapus (mungkin ditandai untuk dihapus). Restart Windows lalu jalankan pemasang lagi."
    }
    Write-Ok 'Service lama dihentikan dan dihapus.'
}
# Sisa proses worker/konsol lama bisa mengunci berkas exe dan port.
Get-Process -Name 'VeilDefender' -ErrorAction SilentlyContinue | ForEach-Object {
    Write-Warn "Menghentikan proses VeilDefender lama (PID $($_.Id))."
    Stop-Process -Id $_.Id -Force -ErrorAction SilentlyContinue
}
Start-Sleep -Milliseconds 500

# --- Salin exe dan siapkan folder data ---
New-Item -ItemType Directory -Force -Path $InstallDir | Out-Null
New-Item -ItemType Directory -Force -Path $DataDir | Out-Null
Copy-Item -Path $SourceExe -Destination $InstalledExe -Force
Write-Ok "Terpasang di $InstalledExe"

# ACL folder data: SYSTEM dan Administrator penuh, Users hanya baca/jalan
# agar session worker (berjalan sebagai pengguna login) bisa membaca config.
& icacls.exe $DataDir /inheritance:r /grant:r '*S-1-5-18:(OI)(CI)F' '*S-1-5-32-544:(OI)(CI)F' '*S-1-5-32-545:(OI)(CI)RX' | Out-Null
if ($LASTEXITCODE -ne 0) { Write-Warn 'ACL folder data tidak bisa diatur; lanjut dengan ACL bawaan.' }
if (-not (Test-Path $LogFile)) { New-Item -ItemType File -Path $LogFile | Out-Null }
& icacls.exe $LogFile /grant '*S-1-5-32-545:M' | Out-Null

# --- Simpan kata sandi terenkripsi DPAPI lewat stdin ---
Write-Step '3/6' 'Simpan kata sandi terenkripsi'
$password | & $InstalledExe --set-password
$setPasswordExit = $LASTEXITCODE
$password = $null
$pass1 = $null
$pass2 = $null
if ($setPasswordExit -ne 0) {
    throw "VeilDefender.exe --set-password gagal (kode $setPasswordExit)."
}
if (Test-Path $ConfigFile) {
    & icacls.exe $ConfigFile /inheritance:r /grant:r '*S-1-5-18:F' '*S-1-5-32-544:F' '*S-1-5-32-545:R' | Out-Null
}
Write-Ok 'Kata sandi tersimpan terenkripsi DPAPI di ProgramData.'

# --- Firewall: TCP 5910, semua profil (Private+Public), LocalSubnet + Tailscale ---
# Wifi baru (kantor dll) secara bawaan dianggap Public oleh Windows;
# aturan harus berlaku di semua profil agar tidak perlu mengubah
# jaringan jadi Private dulu. Batasan alamat tetap: hanya jaringan
# lokal yang sama dan Tailscale, dari internet tetap tertutup.
Write-Step '4/6' 'Atur firewall'
Get-NetFirewallRule -DisplayName $FirewallRule -ErrorAction SilentlyContinue |
    Remove-NetFirewallRule
New-NetFirewallRule -DisplayName $FirewallRule `
    -Direction Inbound -Action Allow -Protocol TCP -LocalPort @($Port, 5911) `
    -Program $InstalledExe `
    -Profile Any `
    -RemoteAddress @('LocalSubnet', '100.64.0.0/10') | Out-Null
Write-Ok "Port $Port dan 5911 hanya untuk jaringan lokal dan Tailscale (semua profil: Private dan Public)."

# --- Buat service ---
Write-Step '5/6' 'Buat Windows Service'
# New-Service dipakai menggantikan sc.exe create: pengutipan argumen sc.exe
# dari PowerShell (binPath berisi spasi) gagal dengan kode 1639.
$argumenService = "`"$InstalledExe`" --service --aspect=20:9 --max-height=864"
if ($hakKontrol) { $argumenService += ' --control' }
if ($aksesFile) { $argumenService += ' --files' }
New-Service -Name $ServiceName `
    -BinaryPathName $argumenService `
    -DisplayName $DisplayName `
    -Description 'Server mirror layar Windows untuk siobi miror. Tanpa tray; hak kontrol sesuai pilihan saat pemasangan.' `
    -StartupType Automatic | Out-Null
& sc.exe failure $ServiceName reset= 86400 actions= restart/5000/restart/5000/restart/5000 | Out-Null
Write-Ok "Service $ServiceName dibuat, menyala otomatis tiap Windows hidup."

# --- Jalankan dan verifikasi ---
Write-Step '6/6' 'Jalankan dan verifikasi'
Start-Service -Name $ServiceName
$deadline = (Get-Date).AddSeconds(20)
$service = Get-Service -Name $ServiceName
while ((Get-Date) -lt $deadline) {
    $service.Refresh()
    if ($service.Status -eq 'Running') { break }
    Start-Sleep -Milliseconds 500
}
if ($service.Status -ne 'Running') {
    throw "Service belum berjalan (status: $($service.Status)). Periksa log: $LogFile"
}
Write-Ok 'Service berjalan.'

$listening = $null
$deadline = (Get-Date).AddSeconds(25)
while ((Get-Date) -lt $deadline) {
    $listening = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue
    if ($listening) { break }
    Start-Sleep -Milliseconds 500
}

Write-Host ''
Write-Bilah 6 6
if ($listening) {
    Write-Kotak @(
        '',
        '   ✓ SELESAI',
        '   Veil Defender berjalan, port 5910 mendengarkan.',
        ''
    ) 'Green'
} else {
    Write-Kotak @(
        '',
        '   ⚠ TERPASANG, PORT BELUM MENDENGARKAN',
        '   Periksa log untuk penyebabnya:',
        "   $LogFile",
        ''
    ) 'Yellow'
}
Write-Host ''
Write-Host '  Sambungkan siobi miror di HP/tablet ke:' -ForegroundColor White
$addresses = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
    Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' }
foreach ($address in $addresses) {
    $kind = if ($address.IPAddress -like '100.*') { 'Tailscale' } else { 'jaringan lokal' }
    Write-Host "    ◆ $($address.IPAddress)  ·  Port $Port  ·  $kind" -ForegroundColor Cyan
}
Write-Host '    ◆ Kata sandi: yang barusan Bos buat sendiri.' -ForegroundColor Gray
if ($hakKontrol) {
    Write-Host '    ◆ Hak kontrol: HIDUP (mouse + keyboard dari tablet).' -ForegroundColor Yellow
} else {
    Write-Host '    ◆ Hak kontrol: mati (hanya lihat).' -ForegroundColor Gray
}
if ($aksesFile) {
    Write-Host '    ◆ Akses file: HIDUP (port 5911, folder Dokumen/Unduhan/Desktop/Gambar).' -ForegroundColor Yellow
} else {
    Write-Host '    ◆ Akses file: mati.' -ForegroundColor Gray
}
Write-Host '    ⚠ Jangan meneruskan port 5910/5911 ke internet publik.' -ForegroundColor Yellow
Write-Host ''
Write-Host '  mrobis Studio · Veil Defender' -ForegroundColor DarkGray
Write-Host ''
Read-Host '  Tekan Enter untuk menutup'
