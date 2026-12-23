package main

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"io/fs"
	"os"
	"strconv"
	"strings"
	"syscall"
	"time"
)

const sidecarSchema = 1

// sidecar es estado operativo no confiable: nunca decide el hash esperado.
type sidecar struct {
	Schema int    `json:"schema"`
	Repo   string `json:"repo"`
	Path   string `json:"path"`
	SHA256 string `json:"sha256"`
	Length int64  `json:"length"`
	ETag   string `json:"etag"`
}

// lockFile toma un lock flock. Con wait=true reintenta hasta obtenerlo o cancelarse.
func lockFile(ctx context.Context, path string, wait bool) (func(), error) {
	f, err := os.OpenFile(path, os.O_CREATE|os.O_RDWR, 0o600)
	if err != nil {
		return nil, err
	}
	for {
		err := syscall.Flock(int(f.Fd()), syscall.LOCK_EX|syscall.LOCK_NB)
		switch {
		case err == nil:
			return func() { f.Close() }, nil
		case !errors.Is(err, syscall.EWOULDBLOCK):
			f.Close()
			return nil, err
		case !wait:
			f.Close()
			return nil, fail("locked", "another operation holds %s", path)
		}
		select {
		case <-ctx.Done():
			f.Close()
			return nil, ctx.Err()
		case <-time.After(20 * time.Millisecond):
		}
	}
}

func strongETag(etag string) bool {
	return len(etag) >= 2 && strings.HasPrefix(etag, `"`) && strings.HasSuffix(etag, `"`)
}

// openDir fija un directorio sin seguir enlaces. Las rutas que cuelgan de la
// devuelta se resuelven contra ese descriptor, aunque luego se cambie el nombre.
func openDir(path string) (*os.File, string, error) {
	dir, err := os.OpenFile(path, syscall.O_RDONLY|syscall.O_DIRECTORY|syscall.O_NOFOLLOW, 0)
	if err != nil {
		return nil, "", err
	}
	return dir, "/proc/self/fd/" + strconv.Itoa(int(dir.Fd())), nil
}

// singleFile indica un archivo regular con un único nombre.
func singleFile(info fs.FileInfo) bool {
	stat, ok := info.Sys().(*syscall.Stat_t)
	return info.Mode().IsRegular() && ok && stat.Nlink == 1
}

// openRegular abre sin seguir enlaces y comprueba lo abierto, no el nombre.
func openRegular(path string, flags int) (*os.File, error) {
	f, err := os.OpenFile(path, flags|syscall.O_NOFOLLOW|syscall.O_NONBLOCK, 0o600)
	if err != nil {
		return nil, err
	}
	info, err := f.Stat()
	if err == nil && !singleFile(info) {
		err = fail("disk", "%s is not a regular file with a single link", path)
	}
	if err != nil {
		f.Close()
		return nil, err
	}
	return f, nil
}

func readSidecar(path string) (sidecar, bool) {
	var s sidecar
	f, err := openRegular(path, os.O_RDONLY)
	if err != nil {
		return sidecar{}, false
	}
	defer f.Close()
	data, err := io.ReadAll(io.LimitReader(f, 1<<20))
	if err != nil || json.Unmarshal(data, &s) != nil || s.Schema != sidecarSchema {
		return sidecar{}, false
	}
	return s, true
}

// replaceFile escribe en un temporal del mismo directorio y lo renombra.
func replaceFile(path string, data []byte, beforeRename func() error) (err error) {
	tmp, err := os.CreateTemp(dirOf(path), ".tmp-*")
	if err != nil {
		return err
	}
	defer func() {
		if err != nil {
			os.Remove(tmp.Name())
		}
	}()
	_, err = tmp.Write(data)
	if closeErr := tmp.Close(); err == nil {
		err = closeErr
	}
	if err != nil {
		return err
	}
	if beforeRename != nil {
		if err = beforeRename(); err != nil {
			return err
		}
	}
	return os.Rename(tmp.Name(), path)
}

func dirOf(path string) string {
	if i := strings.LastIndexByte(path, os.PathSeparator); i >= 0 {
		return path[:i]
	}
	return "."
}

func remove(path string) error {
	if err := os.Remove(path); err != nil && !errors.Is(err, fs.ErrNotExist) {
		return err
	}
	return nil
}

func (a *app) activate(ctx context.Context, sha string) error {
	return replaceFile(a.path("active"), []byte(sha+"\n"), func() error {
		return a.pause(ctx, "before_active_rename")
	})
}
