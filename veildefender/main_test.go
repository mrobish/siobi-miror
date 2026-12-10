package main

import (
	"encoding/binary"
	"io"
	"net"
	"testing"
	"time"
)

func TestVncAuthResponseKnownVector(t *testing.T) {
	// Kunci DES sesudah bit dibalik untuk sandi "password" menghasilkan
	// jawaban yang sama dengan implementasi VNC baku untuk tantangan nol.
	got, err := vncAuthResponse("password", make([]byte, 16))
	if err != nil {
		t.Fatal(err)
	}
	want := []byte{0xff, 0x97, 0x50, 0x2e, 0x94, 0x22, 0xf0, 0x89, 0xff, 0x97, 0x50, 0x2e, 0x94, 0x22, 0xf0, 0x89}
	if string(got) != string(want) {
		t.Fatalf("got %x want %x", got, want)
	}
}

func TestHandshakeAndRawUpdate(t *testing.T) {
	pixels := make([]byte, 4*2*4)
	for i := range pixels {
		pixels[i] = byte(i)
	}
	s := &server{
		password: "rahasia1",
		name:     "Veil Defender",
		capture: func() (*captured, error) {
			return &captured{frame: &frame{width: 4, height: 2, pixels: append([]byte(nil), pixels...)}}, nil
		},
	}
	client, serverConn := net.Pipe()
	defer client.Close()
	go func() { _ = s.handle(serverConn) }()
	_ = client.SetDeadline(time.Now().Add(5 * time.Second))

	version := make([]byte, 12)
	if _, err := io.ReadFull(client, version); err != nil {
		t.Fatal(err)
	}
	if string(version) != "RFB 003.008\n" {
		t.Fatalf("versi %q", version)
	}
	if _, err := client.Write(version); err != nil {
		t.Fatal(err)
	}
	security := make([]byte, 2)
	if _, err := io.ReadFull(client, security); err != nil {
		t.Fatal(err)
	}
	if security[0] != 1 || security[1] != 2 {
		t.Fatalf("security %v", security)
	}
	if _, err := client.Write([]byte{2}); err != nil {
		t.Fatal(err)
	}
	challenge := make([]byte, 16)
	if _, err := io.ReadFull(client, challenge); err != nil {
		t.Fatal(err)
	}
	response, err := vncAuthResponse("rahasia1", challenge)
	if err != nil {
		t.Fatal(err)
	}
	if _, err := client.Write(response); err != nil {
		t.Fatal(err)
	}
	var result uint32
	if err := binary.Read(client, binary.BigEndian, &result); err != nil {
		t.Fatal(err)
	}
	if result != 0 {
		t.Fatalf("hasil auth %d", result)
	}
	if _, err := client.Write([]byte{1}); err != nil { // ClientInit shared
		t.Fatal(err)
	}
	init := make([]byte, 24)
	if _, err := io.ReadFull(client, init); err != nil {
		t.Fatal(err)
	}
	if binary.BigEndian.Uint16(init[0:2]) != 4 || binary.BigEndian.Uint16(init[2:4]) != 2 {
		t.Fatalf("ukuran init %v", init[:4])
	}
	nameLen := binary.BigEndian.Uint32(init[20:24])
	name := make([]byte, nameLen)
	if _, err := io.ReadFull(client, name); err != nil {
		t.Fatal(err)
	}
	if string(name) != "Veil Defender" {
		t.Fatalf("nama %q", name)
	}

	// FramebufferUpdateRequest non-incremental 0,0,4,2.
	req := []byte{3, 0, 0, 0, 0, 0, 0, 4, 0, 2}
	if _, err := client.Write(req); err != nil {
		t.Fatal(err)
	}
	head := make([]byte, 4)
	if _, err := io.ReadFull(client, head); err != nil {
		t.Fatal(err)
	}
	if head[0] != 0 || binary.BigEndian.Uint16(head[2:4]) != 1 {
		t.Fatalf("update head %v", head)
	}
	rectHead := make([]byte, 12)
	if _, err := io.ReadFull(client, rectHead); err != nil {
		t.Fatal(err)
	}
	gotPixels := make([]byte, len(pixels))
	if _, err := io.ReadFull(client, gotPixels); err != nil {
		t.Fatal(err)
	}
	if string(gotPixels) != string(pixels) {
		t.Fatal("piksel tidak sama")
	}
}
