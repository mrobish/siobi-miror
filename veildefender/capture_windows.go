//go:build windows

package main

import (
	"fmt"
	"sync"
	"syscall"
	"unsafe"
)

var (
	user32                            = syscall.NewLazyDLL("user32.dll")
	gdi32                             = syscall.NewLazyDLL("gdi32.dll")
	procGetDC                         = user32.NewProc("GetDC")
	procReleaseDC                     = user32.NewProc("ReleaseDC")
	procGetSystemMetrics              = user32.NewProc("GetSystemMetrics")
	procCreateCompatibleDC            = gdi32.NewProc("CreateCompatibleDC")
	procCreateCompatibleBitmap        = gdi32.NewProc("CreateCompatibleBitmap")
	procSelectObject                  = gdi32.NewProc("SelectObject")
	procBitBlt                        = gdi32.NewProc("BitBlt")
	procGetDIBits                     = gdi32.NewProc("GetDIBits")
	procDeleteObject                  = gdi32.NewProc("DeleteObject")
	procDeleteDC                      = gdi32.NewProc("DeleteDC")
	procSetProcessDpiAwarenessContext = user32.NewProc("SetProcessDpiAwarenessContext")
	procSetProcessDPIAware            = user32.NewProc("SetProcessDPIAware")
)

var dpiOnce sync.Once

// ensureDpiAwareness membuat proses sadar skala tampilan Windows
// (per-monitor v2). Tanpa ini, pada layar berskala 125%/150% Windows
// memberi ukuran virtual yang lebih kecil dari layar fisik, sehingga
// tangkapan tidak sama dengan desktop sebenarnya seperti TightVNC.
func ensureDpiAwareness() {
	dpiOnce.Do(func() {
		const perMonitorAwareV2 = ^uintptr(3) // DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2 = -4
		if err := procSetProcessDpiAwarenessContext.Find(); err == nil {
			if ok, _, _ := procSetProcessDpiAwarenessContext.Call(perMonitorAwareV2); ok != 0 {
				return
			}
		}
		procSetProcessDPIAware.Call()
	})
}

type bitmapInfoHeader struct {
	Size          uint32
	Width         int32
	Height        int32
	Planes        uint16
	BitCount      uint16
	Compression   uint32
	SizeImage     uint32
	XPelsPerMeter int32
	YPelsPerMeter int32
	ClrUsed       uint32
	ClrImportant  uint32
}

// captureScreen mencoba DXGI dulu, kembali ke GDI bila tidak tersedia.
func captureScreen() (*captured, error) {
	if captureMode != "gdi" {
		if cap, err := captureDXGI(); err == nil {
			return cap, nil
		} else if captureMode == "dxgi" {
			return nil, err
		}
	}
	f, err := captureGDI()
	if err != nil {
		return nil, err
	}
	return &captured{frame: f}, nil
}

func captureGDI() (*frame, error) {
	ensureDpiAwareness()
	// Layar virtual: seluruh desktop fisik, termasuk monitor tambahan,
	// dengan titik asal yang bisa negatif di kiri/atas monitor utama.
	x64, _, _ := procGetSystemMetrics.Call(76)      // SM_XVIRTUALSCREEN
	y64, _, _ := procGetSystemMetrics.Call(77)      // SM_YVIRTUALSCREEN
	width64, _, _ := procGetSystemMetrics.Call(78)  // SM_CXVIRTUALSCREEN
	height64, _, _ := procGetSystemMetrics.Call(79) // SM_CYVIRTUALSCREEN
	originX, originY := int(int32(x64)), int(int32(y64))
	width, height := int(width64), int(height64)
	if width <= 0 || height <= 0 {
		return nil, fmt.Errorf("ukuran layar tidak terbaca: %dx%d", width, height)
	}

	screenDC, _, err := procGetDC.Call(0)
	if screenDC == 0 {
		return nil, fmt.Errorf("GetDC gagal: %v", err)
	}
	defer procReleaseDC.Call(0, screenDC)

	memDC, _, err := procCreateCompatibleDC.Call(screenDC)
	if memDC == 0 {
		return nil, fmt.Errorf("CreateCompatibleDC gagal: %v", err)
	}
	defer procDeleteDC.Call(memDC)

	bitmap, _, err := procCreateCompatibleBitmap.Call(screenDC, uintptr(width), uintptr(height))
	if bitmap == 0 {
		return nil, fmt.Errorf("CreateCompatibleBitmap gagal: %v", err)
	}
	defer procDeleteObject.Call(bitmap)

	old, _, _ := procSelectObject.Call(memDC, bitmap)
	defer procSelectObject.Call(memDC, old)

	const srcCopy = 0x00CC0020
	// Tanpa CAPTUREBLT: flag itu membuat kursor fisik Windows
	// berkedip setiap tangkapan. Jendela berlapis (layered) yang
	// hilang karenanya adalah pertukaran yang lebih baik.
	ok, _, err := procBitBlt.Call(memDC, 0, 0, uintptr(width), uintptr(height), screenDC, uintptr(int32(originX)), uintptr(int32(originY)), srcCopy)
	if ok == 0 {
		return nil, fmt.Errorf("BitBlt gagal: %v", err)
	}

	pixels := make([]byte, width*height*4)
	header := bitmapInfoHeader{
		Size:        40,
		Width:       int32(width),
		Height:      int32(-height), // top-down
		Planes:      1,
		BitCount:    32,
		Compression: 0, // BI_RGB
	}
	lines, _, err := procGetDIBits.Call(
		memDC,
		bitmap,
		0,
		uintptr(height),
		uintptr(unsafe.Pointer(&pixels[0])),
		uintptr(unsafe.Pointer(&header)),
		0, // DIB_RGB_COLORS
	)
	if int(lines) != height {
		return nil, fmt.Errorf("GetDIBits membaca %d dari %d baris: %v", lines, height, err)
	}
	return &frame{width: width, height: height, pixels: pixels}, nil
}
