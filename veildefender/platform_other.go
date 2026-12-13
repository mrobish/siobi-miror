//go:build !windows

package main

import "errors"

// Stub non-Windows: mode service, session worker, dan konfigurasi DPAPI
// hanya ada di Windows. Mode konsol tetap bisa dibangun dan dites
// protokolnya di Linux (capture layar akan mengembalikan galat).

var errWindowsOnly = errors.New("fitur ini hanya tersedia di Windows")

func savePasswordConfig(password string) error {
	return errors.New("--set-password (DPAPI): " + errWindowsOnly.Error())
}

func loadPasswordConfig() (string, error) {
	return "", nil
}

func runService(aspect aspectRatio, maxHeight int, control bool, files bool, filesRoots []string, filesMaxMB int64) error {
	return errors.New("--service (Windows Service): " + errWindowsOnly.Error())
}

func checkSessionWorker() error {
	return errors.New("--session-worker: " + errWindowsOnly.Error())
}
