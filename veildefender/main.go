package main

import (
	"fmt"
	"io"
	"log"
	"os"
	"path/filepath"
	"runtime"
)

// Veil Defender: Veilmaster yang dijadikan Windows Service.
// Protokol RFB tetap, sehingga siobi miror Android tidak perlu diubah.

func main() {
	log.SetFlags(log.LstdFlags)
	opts, err := parseArgs(os.Args[1:])
	captureMode = opts.capture
	if err != nil {
		fmt.Fprintf(os.Stderr, "%s: %v\n\n%s", appName, err, usageText)
		os.Exit(2)
	}

	switch opts.mode {
	case modeHelp:
		fmt.Print(usageText)
	case modeSetPassword:
		if err := runSetPassword(os.Stdin); err != nil {
			log.Fatalf("set-password: %v", err)
		}
		fmt.Println("Kata sandi tersimpan terenkripsi (DPAPI) di %ProgramData%\\VeilDefender\\config.dat.")
	case modeTestH264:
		if err := runTestH264(opts.h264Bitrate); err != nil {
			fmt.Fprintf(os.Stderr, "Uji H.264 gagal: %v\n", err)
			os.Exit(1)
		}
	case modeService:
		setupFileLog()
		if err := runService(opts.aspect, opts.maxHeight, opts.control, opts.files, opts.filesRoots, opts.filesMaxMB); err != nil {
			log.Fatalf("service: %v", err)
		}
	case modeSessionWorker:
		setupFileLog()
		if err := checkSessionWorker(); err != nil {
			log.Fatalf("session-worker: %v", err)
		}
		password, err := resolvePassword(passwordSources{
			getenv:     os.Getenv,
			loadConfig: loadPasswordConfig,
			// Worker tersembunyi: tidak ada prompt.
		})
		if err != nil {
			log.Fatalf("session-worker: %v", err)
		}
		log.Printf("session worker mulai")
		if err := runServer(opts.addr, password, opts.aspect, opts.maxHeight, opts.control, opts.files, opts.filesRoots, opts.filesMaxMB); err != nil {
			log.Fatalf("session-worker: %v", err)
		}
	default: // modeConsole
		password, err := resolvePassword(passwordSources{
			getenv:     os.Getenv,
			loadConfig: loadPasswordConfig,
			prompt: func() (string, error) {
				fmt.Print("Buat kata sandi Veil Defender (6-8 karakter): ")
				return readPasswordLine(os.Stdin)
			},
		})
		if err != nil {
			log.Fatalf("konsol: %v", err)
		}
		fmt.Println("Mode konsol. Tekan Ctrl+C untuk berhenti.")
		if err := runServer(opts.addr, password, opts.aspect, opts.maxHeight, opts.control, opts.files, opts.filesRoots, opts.filesMaxMB); err != nil {
			log.Fatalf("konsol: %v", err)
		}
	}
}

// runSetPassword membaca kata sandi dari stdin (bukan argumen, agar tidak
// terlihat di daftar proses) lalu menyimpannya terenkripsi DPAPI.
func runSetPassword(stdin io.Reader) error {
	password, err := readPasswordLine(stdin)
	if err != nil {
		return fmt.Errorf("baca kata sandi dari stdin: %w", err)
	}
	if warning, err := validatePassword(password); err != nil {
		return err
	} else if warning != "" {
		fmt.Fprintf(os.Stderr, "Catatan: %s.\n", warning)
	}
	return savePasswordConfig(password)
}

// setupFileLog mengarahkan log ke %ProgramData%\VeilDefender\veildefender.log
// untuk mode service/worker yang tidak punya konsol. Bila berkas tidak bisa
// dibuka (mis. ACL), log dibuang diam-diam agar proses tetap jalan.
func setupFileLog() {
	if runtime.GOOS != "windows" {
		return
	}
	path := logPathFromEnv(os.Getenv)
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		log.SetOutput(io.Discard)
		return
	}
	f, err := os.OpenFile(path, os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0o644)
	if err != nil {
		log.SetOutput(io.Discard)
		return
	}
	// Berkas sengaja tidak ditutup: dipakai sepanjang umur proses.
	log.SetOutput(f)
}
