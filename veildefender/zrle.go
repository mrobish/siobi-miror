package main

import (
	"bytes"
	"compress/zlib"
	"encoding/binary"
	"io"
)

// zrleEncoder mengirim rectangle ZRLE (encoding 16) dengan subencoding Raw.
// Satu aliran zlib dipakai sepanjang sambungan, sesuai RFB. Piksel dikirim
// sebagai CPIXEL 3 byte BGR karena formatnya 32bpp kedalaman 24.
type zrleEncoder struct {
	buf bytes.Buffer
	zw  *zlib.Writer
}

func newZrleEncoder() *zrleEncoder {
	e := &zrleEncoder{}
	e.zw, _ = zlib.NewWriterLevel(&e.buf, zlib.BestSpeed)
	return e
}

func (e *zrleEncoder) writeRect(w io.Writer, current *frame, rc rect) error {
	e.buf.Reset()
	// Tile ZRLE maksimal 64x64. Rectangle kita memang potongan 64x64,
	// kecuali layar penuh yang dipecah di sini.
	for ty := rc.y; ty < rc.y+rc.h; ty += 64 {
		th := min(64, rc.y+rc.h-ty)
		for tx := rc.x; tx < rc.x+rc.w; tx += 64 {
			tw := min(64, rc.x+rc.w-tx)
			if _, err := e.zw.Write([]byte{0}); err != nil { // subencoding Raw
				return err
			}
			for y := ty; y < ty+th; y++ {
				start := (y*current.width + tx) * 4
				row := current.pixels[start : start+tw*4]
				cpixel := make([]byte, 0, tw*3)
				for x := 0; x < tw; x++ {
					cpixel = append(cpixel, row[x*4], row[x*4+1], row[x*4+2])
				}
				if _, err := e.zw.Write(cpixel); err != nil {
					return err
				}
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
