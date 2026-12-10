//go:build !windows

package main

// Stub non-Windows: injeksi input hanya ada di Windows.
type inputInjector struct{ sentW, sentH int }

func newInputInjector(sentW, sentH int) *inputInjector {
	return &inputInjector{sentW: sentW, sentH: sentH}
}
func (in *inputInjector) pointer(mask byte, px, py int) {}
func (in *inputInjector) key(keysym uint32, down bool)  {}
