package main

import "testing"

func TestParseAspect(t *testing.T) {
	a, err := parseAspect("20:9")
	if err != nil || a.w != 20 || a.h != 9 {
		t.Fatalf("20:9 -> %+v, %v", a, err)
	}
	if got := a.targetWidth(720); got != 1600 {
		t.Fatalf("targetWidth(720) = %d, mau 1600", got)
	}
	off, err := parseAspect("off")
	if err != nil || off.enabled() {
		t.Fatalf("off -> %+v, %v", off, err)
	}
	for _, bad := range []string{"", "20", "0:9", "a:b", "20:0"} {
		if _, err := parseAspect(bad); err == nil {
			t.Fatalf("%q seharusnya galat", bad)
		}
	}
}

func TestStretchFrame(t *testing.T) {
	src := &frame{width: 4, height: 2, pixels: make([]byte, 4*2*4)}
	for i := range src.pixels {
		src.pixels[i] = byte(i)
	}
	dst := stretchFrame(src, 8)
	if dst.width != 8 || dst.height != 2 || len(dst.pixels) != 8*2*4 {
		t.Fatalf("ukuran hasil %dx%d len %d", dst.width, dst.height, len(dst.pixels))
	}
	// Ujung kiri harus sama dengan piksel pertama sumber.
	if dst.pixels[0] != src.pixels[0] {
		t.Fatalf("piksel kiri %d, mau %d", dst.pixels[0], src.pixels[0])
	}
	if same := stretchFrame(src, 4); same != src {
		t.Fatal("lebar sama harus mengembalikan frame asli")
	}
}

func TestWrapCapture(t *testing.T) {
	capture := func() (*captured, error) {
		return &captured{frame: &frame{width: 1280, height: 720, pixels: make([]byte, 1280*720*4)}}, nil
	}
	c, err := wrapCapture(capture, aspectRatio{w: 20, h: 9}, 0)()
	if err != nil || c.frame.width != 1600 || c.frame.height != 720 {
		t.Fatalf("hasil %v %v", c, err)
	}
	c, err = wrapCapture(capture, aspectOff, 0)()
	if err != nil || c.frame.width != 1280 {
		t.Fatalf("off hasil %v %v", c, err)
	}
}
