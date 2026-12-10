//go:build windows

package main

import (
	"fmt"
	"log"
	"sync"
	"syscall"
	"unsafe"
)

// Capture DXGI Desktop Duplication: jalur grafis modern Windows.
// GPU memberi frame desktop langsung beserta info perubahan, jauh lebih
// ringan daripada BitBlt GDI seluruh layar. Bila DXGI tidak tersedia
// (driver lama, sesi RDP, dsb) pemanggil kembali ke capture GDI.

var (
	d3d11                 = syscall.NewLazyDLL("d3d11.dll")
	procD3D11CreateDevice = d3d11.NewProc("D3D11CreateDevice")
)

type guid struct {
	data1 uint32
	data2 uint16
	data3 uint16
	data4 [8]byte
}

var (
	iidIDXGIDevice     = guid{0x54ec77fa, 0x1377, 0x44e6, [8]byte{0x8c, 0x32, 0x88, 0xfd, 0x5f, 0x44, 0xc8, 0x4c}}
	iidIDXGIOutput1    = guid{0x00cddea8, 0x939b, 0x4b83, [8]byte{0xa3, 0x40, 0xa6, 0x85, 0x22, 0x66, 0x66, 0xcc}}
	iidID3D11Texture2D = guid{0x6f15aaf2, 0xd208, 0x4e88, [8]byte{0x9a, 0xb4, 0x48, 0x95, 0x35, 0xd3, 0x4f, 0x9c}}
)

// comCall memanggil metode COM lewat vtable.
func comCall(obj uintptr, index int, args ...uintptr) uintptr {
	vtable := *(*uintptr)(unsafe.Pointer(obj))
	method := *(*uintptr)(unsafe.Pointer(vtable + uintptr(index)*unsafe.Sizeof(uintptr(0))))
	all := append([]uintptr{obj}, args...)
	r, _, _ := syscall.SyscallN(method, all...)
	return r
}

func comRelease(obj uintptr) {
	if obj != 0 {
		comCall(obj, 2) // IUnknown::Release
	}
}

func comQueryInterface(obj uintptr, iid *guid) (uintptr, error) {
	var out uintptr
	hr := comCall(obj, 0, uintptr(unsafe.Pointer(iid)), uintptr(unsafe.Pointer(&out)))
	if int32(hr) < 0 || out == 0 {
		return 0, fmt.Errorf("QueryInterface gagal: 0x%08x", uint32(hr))
	}
	return out, nil
}

type d3d11Texture2DDesc struct {
	width, height, mipLevels, arraySize, format uint32
	sampleCount, sampleQuality                  uint32
	usage, bindFlags, cpuAccessFlags, miscFlags uint32
}

type d3d11MappedSubresource struct {
	data       uintptr
	rowPitch   uint32
	depthPitch uint32
}

type dxgiDuplication struct {
	device      uintptr
	context     uintptr
	duplication uintptr
	staging     uintptr
	width       int
	height      int
	lastFrame   *frame
}

var (
	dxgiMu      sync.Mutex
	dxgiState   *dxgiDuplication
	dxgiFailed  bool
	dxgiLogOnce sync.Once
)

// captureDXGI mengambil frame desktop lewat DXGI. Mengembalikan galat
// bila DXGI tidak tersedia agar pemanggil memakai GDI.
func captureDXGI() (*captured, error) {
	dxgiMu.Lock()
	defer dxgiMu.Unlock()
	if dxgiFailed {
		return nil, fmt.Errorf("DXGI tidak tersedia")
	}
	if dxgiState == nil {
		state, err := initDXGI()
		if err != nil {
			dxgiFailed = true
			dxgiLogOnce.Do(func() { log.Printf("DXGI tidak tersedia (%v), memakai capture GDI", err) })
			return nil, err
		}
		dxgiState = state
		log.Printf("capture DXGI aktif: %dx%d", state.width, state.height)
	}
	f, err := dxgiState.acquire()
	if err != nil {
		// Duplikasi bisa putus saat resolusi berubah / layar terkunci.
		// Buang state dan coba inisialisasi ulang pada panggilan berikut;
		// kali ini laporkan galat agar GDI menutup celahnya.
		dxgiState.release()
		dxgiState = nil
		return nil, err
	}
	return f, nil
}

func initDXGI() (*dxgiDuplication, error) {
	ensureDpiAwareness()
	var device, context uintptr
	var featureLevel uint32
	levels := []uint32{0xb000, 0xa100, 0xa000} // 11_0, 10_1, 10_0
	hr, _, _ := procD3D11CreateDevice.Call(
		0,    // adapter bawaan
		1,    // D3D_DRIVER_TYPE_HARDWARE
		0,    // software rasterizer
		0x20, // D3D11_CREATE_DEVICE_BGRA_SUPPORT
		uintptr(unsafe.Pointer(&levels[0])), uintptr(len(levels)),
		7, // D3D11_SDK_VERSION
		uintptr(unsafe.Pointer(&device)),
		uintptr(unsafe.Pointer(&featureLevel)),
		uintptr(unsafe.Pointer(&context)),
	)
	if int32(hr) < 0 || device == 0 {
		return nil, fmt.Errorf("D3D11CreateDevice gagal: 0x%08x", uint32(hr))
	}
	state := &dxgiDuplication{device: device, context: context}
	cleanup := func(err error) (*dxgiDuplication, error) {
		state.release()
		return nil, err
	}

	dxgiDevice, err := comQueryInterface(device, &iidIDXGIDevice)
	if err != nil {
		return cleanup(err)
	}
	defer comRelease(dxgiDevice)

	var adapter uintptr
	if hr := comCall(dxgiDevice, 7, uintptr(unsafe.Pointer(&adapter))); int32(hr) < 0 || adapter == 0 { // GetAdapter
		return cleanup(fmt.Errorf("GetAdapter gagal: 0x%08x", uint32(hr)))
	}
	defer comRelease(adapter)

	var output uintptr
	if hr := comCall(adapter, 7, 0, uintptr(unsafe.Pointer(&output))); int32(hr) < 0 || output == 0 { // EnumOutputs(0)
		return cleanup(fmt.Errorf("EnumOutputs gagal: 0x%08x", uint32(hr)))
	}
	defer comRelease(output)

	output1, err := comQueryInterface(output, &iidIDXGIOutput1)
	if err != nil {
		return cleanup(err)
	}
	defer comRelease(output1)

	var duplication uintptr
	if hr := comCall(output1, 22, device, uintptr(unsafe.Pointer(&duplication))); int32(hr) < 0 || duplication == 0 { // DuplicateOutput
		return cleanup(fmt.Errorf("DuplicateOutput gagal: 0x%08x", uint32(hr)))
	}
	state.duplication = duplication

	// Ukuran desktop dari metrik layar fisik; staging texture dibuat
	// mengikuti ukuran frame pertama yang datang.
	width64, _, _ := procGetSystemMetrics.Call(78)  // SM_CXVIRTUALSCREEN
	height64, _, _ := procGetSystemMetrics.Call(79) // SM_CYVIRTUALSCREEN
	state.width, state.height = int(width64), int(height64)
	if state.width <= 0 || state.height <= 0 {
		return cleanup(fmt.Errorf("ukuran layar tidak terbaca"))
	}
	return state, nil
}

func (d *dxgiDuplication) release() {
	comRelease(d.staging)
	comRelease(d.duplication)
	comRelease(d.context)
	comRelease(d.device)
	d.staging, d.duplication, d.context, d.device = 0, 0, 0, 0
}

// acquire mengambil frame terbaru. Bila tidak ada frame baru, frame
// terakhir dikembalikan apa adanya.
func (d *dxgiDuplication) acquire() (*captured, error) {
	var frameInfo [64]byte
	var resource uintptr
	hr := comCall(d.duplication, 8, 100, uintptr(unsafe.Pointer(&frameInfo[0])), uintptr(unsafe.Pointer(&resource))) // AcquireNextFrame(0ms)
	if uint32(hr) == 0x887a0027 {                                                                                    // DXGI_ERROR_WAIT_TIMEOUT: tidak ada frame baru
		if d.lastFrame != nil {
			return &captured{frame: d.lastFrame, hasMeta: true, unchanged: true}, nil
		}
		// Frame pertama: tunggu sampai ada.
		hr = comCall(d.duplication, 8, 1000, uintptr(unsafe.Pointer(&frameInfo[0])), uintptr(unsafe.Pointer(&resource)))
	}
	if int32(hr) < 0 || resource == 0 {
		return nil, fmt.Errorf("AcquireNextFrame gagal: 0x%08x", uint32(hr))
	}
	defer comCall(d.duplication, 14) // ReleaseFrame
	defer comRelease(resource)

	dirty, moves := d.frameMetadata(&frameInfo)

	texture, err := comQueryInterface(resource, &iidID3D11Texture2D)
	if err != nil {
		return nil, err
	}
	defer comRelease(texture)

	var desc d3d11Texture2DDesc
	comCall(texture, 10, uintptr(unsafe.Pointer(&desc))) // GetDesc
	width, height := int(desc.width), int(desc.height)
	if width <= 0 || height <= 0 {
		return nil, fmt.Errorf("ukuran tekstur DXGI tidak wajar: %dx%d", width, height)
	}
	if d.staging == 0 || d.width != width || d.height != height {
		comRelease(d.staging)
		d.staging = 0
		stagingDesc := d3d11Texture2DDesc{
			width: desc.width, height: desc.height, mipLevels: 1, arraySize: 1,
			format: desc.format, sampleCount: 1,
			usage:          3,       // D3D11_USAGE_STAGING
			cpuAccessFlags: 0x20000, // D3D11_CPU_ACCESS_READ
		}
		var staging uintptr
		if hr := comCall(d.device, 5, uintptr(unsafe.Pointer(&stagingDesc)), 0, uintptr(unsafe.Pointer(&staging))); int32(hr) < 0 || staging == 0 { // CreateTexture2D
			return nil, fmt.Errorf("CreateTexture2D staging gagal: 0x%08x", uint32(hr))
		}
		d.staging = staging
		d.width, d.height = width, height
	}

	comCall(d.context, 47, d.staging, texture) // CopyResource
	var mapped d3d11MappedSubresource
	if hr := comCall(d.context, 14, d.staging, 0, 1, 0, uintptr(unsafe.Pointer(&mapped))); int32(hr) < 0 { // Map READ
		return nil, fmt.Errorf("Map staging gagal: 0x%08x", uint32(hr))
	}
	pixels := make([]byte, width*height*4)
	rowBytes := width * 4
	for y := 0; y < height; y++ {
		src := unsafe.Slice((*byte)(unsafe.Pointer(mapped.data+uintptr(y)*uintptr(mapped.rowPitch))), rowBytes)
		copy(pixels[y*rowBytes:(y+1)*rowBytes], src)
	}
	comCall(d.context, 15, d.staging, 0) // Unmap

	// Format DXGI B8G8R8A8 sama dengan BGRA yang dipakai server.
	f := &frame{width: width, height: height, pixels: pixels}
	d.lastFrame = f
	return &captured{frame: f, dirty: dirty, moves: moves, hasMeta: true}, nil
}

// frameMetadata membaca dirty rects dan move rects dari DXGI untuk frame
// yang sedang dipegang. TotalMetadataBufferSize ada di offset 40 pada
// DXGI_OUTDUPL_FRAME_INFO.
func (d *dxgiDuplication) frameMetadata(frameInfo *[64]byte) ([]rect, []moveRect) {
	total := *(*uint32)(unsafe.Pointer(&frameInfo[40]))
	if total == 0 || total > 16<<20 {
		return nil, nil
	}
	buf := make([]byte, total)
	var required uint32
	var moves []moveRect
	// GetFrameMoveRects (indeks 10): tiap entri 24 byte
	// (SourcePoint x,y + DestinationRect left,top,right,bottom).
	if hr := comCall(d.duplication, 10, uintptr(total), uintptr(unsafe.Pointer(&buf[0])), uintptr(unsafe.Pointer(&required))); int32(hr) >= 0 {
		for off := 0; off+24 <= int(required) && off+24 <= len(buf); off += 24 {
			v := func(i int) int { return int(*(*int32)(unsafe.Pointer(&buf[off+i*4]))) }
			moves = append(moves, moveRect{
				srcX: v(0), srcY: v(1),
				dst: rect{v(2), v(3), v(4) - v(2), v(5) - v(3)},
			})
		}
	}
	var dirty []rect
	// GetFrameDirtyRects (indeks 9): tiap entri RECT 16 byte.
	if hr := comCall(d.duplication, 9, uintptr(total), uintptr(unsafe.Pointer(&buf[0])), uintptr(unsafe.Pointer(&required))); int32(hr) >= 0 {
		for off := 0; off+16 <= int(required) && off+16 <= len(buf); off += 16 {
			v := func(i int) int { return int(*(*int32)(unsafe.Pointer(&buf[off+i*4]))) }
			dirty = append(dirty, rect{v(0), v(1), v(2) - v(0), v(3) - v(1)})
		}
	}
	return dirty, moves
}
