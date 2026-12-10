package main

import (
	"bufio"
	"errors"
	"fmt"
	"io"
	"path/filepath"
	"strings"
)

// Berkas konfigurasi berisi kata sandi yang dienkripsi DPAPI machine-scope.
// Format: magic "VD1\n" diikuti blob DPAPI mentah.
const configMagic = "VD1\n"

// validatePassword memeriksa kata sandi. Autentikasi VNC klasik hanya
// memakai 8 byte pertama, jadi kata sandi lebih panjang dari 8 karakter
// diterima dengan peringatan, bukan ditolak.
func validatePassword(password string) (warning string, err error) {
	if len(password) < 6 {
		return "", errors.New("kata sandi minimal 6 karakter")
	}
	if len(password) > 8 {
		return "autentikasi VNC hanya memakai 8 karakter pertama kata sandi", nil
	}
	return "", nil
}

// readPasswordLine membaca satu baris kata sandi dari r (stdin), membuang
// hanya akhir baris CR/LF. Spasi di dalam kata sandi dipertahankan.
func readPasswordLine(r io.Reader) (string, error) {
	line, err := bufio.NewReader(r).ReadString('\n')
	if err != nil && line == "" {
		return "", err
	}
	return strings.TrimRight(line, "\r\n"), nil
}

// passwordSources adalah sumber kata sandi yang bisa diuji tanpa Windows.
type passwordSources struct {
	getenv     func(string) string
	loadConfig func() (string, error) // kata sandi dari config DPAPI
	prompt     func() (string, error) // nil bila tidak boleh bertanya (worker/service)
}

// resolvePassword mencari kata sandi dengan urutan:
//  1. berkas konfigurasi DPAPI (bila ada),
//  2. variabel lingkungan VEIL_DEFENDER_PASSWORD,
//  3. variabel lingkungan lama VEILMASTER_PASSWORD,
//  4. prompt (hanya mode konsol).
//
// loadConfig yang gagal karena berkas belum ada harus mengembalikan
// ("", nil) agar urutan lanjut ke sumber berikutnya; galat lain diteruskan.
func resolvePassword(src passwordSources) (string, error) {
	if src.loadConfig != nil {
		password, err := src.loadConfig()
		if err != nil {
			return "", err
		}
		if password != "" {
			return password, nil
		}
	}
	if src.getenv != nil {
		if password := src.getenv(envPassword); password != "" {
			return password, nil
		}
		if password := src.getenv(envPasswordVM); password != "" {
			return password, nil
		}
	}
	if src.prompt != nil {
		return src.prompt()
	}
	return "", errors.New("kata sandi belum diatur; jalankan installer atau VeilDefender.exe --set-password")
}

// configDirFromEnv menentukan folder data dari %ProgramData%.
func configDirFromEnv(getenv func(string) string) string {
	base := getenv("ProgramData")
	if base == "" {
		base = `C:\ProgramData`
	}
	return filepath.Join(base, "VeilDefender")
}

func configPathFromEnv(getenv func(string) string) string {
	return filepath.Join(configDirFromEnv(getenv), "config.dat")
}

func logPathFromEnv(getenv func(string) string) string {
	return filepath.Join(configDirFromEnv(getenv), "veildefender.log")
}

// encodeConfig membungkus blob terenkripsi dengan magic versi.
func encodeConfig(blob []byte) []byte {
	out := make([]byte, 0, len(configMagic)+len(blob))
	out = append(out, configMagic...)
	out = append(out, blob...)
	return out
}

// decodeConfig membuka bungkus encodeConfig.
func decodeConfig(data []byte) ([]byte, error) {
	if len(data) <= len(configMagic) || string(data[:len(configMagic)]) != configMagic {
		return nil, fmt.Errorf("format berkas konfigurasi tidak dikenal")
	}
	return data[len(configMagic):], nil
}
