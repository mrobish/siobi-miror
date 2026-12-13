package main

import (
	"fmt"
	"strconv"
	"strings"
)

const (
	appName       = "Veil Defender"
	serviceName   = "VeilDefender"
	defaultAddr   = "0.0.0.0:5910"
	defaultPort   = 5910
	envPassword   = "VEIL_DEFENDER_PASSWORD"
	envPasswordVM = "VEILMASTER_PASSWORD"
)

var captureMode = "auto"

type runMode int

const (
	modeConsole runMode = iota
	modeService
	modeSessionWorker
	modeSetPassword
	modeTestH264
	modeHelp
)

type options struct {
	mode        runMode
	addr        string
	aspect      aspectRatio
	maxHeight   int
	h264Bitrate int
	control     bool
	capture     string
	files       bool
	filesRoots  []string
	filesMaxMB  int64
}

// parseArgs membaca argumen baris perintah VeilDefender.exe.
//
// Tanpa argumen berarti mode konsol (untuk pengembangan). Mode lain dipilih
// dengan satu bendera: --console, --service, --session-worker,
// --set-password, atau --help. Alamat dengar bisa diganti dengan
// --addr host:port atau --addr=host:port (mode konsol dan worker).
func parseArgs(args []string) (options, error) {
	opts := options{mode: modeConsole, addr: defaultAddr, aspect: aspectRatio{w: 20, h: 9}, maxHeight: 864, h264Bitrate: 8_000_000, capture: "auto", filesMaxMB: 2048}
	modeSet := false
	setMode := func(m runMode, flag string) error {
		if modeSet && opts.mode != m {
			return fmt.Errorf("bendera mode %s bertentangan dengan mode yang sudah dipilih", flag)
		}
		opts.mode = m
		modeSet = true
		return nil
	}

	for i := 0; i < len(args); i++ {
		arg := args[i]
		switch {
		case arg == "--console":
			if err := setMode(modeConsole, arg); err != nil {
				return opts, err
			}
		case arg == "--service":
			if err := setMode(modeService, arg); err != nil {
				return opts, err
			}
		case arg == "--session-worker":
			if err := setMode(modeSessionWorker, arg); err != nil {
				return opts, err
			}
		case arg == "--set-password":
			if err := setMode(modeSetPassword, arg); err != nil {
				return opts, err
			}
		case arg == "--test-h264":
			if err := setMode(modeTestH264, arg); err != nil {
				return opts, err
			}
		case strings.HasPrefix(arg, "--h264-bitrate="):
			n, err := strconv.Atoi(strings.TrimPrefix(arg, "--h264-bitrate="))
			if err != nil || n < 100_000 || n > 100_000_000 {
				return opts, fmt.Errorf("bitrate H.264 tidak wajar: %q", arg)
			}
			opts.h264Bitrate = n
		case arg == "--control":
			opts.control = true
		case arg == "--files":
			opts.files = true
		case strings.HasPrefix(arg, "--files-root="):
			v := strings.TrimPrefix(arg, "--files-root=")
			if v == "" {
				return opts, fmt.Errorf("--files-root butuh path folder")
			}
			opts.filesRoots = append(opts.filesRoots, v)
		case strings.HasPrefix(arg, "--files-max-mb="):
			n, err := strconv.ParseInt(strings.TrimPrefix(arg, "--files-max-mb="), 10, 64)
			if err != nil || n <= 0 || n > 102400 {
				return opts, fmt.Errorf("--files-max-mb tidak wajar: %q", arg)
			}
			opts.filesMaxMB = n
		case strings.HasPrefix(arg, "--capture="):
			v := strings.TrimPrefix(arg, "--capture=")
			if v != "auto" && v != "dxgi" && v != "gdi" {
				return opts, fmt.Errorf("--capture harus auto, dxgi, atau gdi: %q", arg)
			}
			opts.capture = v
		case arg == "--help" || arg == "-h" || arg == "help":
			if err := setMode(modeHelp, arg); err != nil {
				return opts, err
			}
		case arg == "--addr":
			if i+1 >= len(args) {
				return opts, fmt.Errorf("--addr butuh nilai host:port")
			}
			i++
			opts.addr = args[i]
		case strings.HasPrefix(arg, "--addr="):
			opts.addr = strings.TrimPrefix(arg, "--addr=")
		case arg == "--aspect":
			if i+1 >= len(args) {
				return opts, fmt.Errorf("--aspect butuh nilai W:H atau off")
			}
			i++
			aspect, err := parseAspect(args[i])
			if err != nil {
				return opts, err
			}
			opts.aspect = aspect
		case strings.HasPrefix(arg, "--aspect="):
			aspect, err := parseAspect(strings.TrimPrefix(arg, "--aspect="))
			if err != nil {
				return opts, err
			}
			opts.aspect = aspect
		case strings.HasPrefix(arg, "--max-height="):
			n, err := parsePositiveInt(strings.TrimPrefix(arg, "--max-height="))
			if err != nil {
				return opts, err
			}
			opts.maxHeight = n
		default:
			return opts, fmt.Errorf("argumen tidak dikenal: %s", arg)
		}
	}
	if opts.addr == "" {
		return opts, fmt.Errorf("alamat dengar tidak boleh kosong")
	}
	return opts, nil
}

const usageText = `Veil Defender - server mirror layar Windows untuk siobi miror.
Bawaan mirror saja: mouse dan keyboard dari tablet tidak diteruskan
ke komputer, kecuali --control dihidupkan saat pemasangan.

Pemakaian:
  VeilDefender.exe                  Mode konsol (pengembangan), port 5910.
  VeilDefender.exe --console        Sama seperti tanpa argumen.
  VeilDefender.exe --service        Jalan sebagai Windows Service (dipanggil SCM).
  VeilDefender.exe --session-worker Worker tersembunyi di sesi pengguna (dipanggil service).
  VeilDefender.exe --set-password   Baca kata sandi dari stdin, simpan terenkripsi DPAPI
                                    ke %ProgramData%\VeilDefender\config.dat.
  VeilDefender.exe --test-h264      Uji encoder H.264 hardware (QuickSync/AMF)
                                    tanpa klien; keluar 0 bila lulus.
  VeilDefender.exe --help           Tampilkan bantuan ini.

Pilihan:
  --addr host:port                  Alamat dengar (bawaan 0.0.0.0:5910).
  --aspect W:H                      Tarik gambar ke perbandingan layar klien
                                    agar penuh tanpa hitam di sisi (bawaan 20:9
                                    untuk HP). --aspect=off mengirim ukuran
                                    asli desktop. Untuk tablet 16:10 pakai
                                    --aspect=16:10.
  --h264-bitrate=BPS                Bitrate encoder H.264 (bawaan 8000000).
  --control                         Hidupkan hak kontrol mouse + keyboard
                                    dari klien. Bawaan mati (hanya lihat).
  --files                           Hidupkan transfer berkas di port 5911
                                    (folder Dokumen/Unduhan/Desktop/Gambar).
                                    Bawaan mati.
  --files-root=PATH                 Folder yang boleh diakses (boleh
                                    diulang, menggantikan bawaan).
  --files-max-mb=N                  Batas ukuran berkas unggah (bawaan 2048).

Kata sandi 6-8 karakter. Autentikasi VNC hanya memakai 8 karakter pertama.
Gunakan hanya di jaringan lokal atau Tailscale. Jangan membuka port 5910
ke internet publik.
`

func parsePositiveInt(s string) (int, error) {
	n, err := strconv.Atoi(s)
	if err != nil || n < 0 || n > 10000 {
		return 0, fmt.Errorf("nilai tidak wajar: %q", s)
	}
	return n, nil
}
