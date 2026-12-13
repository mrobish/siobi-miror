package main

import (
	"bufio"
	"bytes"
	"crypto/des"
	"crypto/rand"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"log"
	"net"
	"time"
)

// Server RFB subset untuk mirror layar saja, diwarisi dari Veilmaster:
// handshake RFB 003.008/003.007, autentikasi VNC, encoding Raw dan ZRLE.
// Pesan mouse/keyboard/clipboard dari klien dibaca lalu diabaikan.

type frame struct {
	width  int
	height int
	pixels []byte // BGRA, top-down
}

// captured adalah hasil tangkapan beserta info perubahan dari GPU
// (DXGI dirty/move rects) bila tersedia.
type captured struct {
	frame     *frame
	dirty     []rect
	moves     []moveRect
	hasMeta   bool // dirty/moves valid dari DXGI
	unchanged bool // tidak ada frame baru sejak tangkapan sebelumnya
}

type moveRect struct {
	srcX, srcY int
	dst        rect
}

type captureFunc func() (*captured, error)

type server struct {
	password string
	name     string
	capture  captureFunc
	control  bool
}

// runServer mendengarkan di addr dan melayani klien sampai proses berhenti
// atau listener gagal. Dipakai mode konsol dan session worker.
func runServer(addr, password string, aspect aspectRatio, maxHeight int, control bool, files bool, filesRoots []string, filesMaxMB int64) error {
	if warning, err := validatePassword(password); err != nil {
		return err
	} else if warning != "" {
		log.Printf("catatan: %s", warning)
	}
	ln, err := net.Listen("tcp", addr)
	if err != nil {
		return fmt.Errorf("dengarkan %s: %w", addr, err)
	}
	kontrol := "tanpa kontrol (hanya lihat)"
	if control {
		kontrol = "hak kontrol mouse + keyboard HIDUP"
	}
	log.Printf("%s berjalan di %s (%s, perbandingan kiriman %s)", appName, ln.Addr(), kontrol, aspect)

	if files {
		var roots []fileRoot
		if len(filesRoots) > 0 {
			var err error
			roots, err = rootsFromPaths(filesRoots)
			if err != nil {
				return err
			}
		}
		go startFileService(password, roots, filesMaxMB<<20)
	}
	s := &server{password: password, name: appName, capture: wrapCapture(captureScreen, aspect, maxHeight), control: control}
	for {
		conn, err := ln.Accept()
		if err != nil {
			// Listener tertutup atau galat sementara; jeda singkat agar
			// tidak berputar panas, lalu coba terima lagi.
			log.Printf("terima sambungan: %v", err)
			time.Sleep(200 * time.Millisecond)
			continue
		}
		if tcp, ok := conn.(*net.TCPConn); ok {
			tcp.SetNoDelay(true)
		}
		go func(conn net.Conn) {
			log.Printf("sambungan dari %s", conn.RemoteAddr())
			if err := s.handle(conn); err != nil {
				log.Printf("sesi %s selesai: %v", conn.RemoteAddr(), err)
			} else {
				log.Printf("sesi %s selesai", conn.RemoteAddr())
			}
		}(conn)
	}
}

func (s *server) handle(conn net.Conn) error {
	defer conn.Close()
	r := bufio.NewReader(conn)

	if _, err := io.WriteString(conn, "RFB 003.008\n"); err != nil {
		return err
	}
	version := make([]byte, 12)
	if _, err := io.ReadFull(r, version); err != nil {
		return err
	}
	if string(version) != "RFB 003.008\n" && string(version) != "RFB 003.007\n" {
		return fmt.Errorf("versi RFB tidak didukung: %q", string(version))
	}

	// Security types: VNC Authentication only.
	if _, err := conn.Write([]byte{1, 2}); err != nil {
		return err
	}
	choice := make([]byte, 1)
	if _, err := io.ReadFull(r, choice); err != nil {
		return err
	}
	if choice[0] != 2 {
		return errors.New("klien tidak memilih autentikasi VNC")
	}
	challenge := make([]byte, 16)
	if _, err := rand.Read(challenge); err != nil {
		return err
	}
	if _, err := conn.Write(challenge); err != nil {
		return err
	}
	response := make([]byte, 16)
	if _, err := io.ReadFull(r, response); err != nil {
		return err
	}
	expected, err := vncAuthResponse(s.password, challenge)
	if err != nil {
		return err
	}
	if string(response) != string(expected) {
		reason := "kata sandi salah"
		_ = binary.Write(conn, binary.BigEndian, uint32(1))
		_ = binary.Write(conn, binary.BigEndian, uint32(len(reason)))
		_, _ = io.WriteString(conn, reason)
		return errors.New("autentikasi gagal")
	}
	if err := binary.Write(conn, binary.BigEndian, uint32(0)); err != nil {
		return err
	}

	// ClientInit (shared flag), ignored: view-only server.
	if _, err := io.ReadFull(r, make([]byte, 1)); err != nil {
		return err
	}
	first, err := s.capture()
	if err != nil {
		return err
	}
	if err := writeServerInit(conn, first.frame.width, first.frame.height, s.name); err != nil {
		return err
	}

	var injector *inputInjector
	if s.control {
		injector = newInputInjector(first.frame.width, first.frame.height)
		log.Printf("hak kontrol hidup untuk sesi ini (mouse + keyboard)")
	}
	var previous *frame
	bw := bufio.NewWriterSize(conn, 256*1024)
	useZRLE := false
	useCopyRect := false
	zrle := newZrleEncoder()

	// Pesan klien dibaca goroutine terpisah. Permintaan update yang
	// menumpuk saat server sibuk dibuang, server selalu melompat ke
	// gambar terbaru, tidak memutar antrean gambar basi.
	type clientEvent struct {
		kind        byte // 2=SetEncodings, 3=UpdateRequest
		encodings   []int32
		incremental bool
		err         error
	}
	events := make(chan clientEvent, 64)
	go func() {
		for {
			msgType := make([]byte, 1)
			if _, err := io.ReadFull(r, msgType); err != nil {
				events <- clientEvent{err: err}
				return
			}
			switch msgType[0] {
			case 0: // SetPixelFormat
				if _, err := io.ReadFull(r, make([]byte, 19)); err != nil {
					events <- clientEvent{err: err}
					return
				}
			case 2: // SetEncodings
				head := make([]byte, 3)
				if _, err := io.ReadFull(r, head); err != nil {
					events <- clientEvent{err: err}
					return
				}
				count := int(binary.BigEndian.Uint16(head[1:3]))
				raw := make([]byte, count*4)
				if _, err := io.ReadFull(r, raw); err != nil {
					events <- clientEvent{err: err}
					return
				}
				encodings := make([]int32, count)
				for i := 0; i < count; i++ {
					encodings[i] = int32(binary.BigEndian.Uint32(raw[i*4:]))
				}
				events <- clientEvent{kind: 2, encodings: encodings}
			case 3: // FramebufferUpdateRequest
				req := make([]byte, 9)
				if _, err := io.ReadFull(r, req); err != nil {
					events <- clientEvent{err: err}
					return
				}
				events <- clientEvent{kind: 3, incremental: req[0] != 0}
			case 4: // KeyEvent: down(1) padding(2) keysym(4)
				buf := make([]byte, 7)
				if _, err := io.ReadFull(r, buf); err != nil {
					events <- clientEvent{err: err}
					return
				}
				if injector != nil {
					injector.key(binary.BigEndian.Uint32(buf[3:7]), buf[0] != 0)
				}
			case 5: // PointerEvent: mask(1) x(2) y(2)
				buf := make([]byte, 5)
				if _, err := io.ReadFull(r, buf); err != nil {
					events <- clientEvent{err: err}
					return
				}
				if injector != nil {
					injector.pointer(buf[0],
						int(binary.BigEndian.Uint16(buf[1:3])),
						int(binary.BigEndian.Uint16(buf[3:5])))
				}
			case 6: // ClientCutText
				head := make([]byte, 7)
				if _, err := io.ReadFull(r, head); err != nil {
					events <- clientEvent{err: err}
					return
				}
				length := binary.BigEndian.Uint32(head[3:7])
				if length > 1<<20 {
					events <- clientEvent{err: errors.New("clipboard terlalu besar")}
					return
				}
				if _, err := io.CopyN(io.Discard, r, int64(length)); err != nil {
					events <- clientEvent{err: err}
					return
				}
			default:
				events <- clientEvent{err: fmt.Errorf("pesan klien tidak dikenal: %d", msgType[0])}
				return
			}
		}
	}()

	for {
		ev := <-events
		if ev.err != nil {
			return ev.err
		}
		if ev.kind == 2 {
			useZRLE, useCopyRect = false, false
			for _, enc := range ev.encodings {
				switch enc {
				case 16:
					useZRLE = true
				case 1:
					useCopyRect = true
				}
			}
			continue
		}
		// Buang permintaan basi yang menumpuk; pakai yang terbaru.
		// Permintaan non-incremental di antaranya tetap dihormati.
		incremental := ev.incremental
	drain:
		for {
			select {
			case next := <-events:
				if next.err != nil {
					return next.err
				}
				if next.kind == 2 {
					useZRLE, useCopyRect = false, false
					for _, enc := range next.encodings {
						switch enc {
						case 16:
							useZRLE = true
						case 1:
							useCopyRect = true
						}
					}
					continue
				}
				if !next.incremental {
					incremental = false
				}
			default:
				break drain
			}
		}
		current, err := s.waitFrame(previous, incremental)
		if err != nil {
			return err
		}
		if err := writeUpdate(bw, previous, current, incremental, useZRLE, useCopyRect, zrle); err != nil {
			return err
		}
		if err := bw.Flush(); err != nil {
			return err
		}
		previous = current.frame
	}
}

func (s *server) waitFrame(previous *frame, incremental bool) (*captured, error) {
	deadline := time.Now().Add(2 * time.Second)
	for {
		current, err := s.capture()
		if err != nil {
			return nil, err
		}
		changed := !current.unchanged &&
			(!current.hasMeta || len(current.dirty) > 0 || len(current.moves) > 0)
		if !incremental || previous == nil || time.Now().After(deadline) {
			return current, nil
		}
		if changed && (current.hasMeta || !framesEqual(previous, current.frame)) {
			return current, nil
		}
		if current.hasMeta {
			continue // capture DXGI sudah menunggu frame berikutnya
		}
		time.Sleep(8 * time.Millisecond)
	}
}

func writeServerInit(w io.Writer, width, height int, name string) error {
	if err := binary.Write(w, binary.BigEndian, uint16(width)); err != nil {
		return err
	}
	if err := binary.Write(w, binary.BigEndian, uint16(height)); err != nil {
		return err
	}
	// 32bpp, depth 24, little-endian, true colour, max 255, shifts R16 G8 B0.
	pixelFormat := []byte{32, 24, 0, 1, 0, 255, 0, 255, 0, 255, 16, 8, 0, 0, 0, 0}
	if _, err := w.Write(pixelFormat); err != nil {
		return err
	}
	if err := binary.Write(w, binary.BigEndian, uint32(len(name))); err != nil {
		return err
	}
	_, err := io.WriteString(w, name)
	return err
}

type rect struct{ x, y, w, h int }

func writeUpdate(w io.Writer, previous *frame, cap *captured, incremental, useZRLE, useCopyRect bool, zrle *zrleEncoder) error {
	current := cap.frame
	// Deteksi scroll: kirim CopyRect untuk bagian yang hanya bergeser,
	// lalu rectangle berubah dihitung terhadap hasil geseran itu.
	// Jalur cepat DXGI: GPU sudah memberi tahu bagian yang berubah dan
	// bergeser, tidak perlu membandingkan seluruh gambar.
	if incremental && cap.hasMeta && previous != nil &&
		previous.width == current.width && previous.height == current.height {
		return writeMetaUpdate(w, cap, useZRLE, useCopyRect, zrle)
	}
	rects := changedRects(previous, current, incremental)
	var copyDst *rect
	var copySrcX, copySrcY int
	if incremental && useCopyRect && previous != nil {
		// Deteksi scroll hanya layak bila perubahan memang besar;
		// untuk perubahan kecil biayanya lebih mahal daripada manfaatnya.
		changedArea := 0
		for _, rc := range rects {
			changedArea += rc.w * rc.h
		}
		if changedArea*4 > current.width*current.height {
			if dy := detectScroll(previous, current); dy != 0 {
				dst, sx, sy := copyRectFor(current, dy)
				copyDst, copySrcX, copySrcY = &dst, sx, sy
				rects = changedRects(shiftedFrame(previous, dy), current, incremental)
			}
		}
	}
	total := len(rects)
	if copyDst != nil {
		total++
	}
	if _, err := w.Write([]byte{0, 0}); err != nil {
		return err
	}
	if err := binary.Write(w, binary.BigEndian, uint16(total)); err != nil {
		return err
	}
	if copyDst != nil {
		for _, v := range []uint16{uint16(copyDst.x), uint16(copyDst.y), uint16(copyDst.w), uint16(copyDst.h)} {
			if err := binary.Write(w, binary.BigEndian, v); err != nil {
				return err
			}
		}
		if err := binary.Write(w, binary.BigEndian, int32(1)); err != nil { // CopyRect
			return err
		}
		if err := binary.Write(w, binary.BigEndian, uint16(copySrcX)); err != nil {
			return err
		}
		if err := binary.Write(w, binary.BigEndian, uint16(copySrcY)); err != nil {
			return err
		}
	}
	for _, rc := range rects {
		for _, v := range []uint16{uint16(rc.x), uint16(rc.y), uint16(rc.w), uint16(rc.h)} {
			if err := binary.Write(w, binary.BigEndian, v); err != nil {
				return err
			}
		}
		encoding := int32(0) // Raw
		if useZRLE {
			encoding = 16 // ZRLE
		}
		if err := binary.Write(w, binary.BigEndian, encoding); err != nil {
			return err
		}
		if useZRLE {
			if err := zrle.writeRect(w, current, rc); err != nil {
				return err
			}
			continue
		}
		for y := rc.y; y < rc.y+rc.h; y++ {
			start := (y*current.width + rc.x) * 4
			if _, err := w.Write(current.pixels[start : start+rc.w*4]); err != nil {
				return err
			}
		}
	}
	return nil
}

// writeMetaUpdate mengirim update dari info perubahan DXGI: move rects
// menjadi CopyRect, dirty rects menjadi rectangle ZRLE/Raw.
func writeMetaUpdate(w io.Writer, cap *captured, useZRLE, useCopyRect bool, zrle *zrleEncoder) error {
	current := cap.frame
	var moves []moveRect
	if useCopyRect {
		for _, m := range cap.moves {
			if clipped, ok := clipRect(m.dst, current.width, current.height); ok {
				m.dst = clipped
				moves = append(moves, m)
			}
		}
	}
	var rects []rect
	for _, rc := range cap.dirty {
		if clipped, ok := clipRect(rc, current.width, current.height); ok {
			rects = append(rects, clipped)
		}
	}
	if !useCopyRect && len(cap.moves) > 0 {
		// Klien tidak mendukung CopyRect: kirim area tujuan geseran
		// sebagai rectangle biasa.
		for _, m := range cap.moves {
			if clipped, ok := clipRect(m.dst, current.width, current.height); ok {
				rects = append(rects, clipped)
			}
		}
	}
	if _, err := w.Write([]byte{0, 0}); err != nil {
		return err
	}
	if err := binary.Write(w, binary.BigEndian, uint16(len(moves)+len(rects))); err != nil {
		return err
	}
	for _, m := range moves {
		for _, v := range []uint16{uint16(m.dst.x), uint16(m.dst.y), uint16(m.dst.w), uint16(m.dst.h)} {
			if err := binary.Write(w, binary.BigEndian, v); err != nil {
				return err
			}
		}
		if err := binary.Write(w, binary.BigEndian, int32(1)); err != nil { // CopyRect
			return err
		}
		if err := binary.Write(w, binary.BigEndian, uint16(m.srcX)); err != nil {
			return err
		}
		if err := binary.Write(w, binary.BigEndian, uint16(m.srcY)); err != nil {
			return err
		}
	}
	for _, rc := range rects {
		if err := writeRectData(w, current, rc, useZRLE, zrle); err != nil {
			return err
		}
	}
	return nil
}

func clipRect(rc rect, width, height int) (rect, bool) {
	x0 := max(rc.x, 0)
	y0 := max(rc.y, 0)
	x1 := min(rc.x+rc.w, width)
	y1 := min(rc.y+rc.h, height)
	if x1 <= x0 || y1 <= y0 {
		return rect{}, false
	}
	return rect{x0, y0, x1 - x0, y1 - y0}, true
}

func max(a, b int) int {
	if a > b {
		return a
	}
	return b
}

// writeRectData menulis satu rectangle ZRLE/Raw beserta headernya.
func writeRectData(w io.Writer, current *frame, rc rect, useZRLE bool, zrle *zrleEncoder) error {
	for _, v := range []uint16{uint16(rc.x), uint16(rc.y), uint16(rc.w), uint16(rc.h)} {
		if err := binary.Write(w, binary.BigEndian, v); err != nil {
			return err
		}
	}
	encoding := int32(0) // Raw
	if useZRLE {
		encoding = 16 // ZRLE
	}
	if err := binary.Write(w, binary.BigEndian, encoding); err != nil {
		return err
	}
	if useZRLE {
		return zrle.writeRect(w, current, rc)
	}
	for y := rc.y; y < rc.y+rc.h; y++ {
		start := (y*current.width + rc.x) * 4
		if _, err := w.Write(current.pixels[start : start+rc.w*4]); err != nil {
			return err
		}
	}
	return nil
}

func changedRects(previous, current *frame, incremental bool) []rect {
	if !incremental || previous == nil || previous.width != current.width || previous.height != current.height {
		return []rect{{0, 0, current.width, current.height}}
	}
	const tile = 64
	var rects []rect
	for y := 0; y < current.height; y += tile {
		h := min(tile, current.height-y)
		runStart := -1
		for x := 0; x < current.width; x += tile {
			w := min(tile, current.width-x)
			changed := tileChanged(previous, current, x, y, w, h)
			if changed && runStart < 0 {
				runStart = x
			}
			if !changed && runStart >= 0 {
				rects = append(rects, rect{runStart, y, x - runStart, h})
				runStart = -1
			}
		}
		if runStart >= 0 {
			rects = append(rects, rect{runStart, y, current.width - runStart, h})
		}
	}
	return rects
}

func tileChanged(a, b *frame, x, y, w, h int) bool {
	for row := y; row < y+h; row++ {
		start := (row*a.width + x) * 4
		if !bytes.Equal(a.pixels[start:start+w*4], b.pixels[start:start+w*4]) {
			return true
		}
	}
	return false
}

func framesEqual(a, b *frame) bool {
	if a == b {
		return true
	}
	return a.width == b.width && a.height == b.height && bytes.Equal(a.pixels, b.pixels)
}

func vncAuthResponse(password string, challenge []byte) ([]byte, error) {
	if len(challenge) != 16 {
		return nil, errors.New("tantangan harus 16 byte")
	}
	key := make([]byte, 8)
	copy(key, password)
	for i, b := range key {
		key[i] = reverseBits(b)
	}
	block, err := des.NewCipher(key)
	if err != nil {
		return nil, err
	}
	out := make([]byte, 16)
	block.Encrypt(out[:8], challenge[:8])
	block.Encrypt(out[8:], challenge[8:])
	return out, nil
}

func reverseBits(b byte) byte {
	b = (b&0x55)<<1 | (b&0xaa)>>1
	b = (b&0x33)<<2 | (b&0xcc)>>2
	b = (b&0x0f)<<4 | (b&0xf0)>>4
	return b
}

func min(a, b int) int {
	if a < b {
		return a
	}
	return b
}
