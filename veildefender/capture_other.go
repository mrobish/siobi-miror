//go:build !windows

package main

import "errors"

// captureScreen hanya untuk build Windows. Berkas ini membuat tes protokol
// bisa jalan di Linux tanpa tangkapan layar sungguhan.
func captureScreen() (*captured, error) {
	return nil, errors.New("Veil Defender tahap ini hanya untuk Windows")
}
