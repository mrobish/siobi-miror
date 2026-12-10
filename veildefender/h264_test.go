package main

import (
	"bytes"
	"encoding/binary"
	"testing"
)

func TestBgraToNV12(t *testing.T) {
	// 2x2: putih, hitam, merah, biru (BGRA).
	src := &frame{width: 2, height: 2, pixels: []byte{
		255, 255, 255, 255, 0, 0, 0, 255,
		0, 0, 255, 255, 255, 0, 0, 255,
	}}
	nv12 := bgraToNV12(src, nil)
	if len(nv12) != 6 {
		t.Fatalf("panjang NV12 %d, mau 6", len(nv12))
	}
	// Y putih ~235, hitam 16.
	if nv12[0] < 230 || nv12[1] != 16 {
		t.Fatalf("Y putih/hitam = %d/%d", nv12[0], nv12[1])
	}
	// UV rata-rata harus dalam rentang wajar.
	if nv12[4] < 16 || nv12[4] > 240 || nv12[5] < 16 || nv12[5] > 240 {
		t.Fatalf("UV di luar rentang: %v", nv12[4:])
	}
	// Abu-abu netral: U=V=128.
	gray := &frame{width: 2, height: 2, pixels: bytes.Repeat([]byte{128, 128, 128, 255}, 4)}
	nv12 = bgraToNV12(gray, nv12)
	if nv12[4] != 128 || nv12[5] != 128 {
		t.Fatalf("UV abu-abu = %d/%d, mau 128/128", nv12[4], nv12[5])
	}
}

func TestToAnnexB(t *testing.T) {
	annexB := []byte{0, 0, 0, 1, 0x67, 1, 2, 0, 0, 1, 0x68, 3}
	if got := toAnnexB(annexB); !bytes.Equal(got, annexB) {
		t.Fatalf("Annex B berubah: %v", got)
	}
	// AVCC: dua NAL berawalan panjang.
	var avcc []byte
	for _, nal := range [][]byte{{0x67, 1, 2}, {0x65, 9}} {
		var lenBuf [4]byte
		binary.BigEndian.PutUint32(lenBuf[:], uint32(len(nal)))
		avcc = append(avcc, lenBuf[:]...)
		avcc = append(avcc, nal...)
	}
	got := toAnnexB(avcc)
	if !hasNALType(got, 7) || !hasNALType(got, 5) {
		t.Fatalf("konversi AVCC gagal: %v tipe %v", got, nalTypes(got))
	}
}

func TestSequenceHeaderToAnnexB(t *testing.T) {
	sps := []byte{0x67, 0x64, 0x00, 0x28}
	pps := []byte{0x68, 0xee, 0x3c}
	avcc := []byte{1, 0x64, 0x00, 0x28, 0xff, 0xe1, 0, byte(len(sps))}
	avcc = append(avcc, sps...)
	avcc = append(avcc, 1, 0, byte(len(pps)))
	avcc = append(avcc, pps...)
	got := sequenceHeaderToAnnexB(avcc)
	if !hasNALType(got, 7) || !hasNALType(got, 8) {
		t.Fatalf("avcC gagal: %v tipe %v", got, nalTypes(got))
	}
	annexB := []byte{0, 0, 0, 1, 0x67, 1, 0, 0, 0, 1, 0x68, 2}
	if got := sequenceHeaderToAnnexB(annexB); !bytes.Equal(got, annexB) {
		t.Fatalf("Annex B sequence header berubah: %v", got)
	}
	if got := sequenceHeaderToAnnexB([]byte{9, 9}); got != nil {
		t.Fatalf("data rusak harus nil, dapat %v", got)
	}
}

func TestH264ConfigValidate(t *testing.T) {
	if err := (h264Config{width: 1920, height: 864, fps: 30, bitrate: 8_000_000}).validate(); err != nil {
		t.Fatal(err)
	}
	if err := (h264Config{width: 1919, height: 864, fps: 30, bitrate: 8_000_000}).validate(); err == nil {
		t.Fatal("lebar ganjil harus ditolak")
	}
}
