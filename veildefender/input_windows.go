//go:build windows

package main

import (
	"sync"
	"time"
	"unsafe"
)

// Injeksi input lewat SendInput. Berjalan di session worker (sesi
// pengguna), jadi bisa mengendalikan desktop biasa. Layar kunci, UAC,
// dan Ctrl+Alt+Del tetap tidak bisa disentuh: itu pengaman Windows.

var procSendInput = user32.NewProc("SendInput")

const (
	inputMouse    = 0
	inputKeyboard = 1

	mouseMove      = 0x0001
	mouseLeftDown  = 0x0002
	mouseLeftUp    = 0x0004
	mouseRightDown = 0x0008
	mouseRightUp   = 0x0010
	mouseMidDown   = 0x0020
	mouseMidUp     = 0x0040
	mouseWheel     = 0x0800
	mouseHWheel    = 0x1000
	mouseAbsolute  = 0x8000
	mouseVirtDesk  = 0x4000

	keyExtended = 0x0001
	keyUp       = 0x0002
	keyUnicode  = 0x0004
)

type mouseInput struct {
	dx, dy    int32
	mouseData uint32
	flags     uint32
	time      uint32
	extraInfo uintptr
	_         [8]byte // samakan ukuran union INPUT (32 byte di x64)
}

type keybdInput struct {
	vk        uint16
	scan      uint16
	flags     uint32
	time      uint32
	extraInfo uintptr
	_         [8]byte
}

type winInput struct {
	typ uint32
	_   uint32
	// union: mouseInput atau keybdInput, keduanya 32 byte
	data [32]byte
}

func sendInputs(inputs []winInput) {
	if len(inputs) == 0 {
		return
	}
	procSendInput.Call(uintptr(len(inputs)),
		uintptr(unsafe.Pointer(&inputs[0])),
		uintptr(unsafe.Sizeof(winInput{})))
}

func virtualBounds() desktopBounds {
	ensureDpiAwareness()
	x, _, _ := procGetSystemMetrics.Call(76)
	y, _, _ := procGetSystemMetrics.Call(77)
	w, _, _ := procGetSystemMetrics.Call(78)
	h, _, _ := procGetSystemMetrics.Call(79)
	return desktopBounds{int(int32(x)), int(int32(y)), int(w), int(h)}
}

// inputInjector menerima peristiwa klien dan menginjeksinya. Gerakan
// mouse murni (tanpa perubahan tombol) digabung: paling cepat satu
// injeksi per 8 ms, posisi terakhir yang menang.
type inputInjector struct {
	mu       sync.Mutex
	sentW    int
	sentH    int
	prevMask byte
	lastMove time.Time
	pendX    int
	pendY    int
	hasPend  bool
	lastX    int
	lastY    int
	hasLast  bool
	timer    *time.Timer
}

func newInputInjector(sentW, sentH int) *inputInjector {
	return &inputInjector{sentW: sentW, sentH: sentH}
}

func (in *inputInjector) mouseEvent(flags uint32, dx, dy int, data uint32) winInput {
	b := virtualBounds()
	var nx, ny int32
	if b.w > 1 {
		nx = int32((dx - b.x) * 65535 / (b.w - 1))
	}
	if b.h > 1 {
		ny = int32((dy - b.y) * 65535 / (b.h - 1))
	}
	mi := mouseInput{dx: nx, dy: ny, mouseData: data,
		flags: flags | mouseAbsolute | mouseVirtDesk}
	var wi winInput
	wi.typ = inputMouse
	*(*mouseInput)(unsafe.Pointer(&wi.data[0])) = mi
	return wi
}

func (in *inputInjector) flushPendingLocked() {
	if !in.hasPend {
		return
	}
	in.hasPend = false
	in.lastMove = time.Now()
	sendInputs([]winInput{in.mouseEvent(mouseMove, in.pendX, in.pendY, 0)})
}

func (in *inputInjector) pointer(mask byte, px, py int) {
	in.mu.Lock()
	defer in.mu.Unlock()
	dx, dy := mapPointer(px, py, in.sentW, in.sentH, virtualBounds())
	acts := diffButtons(in.prevMask, mask)
	in.prevMask = mask
	if len(acts) == 0 && mask == 0 {
		// Gerakan hover tanpa tombol: abaikan. Klien sentuh mengirim
		// posisi berulang; menginjeksinya membuat kursor Windows
		// berkedip. Kursor cukup bergerak saat disentuh/diseret.
		return
	}
	if len(acts) == 0 {
		// Posisi sama persis: jangan injeksi ulang. SendInput absolut
		// ke titik yang sama membuat Windows menggambar ulang kursor
		// terus-menerus (berkedip) padahal mouse tidak bergerak.
		if in.hasLast && dx == in.lastX && dy == in.lastY {
			return
		}
		in.lastX, in.lastY, in.hasLast = dx, dy, true
		// Gerakan murni: gabung bila terlalu rapat.
		if time.Since(in.lastMove) < 8*time.Millisecond {
			in.pendX, in.pendY, in.hasPend = dx, dy, true
			if in.timer == nil {
				in.timer = time.AfterFunc(8*time.Millisecond, func() {
					in.mu.Lock()
					in.timer = nil
					in.flushPendingLocked()
					in.mu.Unlock()
				})
			}
			return
		}
		in.hasPend = false
		in.lastMove = time.Now()
		sendInputs([]winInput{in.mouseEvent(mouseMove, dx, dy, 0)})
		return
	}
	in.hasPend = false
	in.lastMove = time.Now()
	in.lastX, in.lastY, in.hasLast = dx, dy, true
	inputs := []winInput{in.mouseEvent(mouseMove, dx, dy, 0)}
	for _, a := range acts {
		switch a.kind {
		case "left-down":
			inputs = append(inputs, in.mouseEvent(mouseLeftDown, dx, dy, 0))
		case "left-up":
			inputs = append(inputs, in.mouseEvent(mouseLeftUp, dx, dy, 0))
		case "middle-down":
			inputs = append(inputs, in.mouseEvent(mouseMidDown, dx, dy, 0))
		case "middle-up":
			inputs = append(inputs, in.mouseEvent(mouseMidUp, dx, dy, 0))
		case "right-down":
			inputs = append(inputs, in.mouseEvent(mouseRightDown, dx, dy, 0))
		case "right-up":
			inputs = append(inputs, in.mouseEvent(mouseRightUp, dx, dy, 0))
		case "wheel-v":
			inputs = append(inputs, in.mouseEvent(mouseWheel, dx, dy, uint32(int32(a.delta))))
		case "wheel-h":
			inputs = append(inputs, in.mouseEvent(mouseHWheel, dx, dy, uint32(int32(a.delta))))
		}
	}
	sendInputs(inputs)
}

func (in *inputInjector) key(keysym uint32, down bool) {
	a := keysymToVK(keysym)
	if !a.ok {
		return
	}
	ki := keybdInput{vk: a.vk}
	if a.extended {
		ki.flags |= keyExtended
	}
	if a.unicode != 0 {
		ki.vk = 0
		ki.scan = uint16(a.unicode)
		ki.flags = keyUnicode
	}
	if !down {
		ki.flags |= keyUp
	}
	var wi winInput
	wi.typ = inputKeyboard
	*(*keybdInput)(unsafe.Pointer(&wi.data[0])) = ki
	sendInputs([]winInput{wi})
}
