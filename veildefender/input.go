package main

// Pemetaan input klien (koordinat gambar kiriman + keysym X11) ke desktop
// asli dan virtual-key Windows. Platform-independent agar bisa dites;
// injeksi sungguhannya di input_windows.go (SendInput).

type desktopBounds struct{ x, y, w, h int }

// mapPointer mengubah koordinat gambar kiriman (sentW x sentH, hasil
// stretch/cap) kembali ke koordinat desktop asli termasuk offset
// virtual screen (bisa negatif).
func mapPointer(px, py, sentW, sentH int, b desktopBounds) (int, int) {
	if sentW <= 0 || sentH <= 0 || b.w <= 0 || b.h <= 0 {
		return b.x, b.y
	}
	px = clampInt(px, 0, sentW-1)
	py = clampInt(py, 0, sentH-1)
	dx := b.x + (px*b.w+b.w/2)/sentW
	dy := b.y + (py*b.h+b.h/2)/sentH
	return clampInt(dx, b.x, b.x+b.w-1), clampInt(dy, b.y, b.y+b.h-1)
}

func clampInt(v, lo, hi int) int {
	if v < lo {
		return lo
	}
	if v > hi {
		return hi
	}
	return v
}

// Tombol PointerEvent RFB: bit0 kiri, bit1 tengah, bit2 kanan,
// bit3 roda atas, bit4 roda bawah, bit5 roda kiri, bit6 roda kanan.
const (
	btnLeft   = 1 << 0
	btnMiddle = 1 << 1
	btnRight  = 1 << 2
	btnWheelU = 1 << 3
	btnWheelD = 1 << 4
	btnWheelL = 1 << 5
	btnWheelR = 1 << 6
)

type mouseAction struct {
	kind  string // "move","left-down","left-up","middle-down","middle-up","right-down","right-up","wheel-v","wheel-h"
	delta int    // untuk roda, dalam satuan WHEEL_DELTA (120)
}

// diffButtons menerjemahkan perubahan mask tombol menjadi aksi mouse.
// Roda adalah peristiwa sesaat: bit roda yang baru menyala = satu takik.
func diffButtons(prev, cur byte) []mouseAction {
	var acts []mouseAction
	pairs := []struct {
		bit      byte
		down, up string
	}{
		{btnLeft, "left-down", "left-up"},
		{btnMiddle, "middle-down", "middle-up"},
		{btnRight, "right-down", "right-up"},
	}
	for _, p := range pairs {
		was, now := prev&p.bit != 0, cur&p.bit != 0
		if now && !was {
			acts = append(acts, mouseAction{kind: p.down})
		} else if was && !now {
			acts = append(acts, mouseAction{kind: p.up})
		}
	}
	if cur&btnWheelU != 0 && prev&btnWheelU == 0 {
		acts = append(acts, mouseAction{kind: "wheel-v", delta: 120})
	}
	if cur&btnWheelD != 0 && prev&btnWheelD == 0 {
		acts = append(acts, mouseAction{kind: "wheel-v", delta: -120})
	}
	if cur&btnWheelL != 0 && prev&btnWheelL == 0 {
		acts = append(acts, mouseAction{kind: "wheel-h", delta: -120})
	}
	if cur&btnWheelR != 0 && prev&btnWheelR == 0 {
		acts = append(acts, mouseAction{kind: "wheel-h", delta: 120})
	}
	return acts
}

// keyAction hasil pemetaan keysym: virtual-key Windows, atau unicode
// untuk karakter yang tidak ada di tata letak US.
type keyAction struct {
	vk       uint16
	extended bool
	unicode  rune // != 0 berarti kirim KEYEVENTF_UNICODE
	ok       bool
}

// keysymToVK memetakan keysym X11 ke virtual-key Windows (tata letak US).
func keysymToVK(ks uint32) keyAction {
	// Unicode langsung: keysym 0x01000000 + codepoint.
	if ks >= 0x01000000 {
		if r := rune(ks - 0x01000000); r > 0 && r < 0x110000 {
			return keyAction{unicode: r, ok: true}
		}
		return keyAction{}
	}
	switch {
	case ks >= 'a' && ks <= 'z':
		return keyAction{vk: uint16(ks - 'a' + 'A'), ok: true}
	case ks >= 'A' && ks <= 'Z':
		return keyAction{vk: uint16(ks), ok: true}
	case ks >= '0' && ks <= '9':
		return keyAction{vk: uint16(ks), ok: true}
	case ks >= 0xffbe && ks <= 0xffc9: // F1-F12
		return keyAction{vk: uint16(0x70 + ks - 0xffbe), ok: true}
	}
	if a, ok := keysymTable[ks]; ok {
		return a
	}
	// Karakter tercetak Latin-1 lain: kirim sebagai unicode.
	if ks >= 0x20 && ks <= 0xff {
		return keyAction{unicode: rune(ks), ok: true}
	}
	return keyAction{}
}

var keysymTable = map[uint32]keyAction{
	0xff08: {vk: 0x08, ok: true},                 // BackSpace
	0xff09: {vk: 0x09, ok: true},                 // Tab
	0xff0d: {vk: 0x0d, ok: true},                 // Return
	0xff8d: {vk: 0x0d, extended: true, ok: true}, // KP_Enter
	0xff1b: {vk: 0x1b, ok: true},                 // Escape
	0x0020: {vk: 0x20, ok: true},                 // space
	0xffff: {vk: 0x2e, extended: true, ok: true}, // Delete
	0xff63: {vk: 0x2d, extended: true, ok: true}, // Insert
	0xff50: {vk: 0x24, extended: true, ok: true}, // Home
	0xff57: {vk: 0x23, extended: true, ok: true}, // End
	0xff55: {vk: 0x21, extended: true, ok: true}, // Prior (PgUp)
	0xff56: {vk: 0x22, extended: true, ok: true}, // Next (PgDn)
	0xff51: {vk: 0x25, extended: true, ok: true}, // Left
	0xff52: {vk: 0x26, extended: true, ok: true}, // Up
	0xff53: {vk: 0x27, extended: true, ok: true}, // Right
	0xff54: {vk: 0x28, extended: true, ok: true}, // Down
	0xffe1: {vk: 0xa0, ok: true},                 // Shift_L
	0xffe2: {vk: 0xa1, extended: true, ok: true}, // Shift_R
	0xffe3: {vk: 0xa2, ok: true},                 // Control_L
	0xffe4: {vk: 0xa3, extended: true, ok: true}, // Control_R
	0xffe9: {vk: 0xa4, ok: true},                 // Alt_L
	0xffea: {vk: 0xa5, extended: true, ok: true}, // Alt_R
	0xffeb: {vk: 0x5b, extended: true, ok: true}, // Super_L
	0xffec: {vk: 0x5c, extended: true, ok: true}, // Super_R
	0xff67: {vk: 0x5d, extended: true, ok: true}, // Menu
	0xffe5: {vk: 0x14, ok: true},                 // Caps_Lock
	0xff7f: {vk: 0x90, extended: true, ok: true}, // Num_Lock
	0xff14: {vk: 0x91, ok: true},                 // Scroll_Lock
	0xff61: {vk: 0x2c, extended: true, ok: true}, // Print
	0xff13: {vk: 0x13, ok: true},                 // Pause
	// Tanda baca tata letak US (keysym = karakter dasarnya).
	'-': {vk: 0xbd, ok: true}, '_': {vk: 0xbd, ok: true},
	'=': {vk: 0xbb, ok: true}, '+': {vk: 0xbb, ok: true},
	'[': {vk: 0xdb, ok: true}, '{': {vk: 0xdb, ok: true},
	']': {vk: 0xdd, ok: true}, '}': {vk: 0xdd, ok: true},
	'\\': {vk: 0xdc, ok: true}, '|': {vk: 0xdc, ok: true},
	';': {vk: 0xba, ok: true}, ':': {vk: 0xba, ok: true},
	'\'': {vk: 0xde, ok: true}, '"': {vk: 0xde, ok: true},
	',': {vk: 0xbc, ok: true}, '<': {vk: 0xbc, ok: true},
	'.': {vk: 0xbe, ok: true}, '>': {vk: 0xbe, ok: true},
	'/': {vk: 0xbf, ok: true}, '?': {vk: 0xbf, ok: true},
	'`': {vk: 0xc0, ok: true}, '~': {vk: 0xc0, ok: true},
	// Simbol shift angka US: tombol angkanya sama.
	'!': {vk: '1', ok: true}, '@': {vk: '2', ok: true},
	'#': {vk: '3', ok: true}, '$': {vk: '4', ok: true},
	'%': {vk: '5', ok: true}, '^': {vk: '6', ok: true},
	'&': {vk: '7', ok: true}, '*': {vk: '8', ok: true},
	'(': {vk: '9', ok: true}, ')': {vk: '0', ok: true},
	// Keypad numerik.
	0xffb0: {vk: 0x60, ok: true}, 0xffb1: {vk: 0x61, ok: true},
	0xffb2: {vk: 0x62, ok: true}, 0xffb3: {vk: 0x63, ok: true},
	0xffb4: {vk: 0x64, ok: true}, 0xffb5: {vk: 0x65, ok: true},
	0xffb6: {vk: 0x66, ok: true}, 0xffb7: {vk: 0x67, ok: true},
	0xffb8: {vk: 0x68, ok: true}, 0xffb9: {vk: 0x69, ok: true},
	0xffaa: {vk: 0x6a, ok: true},                 // KP_Multiply
	0xffab: {vk: 0x6b, ok: true},                 // KP_Add
	0xffad: {vk: 0x6d, ok: true},                 // KP_Subtract
	0xffae: {vk: 0x6e, ok: true},                 // KP_Decimal
	0xffaf: {vk: 0x6f, extended: true, ok: true}, // KP_Divide
}
