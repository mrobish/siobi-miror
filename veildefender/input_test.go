package main

import "testing"

func TestMapPointer(t *testing.T) {
	// Kiriman 1920x864 dari desktop 1280x720 di titik asal 0,0.
	b := desktopBounds{0, 0, 1280, 720}
	if x, y := mapPointer(0, 0, 1920, 864, b); x != 0 || y != 0 {
		t.Fatalf("sudut kiri atas = %d,%d", x, y)
	}
	if x, y := mapPointer(1919, 863, 1920, 864, b); x != 1279 || y != 719 {
		t.Fatalf("sudut kanan bawah = %d,%d", x, y)
	}
	if x, y := mapPointer(960, 432, 1920, 864, b); x != 640 || y != 360 {
		t.Fatalf("tengah = %d,%d", x, y)
	}
	// Offset virtual screen negatif (monitor kedua di kiri).
	b2 := desktopBounds{-1280, 0, 2560, 720}
	if x, _ := mapPointer(0, 0, 1920, 864, b2); x != -1280 {
		t.Fatalf("offset negatif = %d", x)
	}
	// Di luar batas dijepit.
	if x, y := mapPointer(99999, -5, 1920, 864, b); x != 1279 || y != 0 {
		t.Fatalf("jepit = %d,%d", x, y)
	}
}

func TestDiffButtons(t *testing.T) {
	acts := diffButtons(0, btnLeft)
	if len(acts) != 1 || acts[0].kind != "left-down" {
		t.Fatalf("klik kiri: %+v", acts)
	}
	acts = diffButtons(btnLeft, 0)
	if len(acts) != 1 || acts[0].kind != "left-up" {
		t.Fatalf("lepas kiri: %+v", acts)
	}
	acts = diffButtons(0, btnWheelD)
	if len(acts) != 1 || acts[0].kind != "wheel-v" || acts[0].delta != -120 {
		t.Fatalf("roda bawah: %+v", acts)
	}
	if acts := diffButtons(btnWheelD, btnWheelD); len(acts) != 0 {
		t.Fatalf("roda ditahan tidak mengulang: %+v", acts)
	}
	if acts := diffButtons(btnLeft, btnLeft); len(acts) != 0 {
		t.Fatalf("tanpa perubahan: %+v", acts)
	}
}

func TestKeysymToVK(t *testing.T) {
	cases := []struct {
		ks       uint32
		vk       uint16
		extended bool
		unicode  rune
	}{
		{'a', 'A', false, 0}, {'Z', 'Z', false, 0}, {'5', '5', false, 0},
		{0xffbe, 0x70, false, 0}, // F1
		{0xffc9, 0x7b, false, 0}, // F12
		{0xff0d, 0x0d, false, 0}, // Return
		{0xff51, 0x25, true, 0},  // Left
		{0xffe3, 0xa2, false, 0}, // Control_L
		{0xffeb, 0x5b, true, 0},  // Super_L
		{'-', 0xbd, false, 0}, {'?', 0xbf, false, 0},
		{0x01000000 + 0x20ac, 0, false, '€'}, // unicode langsung
		{0xe9, 0, false, 'é'},                // Latin-1 tercetak
	}
	for _, c := range cases {
		a := keysymToVK(c.ks)
		if !a.ok || a.vk != c.vk || a.extended != c.extended || a.unicode != c.unicode {
			t.Fatalf("keysym %#x = %+v, mau vk=%#x ext=%v uni=%q", c.ks, a, c.vk, c.extended, c.unicode)
		}
	}
	if a := keysymToVK(0xff00); a.ok {
		t.Fatalf("keysym tak dikenal harus tidak ok: %+v", a)
	}
}
