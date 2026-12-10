//go:build windows

package main

import (
	"fmt"
	"log"
	"runtime"
	"strings"
	"syscall"
	"time"
	"unsafe"
)

// Encoder H.264 Media Foundation lewat COM mentah, pola sama dengan DXGI:
// tanpa cgo, semua panggilan diperiksa, rilis ditunda dengan defer.
//
// Urutan pilihan: MFT hardware (QuickSync Intel / AMF AMD) hasil MFTEnumEx,
// dicoba satu per satu; bila semua gagal, encoder software Microsoft
// (CLSID_CMSH264EncoderMFT) sebagai cadangan terakhir. Encoder hardware
// umumnya async: harus dibuka kuncinya (MF_TRANSFORM_ASYNC_UNLOCK) dan
// diberi makan mengikuti peristiwa METransformNeedInput/HaveOutput.

var (
	mfplat                   = syscall.NewLazyDLL("mfplat.dll")
	ole32                    = syscall.NewLazyDLL("ole32.dll")
	procMFStartup            = mfplat.NewProc("MFStartup")
	procMFShutdown           = mfplat.NewProc("MFShutdown")
	procMFTEnumEx            = mfplat.NewProc("MFTEnumEx")
	procMFCreateMediaType    = mfplat.NewProc("MFCreateMediaType")
	procMFCreateSample       = mfplat.NewProc("MFCreateSample")
	procMFCreateMemoryBuffer = mfplat.NewProc("MFCreateMemoryBuffer")
	procCoInitializeEx       = ole32.NewProc("CoInitializeEx")
	procCoUninitialize       = ole32.NewProc("CoUninitialize")
	procCoCreateInstance     = ole32.NewProc("CoCreateInstance")
	procCoTaskMemFree        = ole32.NewProc("CoTaskMemFree")
)

func g(a uint32, b, c uint16, d ...byte) guid {
	var tail [8]byte
	copy(tail[:], d)
	return guid{a, b, c, tail}
}

var (
	iidIMFTransform           = g(0xbf94c121, 0x5b05, 0x4e6f, 0x80, 0x00, 0xba, 0x59, 0x89, 0x61, 0x41, 0x4d)
	iidIMFMediaEventGenerator = g(0xa27003cf, 0x2354, 0x4f2a, 0x8d, 0x6a, 0xab, 0x7c, 0xff, 0x15, 0x43, 0x7e)
	iidICodecAPI              = g(0x901db4c7, 0x31ce, 0x41a2, 0x85, 0xdc, 0x8f, 0xa0, 0xbf, 0x41, 0xb8, 0xda)
	clsidMSH264Encoder        = g(0x6ca50344, 0x051a, 0x4ded, 0x97, 0x79, 0xa4, 0x33, 0x05, 0x16, 0x5e, 0x35)

	mftCategoryVideoEncoder = g(0xf79eac7d, 0xe545, 0x4387, 0xbd, 0xee, 0xd6, 0x47, 0xd7, 0xbd, 0xe4, 0x2a)
	mfMediaTypeVideo        = g(0x73646976, 0x0000, 0x0010, 0x80, 0x00, 0x00, 0xaa, 0x00, 0x38, 0x9b, 0x71)
	mfVideoFormatH264       = g(0x34363248, 0x0000, 0x0010, 0x80, 0x00, 0x00, 0xaa, 0x00, 0x38, 0x9b, 0x71)
	mfVideoFormatNV12       = g(0x3231564e, 0x0000, 0x0010, 0x80, 0x00, 0x00, 0xaa, 0x00, 0x38, 0x9b, 0x71)

	mfMTMajorType          = g(0x48eba18e, 0xf8c9, 0x4687, 0xbf, 0x11, 0x0a, 0x74, 0xc9, 0xf9, 0x6a, 0x8f)
	mfMTSubtype            = g(0xf7e34c9a, 0x42e8, 0x4714, 0xb7, 0x4b, 0xcb, 0x29, 0xd7, 0x2c, 0x35, 0xe5)
	mfMTFrameSize          = g(0x1652c33d, 0xd6b2, 0x4012, 0xb8, 0x34, 0x72, 0x03, 0x08, 0x49, 0xa3, 0x7d)
	mfMTFrameRate          = g(0xc459a2e8, 0x3d2c, 0x4e44, 0xb1, 0x32, 0xfe, 0xe5, 0x15, 0x6c, 0x7b, 0xb0)
	mfMTPixelAspectRatio   = g(0xc6376a1e, 0x8d0a, 0x4027, 0xbe, 0x45, 0x6d, 0x9a, 0x0a, 0xd3, 0x9b, 0xb6)
	mfMTInterlaceMode      = g(0xe2724bb8, 0xe676, 0x4806, 0xb4, 0xb2, 0xa8, 0xd6, 0xef, 0xb4, 0x4c, 0xcd)
	mfMTAvgBitrate         = g(0x20332624, 0xfb0d, 0x4d9e, 0xbd, 0x0d, 0xcb, 0xf6, 0x78, 0x6c, 0x10, 0x2e)
	mfMTMaxKeyframeSpacing = g(0xc16eb52b, 0x73a1, 0x476f, 0x8d, 0x62, 0x83, 0x9d, 0x6a, 0x02, 0x06, 0x52)
	mfMTMpegSequenceHeader = g(0x3c036de7, 0x3ad0, 0x4c9e, 0x92, 0x16, 0xee, 0x6d, 0x6a, 0xc2, 0x1c, 0xb3)
	mfMTDefaultStride      = g(0x644b4e48, 0x1e02, 0x4516, 0xb0, 0xeb, 0xc0, 0x1c, 0xa9, 0xd4, 0x9a, 0xc6)
	mfMTVideoNominalRange  = g(0xc21b8ee5, 0xb956, 0x4071, 0x8d, 0xaf, 0x32, 0x5e, 0xdf, 0x5c, 0xab, 0x11)
	mfMTYuvMatrix          = g(0x3e23d450, 0x2c75, 0x4d25, 0xa0, 0x0e, 0xb9, 0x16, 0x70, 0xd1, 0x23, 0x27)

	mfTransformAsync       = g(0xf81a699a, 0x649a, 0x497d, 0x8c, 0x73, 0x29, 0xf8, 0xfe, 0xd6, 0xad, 0x7a)
	mfTransformAsyncUnlock = g(0xe5666d6b, 0x3422, 0x4eb6, 0xa4, 0x21, 0xda, 0x7d, 0xb1, 0xf8, 0xe2, 0x07)
	mftFriendlyName        = g(0x314ffbae, 0x5b41, 0x4c95, 0x9c, 0x19, 0x4e, 0x7d, 0x58, 0x6f, 0xac, 0xe3)

	codecAPIAVLowLatencyMode              = g(0x9c27891a, 0xed7a, 0x40e1, 0x88, 0xe8, 0xb2, 0x27, 0x27, 0xa0, 0x24, 0xee)
	codecAPIAVEncCommonLowLatency         = g(0x9d3ecd55, 0x89e8, 0x490a, 0x97, 0x0a, 0x0c, 0x95, 0x48, 0xd5, 0xa5, 0x6e)
	codecAPIAVEncCommonRealTime           = g(0x143a0ff6, 0xa131, 0x43da, 0xb8, 0x1e, 0x98, 0xfb, 0xb8, 0xec, 0x37, 0x8e)
	codecAPIAVEncMPVDefaultBPictureCount  = g(0x8d390aac, 0xdc5c, 0x4200, 0xb5, 0x7f, 0x81, 0x4d, 0x04, 0xba, 0xba, 0xb2)
	codecAPIAVEncMPVGOPSize               = g(0x95f31b26, 0x95a4, 0x41aa, 0x93, 0x03, 0x24, 0x6a, 0x7f, 0xc6, 0xee, 0xf1)
	codecAPIAVEncVideoMaxKeyframeDistance = g(0x2987123a, 0xba93, 0x4704, 0xb4, 0x89, 0xec, 0x1e, 0x5f, 0x25, 0x29, 0x2c)
	codecAPIAVEncVideoForceKeyFrame       = g(0x398c1b98, 0x8353, 0x475a, 0x9e, 0xf2, 0x8f, 0x26, 0x5d, 0x26, 0x03, 0x45)
	codecAPIAVEncCommonRateControlMode    = g(0x1c0608e9, 0x370c, 0x4710, 0x8a, 0x58, 0xcb, 0x61, 0x81, 0xc4, 0x24, 0x23)
	codecAPIAVEncCommonMeanBitRate        = g(0xf7222374, 0x2144, 0x4815, 0xb5, 0x50, 0xa3, 0x7f, 0x8e, 0x12, 0xee, 0x52)
)

const (
	mfVersion = 0x00020070 // MF_SDK_VERSION 2 << 16 | MF_API_VERSION 0x70

	mftEnumFlagSyncMFT       = 0x00000001
	mftEnumFlagAsyncMFT      = 0x00000002
	mftEnumFlagHardware      = 0x00000004
	mftEnumFlagSortAndFilter = 0x00000040

	mftMessageNotifyBeginStreaming = 0x10000001
	mftMessageNotifyEndStreaming   = 0x10000002
	mftMessageNotifyEndOfStream    = 0x10000003
	mftMessageCommandDrain         = 0x10000007

	meTransformNeedInput     = 601
	meTransformHaveOutput    = 602
	meTransformDrainComplete = 603

	mfETransformNeedMoreInput = 0xC00D6D72
	mfETransformStreamChange  = 0xC00D6D61
	mfEAttributeNotFound      = 0xC00D36E6

	mftOutputStreamProvidesSamples   = 0x00000100
	mftOutputStreamCanProvideSamples = 0x00000200
)

func hrError(what string, hr uintptr) error {
	return fmt.Errorf("%s gagal: 0x%08x", what, uint32(hr))
}

func hrFailed(hr uintptr) bool { return int32(hr) < 0 }

// Indeks vtable IMFAttributes (induk IMFActivate/IMFMediaType/IMFSample).
const (
	attrGetUINT32        = 7
	attrGetString        = 12
	attrGetAllocatedBlob = 16
	attrSetUINT32        = 21
	attrSetUINT64        = 22
	attrSetGUID          = 24
)

func attrSetUINT32Val(obj uintptr, key *guid, v uint32) uintptr {
	return comCall(obj, attrSetUINT32, uintptr(unsafe.Pointer(key)), uintptr(v))
}
func attrSetUINT64Val(obj uintptr, key *guid, v uint64) uintptr {
	return comCall(obj, attrSetUINT64, uintptr(unsafe.Pointer(key)), uintptr(v))
}
func attrSetGUIDVal(obj uintptr, key, v *guid) uintptr {
	return comCall(obj, attrSetGUID, uintptr(unsafe.Pointer(key)), uintptr(unsafe.Pointer(v)))
}
func attrGetUINT32Val(obj uintptr, key *guid) (uint32, bool) {
	var v uint32
	hr := comCall(obj, attrGetUINT32, uintptr(unsafe.Pointer(key)), uintptr(unsafe.Pointer(&v)))
	return v, !hrFailed(hr)
}

type mfH264Encoder struct {
	cfg      h264Config
	info     h264EncoderInfo
	mft      uintptr // IMFTransform
	activate uintptr // IMFActivate, 0 untuk cadangan software
	events   uintptr // IMFMediaEventGenerator, hanya async
	codecAPI uintptr

	seqHeader []byte // SPS/PPS Annex B dari tipe keluaran
	nv12      []byte
	frameNo   int64

	needInput  int
	haveOutput int
	pending    []h264Packet
	drained    bool
	closed     bool
}

type mftRegisterTypeInfo struct {
	major   guid
	subtype guid
}

func newH264Encoder(cfg h264Config) (h264Encoder, error) {
	if err := cfg.validate(); err != nil {
		return nil, err
	}
	// COM dan MF terikat thread; encoder dipakai dari satu goroutine saja.
	runtime.LockOSThread()
	enc, err := createMFH264Encoder(cfg)
	if err != nil {
		runtime.UnlockOSThread()
		return nil, err
	}
	jenis := "software"
	if enc.info.hardware {
		jenis = "hardware"
	}
	log.Printf("encoder H.264 aktif: %s (%s) %dx%d %dfps %d bps", enc.info.name, jenis, cfg.width, cfg.height, cfg.fps, cfg.bitrate)
	return enc, nil
}

func createMFH264Encoder(cfg h264Config) (*mfH264Encoder, error) {
	// COINIT_MULTITHREADED; S_FALSE (sudah diinisialisasi) bukan galat.
	if hr, _, _ := procCoInitializeEx.Call(0, 0); hrFailed(hr) {
		return nil, hrError("CoInitializeEx", hr)
	}
	if hr, _, _ := procMFStartup.Call(mfVersion, 0); hrFailed(hr) {
		procCoUninitialize.Call()
		return nil, hrError("MFStartup", hr)
	}
	cleanupMF := func() {
		procMFShutdown.Call()
		procCoUninitialize.Call()
	}

	var failures []string
	// Kandidat hardware dulu.
	activates, err := enumHardwareEncoders()
	if err != nil {
		failures = append(failures, err.Error())
	}
	for _, act := range activates {
		enc, err := tryActivateEncoder(cfg, act)
		if err == nil {
			for _, other := range activates {
				if other != act {
					comRelease(other)
				}
			}
			return enc, nil
		}
		failures = append(failures, err.Error())
		comRelease(act)
	}
	// Cadangan software Microsoft.
	enc, err := trySoftwareEncoder(cfg)
	if err == nil {
		return enc, nil
	}
	failures = append(failures, err.Error())
	cleanupMF()
	return nil, fmt.Errorf("tidak ada encoder H.264 yang bisa dipakai: %s", strings.Join(failures, "; "))
}

func enumHardwareEncoders() ([]uintptr, error) {
	outType := mftRegisterTypeInfo{major: mfMediaTypeVideo, subtype: mfVideoFormatH264}
	var activates *uintptr
	var count uint32
	flags := uintptr(mftEnumFlagHardware | mftEnumFlagAsyncMFT | mftEnumFlagSortAndFilter)
	hr, _, _ := procMFTEnumEx.Call(
		uintptr(unsafe.Pointer(&mftCategoryVideoEncoder)),
		flags,
		0,
		uintptr(unsafe.Pointer(&outType)),
		uintptr(unsafe.Pointer(&activates)),
		uintptr(unsafe.Pointer(&count)),
	)
	if hrFailed(hr) {
		return nil, hrError("MFTEnumEx hardware", hr)
	}
	if count == 0 || activates == nil {
		return nil, fmt.Errorf("tidak ada encoder H.264 hardware terdaftar")
	}
	list := unsafe.Slice(activates, count)
	out := make([]uintptr, count)
	copy(out, list)
	procCoTaskMemFree.Call(uintptr(unsafe.Pointer(activates)))
	return out, nil
}

func activateName(act uintptr) string {
	buf := make([]uint16, 256)
	hr := comCall(act, attrGetString, uintptr(unsafe.Pointer(&mftFriendlyName)),
		uintptr(unsafe.Pointer(&buf[0])), uintptr(len(buf)), 0)
	if hrFailed(hr) {
		return "encoder hardware tanpa nama"
	}
	return syscall.UTF16ToString(buf)
}

func tryActivateEncoder(cfg h264Config, act uintptr) (*mfH264Encoder, error) {
	name := activateName(act)
	var mft uintptr
	// IMFActivate::ActivateObject indeks 33.
	hr := comCall(act, 33, uintptr(unsafe.Pointer(&iidIMFTransform)), uintptr(unsafe.Pointer(&mft)))
	if hrFailed(hr) || mft == 0 {
		return nil, fmt.Errorf("%s: %w", name, hrError("ActivateObject", hr))
	}
	enc := &mfH264Encoder{cfg: cfg, mft: mft, activate: act}
	enc.info = h264EncoderInfo{name: name, hardware: true}
	if err := enc.configure(); err != nil {
		enc.shutdownMFT()
		return nil, fmt.Errorf("%s: %w", name, err)
	}
	return enc, nil
}

func trySoftwareEncoder(cfg h264Config) (*mfH264Encoder, error) {
	var mft uintptr
	hr, _, _ := procCoCreateInstance.Call(
		uintptr(unsafe.Pointer(&clsidMSH264Encoder)),
		0,
		1, // CLSCTX_INPROC_SERVER
		uintptr(unsafe.Pointer(&iidIMFTransform)),
		uintptr(unsafe.Pointer(&mft)),
	)
	if hrFailed(hr) || mft == 0 {
		return nil, hrError("CoCreateInstance encoder software Microsoft", hr)
	}
	enc := &mfH264Encoder{cfg: cfg, mft: mft}
	enc.info = h264EncoderInfo{name: "Microsoft H.264 Encoder MFT (software)", hardware: false}
	if err := enc.configure(); err != nil {
		enc.shutdownMFT()
		return nil, err
	}
	return enc, nil
}

// configure membuka kunci async, mengatur tipe keluar/masuk, dan
// pengaturan low-delay. Tipe keluaran harus sebelum tipe masukan.
func (e *mfH264Encoder) configure() error {
	// Atribut transform: cek async dan buka kuncinya.
	var attrs uintptr
	if hr := comCall(e.mft, 7, uintptr(unsafe.Pointer(&attrs))); !hrFailed(hr) && attrs != 0 { // GetAttributes
		if v, ok := attrGetUINT32Val(attrs, &mfTransformAsync); ok && v != 0 {
			e.info.async = true
			if hr := attrSetUINT32Val(attrs, &mfTransformAsyncUnlock, 1); hrFailed(hr) {
				comRelease(attrs)
				return hrError("membuka kunci MFT async", hr)
			}
		}
		comRelease(attrs)
	}
	if e.info.async {
		events, err := comQueryInterface(e.mft, &iidIMFMediaEventGenerator)
		if err != nil {
			return fmt.Errorf("MFT async tanpa IMFMediaEventGenerator: %w", err)
		}
		e.events = events
	}
	if api, err := comQueryInterface(e.mft, &iidICodecAPI); err == nil {
		e.codecAPI = api
	}

	// Pengaturan codec sebelum tipe ditetapkan (sebagian encoder menolak
	// sesudah streaming mulai); yang gagal dicatat, bukan fatal.
	e.applyCodecSettings()

	outType, err := e.makeMediaType(mfVideoFormatH264, true)
	if err != nil {
		return err
	}
	defer comRelease(outType)
	if hr := comCall(e.mft, 15, 0, outType, 0); hrFailed(hr) { // SetOutputType
		return hrError("SetOutputType H.264", hr)
	}
	inType, err := e.makeMediaType(mfVideoFormatNV12, false)
	if err != nil {
		return err
	}
	defer comRelease(inType)
	if hr := comCall(e.mft, 14, 0, inType, 0); hrFailed(hr) { // SetInputType
		return hrError("SetInputType NV12", hr)
	}
	e.refreshSequenceHeader()
	// Ulangi pengaturan yang hanya diterima sesudah tipe terpasang.
	e.applyCodecSettings()

	if hr := comCall(e.mft, 22, mftMessageNotifyBeginStreaming, 0); hrFailed(hr) { // ProcessMessage
		return hrError("ProcessMessage BEGIN_STREAMING", hr)
	}
	return nil
}

func (e *mfH264Encoder) makeMediaType(subtype guid, output bool) (uintptr, error) {
	var mt uintptr
	if hr, _, _ := procMFCreateMediaType.Call(uintptr(unsafe.Pointer(&mt))); hrFailed(hr) || mt == 0 {
		return 0, hrError("MFCreateMediaType", hr)
	}
	set := func(hr uintptr, what string) error {
		if hrFailed(hr) {
			return hrError(what, hr)
		}
		return nil
	}
	steps := []struct {
		hr   uintptr
		what string
	}{
		{attrSetGUIDVal(mt, &mfMTMajorType, &mfMediaTypeVideo), "MF_MT_MAJOR_TYPE"},
		{attrSetGUIDVal(mt, &mfMTSubtype, &subtype), "MF_MT_SUBTYPE"},
		{attrSetUINT64Val(mt, &mfMTFrameSize, uint64(uint32(e.cfg.width))<<32|uint64(uint32(e.cfg.height))), "MF_MT_FRAME_SIZE"},
		{attrSetUINT64Val(mt, &mfMTFrameRate, uint64(uint32(e.cfg.fps))<<32|1), "MF_MT_FRAME_RATE"},
		{attrSetUINT64Val(mt, &mfMTPixelAspectRatio, 1<<32|1), "MF_MT_PIXEL_ASPECT_RATIO"},
		{attrSetUINT32Val(mt, &mfMTInterlaceMode, 2), "MF_MT_INTERLACE_MODE progressive"},
	}
	for _, s := range steps {
		if err := set(s.hr, s.what); err != nil {
			comRelease(mt)
			return 0, err
		}
	}
	if output {
		attrSetUINT32Val(mt, &mfMTAvgBitrate, uint32(e.cfg.bitrate))
		attrSetUINT32Val(mt, &mfMTMaxKeyframeSpacing, 300)
	} else {
		attrSetUINT32Val(mt, &mfMTDefaultStride, uint32(e.cfg.width))
		attrSetUINT32Val(mt, &mfMTVideoNominalRange, 1) // rentang terbatas 16-235
		attrSetUINT32Val(mt, &mfMTYuvMatrix, 1)         // BT.601
	}
	return mt, nil
}

// variantBool/variantUI4 membangun VARIANT untuk ICodecAPI::SetValue.
type variant struct {
	vt       uint16
	reserved [3]uint16
	value    uint64
	_        uint64
}

func (e *mfH264Encoder) setCodecBool(key *guid, name string) {
	e.setCodecValue(key, name, variant{vt: 11, value: 0xffff}) // VT_BOOL TRUE = -1
}
func (e *mfH264Encoder) setCodecUI4(key *guid, name string, v uint32) {
	e.setCodecValue(key, name, variant{vt: 19, value: uint64(v)}) // VT_UI4
}

func (e *mfH264Encoder) setCodecValue(key *guid, name string, v variant) {
	if e.codecAPI == 0 {
		return
	}
	// ICodecAPI::SetValue indeks 9.
	hr := comCall(e.codecAPI, 9, uintptr(unsafe.Pointer(key)), uintptr(unsafe.Pointer(&v)))
	note := name + " diterima"
	if hrFailed(hr) {
		note = fmt.Sprintf("%s ditolak (0x%08x)", name, uint32(hr))
	}
	for _, existing := range e.info.notes {
		if strings.HasPrefix(existing, name+" ") {
			return // sudah dicatat pada percobaan pertama
		}
	}
	e.info.notes = append(e.info.notes, note)
}

func (e *mfH264Encoder) applyCodecSettings() {
	e.setCodecBool(&codecAPIAVLowLatencyMode, "CODECAPI_AVLowLatencyMode")
	e.setCodecBool(&codecAPIAVEncCommonLowLatency, "CODECAPI_AVEncCommonLowLatency")
	e.setCodecBool(&codecAPIAVEncCommonRealTime, "CODECAPI_AVEncCommonRealTime")
	e.setCodecUI4(&codecAPIAVEncMPVDefaultBPictureCount, "B-frame=0", 0)
	e.setCodecUI4(&codecAPIAVEncMPVGOPSize, "GOP=300", 300)
	e.setCodecUI4(&codecAPIAVEncVideoMaxKeyframeDistance, "jarak keyframe maks=300", 300)
	// LowDelayVBR (4) bila didukung, kalau tidak CBR (0).
	before := len(e.info.notes)
	e.setCodecUI4(&codecAPIAVEncCommonRateControlMode, "rate control LowDelayVBR", 4)
	if len(e.info.notes) > before && strings.Contains(e.info.notes[len(e.info.notes)-1], "ditolak") {
		e.info.notes = e.info.notes[:before]
		e.setCodecUI4(&codecAPIAVEncCommonRateControlMode, "rate control CBR", 0)
	}
	e.setCodecUI4(&codecAPIAVEncCommonMeanBitRate, "mean bitrate", uint32(e.cfg.bitrate))
}

func (e *mfH264Encoder) refreshSequenceHeader() {
	var current uintptr
	if hr := comCall(e.mft, 17, 0, uintptr(unsafe.Pointer(&current))); hrFailed(hr) || current == 0 { // GetOutputCurrentType
		return
	}
	defer comRelease(current)
	var blob uintptr
	var size uint32
	hr := comCall(current, attrGetAllocatedBlob, uintptr(unsafe.Pointer(&mfMTMpegSequenceHeader)),
		uintptr(unsafe.Pointer(&blob)), uintptr(unsafe.Pointer(&size)))
	if hrFailed(hr) || blob == 0 || size == 0 {
		return
	}
	data := unsafe.Slice((*byte)(unsafe.Pointer(blob)), size)
	if annexB := sequenceHeaderToAnnexB(data); len(annexB) > 0 {
		e.seqHeader = annexB
	}
	procCoTaskMemFree.Call(blob)
}

func (e *mfH264Encoder) Info() h264EncoderInfo { return e.info }

func (e *mfH264Encoder) ForceKeyframe() error {
	if e.codecAPI == 0 {
		return fmt.Errorf("encoder tidak mendukung ICodecAPI untuk ForceKeyframe")
	}
	v := variant{vt: 19, value: 1}
	hr := comCall(e.codecAPI, 9, uintptr(unsafe.Pointer(&codecAPIAVEncVideoForceKeyFrame)), uintptr(unsafe.Pointer(&v)))
	if hrFailed(hr) {
		return hrError("CODECAPI_AVEncVideoForceKeyFrame", hr)
	}
	return nil
}

func (e *mfH264Encoder) Encode(f *frame) ([]h264Packet, error) {
	if e.closed {
		return nil, fmt.Errorf("encoder H.264 sudah ditutup")
	}
	if f.width != e.cfg.width || f.height != e.cfg.height {
		return nil, fmt.Errorf("ukuran frame %dx%d tidak sama dengan encoder %dx%d", f.width, f.height, e.cfg.width, e.cfg.height)
	}
	e.nv12 = bgraToNV12(f, e.nv12)
	sample, err := e.makeInputSample(e.nv12)
	if err != nil {
		return nil, err
	}
	defer comRelease(sample)

	if e.info.async {
		for e.needInput == 0 {
			if err := e.pumpEvent(5 * time.Second); err != nil {
				return e.takePending(), err
			}
		}
		e.needInput--
	}
	if hr := comCall(e.mft, 23, 0, sample, 0); hrFailed(hr) { // ProcessInput
		return e.takePending(), hrError("ProcessInput", hr)
	}
	e.frameNo++
	if e.info.async {
		// Ambil keluaran yang sudah siap tanpa menunggu lama; sisanya
		// menyusul pada Encode berikut atau Drain.
		e.collectAsync(false)
	} else {
		if err := e.collectSync(); err != nil {
			return e.takePending(), err
		}
	}
	return e.takePending(), nil
}

func (e *mfH264Encoder) makeInputSample(nv12 []byte) (uintptr, error) {
	var buffer uintptr
	if hr, _, _ := procMFCreateMemoryBuffer.Call(uintptr(len(nv12)), uintptr(unsafe.Pointer(&buffer))); hrFailed(hr) || buffer == 0 {
		return 0, hrError("MFCreateMemoryBuffer", hr)
	}
	defer comRelease(buffer)
	var data uintptr
	var maxLen, curLen uint32
	// IMFMediaBuffer::Lock indeks 3.
	if hr := comCall(buffer, 3, uintptr(unsafe.Pointer(&data)), uintptr(unsafe.Pointer(&maxLen)), uintptr(unsafe.Pointer(&curLen))); hrFailed(hr) {
		return 0, hrError("IMFMediaBuffer::Lock", hr)
	}
	copy(unsafe.Slice((*byte)(unsafe.Pointer(data)), len(nv12)), nv12)
	comCall(buffer, 4)                                              // Unlock
	if hr := comCall(buffer, 6, uintptr(len(nv12))); hrFailed(hr) { // SetCurrentLength
		return 0, hrError("SetCurrentLength", hr)
	}
	var sample uintptr
	if hr, _, _ := procMFCreateSample.Call(uintptr(unsafe.Pointer(&sample))); hrFailed(hr) || sample == 0 {
		return 0, hrError("MFCreateSample", hr)
	}
	// IMFSample: AddBuffer 42, SetSampleTime 36, SetSampleDuration 38.
	if hr := comCall(sample, 42, buffer); hrFailed(hr) {
		comRelease(sample)
		return 0, hrError("IMFSample::AddBuffer", hr)
	}
	duration := int64(10_000_000 / e.cfg.fps)
	comCall(sample, 36, uintptr(e.frameNo*duration))
	comCall(sample, 38, uintptr(duration))
	return sample, nil
}

func (e *mfH264Encoder) takePending() []h264Packet {
	out := e.pending
	e.pending = nil
	return out
}

// pumpEvent menunggu satu peristiwa async dengan batas waktu. GetEvent
// memblokir, jadi dijalankan di goroutine; batas waktu menjaga uji tidak
// menggantung selamanya bila encoder macet.
func (e *mfH264Encoder) pumpEvent(timeout time.Duration) error {
	type result struct {
		eventType uint32
		hr        uintptr
	}
	ch := make(chan result, 1)
	go func() {
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()
		var event uintptr
		// IMFMediaEventGenerator::GetEvent indeks 3, flags 0 = blokir.
		hr := comCall(e.events, 3, 0, uintptr(unsafe.Pointer(&event)))
		if hrFailed(hr) || event == 0 {
			ch <- result{hr: hr}
			return
		}
		var eventType uint32
		comCall(event, 33, uintptr(unsafe.Pointer(&eventType))) // IMFMediaEvent::GetType
		comRelease(event)
		ch <- result{eventType: eventType}
	}()
	select {
	case r := <-ch:
		if hrFailed(r.hr) {
			return hrError("GetEvent encoder async", r.hr)
		}
		return e.handleEventType(r.eventType)
	case <-time.After(timeout):
		return fmt.Errorf("encoder async tidak memberi peristiwa dalam %s", timeout)
	}
}

func (e *mfH264Encoder) handleEventType(eventType uint32) error {
	switch eventType {
	case meTransformNeedInput:
		e.needInput++
	case meTransformHaveOutput:
		e.haveOutput++
		return e.processOneOutput()
	case meTransformDrainComplete:
		e.drained = true
	}
	return nil
}

// tryPumpEvent mengambil peristiwa yang sudah antre tanpa menunggu
// (MF_EVENT_FLAG_NO_WAIT), agar keluaran tidak menumpuk di encoder.
func (e *mfH264Encoder) tryPumpEvent() bool {
	var event uintptr
	hr := comCall(e.events, 3, 1, uintptr(unsafe.Pointer(&event)))
	if hrFailed(hr) || event == 0 {
		return false
	}
	var eventType uint32
	comCall(event, 33, uintptr(unsafe.Pointer(&eventType)))
	comRelease(event)
	if err := e.handleEventType(eventType); err != nil {
		log.Printf("H.264: peristiwa encoder: %v", err)
	}
	return true
}

func (e *mfH264Encoder) collectAsync(wait bool) {
	for e.tryPumpEvent() {
	}
	if wait {
		_ = e.pumpEvent(50 * time.Millisecond)
		for e.tryPumpEvent() {
		}
	}
}

func (e *mfH264Encoder) collectSync() error {
	for {
		err := e.processOneOutput()
		if err == errNeedMoreInput {
			return nil
		}
		if err != nil {
			return err
		}
	}
}

var errNeedMoreInput = fmt.Errorf("encoder butuh masukan berikutnya")

type mftOutputStreamInfo struct {
	flags     uint32
	size      uint32
	alignment uint32
}

type mftOutputDataBuffer struct {
	streamID uint32
	_        uint32
	sample   uintptr
	status   uint32
	_        uint32
	events   uintptr
}

// processOneOutput mengambil satu sampel keluaran. Untuk async, hanya
// dipanggil sesudah METransformHaveOutput.
func (e *mfH264Encoder) processOneOutput() error {
	var info mftOutputStreamInfo
	provides := false
	if hr := comCall(e.mft, 6, 0, uintptr(unsafe.Pointer(&info))); !hrFailed(hr) { // GetOutputStreamInfo
		provides = info.flags&(mftOutputStreamProvidesSamples|mftOutputStreamCanProvideSamples) != 0
	}
	var outSample uintptr
	if !provides {
		size := info.size
		if size < 256*1024 {
			size = 256 * 1024
		}
		sample, err := e.makeOutputSample(size)
		if err != nil {
			return err
		}
		outSample = sample
		defer comRelease(outSample)
	}
	buf := mftOutputDataBuffer{streamID: 0, sample: outSample}
	var status uint32
	hr := comCall(e.mft, 24, 0, 1, uintptr(unsafe.Pointer(&buf)), uintptr(unsafe.Pointer(&status))) // ProcessOutput
	if e.info.async && e.haveOutput > 0 {
		e.haveOutput--
	}
	if uint32(hr) == mfETransformNeedMoreInput {
		return errNeedMoreInput
	}
	if uint32(hr) == mfETransformStreamChange {
		return e.handleStreamChange()
	}
	if hrFailed(hr) {
		return hrError("ProcessOutput", hr)
	}
	sample := buf.sample
	if sample == 0 {
		return nil
	}
	if provides {
		defer comRelease(sample)
	}
	if buf.events != 0 {
		comRelease(buf.events)
	}
	packet, err := e.readOutputSample(sample)
	if err != nil {
		return err
	}
	if len(packet.data) > 0 {
		e.pending = append(e.pending, packet)
	}
	return nil
}

func (e *mfH264Encoder) makeOutputSample(size uint32) (uintptr, error) {
	var buffer uintptr
	if hr, _, _ := procMFCreateMemoryBuffer.Call(uintptr(size), uintptr(unsafe.Pointer(&buffer))); hrFailed(hr) || buffer == 0 {
		return 0, hrError("MFCreateMemoryBuffer keluaran", hr)
	}
	defer comRelease(buffer)
	var sample uintptr
	if hr, _, _ := procMFCreateSample.Call(uintptr(unsafe.Pointer(&sample))); hrFailed(hr) || sample == 0 {
		return 0, hrError("MFCreateSample keluaran", hr)
	}
	if hr := comCall(sample, 42, buffer); hrFailed(hr) {
		comRelease(sample)
		return 0, hrError("AddBuffer keluaran", hr)
	}
	return sample, nil
}

func (e *mfH264Encoder) handleStreamChange() error {
	// Pilih tipe keluaran H.264 yang ditawarkan encoder, pasang ulang.
	for i := 0; i < 16; i++ {
		var mt uintptr
		hr := comCall(e.mft, 13, 0, uintptr(i), uintptr(unsafe.Pointer(&mt))) // GetOutputAvailableType
		if hrFailed(hr) || mt == 0 {
			break
		}
		var subtype guid
		getHR := comCall(mt, 10, uintptr(unsafe.Pointer(&mfMTSubtype)), uintptr(unsafe.Pointer(&subtype))) // GetGUID
		if !hrFailed(getHR) && subtype == mfVideoFormatH264 {
			setHR := comCall(e.mft, 15, 0, mt, 0)
			comRelease(mt)
			if hrFailed(setHR) {
				return hrError("SetOutputType sesudah STREAM_CHANGE", setHR)
			}
			e.refreshSequenceHeader()
			return nil
		}
		comRelease(mt)
	}
	return fmt.Errorf("STREAM_CHANGE tanpa tipe keluaran H.264 yang cocok")
}

func (e *mfH264Encoder) readOutputSample(sample uintptr) (h264Packet, error) {
	var buffer uintptr
	// IMFSample::ConvertToContiguousBuffer indeks 41.
	if hr := comCall(sample, 41, uintptr(unsafe.Pointer(&buffer))); hrFailed(hr) || buffer == 0 {
		return h264Packet{}, hrError("ConvertToContiguousBuffer", hr)
	}
	defer comRelease(buffer)
	var data uintptr
	var maxLen, curLen uint32
	if hr := comCall(buffer, 3, uintptr(unsafe.Pointer(&data)), uintptr(unsafe.Pointer(&maxLen)), uintptr(unsafe.Pointer(&curLen))); hrFailed(hr) {
		return h264Packet{}, hrError("Lock buffer keluaran", hr)
	}
	raw := append([]byte(nil), unsafe.Slice((*byte)(unsafe.Pointer(data)), curLen)...)
	comCall(buffer, 4) // Unlock

	annexB := toAnnexB(raw)
	keyframe := hasNALType(annexB, 5)
	// Pastikan SPS/PPS mendahului keyframe agar dekoder bisa mulai di tengah aliran.
	if keyframe && len(e.seqHeader) > 0 && !hasNALType(annexB, 7) {
		annexB = append(append([]byte(nil), e.seqHeader...), annexB...)
	}
	var pts int64
	comCall(sample, 35, uintptr(unsafe.Pointer(&pts))) // GetSampleTime
	return h264Packet{data: annexB, keyframe: keyframe, pts: pts}, nil
}

func (e *mfH264Encoder) Drain() ([]h264Packet, error) {
	if e.closed {
		return e.takePending(), nil
	}
	if e.info.async {
		if hr := comCall(e.mft, 22, mftMessageCommandDrain, 0); hrFailed(hr) {
			return e.takePending(), hrError("ProcessMessage COMMAND_DRAIN", hr)
		}
		deadline := time.Now().Add(10 * time.Second)
		for !e.drained && time.Now().Before(deadline) {
			if err := e.pumpEvent(2 * time.Second); err != nil {
				return e.takePending(), err
			}
		}
		if !e.drained {
			return e.takePending(), fmt.Errorf("drain encoder async tidak selesai dalam 10 detik")
		}
	} else {
		if hr := comCall(e.mft, 22, 1, 0); hrFailed(hr) { // MFT_MESSAGE_DRAIN
			return e.takePending(), hrError("ProcessMessage DRAIN", hr)
		}
		if err := e.collectSync(); err != nil {
			return e.takePending(), err
		}
	}
	return e.takePending(), nil
}

func (e *mfH264Encoder) shutdownMFT() {
	if e.codecAPI != 0 {
		comRelease(e.codecAPI)
		e.codecAPI = 0
	}
	if e.events != 0 {
		comRelease(e.events)
		e.events = 0
	}
	if e.mft != 0 {
		comCall(e.mft, 22, mftMessageNotifyEndStreaming, 0)
		comRelease(e.mft)
		e.mft = 0
	}
	if e.activate != 0 {
		comCall(e.activate, 34) // IMFActivate::ShutdownObject
		comRelease(e.activate)
		e.activate = 0
	}
}

func (e *mfH264Encoder) Close() {
	if e.closed {
		return
	}
	e.closed = true
	e.shutdownMFT()
	procMFShutdown.Call()
	procCoUninitialize.Call()
	runtime.UnlockOSThread()
}
