//go:build windows

package main

import (
	"fmt"
	"log"
	"os"
	"path/filepath"
	"sync"
	"syscall"
	"time"
	"unsafe"
)

// Windows Service murni Go tanpa dependensi eksternal: SCM diakses lewat
// syscall Win32 (advapi32.dll). Service berjalan di Session 0 yang tidak
// bisa menangkap desktop pengguna, jadi service hanya menjadi supervisor:
// ia menjalankan exe yang sama dengan --session-worker di sesi konsol aktif
// (capture + serve di sana), tanpa tray dan tanpa jendela.

var (
	advapi32 = syscall.NewLazyDLL("advapi32.dll")
	wtsapi32 = syscall.NewLazyDLL("wtsapi32.dll")
	userenv  = syscall.NewLazyDLL("userenv.dll")

	procStartServiceCtrlDispatcherW   = advapi32.NewProc("StartServiceCtrlDispatcherW")
	procRegisterServiceCtrlHandlerExW = advapi32.NewProc("RegisterServiceCtrlHandlerExW")
	procSetServiceStatus              = advapi32.NewProc("SetServiceStatus")
	procDuplicateTokenEx              = advapi32.NewProc("DuplicateTokenEx")
	procCreateProcessAsUserW          = advapi32.NewProc("CreateProcessAsUserW")

	procWTSQueryUserToken            = wtsapi32.NewProc("WTSQueryUserToken")
	procWTSGetActiveConsoleSessionId = kernel32.NewProc("WTSGetActiveConsoleSessionId")
	procCreateEnvironmentBlock       = userenv.NewProc("CreateEnvironmentBlock")
	procDestroyEnvironmentBlock      = userenv.NewProc("DestroyEnvironmentBlock")

	procCloseHandle         = kernel32.NewProc("CloseHandle")
	procWaitForSingleObject = kernel32.NewProc("WaitForSingleObject")
	procGetExitCodeProcess  = kernel32.NewProc("GetExitCodeProcess")
	procTerminateProcess    = kernel32.NewProc("TerminateProcess")
)

const (
	serviceWin32OwnProcess = 0x00000010

	serviceStopped      = 1
	serviceStartPending = 2
	serviceStopPending  = 3
	serviceRunning      = 4

	serviceAcceptStop     = 0x00000001
	serviceAcceptShutdown = 0x00000004

	serviceControlStop        = 1
	serviceControlInterrogate = 4
	serviceControlShutdown    = 5

	errorCallNotImplemented = 120

	waitObject0 = 0
	waitTimeout = 258
	waitFailed  = 0xFFFFFFFF

	invalidSessionID = 0xFFFFFFFF

	maximumAllowed        = 0x02000000
	securityImpersonation = 2
	tokenPrimary          = 1

	createUnicodeEnvironment = 0x00000400
	createNoWindow           = 0x08000000
	startfUseShowWindow      = 0x00000001
	swHide                   = 0
)

type serviceTableEntry struct {
	lpServiceName *uint16
	lpServiceProc uintptr
}

type serviceStatus struct {
	dwServiceType             uint32
	dwCurrentState            uint32
	dwControlsAccepted        uint32
	dwWin32ExitCode           uint32
	dwServiceSpecificExitCode uint32
	dwCheckPoint              uint32
	dwWaitHint                uint32
}

type startupInfo struct {
	cb              uint32
	lpReserved      *uint16
	lpDesktop       *uint16
	lpTitle         *uint16
	dwX             uint32
	dwY             uint32
	dwXSize         uint32
	dwYSize         uint32
	dwXCountChars   uint32
	dwYCountChars   uint32
	dwFillAttribute uint32
	dwFlags         uint32
	wShowWindow     uint16
	cbReserved2     uint16
	lpReserved2     *byte
	hStdInput       uintptr
	hStdOutput      uintptr
	hStdError       uintptr
}

type processInformation struct {
	hProcess    uintptr
	hThread     uintptr
	dwProcessID uint32
	dwThreadID  uint32
}

// Keadaan service yang diakses dari callback SCM dan goroutine utama.
var svcState struct {
	mu           sync.Mutex
	statusHandle uintptr
	currentState uint32
	checkPoint   uint32
	stopOnce     sync.Once
	stopChan     chan struct{}
}

// Callback disimpan di variabel global agar tidak dibersihkan GC.
var (
	serviceMainCallback    = syscall.NewCallback(serviceMain)
	serviceHandlerCallback = syscall.NewCallback(serviceControlHandler)
)

func checkSessionWorker() error { return nil }

// runService mendaftarkan proses ini ke SCM. Hanya boleh dipanggil SCM
// (lewat installer/sc.exe start); dari konsol akan gagal dengan jelas.
var serviceAspect aspectRatio
var serviceMaxHeight int
var serviceControl bool
var serviceCapture string
var serviceFiles bool
var serviceFilesRoots []string
var serviceFilesMaxMB int64

func runService(aspect aspectRatio, maxHeight int, control bool, files bool, filesRoots []string, filesMaxMB int64) error {
	serviceAspect = aspect
	serviceMaxHeight = maxHeight
	serviceControl = control
	serviceCapture = captureMode
	serviceFiles = files
	serviceFilesRoots = filesRoots
	serviceFilesMaxMB = filesMaxMB
	svcState.stopChan = make(chan struct{})
	name, err := syscall.UTF16PtrFromString(serviceName)
	if err != nil {
		return err
	}
	table := [2]serviceTableEntry{
		{lpServiceName: name, lpServiceProc: serviceMainCallback},
		{}, // penutup tabel
	}
	r, _, callErr := procStartServiceCtrlDispatcherW.Call(uintptr(unsafe.Pointer(&table[0])))
	if r == 0 {
		return fmt.Errorf("StartServiceCtrlDispatcherW gagal (%v); mode --service hanya dipanggil SCM, gunakan installer lalu Start-Service %s, atau --console untuk pengembangan", callErr, serviceName)
	}
	return nil
}

func setServiceState(state, controlsAccepted, waitHint uint32) {
	svcState.mu.Lock()
	defer svcState.mu.Unlock()
	svcState.currentState = state
	if state == serviceStartPending || state == serviceStopPending {
		svcState.checkPoint++
	} else {
		svcState.checkPoint = 0
	}
	if svcState.statusHandle == 0 {
		return
	}
	status := serviceStatus{
		dwServiceType:      serviceWin32OwnProcess,
		dwCurrentState:     state,
		dwControlsAccepted: controlsAccepted,
		dwCheckPoint:       svcState.checkPoint,
		dwWaitHint:         waitHint,
	}
	procSetServiceStatus.Call(svcState.statusHandle, uintptr(unsafe.Pointer(&status)))
}

// serviceMain dipanggil SCM di utas dispatcher.
func serviceMain(argc, argv uintptr) uintptr {
	name, err := syscall.UTF16PtrFromString(serviceName)
	if err != nil {
		return 0
	}
	handle, _, callErr := procRegisterServiceCtrlHandlerExW.Call(
		uintptr(unsafe.Pointer(name)),
		serviceHandlerCallback,
		0,
	)
	if handle == 0 {
		log.Printf("RegisterServiceCtrlHandlerExW gagal: %v", callErr)
		return 0
	}
	svcState.mu.Lock()
	svcState.statusHandle = handle
	svcState.mu.Unlock()

	setServiceState(serviceStartPending, 0, 5000)
	log.Printf("service %s mulai", serviceName)
	setServiceState(serviceRunning, serviceAcceptStop|serviceAcceptShutdown, 0)

	superviseWorker(svcState.stopChan)

	setServiceState(serviceStopPending, 0, 5000)
	log.Printf("service %s berhenti", serviceName)
	setServiceState(serviceStopped, 0, 0)
	return 0
}

// serviceControlHandler menerima perintah STOP/SHUTDOWN/INTERROGATE dari SCM.
func serviceControlHandler(control, eventType, eventData, context uintptr) uintptr {
	switch uint32(control) {
	case serviceControlStop, serviceControlShutdown:
		setServiceState(serviceStopPending, 0, 5000)
		svcState.stopOnce.Do(func() { close(svcState.stopChan) })
		return 0
	case serviceControlInterrogate:
		svcState.mu.Lock()
		state := svcState.currentState
		svcState.mu.Unlock()
		controls := uint32(0)
		if state == serviceRunning {
			controls = serviceAcceptStop | serviceAcceptShutdown
		}
		setServiceState(state, controls, 0)
		return 0
	default:
		return errorCallNotImplemented
	}
}

// --- Supervisor session worker ---

type workerProc struct {
	handle  uintptr
	pid     uint32
	session uint32
}

func activeConsoleSession() uint32 {
	r, _, _ := procWTSGetActiveConsoleSessionId.Call()
	return uint32(r)
}

// superviseWorker menjaga satu session worker hidup di sesi konsol aktif.
// Bila belum ada pengguna login, ia menunggu dan mencoba berkala.
func superviseWorker(stop <-chan struct{}) {
	var worker *workerProc
	lastNote := ""
	note := func(format string, args ...any) {
		msg := fmt.Sprintf(format, args...)
		if msg != lastNote {
			log.Print(msg)
			lastNote = msg
		}
	}
	sleep := func(d time.Duration) bool {
		select {
		case <-stop:
			return false
		case <-time.After(d):
			return true
		}
	}

	for {
		select {
		case <-stop:
			if worker != nil {
				killWorker(worker, "service berhenti")
			}
			return
		default:
		}

		session := activeConsoleSession()

		if worker != nil {
			if exited, code := workerExited(worker); exited {
				note("session worker (pid %d, sesi %d) berhenti, kode keluar %d; coba lagi sebentar lagi", worker.pid, worker.session, code)
				closeHandle(worker.handle)
				worker = nil
				if !sleep(2 * time.Second) {
					return
				}
				continue
			}
			if session != worker.session {
				killWorker(worker, fmt.Sprintf("sesi aktif berubah dari %d ke %d", worker.session, session))
				worker = nil
				continue
			}
			if !sleep(500 * time.Millisecond) {
				killWorker(worker, "service berhenti")
				return
			}
			continue
		}

		if session == invalidSessionID {
			note("belum ada sesi konsol aktif; menunggu pengguna login")
			if !sleep(2 * time.Second) {
				return
			}
			continue
		}

		started, err := startSessionWorker(session, serviceAspect, serviceMaxHeight, serviceControl)
		if err != nil {
			note("gagal menjalankan session worker di sesi %d: %v; coba lagi sebentar lagi", session, err)
			if !sleep(2 * time.Second) {
				return
			}
			continue
		}
		worker = started
		lastNote = ""
		log.Printf("session worker berjalan (pid %d, sesi %d)", worker.pid, worker.session)
	}
}

func closeHandle(h uintptr) {
	if h != 0 {
		procCloseHandle.Call(h)
	}
}

func workerExited(w *workerProc) (bool, uint32) {
	r, _, _ := procWaitForSingleObject.Call(w.handle, 0)
	if uint32(r) == waitTimeout {
		return false, 0
	}
	if uint32(r) == waitFailed {
		return true, 0
	}
	var code uint32
	procGetExitCodeProcess.Call(w.handle, uintptr(unsafe.Pointer(&code)))
	return true, code
}

func killWorker(w *workerProc, reason string) {
	log.Printf("menghentikan session worker (pid %d, sesi %d): %s", w.pid, w.session, reason)
	procTerminateProcess.Call(w.handle, 0)
	procWaitForSingleObject.Call(w.handle, 5000)
	closeHandle(w.handle)
}

// startSessionWorker menjalankan exe ini dengan --session-worker sebagai
// pengguna sesi konsol, di desktop winsta0\default, jendela tersembunyi.
func startSessionWorker(session uint32, aspect aspectRatio, maxHeight int, control bool) (*workerProc, error) {
	var userToken uintptr
	r, _, callErr := procWTSQueryUserToken.Call(uintptr(session), uintptr(unsafe.Pointer(&userToken)))
	if r == 0 {
		return nil, fmt.Errorf("WTSQueryUserToken sesi %d: %w", session, callErr)
	}
	defer closeHandle(userToken)

	var primaryToken uintptr
	r, _, callErr = procDuplicateTokenEx.Call(
		userToken,
		maximumAllowed,
		0,
		securityImpersonation,
		tokenPrimary,
		uintptr(unsafe.Pointer(&primaryToken)),
	)
	if r == 0 {
		return nil, fmt.Errorf("DuplicateTokenEx: %w", callErr)
	}
	defer closeHandle(primaryToken)

	var envBlock uintptr
	if r, _, _ := procCreateEnvironmentBlock.Call(
		uintptr(unsafe.Pointer(&envBlock)), primaryToken, 0,
	); r == 0 {
		envBlock = 0 // lanjut tanpa blok lingkungan pengguna
	}
	if envBlock != 0 {
		defer procDestroyEnvironmentBlock.Call(envBlock)
	}

	exe, err := os.Executable()
	if err != nil {
		return nil, fmt.Errorf("cari path exe: %w", err)
	}
	appName, err := syscall.UTF16PtrFromString(exe)
	if err != nil {
		return nil, err
	}
	workerArgs := fmt.Sprintf("%q --session-worker --aspect=%s --max-height=%d", exe, aspect, maxHeight)
	if control {
		workerArgs += " --control"
	}
	if serviceCapture != "" && serviceCapture != "auto" {
		workerArgs += " --capture=" + serviceCapture
	}
	if serviceFiles {
		workerArgs += " --files"
		for _, r := range serviceFilesRoots {
			workerArgs += fmt.Sprintf(" --files-root=%q", r)
		}
		if serviceFilesMaxMB > 0 && serviceFilesMaxMB != 2048 {
			workerArgs += fmt.Sprintf(" --files-max-mb=%d", serviceFilesMaxMB)
		}
	}
	cmdLine, err := syscall.UTF16FromString(workerArgs)
	if err != nil {
		return nil, err
	}
	desktop, err := syscall.UTF16PtrFromString(`winsta0\default`)
	if err != nil {
		return nil, err
	}
	workDir, err := syscall.UTF16PtrFromString(filepath.Dir(exe))
	if err != nil {
		return nil, err
	}

	si := startupInfo{
		cb:          uint32(unsafe.Sizeof(startupInfo{})),
		lpDesktop:   desktop,
		dwFlags:     startfUseShowWindow,
		wShowWindow: swHide,
	}
	var pi processInformation
	flags := uintptr(createNoWindow)
	if envBlock != 0 {
		flags |= createUnicodeEnvironment
	}
	r, _, callErr = procCreateProcessAsUserW.Call(
		primaryToken,
		uintptr(unsafe.Pointer(appName)),
		uintptr(unsafe.Pointer(&cmdLine[0])),
		0, // lpProcessAttributes
		0, // lpThreadAttributes
		0, // bInheritHandles
		flags,
		envBlock,
		uintptr(unsafe.Pointer(workDir)),
		uintptr(unsafe.Pointer(&si)),
		uintptr(unsafe.Pointer(&pi)),
	)
	if r == 0 {
		return nil, fmt.Errorf("CreateProcessAsUserW: %w", callErr)
	}
	closeHandle(pi.hThread)
	return &workerProc{handle: pi.hProcess, pid: pi.dwProcessID, session: session}, nil
}
