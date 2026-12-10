//go:build windows

package main

import (
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"syscall"
	"unsafe"
)

// Enkripsi kata sandi memakai DPAPI (crypt32.dll) machine-scope:
// blob hanya bisa dibuka di komputer yang sama. Perhatian: DPAPI
// machine-scope bisa dibuka proses lokal mana pun yang bisa membaca
// berkasnya, jadi installer membatasi ACL folder data dan berkas config
// (SYSTEM/Administrator penuh, Users hanya baca agar session worker yang
// berjalan sebagai pengguna bisa membacanya).

var (
	crypt32                = syscall.NewLazyDLL("crypt32.dll")
	kernel32               = syscall.NewLazyDLL("kernel32.dll")
	procCryptProtectData   = crypt32.NewProc("CryptProtectData")
	procCryptUnprotectData = crypt32.NewProc("CryptUnprotectData")
	procLocalFree          = kernel32.NewProc("LocalFree")
)

const (
	cryptProtectUIForbidden  = 0x1
	cryptProtectLocalMachine = 0x4
)

// dpapiEntropy adalah entropi tambahan tetap pengikat aplikasi.
// Ini bukan rahasia; tujuannya hanya agar blob tidak tertukar aplikasi lain.
var dpapiEntropy = []byte("VeilDefender config v1")

type dataBlob struct {
	cbData uint32
	pbData *byte
}

func blobFromBytes(b []byte) dataBlob {
	if len(b) == 0 {
		return dataBlob{}
	}
	return dataBlob{cbData: uint32(len(b)), pbData: &b[0]}
}

func (b *dataBlob) bytes() []byte {
	if b.cbData == 0 || b.pbData == nil {
		return nil
	}
	return append([]byte(nil), unsafe.Slice(b.pbData, int(b.cbData))...)
}

func (b *dataBlob) free() {
	if b.pbData != nil {
		procLocalFree.Call(uintptr(unsafe.Pointer(b.pbData)))
		b.pbData = nil
		b.cbData = 0
	}
}

func dpapiProtect(plain []byte) ([]byte, error) {
	in := blobFromBytes(plain)
	entropy := blobFromBytes(dpapiEntropy)
	var out dataBlob
	desc, err := syscall.UTF16PtrFromString(appName)
	if err != nil {
		return nil, err
	}
	r, _, callErr := procCryptProtectData.Call(
		uintptr(unsafe.Pointer(&in)),
		uintptr(unsafe.Pointer(desc)),
		uintptr(unsafe.Pointer(&entropy)),
		0, // pvReserved
		0, // pPromptStruct
		cryptProtectLocalMachine|cryptProtectUIForbidden,
		uintptr(unsafe.Pointer(&out)),
	)
	if r == 0 {
		return nil, fmt.Errorf("CryptProtectData gagal: %w", callErr)
	}
	defer out.free()
	return out.bytes(), nil
}

func dpapiUnprotect(blob []byte) ([]byte, error) {
	in := blobFromBytes(blob)
	entropy := blobFromBytes(dpapiEntropy)
	var out dataBlob
	r, _, callErr := procCryptUnprotectData.Call(
		uintptr(unsafe.Pointer(&in)),
		0, // ppszDataDescr
		uintptr(unsafe.Pointer(&entropy)),
		0, // pvReserved
		0, // pPromptStruct
		cryptProtectUIForbidden,
		uintptr(unsafe.Pointer(&out)),
	)
	if r == 0 {
		return nil, fmt.Errorf("CryptUnprotectData gagal: %w", callErr)
	}
	defer out.free()
	return out.bytes(), nil
}

// savePasswordConfig mengenkripsi kata sandi dan menulisnya atomik ke
// %ProgramData%\VeilDefender\config.dat.
func savePasswordConfig(password string) error {
	blob, err := dpapiProtect([]byte(password))
	if err != nil {
		return err
	}
	dir := configDirFromEnv(os.Getenv)
	if err := os.MkdirAll(dir, 0o755); err != nil {
		return fmt.Errorf("buat folder data: %w", err)
	}
	path := configPathFromEnv(os.Getenv)
	tmp := path + ".tmp"
	if err := os.WriteFile(tmp, encodeConfig(blob), 0o600); err != nil {
		return fmt.Errorf("tulis konfigurasi: %w", err)
	}
	if err := os.Rename(tmp, path); err != nil {
		_ = os.Remove(tmp)
		return fmt.Errorf("pindah konfigurasi: %w", err)
	}
	return nil
}

// loadPasswordConfig membaca dan membuka kata sandi dari config.dat.
// Berkas belum ada bukan galat: mengembalikan ("", nil).
func loadPasswordConfig() (string, error) {
	path := configPathFromEnv(os.Getenv)
	data, err := os.ReadFile(path)
	if errors.Is(err, os.ErrNotExist) {
		return "", nil
	}
	if err != nil {
		return "", fmt.Errorf("baca konfigurasi %s: %w", filepath.Base(path), err)
	}
	blob, err := decodeConfig(data)
	if err != nil {
		return "", err
	}
	plain, err := dpapiUnprotect(blob)
	if err != nil {
		return "", err
	}
	return string(plain), nil
}
