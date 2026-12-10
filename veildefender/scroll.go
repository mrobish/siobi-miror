package main

import "hash/crc32"

// Deteksi scroll: saat halaman digeser, sebagian besar gambar hanya
// berpindah tempat secara vertikal. Daripada mengirim ulang semuanya,
// server mengirim CopyRect (geser gambar lama di klien) ditambah strip
// baru yang muncul. Ini yang membuat scroll TightVNC terasa halus.

// rowHashes menghitung hash tiap baris piksel.
func rowHashes(f *frame) []uint64 {
	hashes := make([]uint64, f.height)
	table := crc32.MakeTable(crc32.Castagnoli)
	for y := 0; y < f.height; y++ {
		// CRC32 perangkat keras, jauh lebih cepat daripada hash byte-per-byte.
		hashes[y] = uint64(crc32.Checksum(f.pixels[y*f.width*4:(y+1)*f.width*4], table))
	}
	return hashes
}

// detectScroll mencari geseran vertikal dy (positif = isi bergerak ke
// bawah, negatif = ke atas) yang membuat paling banyak baris cocok.
// Mengembalikan 0 bila tidak ada geseran yang meyakinkan.
func detectScroll(previous, current *frame) int {
	if previous == nil || current == nil ||
		previous.width != current.width || previous.height != current.height {
		return 0
	}
	h := current.height
	if h < 128 {
		return 0
	}
	prevHash := rowHashes(previous)
	curHash := rowHashes(current)

	// Indeks baris sebelumnya menurut hash untuk pencarian cepat.
	positions := make(map[uint64][]int, h)
	for y, hash := range prevHash {
		positions[hash] = append(positions[hash], y)
	}
	votes := make(map[int]int)
	for y, hash := range curHash {
		for _, py := range positions[hash] {
			dy := y - py
			if dy != 0 && dy > -h/2 && dy < h/2 {
				votes[dy]++
			}
		}
	}
	bestDy, bestVotes := 0, 0
	for dy, v := range votes {
		if v > bestVotes {
			bestDy, bestVotes = dy, v
		}
	}
	// Syarat: mayoritas baris yang tumpang tindih harus cocok persis.
	overlap := h - abs(bestDy)
	if bestDy == 0 || overlap <= 0 || bestVotes*100 < overlap*70 {
		return 0
	}
	return bestDy
}

func abs(v int) int {
	if v < 0 {
		return -v
	}
	return v
}

// shiftedFrame membuat salinan frame yang digeser dy baris, meniru hasil
// CopyRect di klien. Baris yang baru muncul dibiarkan nol agar terdeteksi
// berubah dan dikirim sebagai strip baru.
func shiftedFrame(f *frame, dy int) *frame {
	out := &frame{width: f.width, height: f.height, pixels: make([]byte, len(f.pixels))}
	rowBytes := f.width * 4
	for y := 0; y < f.height; y++ {
		srcY := y - dy
		if srcY < 0 || srcY >= f.height {
			continue
		}
		copy(out.pixels[y*rowBytes:(y+1)*rowBytes], f.pixels[srcY*rowBytes:(srcY+1)*rowBytes])
	}
	return out
}

// copyRectFor geseran dy: rectangle tujuan dan sumbernya di frame lama.
func copyRectFor(f *frame, dy int) (dst rect, srcX, srcY int) {
	if dy > 0 {
		// Isi bergerak ke bawah: sumber dari atas, tujuan di bawahnya.
		return rect{0, dy, f.width, f.height - dy}, 0, 0
	}
	return rect{0, 0, f.width, f.height + dy}, 0, -dy
}
