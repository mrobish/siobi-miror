package main

import (
	"encoding/binary"
	"fmt"
	"runtime"
	"sync"
	"time"
)

// Tahap 1 H.264: encoder hardware Media Foundation di sisi server saja.
// Protokol RFB dan klien Android belum diubah; berkas ini berisi bagian
// yang tidak bergantung platform (konversi warna, Annex B, uji mandiri)
// agar bisa dites di Linux. Wrapper MFT ada di h264_windows.go.

type h264Config struct {
	width   int // harus genap
	height  int // harus genap
	fps     int
	bitrate int // bit per detik
}

func (c h264Config) validate() error {
	if c.width < 64 || c.height < 64 || c.width%2 != 0 || c.height%2 != 0 {
		return fmt.Errorf("ukuran H.264 harus genap dan minimal 64x64, bukan %dx%d", c.width, c.height)
	}
	if c.fps < 1 || c.fps > 120 {
		return fmt.Errorf("fps H.264 tidak wajar: %d", c.fps)
	}
	if c.bitrate < 100_000 || c.bitrate > 100_000_000 {
		return fmt.Errorf("bitrate H.264 tidak wajar: %d", c.bitrate)
	}
	return nil
}

// h264Packet satu keluaran encoder: Annex B siap kirim.
type h264Packet struct {
	data     []byte
	keyframe bool
	pts      int64 // satuan 100ns mengikuti waktu sampel masukan
}

type h264EncoderInfo struct {
	name     string
	hardware bool
	async    bool
	notes    []string // pengaturan low-delay yang diterima encoder
}

type h264Encoder interface {
	Info() h264EncoderInfo
	// Encode mengkode satu frame BGRA. Keluaran boleh kosong bila encoder
	// masih menahan frame (async); paket yang sudah jadi dikembalikan.
	Encode(f *frame) ([]h264Packet, error)
	// ForceKeyframe meminta frame berikutnya jadi IDR.
	ForceKeyframe() error
	// Drain mengosongkan encoder dan mengambil semua paket tersisa.
	Drain() ([]h264Packet, error)
	Close()
}

// bgraToNV12 mengubah frame BGRA menjadi NV12 (Y plane lalu UV selang-seling),
// BT.601 rentang terbatas (16-235), aritmetika integer. Warna kroma dirata-rata
// dari blok 2x2. Baris diproses paralel seperti stretchFrame.
func bgraToNV12(src *frame, dst []byte) []byte {
	w, h := src.width, src.height
	need := w*h + w*h/2
	if cap(dst) < need {
		dst = make([]byte, need)
	}
	dst = dst[:need]
	yPlane := dst[:w*h]
	uvPlane := dst[w*h:]

	workers := runtime.NumCPU()
	if workers > 8 {
		workers = 8
	}
	if h < 256 {
		workers = 1
	}
	var wg sync.WaitGroup
	rowsPer := (h/2 + workers - 1) / workers // satuan pasangan baris
	for start := 0; start < h/2; start += rowsPer {
		end := start + rowsPer
		if end > h/2 {
			end = h / 2
		}
		wg.Add(1)
		go func(start, end int) {
			defer wg.Done()
			for pair := start; pair < end; pair++ {
				for dy := 0; dy < 2; dy++ {
					y := pair*2 + dy
					row := src.pixels[y*w*4 : (y+1)*w*4]
					out := yPlane[y*w : (y+1)*w]
					for x := 0; x < w; x++ {
						b := int(row[x*4])
						g := int(row[x*4+1])
						r := int(row[x*4+2])
						out[x] = clampByte(16 + ((66*r + 129*g + 25*b + 128) >> 8))
					}
				}
				row0 := src.pixels[(pair*2)*w*4 : (pair*2+1)*w*4]
				row1 := src.pixels[(pair*2+1)*w*4 : (pair*2+2)*w*4]
				uv := uvPlane[pair*w : (pair+1)*w]
				for x := 0; x < w; x += 2 {
					var r, g, b int
					for _, row := range [2][]byte{row0, row1} {
						for dx := 0; dx < 2; dx++ {
							p := (x + dx) * 4
							b += int(row[p])
							g += int(row[p+1])
							r += int(row[p+2])
						}
					}
					r, g, b = r/4, g/4, b/4
					uv[x] = clampByte(128 + ((-38*r - 74*g + 112*b + 128) >> 8))
					uv[x+1] = clampByte(128 + ((112*r - 94*g - 18*b + 128) >> 8))
				}
			}
		}(start, end)
	}
	wg.Wait()
	return dst
}

func clampByte(v int) byte {
	if v < 0 {
		return 0
	}
	if v > 255 {
		return 255
	}
	return byte(v)
}

// annexBStartCode mengembalikan panjang start code di posisi i (3 atau 4), 0 bila bukan.
func annexBStartCode(data []byte, i int) int {
	if i+3 <= len(data) && data[i] == 0 && data[i+1] == 0 && data[i+2] == 1 {
		return 3
	}
	if i+4 <= len(data) && data[i] == 0 && data[i+1] == 0 && data[i+2] == 0 && data[i+3] == 1 {
		return 4
	}
	return 0
}

// splitAnnexB memecah aliran Annex B menjadi NAL unit (tanpa start code).
func splitAnnexB(data []byte) [][]byte {
	var nals [][]byte
	start := -1
	for i := 0; i < len(data); {
		if n := annexBStartCode(data, i); n > 0 {
			if start >= 0 && i > start {
				nals = append(nals, data[start:i])
			}
			i += n
			start = i
			continue
		}
		i++
	}
	if start >= 0 && start < len(data) {
		nals = append(nals, data[start:])
	}
	return nals
}

// toAnnexB memastikan keluaran encoder berbentuk Annex B. Encoder MF umumnya
// sudah Annex B, tetapi sebagian memberi AVCC (panjang 4 byte di depan NAL).
func toAnnexB(data []byte) []byte {
	if len(data) == 0 {
		return data
	}
	if annexBStartCode(data, 0) > 0 {
		return data
	}
	// Coba tafsir AVCC: rangkaian [panjang uint32 BE][NAL].
	out := make([]byte, 0, len(data)+16)
	for off := 0; off+4 <= len(data); {
		n := int(binary.BigEndian.Uint32(data[off:]))
		off += 4
		if n <= 0 || off+n > len(data) {
			return data // bukan AVCC yang valid; kembalikan apa adanya
		}
		out = append(out, 0, 0, 0, 1)
		out = append(out, data[off:off+n]...)
		off += n
	}
	if len(out) == 0 {
		return data
	}
	return out
}

// sequenceHeaderToAnnexB mengubah MF_MT_MPEG_SEQUENCE_HEADER menjadi Annex B.
// Bentuknya bisa Annex B langsung atau avcC (konfigurasi AVCC):
// [1][profil][kompat][level][0xFF][0xE1][len SPS][SPS][1][len PPS][PPS].
func sequenceHeaderToAnnexB(data []byte) []byte {
	if len(data) == 0 {
		return nil
	}
	if annexBStartCode(data, 0) > 0 {
		return append([]byte(nil), data...)
	}
	if len(data) < 7 || data[0] != 1 {
		return nil
	}
	off := 5
	numSPS := int(data[off] & 0x1f)
	off++
	var out []byte
	readNALs := func(count int) bool {
		for i := 0; i < count; i++ {
			if off+2 > len(data) {
				return false
			}
			n := int(binary.BigEndian.Uint16(data[off:]))
			off += 2
			if n <= 0 || off+n > len(data) {
				return false
			}
			out = append(out, 0, 0, 0, 1)
			out = append(out, data[off:off+n]...)
			off += n
		}
		return true
	}
	if !readNALs(numSPS) || off >= len(data) {
		return nil
	}
	numPPS := int(data[off])
	off++
	if !readNALs(numPPS) {
		return nil
	}
	return out
}

// nalTypes daftar tipe NAL (5 bit bawah byte pertama) dalam Annex B.
func nalTypes(data []byte) []int {
	var types []int
	for _, nal := range splitAnnexB(data) {
		if len(nal) > 0 {
			types = append(types, int(nal[0]&0x1f))
		}
	}
	return types
}

func hasNALType(data []byte, want int) bool {
	for _, t := range nalTypes(data) {
		if t == want {
			return true
		}
	}
	return false
}

// syntheticFrame gambar uji: gradasi bergerak + blok tajam mirip teks,
// agar encoder bekerja seperti menghadapi layar sungguhan.
func syntheticFrame(w, h, index int) *frame {
	f := &frame{width: w, height: h, pixels: make([]byte, w*h*4)}
	shift := index * 7
	for y := 0; y < h; y++ {
		row := f.pixels[y*w*4 : (y+1)*w*4]
		for x := 0; x < w; x++ {
			r := byte((x + shift) * 255 / max(w, 1))
			g := byte(y * 255 / max(h, 1))
			b := byte((x + y + shift) % 256)
			// Blok-blok hitam-putih kecil: tepi tajam seperti huruf.
			if (x/16+y/16)%2 == 0 && x%16 < 8 && y%16 < 8 {
				r, g, b = 0, 0, 0
			}
			row[x*4], row[x*4+1], row[x*4+2], row[x*4+3] = b, g, r, 255
		}
	}
	return f
}

// runTestH264 uji mandiri --test-h264: membuktikan encoder hardware
// (QuickSync/AMF) hidup di laptop Bos tanpa mengubah klien.
// Ukuran mengikuti kiriman bawaan: aspek 20:9, tinggi maks 864.
func runTestH264(bitrate int) error {
	cfg := h264Config{width: 1920, height: 864, fps: 30, bitrate: bitrate}
	enc, err := newH264Encoder(cfg)
	if err != nil {
		return err
	}
	defer enc.Close()
	info := enc.Info()
	jenis := "software"
	if info.hardware {
		jenis = "hardware"
	}
	mode := "sinkron"
	if info.async {
		mode = "async"
	}
	fmt.Printf("Encoder H.264: %s (%s, %s)\n", info.name, jenis, mode)
	for _, note := range info.notes {
		fmt.Printf("  pengaturan: %s\n", note)
	}
	fmt.Printf("Menguji %dx%d %dfps bitrate %d bps...\n", cfg.width, cfg.height, cfg.fps, cfg.bitrate)

	const frames = 60
	var packets []h264Packet
	var totalEncode time.Duration
	var maxEncode time.Duration
	for i := 0; i < frames; i++ {
		if i == frames/2 {
			if err := enc.ForceKeyframe(); err != nil {
				fmt.Printf("  catatan: ForceKeyframe gagal: %v\n", err)
			}
		}
		start := time.Now()
		out, err := enc.Encode(syntheticFrame(cfg.width, cfg.height, i))
		elapsed := time.Since(start)
		if err != nil {
			return fmt.Errorf("encode frame %d: %w", i, err)
		}
		totalEncode += elapsed
		if elapsed > maxEncode {
			maxEncode = elapsed
		}
		packets = append(packets, out...)
	}
	rest, err := enc.Drain()
	if err != nil {
		return fmt.Errorf("drain encoder: %w", err)
	}
	packets = append(packets, rest...)

	totalBytes, keyframes := 0, 0
	sps, pps := false, false
	for _, p := range packets {
		totalBytes += len(p.data)
		if p.keyframe {
			keyframes++
		}
		sps = sps || hasNALType(p.data, 7)
		pps = pps || hasNALType(p.data, 8)
	}
	fmt.Printf("Frame masuk: %d, paket keluar: %d, total %d byte\n", frames, len(packets), totalBytes)
	fmt.Printf("Keyframe (IDR): %d, SPS: %v, PPS: %v\n", keyframes, sps, pps)
	if len(packets) > 0 {
		fmt.Printf("Paket pertama: %d byte, tipe NAL %v\n", len(packets[0].data), nalTypes(packets[0].data))
	}
	fmt.Printf("Waktu encode per frame: rata-rata %.2f ms, maks %.2f ms (termasuk konversi NV12)\n",
		float64(totalEncode.Microseconds())/frames/1000, float64(maxEncode.Microseconds())/1000)
	if len(packets) == 0 || !sps || !pps || keyframes == 0 {
		return fmt.Errorf("encoder tidak menghasilkan aliran H.264 yang lengkap")
	}
	fmt.Println("Uji H.264 lulus.")
	return nil
}
