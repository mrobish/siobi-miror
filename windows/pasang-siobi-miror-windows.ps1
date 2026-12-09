# pasang-siobi-miror-windows.ps1
# Memasang server VNC (TightVNC) di Windows sebagai layanan latar untuk siobi miror.
# Jalankan dengan klik kanan > Run with PowerShell, atau lewat pasang-siobi-miror-windows.bat.
# Hak Cipta (c) 2026 mrobis Studio.

$ErrorActionPreference = 'Stop'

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

Write-Host ''
Write-Host '=== Pasang server siobi miror untuk Windows ==='
Write-Host 'Server VNC akan berjalan di belakang layar sebagai layanan Windows,'
Write-Host 'otomatis menyala tiap komputer hidup. Port 5900 hanya dibuka untuk'
Write-Host 'jaringan lokal dan Tailscale. Di akhir, skrip juga menawarkan'
Write-Host 'memasang dan mengaktifkan Tailscale agar tablet bisa menyambung'
Write-Host 'dari jaringan mana pun, termasuk lewat hotspot HP.'
Write-Host ''

# --- Kata sandi VNC (maksimal 8 karakter yang dipakai protokol VNC) ---
while ($true) {
    $secure1 = Read-Host 'Buat kata sandi VNC (6-8 karakter)' -AsSecureString
    $secure2 = Read-Host 'Ulangi kata sandi VNC' -AsSecureString
    $pass1 = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
        [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure1))
    $pass2 = [Runtime.InteropServices.Marshal]::PtrToStringAuto(
        [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure2))
    if ($pass1 -ne $pass2) {
        Write-Host 'Kata sandi tidak sama, coba lagi.' -ForegroundColor Yellow
        continue
    }
    if ($pass1.Length -lt 6 -or $pass1.Length -gt 8) {
        Write-Host 'Kata sandi harus 6-8 karakter (batas protokol VNC).' -ForegroundColor Yellow
        continue
    }
    break
}

# --- Unduh installer resmi TightVNC ---
$version = '2.8.91'
$arch = if ([Environment]::Is64BitOperatingSystem) { '64bit' } else { '32bit' }
$url = "https://www.tightvnc.com/download/$version/tightvnc-$version-gpl-setup-$arch.msi"
$msi = Join-Path $env:TEMP "tightvnc-$version-setup-$arch.msi"

Write-Host "Mengunduh TightVNC $version dari tightvnc.com..."
Invoke-WebRequest -Uri $url -OutFile $msi -UseBasicParsing

# --- Periksa tanda tangan digital installer ---
$signature = Get-AuthenticodeSignature -FilePath $msi
if ($signature.Status -ne 'Valid') {
    Remove-Item $msi -Force -ErrorAction SilentlyContinue
    throw "Tanda tangan installer tidak valid ($($signature.Status)). Pemasangan dibatalkan."
}
Write-Host "Tanda tangan installer sah: $($signature.SignerCertificate.Subject)"

# --- Pasang diam-diam: hanya Server, sebagai layanan, tanpa pengecualian firewall bawaan ---
Write-Host 'Memasang TightVNC Server...'
$msiArgs = @(
    '/i', "`"$msi`"", '/quiet', '/norestart',
    'ADDLOCAL=Server',
    'SERVER_REGISTER_AS_SERVICE=1',
    'SERVER_ADD_FIREWALL_EXCEPTION=0',
    'SET_USEVNCAUTHENTICATION=1', 'VALUE_OF_USEVNCAUTHENTICATION=1',
    'SET_PASSWORD=1', "VALUE_OF_PASSWORD=$pass1",
    'SET_RFBPORT=1', 'VALUE_OF_RFBPORT=5900'
)
$process = Start-Process msiexec.exe -ArgumentList $msiArgs -Wait -PassThru
if ($process.ExitCode -ne 0) {
    throw "Pemasangan gagal (kode $($process.ExitCode))."
}
Remove-Item $msi -Force -ErrorAction SilentlyContinue

# --- Layanan otomatis menyala ---
Set-Service -Name tvnserver -StartupType Automatic
Start-Service -Name tvnserver -ErrorAction SilentlyContinue
Start-Sleep -Seconds 2

# --- Firewall: port 5900 hanya jaringan lokal + Tailscale (100.64.0.0/10) ---
Get-NetFirewallRule -DisplayName 'siobi miror VNC' -ErrorAction SilentlyContinue |
    Remove-NetFirewallRule
New-NetFirewallRule -DisplayName 'siobi miror VNC' `
    -Direction Inbound -Action Allow -Protocol TCP -LocalPort 5900 `
    -Profile Private `
    -RemoteAddress @('LocalSubnet', '100.64.0.0/10') | Out-Null
Write-Host 'Firewall: port 5900 dibuka hanya untuk jaringan lokal dan Tailscale.'

# --- Tailscale (pilihan): pasang bila belum ada, lalu aktifkan ---
# Kegagalan di tahap ini tidak membatalkan server VNC yang sudah terpasang.
$tailscaleIp = $null
$wantTailscale = Read-Host 'Pasang/aktifkan Tailscale juga? (Y/n)'
if ($wantTailscale -notmatch '^[nN]') {
    try {
        $tailscaleExe = Join-Path $env:ProgramFiles 'Tailscale\tailscale.exe'
        if (-not (Test-Path $tailscaleExe)) {
            $tsArch = switch ($env:PROCESSOR_ARCHITECTURE) {
                'ARM64' { 'arm64' }
                'x86'   { 'x86' }
                default { 'amd64' }
            }
            $tsUrl = "https://pkgs.tailscale.com/stable/tailscale-setup-latest-$tsArch.msi"
            $tsMsi = Join-Path $env:TEMP "tailscale-setup-latest-$tsArch.msi"
            Write-Host 'Mengunduh Tailscale dari pkgs.tailscale.com...'
            Invoke-WebRequest -Uri $tsUrl -OutFile $tsMsi -UseBasicParsing
            $tsSignature = Get-AuthenticodeSignature -FilePath $tsMsi
            if ($tsSignature.Status -ne 'Valid') {
                Remove-Item $tsMsi -Force -ErrorAction SilentlyContinue
                throw "Tanda tangan installer Tailscale tidak valid ($($tsSignature.Status))."
            }
            Write-Host "Tanda tangan installer Tailscale sah: $($tsSignature.SignerCertificate.Subject)"
            Write-Host 'Memasang Tailscale...'
            $tsProcess = Start-Process msiexec.exe -ArgumentList @(
                '/i', "`"$tsMsi`"", '/quiet', '/norestart'
            ) -Wait -PassThru
            Remove-Item $tsMsi -Force -ErrorAction SilentlyContinue
            if ($tsProcess.ExitCode -ne 0) {
                throw "Pemasangan Tailscale gagal (kode $($tsProcess.ExitCode))."
            }
            Start-Sleep -Seconds 3
        }
        if (-not (Test-Path $tailscaleExe)) {
            throw 'tailscale.exe tidak ditemukan sesudah pemasangan.'
        }
        $tailscaleIp = (& $tailscaleExe ip -4 2>$null | Select-Object -First 1)
        if (-not $tailscaleIp) {
            Write-Host 'Mengaktifkan Tailscale. Browser akan terbuka, login akun Tailscale Anda di sana.'
            & $tailscaleExe up
            $tailscaleIp = (& $tailscaleExe ip -4 2>$null | Select-Object -First 1)
        }
        if ($tailscaleIp) {
            Write-Host "Tailscale aktif. Alamat Tailscale komputer ini: $tailscaleIp" -ForegroundColor Green
        } else {
            Write-Host 'Tailscale terpasang tetapi belum aktif. Jalankan "tailscale up" lalu login.' -ForegroundColor Yellow
        }
    } catch {
        Write-Host "Tahap Tailscale gagal: $($_.Exception.Message)" -ForegroundColor Yellow
        Write-Host 'Server VNC tetap terpasang. Tailscale bisa dipasang manual dari tailscale.com/download/windows.' -ForegroundColor Yellow
    }
}

# --- Verifikasi layanan mendengarkan ---
$listening = Get-NetTCPConnection -LocalPort 5900 -State Listen -ErrorAction SilentlyContinue
$service = Get-Service -Name tvnserver

Write-Host ''
if ($service.Status -eq 'Running' -and $listening) {
    Write-Host 'Selesai. Server siobi miror berjalan di belakang layar.' -ForegroundColor Green
} else {
    Write-Host 'Terpasang, tetapi layanan belum terverifikasi berjalan. Coba restart komputer.' -ForegroundColor Yellow
}

Write-Host ''
Write-Host 'Tambahkan host ini di aplikasi siobi miror pada tablet:'
$addresses = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
    Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' }
foreach ($address in $addresses) {
    $kind = if ($address.IPAddress -like '100.*') { 'Tailscale' } else { 'jaringan lokal' }
    Write-Host "  Alamat: $($address.IPAddress)   Port: 5900   ($kind)"
}
Write-Host '  Kata sandi: yang baru Anda buat di atas.'
Write-Host ''
Read-Host 'Tekan Enter untuk menutup'
