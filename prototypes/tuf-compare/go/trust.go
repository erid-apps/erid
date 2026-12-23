package main

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"net"
	"net/url"
	"os"
	"strings"
	"syscall"
	"time"

	"github.com/theupdateframework/go-tuf/v2/metadata"
	"github.com/theupdateframework/go-tuf/v2/metadata/config"
	"github.com/theupdateframework/go-tuf/v2/metadata/fetcher"
	"github.com/theupdateframework/go-tuf/v2/metadata/trustedmetadata"
	"github.com/theupdateframework/go-tuf/v2/metadata/updater"
)

const refreshTimeout = 120 * time.Second

// session es el resultado de un refresh: la metadata autenticada y el target resuelto.
type session struct {
	trusted    trustedmetadata.TrustedMetadata
	consistent bool
	target     *metadata.TargetFiles
	identity   map[string]any
}

// refresh actualiza la metadata y, si targetPath no está vacío, resuelve el target.
func (a *app) refresh(ctx context.Context, targetPath string) (_ *session, err error) {
	unlock, err := lockFile(ctx, a.path("metadata.lock"), true)
	if err != nil {
		return nil, err
	}
	defer unlock()
	ctx, cancel := context.WithTimeout(ctx, refreshTimeout)
	defer cancel()

	cfg, err := config.New(strings.TrimRight(a.repo, "/")+"/metadata", a.root)
	if err != nil {
		return nil, err
	}
	anchor, err := a.anchoredRoot()
	if err != nil {
		return nil, err
	}
	cfg.LocalTrustedRoot = anchor
	recorder := &rootRecorder{DefaultFetcher: fetcher.NewDefaultFetcher()}
	cfg.Fetcher = recorder
	// Las rotaciones ya verificadas se conservan aunque el refresh falle después.
	defer func() {
		if saveErr := a.saveHistory(anchor, recorder.received); err == nil {
			err = saveErr
		}
	}()
	cfg.LocalMetadataDir = a.path("metadata")
	cfg.LocalTargetsDir = a.path("partial")
	up, err := updater.NewContext(ctx, cfg)
	if err != nil {
		return nil, err
	}
	if err := up.RefreshContext(ctx); err != nil {
		return nil, err
	}
	s := &session{}
	if targetPath != "" {
		if s.target, err = up.GetTargetInfoContext(ctx, targetPath); err != nil {
			if err.Error() == "target "+targetPath+" not found" {
				return nil, fail("target_not_found", "%v", err)
			}
			return nil, err
		}
	}
	s.trusted = up.GetTrustedMetadataSet()
	s.consistent = s.trusted.Root.Signed.ConsistentSnapshot
	if s.identity, err = a.identity(&s.trusted); err != nil {
		return nil, err
	}
	return s, nil
}

// identity describe la metadata en la que se basa la autorización.
func (a *app) identity(t *trustedmetadata.TrustedMetadata) (map[string]any, error) {
	versions := map[string]int64{
		"root":      t.Root.Signed.Version,
		"timestamp": t.Timestamp.Signed.Version,
		"snapshot":  t.Snapshot.Signed.Version,
		"targets":   t.Targets[metadata.TARGETS].Signed.Version,
	}
	id := map[string]any{}
	for role, version := range versions {
		data, err := os.ReadFile(a.path("metadata", role+".json"))
		if err != nil {
			return nil, err
		}
		var doc struct {
			Signed struct {
				Version int64 `json:"version"`
			} `json:"signed"`
		}
		if err := json.Unmarshal(data, &doc); err != nil || doc.Signed.Version != version {
			return nil, fail("metadata", "cached %s does not match the trusted version %d", role, version)
		}
		sum := sha256.Sum256(data)
		id[role] = map[string]any{"version": version, "sha256": hex.EncodeToString(sum[:])}
	}
	pinned := map[string]int64{}
	for name, m := range t.Snapshot.Signed.Meta {
		pinned[name] = m.Version
	}
	id["pinned"] = pinned
	return id, nil
}

// stillValid comprueba que ningún rol usado para autorizar haya expirado.
func (s *session) stillValid(now time.Time) error {
	t := s.trusted
	if t.Root.Signed.IsExpired(now) || t.Timestamp.Signed.IsExpired(now) || t.Snapshot.Signed.IsExpired(now) {
		return fail("expired", "root, timestamp or snapshot expired during the download")
	}
	for name, role := range t.Targets {
		if role.Signed.IsExpired(now) {
			return fail("expired", "%s expired during the download", name)
		}
	}
	return nil
}

func classifyTUF(err error) string {
	var netErr net.Error
	var urlErr *url.Error
	switch {
	case errors.Is(err, context.DeadlineExceeded), errors.As(err, &netErr), errors.As(err, &urlErr),
		errors.Is(err, syscall.ECONNRESET):
		return "network"
	case errors.Is(err, &metadata.ErrExpiredMetadata{}):
		return "expired"
	case errors.Is(err, &metadata.ErrUnsignedMetadata{}):
		return "signature"
	// ErrEqualVersionNumber también satisface ErrBadVersionNumber.
	case errors.Is(err, &metadata.ErrBadVersionNumber{}):
		return "rollback"
	case errors.Is(err, &metadata.ErrDownloadHTTP{}):
		return "http"
	case errors.Is(err, &metadata.ErrRepository{}), errors.Is(err, &metadata.ErrDeserialization{}),
		errors.Is(err, &metadata.ErrValue{}), errors.Is(err, &metadata.ErrType{}),
		errors.Is(err, &metadata.ErrDownloadLengthMismatch{}):
		return "metadata"
	}
	return "metadata"
}
