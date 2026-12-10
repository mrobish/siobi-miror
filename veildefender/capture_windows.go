//go:build windows

package main

import (
	"fmt"
	"syscall"
	"unsafe"
)

var (
	user32                     = syscall.NewLazyDLL("user32.dll")
	gdi32                      = syscall.NewLazyDLL("gdi32.dll")
	procGetDC                  = user32.NewProc("GetDC")
	procReleaseDC              = user32.NewProc("ReleaseDC")
	procGetSystemMetrics       = user32.NewProc("GetSystemMetrics")
	procCreateCompatibleDC     = gdi32.NewProc("CreateCompatibleDC")
	procCreateCompatibleBitmap = gdi32.NewProc("CreateCompatibleBitmap")
	procSelectObject           = gdi32.NewProc("SelectObject")
	procBitBlt                 = gdi32.NewProc("BitBlt")
	procGetDIBits              = gdi32.NewProc("GetDIBits")
	procDeleteObject           = gdi32.NewProc("DeleteObject")
	procDeleteDC               = gdi32.NewProc("DeleteDC")
)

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

func captureScreen() (*frame, error) {
	width64, _, _ := procGetSystemMetrics.Call(0)  // SM_CXSCREEN
	height64, _, _ := procGetSystemMetrics.Call(1) // SM_CYSCREEN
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
	const captureBlt = 0x40000000
	ok, _, err := procBitBlt.Call(memDC, 0, 0, uintptr(width), uintptr(height), screenDC, 0, 0, srcCopy|captureBlt)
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
