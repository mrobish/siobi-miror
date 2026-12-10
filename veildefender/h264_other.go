//go:build !windows

package main

import "errors"

// Encoder H.264 Media Foundation hanya ada di Windows.
func newH264Encoder(cfg h264Config) (h264Encoder, error) {
	if err := cfg.validate(); err != nil {
		return nil, err
	}
	return nil, errors.New("encoder H.264 (Media Foundation): " + errWindowsOnly.Error())
}
