# pasang-siobi-miror-windows.ps1
# Memasang server VNC (TightVNC) di Windows sebagai layanan latar untuk siobi miror.
# Jalankan dengan klik kanan > Run with PowerShell, atau lewat pasang-siobi-miror-windows.bat.
# Hak Cipta (c) 2026 mrobis Studio.

$ErrorActionPreference = 'Stop'
$Host.UI.RawUI.WindowTitle = 'siobi miror - mrobis Studio'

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
function Unduh-Cepat([string]$Url, [string]$OutFile) {
    if (Get-Command curl.exe -ErrorAction SilentlyContinue) {
        $oldPreference = $ErrorActionPreference
        $ErrorActionPreference = 'Continue'
        try {
            & curl.exe -L --fail -o $OutFile $Url
            $curlExitCode = $LASTEXITCODE
        } finally {
            $ErrorActionPreference = $oldPreference
        }
        if ($curlExitCode -eq 0 -and (Test-Path $OutFile)) {
            return
        }
        Remove-Item $OutFile -Force -ErrorAction SilentlyContinue
    }
    $oldProgressPreference = $ProgressPreference
    try {
        $ProgressPreference = 'SilentlyContinue'
        Invoke-WebRequest -Uri $Url -OutFile $OutFile -UseBasicParsing
    } finally {
        $ProgressPreference = $oldProgressPreference
    }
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
Write-Host '  |    s i o b i   m i r o r                               |' -ForegroundColor White
Write-Host '  |                                                        |' -ForegroundColor Cyan
Write-Host '  |    Pasang server untuk Windows                         |' -ForegroundColor Gray
Write-Host '  |    Mirror layar komputer ini ke tablet Android         |' -ForegroundColor Gray
Write-Host '  |                                                        |' -ForegroundColor Cyan
Write-Host '  +--------------------------------------------------------+' -ForegroundColor Cyan
Write-Host ''
Write-Host '  Server berjalan di belakang layar sebagai layanan Windows,' -ForegroundColor Gray
Write-Host '  otomatis menyala tiap komputer hidup. Port 5900 hanya' -ForegroundColor Gray
Write-Host '  dibuka untuk jaringan lokal dan Tailscale.' -ForegroundColor Gray

# --- Kata sandi VNC (maksimal 8 karakter yang dipakai protokol VNC) ---
Write-Step '1/5' 'Buat kata sandi VNC'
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

Write-Step '2/5' "Unduh TightVNC $version dari tightvnc.com"
Unduh-Cepat $url $msi

# --- Periksa tanda tangan digital installer ---
$signature = Get-AuthenticodeSignature -FilePath $msi
if ($signature.Status -ne 'Valid') {
    Remove-Item $msi -Force -ErrorAction SilentlyContinue
    throw "Tanda tangan installer tidak valid ($($signature.Status)). Pemasangan dibatalkan."
}
Write-Ok "Tanda tangan installer sah: $($signature.SignerCertificate.Subject)"

# --- Pasang diam-diam: hanya Server, sebagai layanan, tanpa pengecualian firewall bawaan ---
Write-Step '3/5' 'Pasang TightVNC Server sebagai layanan latar'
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
Write-Step '4/5' 'Atur firewall'
Write-Ok 'Port 5900 hanya untuk jaringan lokal dan Tailscale.'

# --- Profil jaringan: aturan di atas hanya berlaku untuk profil Private ---
# Profil Public fisik yang aktif diubah ke Private agar port 5900 bisa dipindai.
# Antarmuka Tailscale dilewati. Kegagalan di sini tidak membatalkan pemasangan.
try {
    $profilDiubah = $false
    foreach ($profil in @(Get-NetConnectionProfile -ErrorAction Stop)) {
        if ($profil.InterfaceAlias -like '*Tailscale*' -or $profil.Name -like '*Tailscale*') {
            continue
        }
        if ($profil.NetworkCategory.ToString() -eq 'Public') {
            Set-NetConnectionProfile -InterfaceIndex $profil.InterfaceIndex -NetworkCategory Private -ErrorAction Stop
            $profilDiubah = $true
            Write-Ok "Profil jaringan '$($profil.Name)' diubah dari Public ke Private agar port 5900 bisa dipindai."
        }
    }
    if (-not $profilDiubah) {
        Write-Ok 'Tidak ada profil jaringan Public aktif yang perlu diubah. Profil Tailscale dilewati.'
    }
} catch {
    Write-Warn "Profil jaringan tidak bisa diubah otomatis: $($_.Exception.Message) Ubah manual ke Private di Pengaturan Windows bila VNC belum bisa dipindai dari jaringan lokal. Pemasangan tetap dilanjutkan."
}

# --- Tailscale (pilihan): pasang bila belum ada, lalu aktifkan ---
# Kegagalan di tahap ini tidak membatalkan server VNC yang sudah terpasang.
$tailscaleIp = $null
Write-Step '5/5' 'Tailscale (agar bisa menyambung dari jaringan mana pun)'
$wantTailscale = Read-Host '      Pasang/aktifkan Tailscale juga? (Y/n)'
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
            Write-Host '      Mengunduh Tailscale dari pkgs.tailscale.com...' -ForegroundColor Gray
            Unduh-Cepat $tsUrl $tsMsi
            $tsSignature = Get-AuthenticodeSignature -FilePath $tsMsi
            if ($tsSignature.Status -ne 'Valid') {
                Remove-Item $tsMsi -Force -ErrorAction SilentlyContinue
                throw "Tanda tangan installer Tailscale tidak valid ($($tsSignature.Status))."
            }
            Write-Ok "Tanda tangan installer Tailscale sah: $($tsSignature.SignerCertificate.Subject)"
            Write-Host '      Memasang Tailscale...' -ForegroundColor Gray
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
            Write-Host '      Mengaktifkan Tailscale. Browser akan terbuka, login akun Tailscale Anda di sana.' -ForegroundColor Gray
            & $tailscaleExe up
            $tailscaleIp = (& $tailscaleExe ip -4 2>$null | Select-Object -First 1)
        }
        if ($tailscaleIp) {
            Write-Ok "Tailscale aktif. Alamat Tailscale komputer ini: $tailscaleIp"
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
Write-Host '  +--------------------------------------------------------+' -ForegroundColor Cyan
if ($service.Status -eq 'Running' -and $listening) {
    Write-Host '  |  SELESAI                                               |' -ForegroundColor Green
    Write-Host '  |  Server siobi miror berjalan di belakang layar.        |' -ForegroundColor White
} else {
    Write-Host '  |  TERPASANG, BELUM TERVERIFIKASI                        |' -ForegroundColor Yellow
    Write-Host '  |  Layanan belum terbukti berjalan. Coba restart.        |' -ForegroundColor White
}
Write-Host '  +--------------------------------------------------------+' -ForegroundColor Cyan
Write-Host ''
Write-Host '  Tambahkan host ini di aplikasi siobi miror pada tablet:' -ForegroundColor White
$addresses = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
    Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' }
foreach ($address in $addresses) {
    $kind = if ($address.IPAddress -like '100.*') { 'Tailscale' } else { 'jaringan lokal' }
    Write-Host "    Alamat: $($address.IPAddress)   Port: 5900   ($kind)" -ForegroundColor Cyan
}
Write-Host '    Kata sandi: yang baru Anda buat di atas.' -ForegroundColor Gray
Write-Host ''
Write-Host '  mrobis Studio - since 2023' -ForegroundColor DarkGray
Write-Host ''
Read-Host '  Tekan Enter untuk menutup'
