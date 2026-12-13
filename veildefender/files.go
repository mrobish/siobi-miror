package main

// Layanan transfer berkas Veil Defender, port terpisah 5911 agar tidak
// mencampuri aliran RFB. Mati secara bawaan; hanya jalan dengan --files.
//
// Protokol: bingkai [4 byte panjang header BE][header JSON][payload].
// Header: op,id,path,name,size,offset,overwrite,payload,message,
// entries,roots,version,nonce,hmac.
// Jabat tangan: server kirim {op:hello,version:1,nonce:base64},
// klien balas {op:auth,hmac:hex HMAC-SHA256(password,nonce)},
// server balas {op:auth-ok,roots:[{name}]} atau error lalu tutup.
// Path virtual: segmen pertama nama root, mis. "Dokumen/sub/berkas.txt";
// "" mendaftar root. Operasi: list, download, upload-start/chunk/end,
// mkdir, delete, cancel. Galat: {op:error,id,message} Bahasa Indonesia.

import (
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"log"
	"net"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"time"
)

const (
	filesPort       = 5911
	filesChunkSize  = 64 * 1024
	filesMaxHeader  = 1 << 20
	filesDefaultMax = 2 << 30 // 2 GB
)

type fileRoot struct {
	Name string `json:"name"`
	Path string `json:"-"`
}

type fileEntry struct {
	Name     string `json:"name"`
	Size     int64  `json:"size"`
	IsDir    bool   `json:"isDir"`
	Modified int64  `json:"modified"`
}

type fileFrame struct {
	Op        string      `json:"op"`
	ID        int         `json:"id,omitempty"`
	Path      string      `json:"path,omitempty"`
	Name      string      `json:"name,omitempty"`
	Size      int64       `json:"size,omitempty"`
	Offset    int64       `json:"offset,omitempty"`
	Overwrite bool        `json:"overwrite,omitempty"`
	Payload   int         `json:"payload,omitempty"`
	Message   string      `json:"message,omitempty"`
	Version   int         `json:"version,omitempty"`
	Nonce     string      `json:"nonce,omitempty"`
	HMAC      string      `json:"hmac,omitempty"`
	Entries   []fileEntry `json:"entries,omitempty"`
	Roots     []fileRoot  `json:"roots,omitempty"`
}

type fileService struct {
	password string
	roots    []fileRoot
	maxSize  int64
}

func defaultFileRoots() []fileRoot {
	home, err := os.UserHomeDir()
	if err != nil || home == "" {
		return nil
	}
	candidates := []struct{ name, dir string }{
		{"Dokumen", "Documents"},
		{"Unduhan", "Downloads"},
		{"Desktop", "Desktop"},
		{"Gambar", "Pictures"},
	}
	var roots []fileRoot
	for _, c := range candidates {
		p := filepath.Join(home, c.dir)
		if st, err := os.Stat(p); err == nil && st.IsDir() {
			roots = append(roots, fileRoot{Name: c.name, Path: p})
		}
	}
	if len(roots) == 0 {
		roots = append(roots, fileRoot{Name: "Beranda", Path: home})
	}
	return roots
}

func rootsFromPaths(paths []string) ([]fileRoot, error) {
	var roots []fileRoot
	seen := map[string]bool{}
	for _, p := range paths {
		abs, err := filepath.Abs(p)
		if err != nil {
			return nil, err
		}
		st, err := os.Stat(abs)
		if err != nil || !st.IsDir() {
			return nil, fmt.Errorf("root berkas bukan folder: %s", p)
		}
		name := filepath.Base(abs)
		if name == "." || name == string(filepath.Separator) || seen[name] {
			name = fmt.Sprintf("Root%d", len(roots)+1)
		}
		seen[name] = true
		roots = append(roots, fileRoot{Name: name, Path: abs})
	}
	return roots, nil
}

// resolvePath mengubah path virtual menjadi path asli, menolak keluar
// dari root (traversal .., absolut, symlink yang melompat keluar).
func (s *fileService) resolvePath(vpath string) (string, error) {
	vpath = strings.Trim(strings.ReplaceAll(vpath, "\\", "/"), "/")
	if vpath == "" {
		return "", fmt.Errorf("path kosong")
	}
	parts := strings.Split(vpath, "/")
	var root *fileRoot
	for i := range s.roots {
		if s.roots[i].Name == parts[0] {
			root = &s.roots[i]
			break
		}
	}
	if root == nil {
		return "", fmt.Errorf("folder root tidak dikenal: %s", parts[0])
	}
	rest := parts[1:]
	for _, p := range rest {
		if p == ".." || p == "." || p == "" || strings.ContainsRune(p, 0) {
			return "", fmt.Errorf("path tidak aman: %s", vpath)
		}
	}
	abs := filepath.Join(append([]string{root.Path}, rest...)...)
	rel, err := filepath.Rel(root.Path, abs)
	if err != nil || rel == ".." || strings.HasPrefix(rel, ".."+string(filepath.Separator)) {
		return "", fmt.Errorf("path keluar dari folder yang diizinkan")
	}
	// Symlink: evaluasi bagian yang sudah ada, pastikan tetap di root.
	if eval, err := filepath.EvalSymlinks(abs); err == nil {
		rootEval, err := filepath.EvalSymlinks(root.Path)
		if err != nil {
			rootEval = root.Path
		}
		rel, err := filepath.Rel(rootEval, eval)
		if err != nil || rel == ".." || strings.HasPrefix(rel, ".."+string(filepath.Separator)) {
			return "", fmt.Errorf("path keluar dari folder yang diizinkan")
		}
		return eval, nil
	}
	// Belum ada (unggah/mkdir): evaluasi induknya.
	if parent, err := filepath.EvalSymlinks(filepath.Dir(abs)); err == nil {
		rootEval, err := filepath.EvalSymlinks(root.Path)
		if err != nil {
			rootEval = root.Path
		}
		rel, err := filepath.Rel(rootEval, parent)
		if err != nil || rel == ".." || strings.HasPrefix(rel, ".."+string(filepath.Separator)) {
			return "", fmt.Errorf("path keluar dari folder yang diizinkan")
		}
		return filepath.Join(parent, filepath.Base(abs)), nil
	}
	return abs, nil
}

func writeFileFrame(w io.Writer, mu *sync.Mutex, f fileFrame, payload []byte) error {
	f.Payload = len(payload)
	header, err := json.Marshal(f)
	if err != nil {
		return err
	}
	mu.Lock()
	defer mu.Unlock()
	var lenBuf [4]byte
	binary.BigEndian.PutUint32(lenBuf[:], uint32(len(header)))
	if _, err := w.Write(lenBuf[:]); err != nil {
		return err
	}
	if _, err := w.Write(header); err != nil {
		return err
	}
	if len(payload) > 0 {
		_, err = w.Write(payload)
	}
	return err
}

func readFileFrame(r io.Reader) (fileFrame, []byte, error) {
	var lenBuf [4]byte
	if _, err := io.ReadFull(r, lenBuf[:]); err != nil {
		return fileFrame{}, nil, err
	}
	n := binary.BigEndian.Uint32(lenBuf[:])
	if n == 0 || n > filesMaxHeader {
		return fileFrame{}, nil, fmt.Errorf("header bingkai tidak wajar: %d", n)
	}
	header := make([]byte, n)
	if _, err := io.ReadFull(r, header); err != nil {
		return fileFrame{}, nil, err
	}
	var f fileFrame
	if err := json.Unmarshal(header, &f); err != nil {
		return fileFrame{}, nil, fmt.Errorf("header JSON rusak: %w", err)
	}
	if f.Payload < 0 || f.Payload > filesChunkSize {
		return fileFrame{}, nil, fmt.Errorf("payload tidak wajar: %d", f.Payload)
	}
	var payload []byte
	if f.Payload > 0 {
		payload = make([]byte, f.Payload)
		if _, err := io.ReadFull(r, payload); err != nil {
			return fileFrame{}, nil, err
		}
	}
	return f, payload, nil
}

func authHMAC(password string, nonce []byte) []byte {
	m := hmac.New(sha256.New, []byte(password))
	m.Write(nonce)
	return m.Sum(nil)
}

// startFileService mendengarkan port berkas; dipanggil hanya bila --files.
func startFileService(password string, roots []fileRoot, maxSize int64) {
	if len(roots) == 0 {
		roots = defaultFileRoots()
	}
	if maxSize <= 0 {
		maxSize = filesDefaultMax
	}
	svc := &fileService{password: password, roots: roots, maxSize: maxSize}
	ln, err := net.Listen("tcp", fmt.Sprintf("0.0.0.0:%d", filesPort))
	if err != nil {
		log.Printf("akses file gagal mendengarkan port %d: %v", filesPort, err)
		return
	}
	names := make([]string, len(roots))
	for i, r := range roots {
		names[i] = r.Name
	}
	log.Printf("akses file HIDUP di port %d (folder: %s)", filesPort, strings.Join(names, ", "))
	for {
		conn, err := ln.Accept()
		if err != nil {
			log.Printf("akses file terima sambungan: %v", err)
			time.Sleep(200 * time.Millisecond)
			continue
		}
		go svc.handle(conn)
	}
}

type fileConn struct {
	svc       *fileService
	conn      net.Conn
	writeMu   sync.Mutex
	cancelMu  sync.Mutex
	cancelled map[int]bool
}

func (c *fileConn) send(f fileFrame, payload []byte) error {
	return writeFileFrame(c.conn, &c.writeMu, f, payload)
}

func (c *fileConn) sendError(id int, msg string) {
	c.send(fileFrame{Op: "error", ID: id, Message: msg}, nil)
}

func (c *fileConn) isCancelled(id int) bool {
	c.cancelMu.Lock()
	defer c.cancelMu.Unlock()
	return c.cancelled[id]
}

func (s *fileService) handle(conn net.Conn) {
	defer conn.Close()
	c := &fileConn{svc: s, conn: conn, cancelled: map[int]bool{}}
	nonce := make([]byte, 32)
	if _, err := rand.Read(nonce); err != nil {
		return
	}
	conn.SetDeadline(time.Now().Add(15 * time.Second))
	if err := c.send(fileFrame{Op: "hello", Version: 1, Nonce: base64.StdEncoding.EncodeToString(nonce)}, nil); err != nil {
		return
	}
	f, _, err := readFileFrame(conn)
	if err != nil || f.Op != "auth" {
		return
	}
	got, err := hex.DecodeString(f.HMAC)
	want := authHMAC(s.password, nonce)
	if err != nil || subtle.ConstantTimeCompare(got, want) != 1 {
		log.Printf("akses file: autentikasi gagal dari %s", conn.RemoteAddr())
		time.Sleep(2 * time.Second) // perlambat tebakan kata sandi
		c.sendError(0, "Kata sandi salah.")
		return
	}
	conn.SetDeadline(time.Time{})
	if err := c.send(fileFrame{Op: "auth-ok", Roots: s.roots}, nil); err != nil {
		return
	}
	log.Printf("akses file: sesi dari %s", conn.RemoteAddr())
	for {
		f, payload, err := readFileFrame(conn)
		if err != nil {
			return
		}
		switch f.Op {
		case "cancel":
			c.cancelMu.Lock()
			c.cancelled[f.ID] = true
			c.cancelMu.Unlock()
		case "list":
			c.opList(f)
		case "download":
			go c.opDownload(f) // goroutine agar cancel terbaca
		case "upload-start":
			if !c.opUpload(f) {
				return
			}
		case "mkdir":
			c.opMkdir(f)
		case "delete":
			c.opDelete(f)
		default:
			c.sendError(f.ID, "Operasi tidak dikenal: "+f.Op)
		}
		_ = payload
	}
}

func (c *fileConn) opList(f fileFrame) {
	if strings.Trim(f.Path, "/") == "" {
		entries := make([]fileEntry, 0, len(c.svc.roots))
		for _, r := range c.svc.roots {
			entries = append(entries, fileEntry{Name: r.Name, IsDir: true})
		}
		c.send(fileFrame{Op: "list-result", ID: f.ID, Path: "", Entries: entries}, nil)
		return
	}
	abs, err := c.svc.resolvePath(f.Path)
	if err != nil {
		c.sendError(f.ID, err.Error())
		return
	}
	items, err := os.ReadDir(abs)
	if err != nil {
		c.sendError(f.ID, "Folder tidak bisa dibaca.")
		return
	}
	entries := make([]fileEntry, 0, len(items))
	for _, it := range items {
		info, err := it.Info()
		if err != nil {
			continue
		}
		entries = append(entries, fileEntry{
			Name: it.Name(), Size: info.Size(), IsDir: it.IsDir(),
			Modified: info.ModTime().UnixMilli(),
		})
	}
	sort.Slice(entries, func(i, j int) bool {
		if entries[i].IsDir != entries[j].IsDir {
			return entries[i].IsDir
		}
		return strings.ToLower(entries[i].Name) < strings.ToLower(entries[j].Name)
	})
	c.send(fileFrame{Op: "list-result", ID: f.ID, Path: f.Path, Entries: entries}, nil)
}

func (c *fileConn) opDownload(f fileFrame) {
	abs, err := c.svc.resolvePath(f.Path)
	if err != nil {
		c.sendError(f.ID, err.Error())
		return
	}
	file, err := os.Open(abs)
	if err != nil {
		c.sendError(f.ID, "Berkas tidak bisa dibuka.")
		return
	}
	defer file.Close()
	st, err := file.Stat()
	if err != nil || st.IsDir() {
		c.sendError(f.ID, "Bukan berkas.")
		return
	}
	if err := c.send(fileFrame{Op: "download-start", ID: f.ID, Size: st.Size(), Name: st.Name()}, nil); err != nil {
		return
	}
	buf := make([]byte, filesChunkSize)
	var offset int64
	for {
		if c.isCancelled(f.ID) {
			c.sendError(f.ID, "Unduhan dibatalkan.")
			return
		}
		n, rerr := file.Read(buf)
		if n > 0 {
			if err := c.send(fileFrame{Op: "chunk", ID: f.ID, Offset: offset}, buf[:n]); err != nil {
				return
			}
			offset += int64(n)
		}
		if rerr == io.EOF {
			break
		}
		if rerr != nil {
			c.sendError(f.ID, "Berkas gagal dibaca.")
			return
		}
	}
	c.send(fileFrame{Op: "download-end", ID: f.ID, Size: offset}, nil)
}

// opUpload membaca chunk sampai upload-end. Mengembalikan false bila
// sambungan harus ditutup (bingkai rusak).
func (c *fileConn) opUpload(f fileFrame) bool {
	abs, err := c.svc.resolvePath(f.Path)
	if err != nil {
		c.sendError(f.ID, err.Error())
		return true
	}
	if f.Size < 0 || f.Size > c.svc.maxSize {
		c.sendError(f.ID, fmt.Sprintf("Berkas terlalu besar (maks %d MB).", c.svc.maxSize>>20))
		return true
	}
	if _, err := os.Stat(abs); err == nil && !f.Overwrite {
		c.sendError(f.ID, "Berkas sudah ada.")
		return true
	}
	tmp := abs + ".veil-part"
	out, err := os.Create(tmp)
	if err != nil {
		c.sendError(f.ID, "Tidak bisa menulis di folder itu.")
		return true
	}
	c.send(fileFrame{Op: "upload-ready", ID: f.ID}, nil)
	var written int64
	ok := true
	for {
		chunk, payload, err := readFileFrame(c.conn)
		if err != nil {
			out.Close()
			os.Remove(tmp)
			return false
		}
		if chunk.Op == "cancel" && chunk.ID == f.ID {
			ok = false
			break
		}
		if chunk.Op == "upload-end" && chunk.ID == f.ID {
			break
		}
		if chunk.Op != "chunk" || chunk.ID != f.ID {
			out.Close()
			os.Remove(tmp)
			c.sendError(f.ID, "Urutan unggahan rusak.")
			return true
		}
		written += int64(len(payload))
		if written > c.svc.maxSize {
			ok = false
			c.sendError(f.ID, "Berkas terlalu besar.")
			break
		}
		if _, err := out.Write(payload); err != nil {
			ok = false
			c.sendError(f.ID, "Gagal menulis berkas.")
			break
		}
	}
	out.Close()
	if !ok || written != f.Size {
		os.Remove(tmp)
		if ok {
			c.sendError(f.ID, "Ukuran berkas tidak cocok, unggahan dibatalkan.")
		} else {
			c.sendError(f.ID, "Unggahan dibatalkan.")
		}
		return true
	}
	if err := os.Rename(tmp, abs); err != nil {
		os.Remove(tmp)
		c.sendError(f.ID, "Gagal menyimpan berkas.")
		return true
	}
	log.Printf("akses file: unggah %s (%d byte)", f.Path, written)
	c.send(fileFrame{Op: "ok", ID: f.ID}, nil)
	return true
}

func (c *fileConn) opMkdir(f fileFrame) {
	abs, err := c.svc.resolvePath(f.Path)
	if err != nil {
		c.sendError(f.ID, err.Error())
		return
	}
	if err := os.Mkdir(abs, 0o755); err != nil {
		c.sendError(f.ID, "Folder tidak bisa dibuat (mungkin sudah ada).")
		return
	}
	c.send(fileFrame{Op: "ok", ID: f.ID}, nil)
}

func (c *fileConn) opDelete(f fileFrame) {
	// Root sendiri tidak boleh dihapus.
	if len(strings.Split(strings.Trim(f.Path, "/"), "/")) < 2 {
		c.sendError(f.ID, "Folder utama tidak boleh dihapus.")
		return
	}
	abs, err := c.svc.resolvePath(f.Path)
	if err != nil {
		c.sendError(f.ID, err.Error())
		return
	}
	st, err := os.Stat(abs)
	if err != nil {
		c.sendError(f.ID, "Berkas tidak ditemukan.")
		return
	}
	if st.IsDir() {
		// Hanya folder kosong: aman, tidak rekursif.
		if err := os.Remove(abs); err != nil {
			c.sendError(f.ID, "Folder tidak kosong, kosongkan dulu isinya.")
			return
		}
	} else if err := os.Remove(abs); err != nil {
		c.sendError(f.ID, "Berkas tidak bisa dihapus.")
		return
	}
	log.Printf("akses file: hapus %s", f.Path)
	c.send(fileFrame{Op: "ok", ID: f.ID}, nil)
}
