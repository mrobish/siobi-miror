package main

import (
	"bytes"
	"compress/zlib"
	"encoding/binary"
	"io"
)

// zrleEncoder mengirim rectangle ZRLE (encoding 16). Satu aliran zlib
// dipakai sepanjang sambungan, sesuai RFB. Piksel dikirim sebagai CPIXEL
// 3 byte BGR karena formatnya 32bpp kedalaman 24.
//
// Setiap tile 64x64 dipilihkan subencoding termurah:
//   - warna tunggal (1) untuk latar polos,
//   - palet terkemas (2..16) untuk teks/UI dengan sedikit warna,
//   - RLE polos (128) untuk gambar dengan run panjang,
//   - Raw (0) untuk sisanya (foto/gradien).
//
// Ini jauh lebih hemat daripada Raw semua tile, terutama saat scroll
// halaman teks: sebagian besar tile hanya berisi latar + huruf.
type zrleEncoder struct {
	buf    bytes.Buffer
	zw     *zlib.Writer
	cpixel []byte
}

func newZrleEncoder() *zrleEncoder {
	e := &zrleEncoder{}
	e.zw, _ = zlib.NewWriterLevel(&e.buf, zlib.HuffmanOnly)
	return e
}

func (e *zrleEncoder) writeRect(w io.Writer, current *frame, rc rect) error {
	e.buf.Reset()
	for ty := rc.y; ty < rc.y+rc.h; ty += 64 {
		th := min(64, rc.y+rc.h-ty)
		for tx := rc.x; tx < rc.x+rc.w; tx += 64 {
			tw := min(64, rc.x+rc.w-tx)
			if err := e.writeTile(current, tx, ty, tw, th); err != nil {
				return err
			}
		}
	}
	if err := e.zw.Flush(); err != nil {
		return err
	}
	if err := binary.Write(w, binary.BigEndian, uint32(e.buf.Len())); err != nil {
		return err
	}
	_, err := w.Write(e.buf.Bytes())
	return err
}

func pixelAt(f *frame, x, y int) uint32 {
	i := (y*f.width + x) * 4
	return uint32(f.pixels[i]) | uint32(f.pixels[i+1])<<8 | uint32(f.pixels[i+2])<<16
}

func (e *zrleEncoder) writeCpixel(p uint32) error {
	_, err := e.zw.Write([]byte{byte(p), byte(p >> 8), byte(p >> 16)})
	return err
}

func (e *zrleEncoder) writeTile(f *frame, tx, ty, tw, th int) error {
	// Kumpulkan warna unik sampai batas palet; sekalian hitung run.
	palette := make([]uint32, 0, 17)
	indexOf := func(p uint32) int {
		for i, c := range palette {
			if c == p {
				return i
			}
		}
		return -1
	}
	runs := 0
	var prev uint32
	first := true
	for y := ty; y < ty+th; y++ {
		for x := tx; x < tx+tw; x++ {
			p := pixelAt(f, x, y)
			if first || p != prev {
				runs++
				prev = p
				first = false
			}
			if len(palette) <= 16 && indexOf(p) < 0 {
				palette = append(palette, p)
			}
		}
	}

	switch {
	case len(palette) == 1:
		// Warna tunggal.
		if _, err := e.zw.Write([]byte{1}); err != nil {
			return err
		}
		return e.writeCpixel(palette[0])
	case len(palette) <= 16:
		// Palet terkemas.
		if _, err := e.zw.Write([]byte{byte(len(palette))}); err != nil {
			return err
		}
		for _, p := range palette {
			if err := e.writeCpixel(p); err != nil {
				return err
			}
		}
		bits := 1
		if len(palette) > 2 {
			bits = 2
		}
		if len(palette) > 4 {
			bits = 4
		}
		perByte := 8 / bits
		for y := ty; y < ty+th; y++ {
			for x := tx; x < tx+tw; x += perByte {
				var b byte
				for i := 0; i < perByte; i++ {
					xx := x + i
					if xx >= tx+tw {
						break
					}
					shift := uint(8 - bits*(i+1))
					b |= byte(indexOf(pixelAt(f, xx, y))) << shift
				}
				if _, err := e.zw.Write([]byte{b}); err != nil {
					return err
				}
			}
		}
		return nil
	case runs*2 < tw*th:
		// RLE polos: tiap run = CPIXEL + panjang-1 dalam byte 255-an.
		if _, err := e.zw.Write([]byte{128}); err != nil {
			return err
		}
		var runPixel uint32
		runLen := 0
		flush := func() error {
			if runLen == 0 {
				return nil
			}
			if err := e.writeCpixel(runPixel); err != nil {
				return err
			}
			rest := runLen - 1
			for rest >= 255 {
				if _, err := e.zw.Write([]byte{255}); err != nil {
					return err
				}
				rest -= 255
			}
			_, err := e.zw.Write([]byte{byte(rest)})
			return err
		}
		for y := ty; y < ty+th; y++ {
			for x := tx; x < tx+tw; x++ {
				p := pixelAt(f, x, y)
				if runLen > 0 && p == runPixel {
					runLen++
					continue
				}
				if err := flush(); err != nil {
					return err
				}
				runPixel = p
				runLen = 1
			}
		}
		return flush()
	default:
		// Raw.
		if _, err := e.zw.Write([]byte{0}); err != nil {
			return err
		}
		if cap(e.cpixel) < tw*th*3 {
			e.cpixel = make([]byte, 0, tw*th*3)
		}
		e.cpixel = e.cpixel[:0]
		for y := ty; y < ty+th; y++ {
			start := (y*f.width + tx) * 4
			row := f.pixels[start : start+tw*4]
			for x := 0; x < tw; x++ {
				e.cpixel = append(e.cpixel, row[x*4], row[x*4+1], row[x*4+2])
			}
		}
		_, err := e.zw.Write(e.cpixel)
		return err
	}
}
