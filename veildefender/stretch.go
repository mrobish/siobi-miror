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
// perbandingan tujuan sebelum dikirim ke klien. Info perubahan DXGI
// ikut diskalakan ke koordinat gambar kiriman.
func wrapCapture(capture captureFunc, aspect aspectRatio, maxHeight int) captureFunc {
	if !aspect.enabled() && maxHeight <= 0 {
		return capture
	}
	var mu sync.Mutex
	var lastNative, lastStretched *frame
	return func() (*captured, error) {
		cap, err := capture()
		if err != nil || cap == nil || cap.frame == nil {
			return cap, err
		}
		f := cap.frame
		mu.Lock()
		defer mu.Unlock()
		if cap.unchanged && lastStretched != nil {
			return &captured{frame: lastStretched, hasMeta: cap.hasMeta, unchanged: true}, nil
		}
		if !cap.hasMeta && lastNative != nil && lastNative.width == f.width && lastNative.height == f.height &&
			bytes.Equal(lastNative.pixels, f.pixels) {
			return &captured{frame: lastStretched, unchanged: true}, nil
		}
		targetH := f.height
		if maxHeight > 0 && targetH > maxHeight {
			targetH = maxHeight
		}
		targetW := f.width
		if aspect.enabled() {
			targetW = aspect.targetWidth(targetH)
		} else if targetH != f.height {
			targetW = f.width * targetH / f.height
		}
		stretched := scaleFrame(f, targetW, targetH)
		lastNative, lastStretched = f, stretched
		out := &captured{frame: stretched, hasMeta: cap.hasMeta, unchanged: cap.unchanged}
		if cap.hasMeta {
			scaleX := float64(targetW) / float64(f.width)
			scaleY := float64(targetH) / float64(f.height)
			scaleRect := func(rc rect) rect {
				x0 := int(float64(rc.x) * scaleX)
				y0 := int(float64(rc.y) * scaleY)
				x1 := int(float64(rc.x+rc.w)*scaleX + 0.999)
				y1 := int(float64(rc.y+rc.h)*scaleY + 0.999)
				return rect{x0, y0, x1 - x0, y1 - y0}
			}
			for _, rc := range cap.dirty {
				out.dirty = append(out.dirty, scaleRect(rc))
			}
			for _, m := range cap.moves {
				out.moves = append(out.moves, moveRect{
					srcX: int(float64(m.srcX) * scaleX),
					srcY: int(float64(m.srcY) * scaleY),
					dst:  scaleRect(m.dst),
				})
			}
		}
		return out, nil
	}
}

// scaleFrame mengubah ukuran frame ke targetW x targetH dengan bilinear
// dua arah, paralel per pita baris. Dipakai membatasi tinggi kiriman agar
// tangkapan, perbandingan, dan pemadatan semuanya ringan, sambil menjaga
// perbandingan layar klien.
func scaleFrame(src *frame, targetW, targetH int) *frame {
	if src == nil || targetW <= 0 || targetH <= 0 {
		return src
	}
	if targetW == src.width && targetH == src.height {
		return src
	}
	if targetH == src.height {
		return stretchFrame(src, targetW)
	}
	dst := &frame{width: targetW, height: targetH, pixels: make([]byte, targetW*targetH*4)}
	scaleY := float64(src.height) / float64(targetH)
	// Peta mendatar fixed-point 8 bit, dihitung sekali untuk semua baris.
	type xmap struct {
		x0, x1 int
		frac   int // 0..255
	}
	xmaps := make([]xmap, targetW)
	for x := 0; x < targetW; x++ {
		pos := (float64(x)+0.5)*float64(src.width)/float64(targetW) - 0.5
		x0 := int(pos)
		frac := int((pos - float64(x0)) * 256)
		if pos < 0 {
			x0, frac = 0, 0
		}
		if x0 >= src.width-1 {
			x0, frac = src.width-1, 0
		}
		xmaps[x] = xmap{x0, min(x0+1, src.width-1), frac}
	}
	workers := runtime.NumCPU()
	if workers > 8 {
		workers = 8
	}
	if targetH < 256 {
		workers = 1
	}
	var wg sync.WaitGroup
	band := (targetH + workers - 1) / workers
	for start := 0; start < targetH; start += band {
		end := min(start+band, targetH)
		wg.Add(1)
		go func(start, end int) {
			defer wg.Done()
			for y := start; y < end; y++ {
				posY := (float64(y)+0.5)*scaleY - 0.5
				y0 := int(posY)
				fracY := posY - float64(y0)
				if posY < 0 {
					y0, fracY = 0, 0
				}
				if y0 >= src.height-1 {
					y0, fracY = src.height-1, 0
				}
				y1 := min(y0+1, src.height-1)
				row0 := src.pixels[y0*src.width*4:]
				row1 := src.pixels[y1*src.width*4:]
				dstRow := dst.pixels[y*targetW*4:]
				fracY8 := int(fracY * 256)
				for x := 0; x < targetW; x++ {
					m := xmaps[x]
					for c := 0; c < 4; c++ {
						top := int(row0[m.x0*4+c]) + (int(row0[m.x1*4+c])-int(row0[m.x0*4+c]))*m.frac/256
						bottom := int(row1[m.x0*4+c]) + (int(row1[m.x1*4+c])-int(row1[m.x0*4+c]))*m.frac/256
						dstRow[x*4+c] = byte(top + (bottom-top)*fracY8/256)
					}
				}
			}
		}(start, end)
	}
	wg.Wait()
	return dst
}
