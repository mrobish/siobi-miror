package main

import (
	"bytes"
	"encoding/base64"
	"encoding/hex"
	"net"
	"os"
	"path/filepath"
	"sync"
	"testing"
	"time"
)

func testService(t *testing.T) (*fileService, string) {
	t.Helper()
	dir := t.TempDir()
	os.WriteFile(filepath.Join(dir, "halo.txt"), []byte("isi berkas"), 0o644)
	os.Mkdir(filepath.Join(dir, "sub"), 0o755)
	return &fileService{
		password: "rahasia1",
		roots:    []fileRoot{{Name: "Dokumen", Path: dir}},
		maxSize:  1 << 20,
	}, dir
}

func TestResolvePathSafety(t *testing.T) {
	svc, dir := testService(t)
	want, _ := filepath.EvalSymlinks(filepath.Join(dir, "halo.txt"))
	if p, err := svc.resolvePath("Dokumen/halo.txt"); err != nil || p != want {
		t.Fatalf("path sah gagal: %s %v", p, err)
	}
	for _, bad := range []string{
		"Dokumen/../keluar.txt", "Dokumen/sub/../../keluar",
		"RootLain/x", "/etc/passwd", "Dokumen//halo.txt",
	} {
		if _, err := svc.resolvePath(bad); err == nil {
			t.Errorf("path berbahaya diterima: %s", bad)
		}
	}
	// Symlink keluar root harus ditolak.
	outside := t.TempDir()
	os.WriteFile(filepath.Join(outside, "rahasia.txt"), []byte("x"), 0o644)
	if err := os.Symlink(outside, filepath.Join(dir, "tautan")); err == nil {
		if _, err := svc.resolvePath("Dokumen/tautan/rahasia.txt"); err == nil {
			t.Error("symlink keluar root diterima")
		}
	}
}

func TestFileFrameRoundtrip(t *testing.T) {
	var buf bytes.Buffer
	var mu sync.Mutex
	payload := []byte("chunk-data")
	if err := writeFileFrame(&buf, &mu, fileFrame{Op: "chunk", ID: 7}, payload); err != nil {
		t.Fatal(err)
	}
	f, got, err := readFileFrame(&buf)
	if err != nil || f.Op != "chunk" || f.ID != 7 || !bytes.Equal(got, payload) {
		t.Fatalf("roundtrip gagal: %+v %q %v", f, got, err)
	}
}

func dialService(t *testing.T, svc *fileService, password string) net.Conn {
	t.Helper()
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { ln.Close() })
	go func() {
		for {
			c, err := ln.Accept()
			if err != nil {
				return
			}
			go svc.handle(c)
		}
	}()
	conn, err := net.Dial("tcp", ln.Addr().String())
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { conn.Close() })
	conn.SetDeadline(time.Now().Add(10 * time.Second))
	hello, _, err := readFileFrame(conn)
	if err != nil || hello.Op != "hello" {
		t.Fatalf("hello gagal: %+v %v", hello, err)
	}
	nonce, _ := base64.StdEncoding.DecodeString(hello.Nonce)
	var mu sync.Mutex
	writeFileFrame(conn, &mu, fileFrame{Op: "auth", HMAC: hex.EncodeToString(authHMAC(password, nonce))}, nil)
	resp, _, err := readFileFrame(conn)
	if err != nil {
		t.Fatal(err)
	}
	if password == svc.password && resp.Op != "auth-ok" {
		t.Fatalf("auth sah ditolak: %+v", resp)
	}
	if password != svc.password && resp.Op != "error" {
		t.Fatalf("auth salah diterima: %+v", resp)
	}
	return conn
}

func TestFileServiceFlow(t *testing.T) {
	svc, dir := testService(t)
	dialService(t, svc, "salah123") // harus ditolak

	conn := dialService(t, svc, "rahasia1")
	var mu sync.Mutex
	send := func(f fileFrame, p []byte) { writeFileFrame(conn, &mu, f, p) }
	recv := func() (fileFrame, []byte) {
		f, p, err := readFileFrame(conn)
		if err != nil {
			t.Fatal(err)
		}
		return f, p
	}

	send(fileFrame{Op: "list", ID: 1, Path: "Dokumen"}, nil)
	f, _ := recv()
	if f.Op != "list-result" || len(f.Entries) != 2 {
		t.Fatalf("list gagal: %+v", f)
	}

	send(fileFrame{Op: "download", ID: 2, Path: "Dokumen/halo.txt"}, nil)
	f, _ = recv()
	if f.Op != "download-start" || f.Size != 10 {
		t.Fatalf("download-start gagal: %+v", f)
	}
	f, payload := recv()
	if f.Op != "chunk" || string(payload) != "isi berkas" {
		t.Fatalf("chunk gagal: %+v %q", f, payload)
	}
	f, _ = recv()
	if f.Op != "download-end" {
		t.Fatalf("download-end gagal: %+v", f)
	}

	// Unggah baru, lalu unggah ulang tanpa overwrite harus ditolak.
	upload := func(id int, overwrite bool) fileFrame {
		send(fileFrame{Op: "upload-start", ID: id, Path: "Dokumen/baru.txt", Size: 3, Overwrite: overwrite}, nil)
		f, _ := recv()
		if f.Op != "upload-ready" {
			return f
		}
		send(fileFrame{Op: "chunk", ID: id}, []byte("abc"))
		send(fileFrame{Op: "upload-end", ID: id}, nil)
		f, _ = recv()
		return f
	}
	if f := upload(3, false); f.Op != "ok" {
		t.Fatalf("unggah gagal: %+v", f)
	}
	if data, _ := os.ReadFile(filepath.Join(dir, "baru.txt")); string(data) != "abc" {
		t.Fatalf("isi unggahan salah: %q", data)
	}
	if f := upload(4, false); f.Op != "error" {
		t.Fatalf("timpa tanpa izin diterima: %+v", f)
	}

	send(fileFrame{Op: "mkdir", ID: 5, Path: "Dokumen/folder-baru"}, nil)
	if f, _ := recv(); f.Op != "ok" {
		t.Fatalf("mkdir gagal: %+v", f)
	}
	send(fileFrame{Op: "delete", ID: 6, Path: "Dokumen/baru.txt"}, nil)
	if f, _ := recv(); f.Op != "ok" {
		t.Fatalf("delete gagal: %+v", f)
	}
	send(fileFrame{Op: "delete", ID: 7, Path: "Dokumen"}, nil)
	if f, _ := recv(); f.Op != "error" {
		t.Fatalf("hapus root diterima: %+v", f)
	}
	send(fileFrame{Op: "list", ID: 8, Path: "Dokumen/../"}, nil)
	if f, _ := recv(); f.Op != "error" {
		t.Fatalf("traversal diterima: %+v", f)
	}
}
