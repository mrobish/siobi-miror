# lepas-veil-defender.ps1
# Melepas Veil Defender: service, aturan firewall, folder program, dan
# konfigurasi di ProgramData. Minta hak administrator dan konfirmasi.
# Hak Cipta (c) 2026 mrobis Studio.

$ErrorActionPreference = 'Stop'
$Host.UI.RawUI.WindowTitle = 'Lepas Veil Defender - mrobis Studio'

$ServiceName = 'VeilDefender'
$FirewallRule = 'Veil Defender'
$InstallDir = Join-Path $env:ProgramFiles 'VeilDefender'
$DataDir = Join-Path $env:ProgramData 'VeilDefender'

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
Write-Host '  Veil Defender akan dilepas sepenuhnya:' -ForegroundColor White
Write-Host "    - Windows Service $ServiceName dihentikan dan dihapus" -ForegroundColor Gray
Write-Host "    - Aturan firewall '$FirewallRule' dihapus" -ForegroundColor Gray
Write-Host "    - Folder program dihapus: $InstallDir" -ForegroundColor Gray
Write-Host "    - Konfigurasi dan log dihapus: $DataDir" -ForegroundColor Gray
Write-Host ''
$answer = Read-Host '  Ketik YA lalu Enter untuk melanjutkan'
if ($answer -ne 'YA') {
    Write-Host '  Dibatalkan. Tidak ada yang diubah.'
    Read-Host '  Tekan Enter untuk menutup'
    exit
}

# --- Service ---
$service = Get-Service -Name $ServiceName -ErrorAction SilentlyContinue
if ($service) {
    if ($service.Status -ne 'Stopped') {
        Stop-Service -Name $ServiceName -Force -ErrorAction SilentlyContinue
        $deadline = (Get-Date).AddSeconds(20)
        while ((Get-Date) -lt $deadline) {
            $service.Refresh()
            if ($service.Status -eq 'Stopped') { break }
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
        Write-Host '  ! Service ditandai untuk dihapus; restart Windows untuk menuntaskannya.' -ForegroundColor Yellow
    } else {
        Write-Host '  OK  Service dihentikan dan dihapus.' -ForegroundColor Green
    }
} else {
    Write-Host '  OK  Service tidak ditemukan (sudah dilepas).' -ForegroundColor Green
}

# Sisa proses worker agar berkas tidak terkunci dan port bebas.
Get-Process -Name 'VeilDefender' -ErrorAction SilentlyContinue | ForEach-Object {
    Write-Host "  ! Menghentikan proses VeilDefender tersisa (PID $($_.Id))." -ForegroundColor Yellow
    Stop-Process -Id $_.Id -Force -ErrorAction SilentlyContinue
}
Start-Sleep -Milliseconds 500

# --- Firewall ---
$rules = Get-NetFirewallRule -DisplayName $FirewallRule -ErrorAction SilentlyContinue
if ($rules) {
    $rules | Remove-NetFirewallRule
    Write-Host '  OK  Aturan firewall dihapus.' -ForegroundColor Green
} else {
    Write-Host '  OK  Aturan firewall tidak ditemukan.' -ForegroundColor Green
}

# --- Berkas ---
foreach ($dir in @($InstallDir, $DataDir)) {
    if (Test-Path $dir) {
        Remove-Item -Path $dir -Recurse -Force
        Write-Host "  OK  Dihapus: $dir" -ForegroundColor Green
    } else {
        Write-Host "  OK  Tidak ditemukan: $dir" -ForegroundColor Green
    }
}

Write-Host ''
Write-Host '  Veil Defender sudah dilepas.' -ForegroundColor White
Write-Host '  mrobis Studio - since 2023' -ForegroundColor DarkGray
Write-Host ''
Read-Host '  Tekan Enter untuk menutup'
