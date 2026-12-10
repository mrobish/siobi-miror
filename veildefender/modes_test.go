package main

import (
	"errors"
	"path/filepath"
	"strings"
	"testing"
)

func TestParseArgs(t *testing.T) {
	cases := []struct {
		args []string
		mode runMode
		addr string
	}{
		{nil, modeConsole, defaultAddr},
		{[]string{"--console"}, modeConsole, defaultAddr},
		{[]string{"--service"}, modeService, defaultAddr},
		{[]string{"--session-worker"}, modeSessionWorker, defaultAddr},
		{[]string{"--set-password"}, modeSetPassword, defaultAddr},
		{[]string{"--help"}, modeHelp, defaultAddr},
		{[]string{"-h"}, modeHelp, defaultAddr},
		{[]string{"--addr", "127.0.0.1:6000"}, modeConsole, "127.0.0.1:6000"},
		{[]string{"--session-worker", "--addr=0.0.0.0:5911"}, modeSessionWorker, "0.0.0.0:5911"},
	}
	for _, tc := range cases {
		opts, err := parseArgs(tc.args)
		if err != nil {
			t.Fatalf("parseArgs(%v): %v", tc.args, err)
		}
		if opts.mode != tc.mode || opts.addr != tc.addr {
			t.Fatalf("parseArgs(%v) = %+v, mau mode %v addr %s", tc.args, opts, tc.mode, tc.addr)
		}
	}
}

func TestParseArgsErrors(t *testing.T) {
	for _, args := range [][]string{
		{"--tidak-ada"},
		{"--addr"},
		{"--addr="},
		{"--service", "--console"},
		{"--help", "--service"},
		{"posisi"},
	} {
		if _, err := parseArgs(args); err == nil {
			t.Fatalf("parseArgs(%v) harus galat", args)
		}
	}
}

func TestValidatePassword(t *testing.T) {
	if _, err := validatePassword("12345"); err == nil {
		t.Fatal("kata sandi 5 karakter harus ditolak")
	}
	if warning, err := validatePassword("123456"); err != nil || warning != "" {
		t.Fatalf("6 karakter: warning=%q err=%v", warning, err)
	}
	if warning, err := validatePassword("12345678"); err != nil || warning != "" {
		t.Fatalf("8 karakter: warning=%q err=%v", warning, err)
	}
	if warning, err := validatePassword("123456789"); err != nil || warning == "" {
		t.Fatalf("9 karakter harus diterima dengan peringatan: warning=%q err=%v", warning, err)
	}
}

func TestReadPasswordLine(t *testing.T) {
	got, err := readPasswordLine(strings.NewReader("sandi saya\r\nsisa"))
	if err != nil {
		t.Fatal(err)
	}
	if got != "sandi saya" {
		t.Fatalf("got %q", got)
	}
	got, err = readPasswordLine(strings.NewReader("tanpanewline"))
	if err != nil || got != "tanpanewline" {
		t.Fatalf("got %q err %v", got, err)
	}
}

func TestResolvePasswordOrder(t *testing.T) {
	env := map[string]string{
		envPassword:   "dari-env-baru",
		envPasswordVM: "dari-env-lama",
	}
	getenv := func(k string) string { return env[k] }

	// Config menang atas env.
	got, err := resolvePassword(passwordSources{
		getenv:     getenv,
		loadConfig: func() (string, error) { return "dari-config", nil },
	})
	if err != nil || got != "dari-config" {
		t.Fatalf("config: got %q err %v", got, err)
	}

	// Config kosong -> env baru.
	got, err = resolvePassword(passwordSources{
		getenv:     getenv,
		loadConfig: func() (string, error) { return "", nil },
	})
	if err != nil || got != "dari-env-baru" {
		t.Fatalf("env baru: got %q err %v", got, err)
	}

	// Env baru kosong -> env lama Veilmaster.
	delete(env, envPassword)
	got, err = resolvePassword(passwordSources{getenv: getenv})
	if err != nil || got != "dari-env-lama" {
		t.Fatalf("env lama: got %q err %v", got, err)
	}

	// Semua kosong -> prompt.
	delete(env, envPasswordVM)
	got, err = resolvePassword(passwordSources{
		getenv: getenv,
		prompt: func() (string, error) { return "dari-prompt", nil },
	})
	if err != nil || got != "dari-prompt" {
		t.Fatalf("prompt: got %q err %v", got, err)
	}

	// Tanpa prompt (worker) -> galat jelas.
	if _, err := resolvePassword(passwordSources{getenv: getenv}); err == nil {
		t.Fatal("worker tanpa kata sandi harus galat")
	}

	// Galat config diteruskan.
	wantErr := errors.New("config rusak")
	if _, err := resolvePassword(passwordSources{
		getenv:     getenv,
		loadConfig: func() (string, error) { return "", wantErr },
	}); !errors.Is(err, wantErr) {
		t.Fatalf("galat config: %v", err)
	}
}

func TestConfigEnvelope(t *testing.T) {
	blob := []byte{0x01, 0x02, 0x03}
	got, err := decodeConfig(encodeConfig(blob))
	if err != nil || string(got) != string(blob) {
		t.Fatalf("got %v err %v", got, err)
	}
	if _, err := decodeConfig([]byte("bukan config")); err == nil {
		t.Fatal("data tanpa magic harus galat")
	}
	if _, err := decodeConfig([]byte(configMagic)); err == nil {
		t.Fatal("magic tanpa blob harus galat")
	}
}

func TestConfigPaths(t *testing.T) {
	getenv := func(k string) string {
		if k == "ProgramData" {
			return filepath.Join("X:", "ProgramData")
		}
		return ""
	}
	want := filepath.Join("X:", "ProgramData", "VeilDefender", "config.dat")
	if got := configPathFromEnv(getenv); got != want {
		t.Fatalf("configPath = %q, mau %q", got, want)
	}
	// Tanpa ProgramData jatuh ke C:\ProgramData.
	if got := configDirFromEnv(func(string) string { return "" }); !strings.HasSuffix(got, filepath.Join("VeilDefender")) {
		t.Fatalf("configDir bawaan = %q", got)
	}
}

func TestParseControl(t *testing.T) {
	opts, err := parseArgs([]string{"--service"})
	if err != nil || opts.control {
		t.Fatalf("bawaan harus mati: %+v %v", opts, err)
	}
	opts, err = parseArgs([]string{"--service", "--control"})
	if err != nil || !opts.control {
		t.Fatalf("--control harus hidup: %+v %v", opts, err)
	}
}
