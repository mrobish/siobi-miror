package main

import "testing"

func makeFrame(width, height int, seed func(y int) byte) *frame {
	pixels := make([]byte, width*height*4)
	for y := 0; y < height; y++ {
		for x := 0; x < width; x++ {
			i := (y*width + x) * 4
			pixels[i] = seed(y)
			pixels[i+1] = byte(x)
			pixels[i+2] = seed(y) ^ byte(x)
			pixels[i+3] = 255
		}
	}
	return &frame{width: width, height: height, pixels: pixels}
}

func TestDetectScrollUp(t *testing.T) {
	// Halaman digeser ke atas 40 baris: baris y sekarang = baris y+40 lama.
	previous := makeFrame(64, 256, func(y int) byte { return byte(y) })
	current := makeFrame(64, 256, func(y int) byte {
		if y+40 < 256 {
			return byte(y + 40)
		}
		return 0xEE
	})
	if dy := detectScroll(previous, current); dy != -40 {
		t.Fatalf("dy=%d, mau -40", dy)
	}
}

func TestDetectScrollDown(t *testing.T) {
	previous := makeFrame(64, 256, func(y int) byte { return byte(y) })
	current := makeFrame(64, 256, func(y int) byte {
		if y >= 30 {
			return byte(y - 30)
		}
		return 0xEE
	})
	if dy := detectScroll(previous, current); dy != 30 {
		t.Fatalf("dy=%d, mau 30", dy)
	}
}

func TestDetectScrollNone(t *testing.T) {
	previous := makeFrame(64, 256, func(y int) byte { return byte(y) })
	current := makeFrame(64, 256, func(y int) byte { return byte(255 - y) })
	if dy := detectScroll(previous, current); dy != 0 {
		t.Fatalf("dy=%d, mau 0", dy)
	}
	if dy := detectScroll(previous, previous); dy != 0 {
		t.Fatalf("frame sama dy=%d, mau 0", dy)
	}
}

func TestShiftedFrameAndCopyRect(t *testing.T) {
	f := makeFrame(8, 10, func(y int) byte { return byte(y) })
	shifted := shiftedFrame(f, -3)
	// Baris 0 hasil geser = baris 3 asli.
	if shifted.pixels[0] != 3 {
		t.Fatalf("baris0=%d mau 3", shifted.pixels[0])
	}
	dst, srcX, srcY := copyRectFor(f, -3)
	if dst != (rect{0, 0, 8, 7}) || srcX != 0 || srcY != 3 {
		t.Fatalf("copyrect dst=%+v src=%d,%d", dst, srcX, srcY)
	}
	dst, srcX, srcY = copyRectFor(f, 3)
	if dst != (rect{0, 3, 8, 7}) || srcX != 0 || srcY != 0 {
		t.Fatalf("copyrect dst=%+v src=%d,%d", dst, srcX, srcY)
	}
}
