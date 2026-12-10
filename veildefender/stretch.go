package main

import (
	"bytes"
	"fmt"
	"runtime"
	"strconv"
	"strings"
	"sync"
)

// Penuhi dari sisi server: frame tangkapan ditarik (stretch) ke perbandingan
// layar klien, misalnya 20:9 untuk HP, agar siobi miror lama yang menampilkan
// gambar utuh apa adanya langsung penuh tanpa hitam di sisi. Tinggi gambar
// dipertahankan, lebar disesuaikan. Desktop tetap utuh, hanya perbandingan
// gambar yang berubah, sama seperti mode Penuhi di klien.

type aspectRatio struct {
	w int
	h int
}

// aspectOff berarti kirim ukuran asli desktop tanpa tarikan.
var aspectOff = aspectRatio{}

func (a aspectRatio) enabled() bool { return a.w > 0 && a.h > 0 }

func (a aspectRatio) String() string {
	if !a.enabled() {
		return "off"
	}
	return fmt.Sprintf("%d:%d", a.w, a.h)
}

func parseAspect(s string) (aspectRatio, error) {
	s = strings.TrimSpace(strings.ToLower(s))
	if s == "off" || s == "asli" || s == "native" {
		return aspectOff, nil
	}
	parts := strings.Split(s, ":")
	if len(parts) != 2 {
		return aspectOff, fmt.Errorf("perbandingan harus bentuk W:H atau off, bukan %q", s)
	}
	w, errW := strconv.Atoi(strings.TrimSpace(parts[0]))
	h, errH := strconv.Atoi(strings.TrimSpace(parts[1]))
	if errW != nil || errH != nil || w <= 0 || h <= 0 || w > 100 || h > 100 {
		return aspectOff, fmt.Errorf("perbandingan tidak wajar: %q", s)
	}
	return aspectRatio{w: w, h: h}, nil
}

// targetWidth lebar gambar kiriman untuk tinggi tertentu.
func (a aspectRatio) targetWidth(height int) int {
	if !a.enabled() || height <= 0 {
		return 0
	}
	w := (height*a.w + a.h/2) / a.h
	if w < 1 {
		w = 1
	}
	return w
}

// stretchFrame menarik frame ke lebar target dengan interpolasi bilinear
// mendatar. Tinggi tidak berubah. Bila lebar target sama dengan aslinya,
// frame dikembalikan apa adanya.
func stretchFrame(src *frame, targetW int) *frame {
	if src == nil || targetW <= 0 || targetW == src.width {
		return src
	}
	dst := &frame{width: targetW, height: src.height, pixels: make([]byte, targetW*src.height*4)}
	scale := float64(src.width) / float64(targetW)
	workers := runtime.NumCPU()
	if workers > 8 {
		workers = 8
	}
	if src.height < 256 {
		workers = 1
	}
	var wg sync.WaitGroup
	band := (src.height + workers - 1) / workers
	for start := 0; start < src.height; start += band {
		end := min(start+band, src.height)
		wg.Add(1)
		go func(start, end int) {
			defer wg.Done()
			for y := start; y < end; y++ {
				srcRow := src.pixels[y*src.width*4:]
				dstRow := dst.pixels[y*targetW*4:]
				for x := 0; x < targetW; x++ {
					// Posisi sumber di tengah piksel tujuan.
					pos := (float64(x)+0.5)*scale - 0.5
					x0 := int(pos)
					frac := pos - float64(x0)
					if pos < 0 {
						x0 = 0
						frac = 0
					}
					if x0 >= src.width-1 {
						x0 = src.width - 1
						frac = 0
					}
					x1 := x0 + 1
					if x1 >= src.width {
						x1 = src.width - 1
					}
					for c := 0; c < 4; c++ {
						a := float64(srcRow[x0*4+c])
						b := float64(srcRow[x1*4+c])
						dstRow[x*4+c] = byte(a + (b-a)*frac + 0.5)
					}
				}
			}
		}(start, end)
	}
	wg.Wait()
	return dst
}

// wrapCapture membungkus fungsi tangkap agar hasilnya ditarik ke
// perbandingan tujuan sebelum dikirim ke klien.
func wrapCapture(capture captureFunc, aspect aspectRatio) captureFunc {
	if !aspect.enabled() {
		return capture
	}
	// Cache frame terakhir: layar diam tidak perlu ditarik ulang,
	// dan frame yang sama membuat perbandingan berikutnya sekejap.
	var mu sync.Mutex
	var lastNative, lastStretched *frame
	return func() (*frame, error) {
		f, err := capture()
		if err != nil || f == nil {
			return f, err
		}
		mu.Lock()
		defer mu.Unlock()
		if lastNative != nil && lastNative.width == f.width && lastNative.height == f.height &&
			bytes.Equal(lastNative.pixels, f.pixels) {
			return lastStretched, nil
		}
		stretched := stretchFrame(f, aspect.targetWidth(f.height))
		lastNative, lastStretched = f, stretched
		return stretched, nil
	}
}
