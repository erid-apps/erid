package main

import (
	"context"
	"errors"
	"io/fs"
	"os"
	"strconv"
	"strings"

	"github.com/theupdateframework/go-tuf/v2/metadata/fetcher"
	"github.com/theupdateframework/go-tuf/v2/metadata/trustedmetadata"
)

// La única raíz de confianza es la fijada con --root. Lo que hay en la caché solo
// cuenta si encadena desde ella, rotación a rotación. metadata/root.json lo escribe
// go-tuf, pero nunca se lee como ancla.

func (a *app) historyFile(version int64) string {
	return a.path("metadata", "root_history", strconv.FormatInt(version, 10)+".root.json")
}

// anchoredRoot devuelve la raíz más nueva alcanzable desde la fijada con la historia guardada.
func (a *app) anchoredRoot() ([]byte, error) {
	trusted, err := trustedmetadata.New(a.root)
	if err != nil {
		return nil, err
	}
	latest := a.root
	for {
		data, err := os.ReadFile(a.historyFile(trusted.Root.Signed.Version + 1))
		if errors.Is(err, fs.ErrNotExist) {
			return latest, nil
		}
		if err != nil {
			return nil, err
		}
		// Una entrada corrupta o ajena corta la cadena; se volverá a pedir al repositorio.
		if _, err := trusted.UpdateRoot(data); err != nil {
			return latest, nil
		}
		latest = data
	}
}

// saveHistory guarda las rotaciones recibidas que encadenan desde anchor.
func (a *app) saveHistory(anchor []byte, received [][]byte) error {
	if len(received) == 0 {
		return nil
	}
	trusted, err := trustedmetadata.New(anchor)
	if err != nil {
		return err
	}
	if err := os.MkdirAll(a.path("metadata", "root_history"), 0o700); err != nil {
		return err
	}
	for _, data := range received {
		root, err := trusted.UpdateRoot(data)
		if err != nil {
			return nil
		}
		if err := replaceFile(a.historyFile(root.Signed.Version), data, nil); err != nil {
			return err
		}
	}
	return nil
}

// rootRecorder anota las rotaciones que descarga go-tuf.
type rootRecorder struct {
	*fetcher.DefaultFetcher
	received [][]byte
}

func (r *rootRecorder) DownloadFileContext(ctx context.Context, url string, maxLength int64) ([]byte, error) {
	data, err := r.DefaultFetcher.DownloadFileContext(ctx, url, maxLength)
	if err == nil && strings.HasSuffix(url, ".root.json") {
		r.received = append(r.received, data)
	}
	return data, err
}
