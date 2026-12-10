package main

import (
	"bytes"
	"compress/zlib"
	"encoding/binary"
	"io"
	"testing"
)

func TestZrleRectRoundTrip(t *testing.T) {
	width, height := 70, 65
	pixels := make([]byte, width*height*4)
	for i := range pixels {
		pixels[i] = byte(i % 251)
	}
	current := &frame{width: width, height: height, pixels: pixels}
	var out bytes.Buffer
	enc := newZrleEncoder()
	if err := enc.writeRect(&out, current, rect{0, 0, width, height}); err != nil {
		t.Fatal(err)
	}
	length := binary.BigEndian.Uint32(out.Next(4))
	if int(length) != out.Len() {
		t.Fatalf("panjang %d isi %d", length, out.Len())
	}
	zr, err := zlib.NewReader(&out)
	if err != nil {
		t.Fatal(err)
	}
	// 4 tile: 64x64, 6x64, 64x1, 6x1; tiap tile 1 byte subencoding + CPIXEL.
	// Aliran zlib Veilmaster tidak ditutup tiap rectangle, jadi baca sejumlah
	// byte yang diharapkan, bukan sampai EOF.
	want := 4 + (64*64+6*64+64*1+6*1)*3
	raw := make([]byte, want)
	if _, err := io.ReadFull(zr, raw); err != nil {
		t.Fatal(err)
	}
	if raw[0] != 0 {
		t.Fatalf("subencoding %d", raw[0])
	}
	// CPIXEL pertama = BGR piksel pertama.
	if raw[1] != pixels[0] || raw[2] != pixels[1] || raw[3] != pixels[2] {
		t.Fatal("cpixel pertama tidak sama")
	}
}

func TestZrleSolidAndPaletteAreTiny(t *testing.T) {
	// Tile latar putih dengan sedikit piksel hitam, seperti halaman teks.
	width, height := 128, 64
	pixels := make([]byte, width*height*4)
	for i := range pixels {
		pixels[i] = 255
	}
	for y := 10; y < 20; y++ {
		for x := 10; x < 60; x++ {
			i := (y*width + x) * 4
			pixels[i], pixels[i+1], pixels[i+2] = 0, 0, 0
		}
	}
	current := &frame{width: width, height: height, pixels: pixels}
	var out bytes.Buffer
	enc := newZrleEncoder()
	if err := enc.writeRect(&out, current, rect{0, 0, width, height}); err != nil {
		t.Fatal(err)
	}
	// Raw akan 128*64*3 = 24576 byte sebelum zlib; palet harus jauh di bawah.
	if out.Len() > 2000 {
		t.Fatalf("hasil %d byte, terlalu besar untuk tile teks", out.Len())
	}
}
