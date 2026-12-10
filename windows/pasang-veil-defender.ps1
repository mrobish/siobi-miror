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

function Write-Step([string]$Number, [string]$Text) {
    Write-Host ''
    Write-Host "  [$Number] " -ForegroundColor Cyan -NoNewline
    Write-Host $Text -ForegroundColor White
}
function Write-Ok([string]$Text) {
    Write-Host '      OK  ' -ForegroundColor Green -NoNewline
    Write-Host $Text -ForegroundColor Gray
}
function Write-Warn([string]$Text) {
    Write-Host '      !   ' -ForegroundColor Yellow -NoNewline
    Write-Host $Text -ForegroundColor Yellow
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
Write-Host '  +--------------------------------------------------------+' -ForegroundColor Cyan
Write-Host '  |                                                        |' -ForegroundColor Cyan
Write-Host '  |    m r o b i s   S t u d i o                           |' -ForegroundColor Cyan
Write-Host '  |    V e i l   D e f e n d e r                           |' -ForegroundColor White
Write-Host '  |                                                        |' -ForegroundColor Cyan
Write-Host '  |    Pasang server mirror layar sebagai layanan Windows  |' -ForegroundColor Gray
Write-Host '  |    Tanpa tray. Port 5910 hanya jaringan lokal dan      |' -ForegroundColor Gray
Write-Host '  |    Tailscale. Mirror saja, tanpa kontrol dari tablet.  |' -ForegroundColor Gray
Write-Host '  +--------------------------------------------------------+' -ForegroundColor Cyan

if (-not (Test-Path $SourceExe)) {
    throw "VeilDefender.exe tidak ditemukan di folder skrip ini: $ScriptDir"
}

# --- Kata sandi dulu, sebelum menyentuh service lama ---
Write-Step '1/6' 'Buat kata sandi Veil Defender'
$password = $null
while ($true) {
    $secure1 = Read-Host 'Buat kata sandi (6-8 karakter)' -AsSecureString
    $secure2 = Read-Host 'Ulangi kata sandi' -AsSecureString
    $pass1 = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
        [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure1))
    $pass2 = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
        [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure2))
    if ($pass1 -ne $pass2) {
        Write-Host 'Kata sandi tidak sama, coba lagi.' -ForegroundColor Yellow
        continue
    }
    if ($pass1.Length -lt 6 -or $pass1.Length -gt 8) {
        Write-Host 'Kata sandi harus 6-8 karakter (batas autentikasi VNC).' -ForegroundColor Yellow
        continue
    }
    $password = $pass1
    break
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

# --- Firewall: TCP 5910, profil Private, LocalSubnet + Tailscale ---
Write-Step '4/6' 'Atur firewall'
Get-NetFirewallRule -DisplayName $FirewallRule -ErrorAction SilentlyContinue |
    Remove-NetFirewallRule
New-NetFirewallRule -DisplayName $FirewallRule `
    -Direction Inbound -Action Allow -Protocol TCP -LocalPort $Port `
    -Program $InstalledExe `
    -Profile Private `
    -RemoteAddress @('LocalSubnet', '100.64.0.0/10') | Out-Null
Write-Ok "Port $Port hanya untuk jaringan lokal dan Tailscale (profil Private)."

# --- Buat service ---
Write-Step '5/6' 'Buat Windows Service'
& sc.exe create $ServiceName binPath= "`"$InstalledExe`" --service" start= auto DisplayName= $DisplayName | Out-Null
if ($LASTEXITCODE -ne 0) { throw "sc.exe create gagal (kode $LASTEXITCODE)." }
& sc.exe description $ServiceName 'Server mirror layar Windows untuk siobi miror. Mirror saja, tanpa kontrol, tanpa tray.' | Out-Null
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
Write-Host '  +--------------------------------------------------------+' -ForegroundColor Cyan
if ($listening) {
    Write-Host '  |  SELESAI                                               |' -ForegroundColor Green
    Write-Host '  |  Veil Defender berjalan dan port 5910 mendengarkan.    |' -ForegroundColor White
} else {
    Write-Host '  |  TERPASANG, PORT BELUM MENDENGARKAN                    |' -ForegroundColor Yellow
    if (-not (Get-Process -Name 'explorer' -ErrorAction SilentlyContinue)) {
        Write-Host '  |  Belum ada pengguna yang login ke desktop Windows.     |' -ForegroundColor White
        Write-Host '  |  Login dulu; worker akan jalan sendiri sesudah itu.    |' -ForegroundColor White
    } else {
        Write-Host '  |  Periksa log untuk penyebabnya:                        |' -ForegroundColor White
        Write-Host "  |  $LogFile" -ForegroundColor White
    }
}
Write-Host '  +--------------------------------------------------------+' -ForegroundColor Cyan
Write-Host ''
Write-Host '  Tambahkan host ini di aplikasi siobi miror pada tablet:' -ForegroundColor White
$addresses = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
    Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' }
foreach ($address in $addresses) {
    $kind = if ($address.IPAddress -like '100.*') { 'Tailscale' } else { 'jaringan lokal' }
    Write-Host "    Alamat: $($address.IPAddress)   Port: $Port   ($kind)" -ForegroundColor Cyan
}
Write-Host '    Kata sandi: yang baru Anda buat di atas.' -ForegroundColor Gray
Write-Host '    Jangan membuka/meneruskan port 5910 ke internet publik.' -ForegroundColor Gray
Write-Host ''
Write-Host '  mrobis Studio - since 2023' -ForegroundColor DarkGray
Write-Host ''
Read-Host '  Tekan Enter untuk menutup'
