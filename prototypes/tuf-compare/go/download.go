package main

import (
	"context"
	"crypto/sha256"
	"crypto/sha512"
	"encoding/hex"
	"encoding/json"
	"errors"
	"hash"
	"io"
	"io/fs"
	"net"
	"net/http"
	"os"
	"strconv"
	"strings"
	"time"

	"github.com/theupdateframework/go-tuf/v2/metadata"
)

const (
	connectTimeout   = 10 * time.Second
	idleTimeout      = 30 * time.Second
	maxContinuations = 5
	bufferSize       = 64 * 1024
)

// artifact es lo que autoriza la metadata TUF para un target.
type artifact struct {
	path   string
	length int64
	hashes map[string]string
	url    string
}

func (a artifact) sha() string { return a.hashes["sha256"] }

func validTargetPath(p string) bool {
	for _, segment := range strings.Split(p, "/") {
		if segment == "" || segment == "." || segment == ".." {
			return false
		}
		for _, c := range segment {
			if !(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || strings.ContainsRune("._+-", c)) {
				return false
			}
		}
	}
	return true
}

func (a *app) artifactFrom(path string, tf *metadata.TargetFiles, consistent bool) (artifact, error) {
	art := artifact{path: path, length: tf.Length, hashes: map[string]string{}}
	for algorithm, digest := range tf.Hashes {
		if algorithm != "sha256" && algorithm != "sha512" {
			return art, fail("unsupported_hash", "unknown hash algorithm %q", algorithm)
		}
		art.hashes[algorithm] = hex.EncodeToString(digest)
	}
	if len(art.sha()) != 2*sha256.Size {
		return art, fail("unsupported_hash", "a sha256 digest is required")
	}
	if tf.Length < 0 {
		return art, fail("integrity", "negative length")
	}
	remote := path
	if consistent {
		i := strings.LastIndex(path, "/") + 1
		remote = path[:i] + art.sha() + "." + path[i:]
	}
	art.url = strings.TrimRight(a.repo, "/") + "/targets/" + remote
	return art, nil
}

// digests calcula de forma incremental todos los hashes declarados.
type digests struct {
	hashers map[string]hash.Hash
	size    int64
}

func newDigests(art artifact) *digests {
	d := &digests{hashers: map[string]hash.Hash{}}
	for algorithm := range art.hashes {
		if algorithm == "sha512" {
			d.hashers[algorithm] = sha512.New()
		} else {
			d.hashers[algorithm] = sha256.New()
		}
	}
	return d
}

func (d *digests) Write(p []byte) (int, error) {
	for _, h := range d.hashers {
		h.Write(p)
	}
	d.size += int64(len(p))
	return len(p), nil
}

func (d *digests) check(art artifact) error {
	if d.size != art.length {
		return fail("integrity", "length %d, expected %d", d.size, art.length)
	}
	for algorithm, h := range d.hashers {
		if hex.EncodeToString(h.Sum(nil)) != art.hashes[algorithm] {
			return fail("integrity", "%s mismatch", algorithm)
		}
	}
	return nil
}

// hashFile alimenta los hashes con el contenido de un archivo, por bloques.
func hashFile(ctx context.Context, path string, art artifact) (*digests, error) {
	f, err := openRegular(path, os.O_RDONLY)
	if err != nil {
		return nil, err
	}
	defer f.Close()
	d := newDigests(art)
	buf := make([]byte, bufferSize)
	for {
		if err := ctx.Err(); err != nil {
			return nil, err
		}
		n, err := f.Read(buf)
		d.Write(buf[:n])
		if errors.Is(err, io.EOF) {
			return d, nil
		}
		if err != nil {
			return nil, err
		}
	}
}

// partial es el .part de un artefacto. Sin ETag fuerte no sobrevive a un fallo.
type partial struct {
	file, meta string
	etag       string
	keep       bool // ya publicado: no tocar
}

func (p *partial) discard() error {
	p.etag = ""
	return errors.Join(remove(p.file), remove(p.meta))
}

func (p *partial) cleanup() {
	if !p.keep && !strongETag(p.etag) {
		_ = p.discard()
	}
}

func newClient() *http.Client {
	return &http.Client{
		Transport: &http.Transport{
			Proxy:                 http.ProxyFromEnvironment,
			DialContext:           (&net.Dialer{Timeout: connectTimeout}).DialContext,
			TLSHandshakeTimeout:   connectTimeout,
			ResponseHeaderTimeout: idleTimeout,
			DisableCompression:    true,
		},
		CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
	}
}

// inspect decide desde qué offset continuar y deja los hashes al día.
func (a *app) inspect(ctx context.Context, art artifact, p *partial) (*digests, error) {
	side, haveSide := readSidecar(p.meta)
	sameArtifact := haveSide && side.Repo == a.repo && side.Path == art.path &&
		side.SHA256 == art.sha() && side.Length == art.length
	if sameArtifact {
		p.etag = side.ETag
	}
	info, err := os.Lstat(p.file)
	if errors.Is(err, fs.ErrNotExist) {
		return newDigests(art), p.discard()
	}
	if err != nil {
		return nil, err // no se descarta lo que no se ha podido examinar
	}
	switch {
	case !singleFile(info): // enlace u otra cosa: se quita el nombre, no su destino
	case info.Size() == art.length:
		d, err := hashFile(ctx, p.file, art)
		if err != nil {
			return nil, err
		}
		if d.check(art) == nil {
			return d, nil
		}
	case info.Size() < art.length && info.Size() > 0 && sameArtifact && strongETag(side.ETag):
		return hashFile(ctx, p.file, art)
	}
	return newDigests(art), p.discard()
}

// download deja en p.file el artefacto completo y verificado.
func (a *app) download(ctx context.Context, art artifact, p *partial) error {
	d, err := a.inspect(ctx, art, p)
	if err != nil {
		return err
	}
	if d.size == art.length {
		if _, statErr := os.Stat(p.file); statErr == nil {
			a.out.Bytes["resumed_from"] = d.size
			return nil
		}
	}
	a.out.Bytes["resumed_from"] = d.size
	client := newClient()
	defer client.CloseIdleConnections()
	restarted := false
	for attempt := 0; attempt <= maxContinuations; attempt++ {
		done, next, err := a.request(ctx, client, art, p, d)
		d = next
		if errors.Is(err, errRestart) && !restarted {
			restarted = true
			if err := p.discard(); err != nil {
				return err
			}
			d = newDigests(art)
			continue
		}
		if err != nil {
			return err
		}
		if done {
			return nil
		}
	}
	return fail("http", "too many continuations")
}

var errRestart = &failure{code: "http", msg: "416 range not satisfiable"}

// request hace una petición y escribe su cuerpo. done indica artefacto completo.
func (a *app) request(ctx context.Context, client *http.Client, art artifact, p *partial, d *digests) (bool, *digests, error) {
	ctx, cancel := context.WithCancel(ctx)
	defer cancel()
	offset := d.size
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, art.url, nil)
	if err != nil {
		return false, d, err
	}
	req.Header.Set("Accept-Encoding", "identity")
	if offset > 0 {
		req.Header.Set("Range", "bytes="+strconv.FormatInt(offset, 10)+"-")
		req.Header.Set("If-Range", p.etag)
	}
	res, err := client.Do(req)
	if err != nil {
		return false, d, fail("network", "%v", err)
	}
	defer res.Body.Close()
	if enc := res.Header.Get("Content-Encoding"); enc != "" && enc != "identity" {
		return false, d, errors.Join(fail("http", "unexpected Content-Encoding %q", enc), p.discard())
	}
	etag := res.Header.Get("ETag")
	expected := art.length - offset
	switch {
	case res.StatusCode == http.StatusOK:
		// Representación completa: nunca se anexa a lo anterior.
		if err := p.discard(); err != nil {
			return false, d, err
		}
		offset, expected, d = 0, art.length, newDigests(art)
		a.out.Bytes["resumed_from"] = 0
		if res.ContentLength >= 0 && res.ContentLength != art.length {
			return false, d, fail("integrity", "Content-Length %d, expected %d", res.ContentLength, art.length)
		}
		p.etag = etag
		data, err := json.Marshal(sidecar{sidecarSchema, a.repo, art.path, art.sha(), art.length, etag})
		if err != nil {
			return false, d, err
		}
		if err := replaceFile(p.meta, data, nil); err != nil {
			return false, d, err
		}
	case res.StatusCode == http.StatusPartialContent && offset > 0:
		last, rangeErr := checkRange(res, offset, art.length)
		if rangeErr == nil && etag != "" && etag != p.etag {
			rangeErr = fail("http", "206 with a different ETag")
		}
		if rangeErr != nil {
			return false, d, errors.Join(rangeErr, p.discard())
		}
		expected = last - offset + 1
	case res.StatusCode == http.StatusRequestedRangeNotSatisfiable && offset > 0:
		return false, d, errRestart
	default:
		return false, d, fail("http", "unexpected status %d", res.StatusCode)
	}

	// Desde cero se exige crear el archivo: nunca se escribe en uno que ya existiera.
	flags := os.O_WRONLY | os.O_CREATE | os.O_EXCL
	if offset > 0 {
		flags = os.O_WRONLY | os.O_APPEND
	}
	f, err := openRegular(p.file, flags)
	if err != nil {
		return false, d, err
	}
	defer f.Close()
	if err := a.pause(ctx, "after_headers"); err != nil {
		return false, d, err
	}

	idle := time.AfterFunc(idleTimeout, cancel)
	defer idle.Stop()
	buf := make([]byte, bufferSize)
	var received int64
	for {
		n, readErr := res.Body.Read(buf)
		if n > 0 {
			idle.Reset(idleTimeout)
			if received+int64(n) > expected {
				return false, d, errors.Join(fail("integrity", "body longer than expected"), p.discard())
			}
			if _, err := f.Write(buf[:n]); err != nil {
				return false, d, err
			}
			d.Write(buf[:n])
			received += int64(n)
			a.out.Bytes["transferred"] += int64(n)
		}
		if errors.Is(readErr, io.EOF) {
			break
		}
		if readErr != nil {
			return false, d, fail("network", "%v", readErr)
		}
	}
	if err := f.Close(); err != nil {
		return false, d, err
	}
	if received < expected {
		return false, d, fail("network", "body ended after %d of %d bytes", received, expected)
	}
	return d.size == art.length, d, nil
}

// checkRange valida un Content-Range de rango único y devuelve su último byte.
func checkRange(res *http.Response, offset, length int64) (int64, error) {
	if strings.HasPrefix(res.Header.Get("Content-Type"), "multipart/") {
		return 0, fail("http", "multipart/byteranges is not supported")
	}
	header := res.Header.Get("Content-Range")
	spec, ok := strings.CutPrefix(header, "bytes ")
	span, total, ok2 := strings.Cut(spec, "/")
	first, last, ok3 := strings.Cut(span, "-")
	a, errA := strconv.ParseInt(first, 10, 64)
	b, errB := strconv.ParseInt(last, 10, 64)
	t, errT := strconv.ParseInt(total, 10, 64)
	if !ok || !ok2 || !ok3 || errA != nil || errB != nil || errT != nil ||
		a != offset || t != length || b < a || b >= length {
		return 0, fail("http", "invalid Content-Range %q for offset %d", header, offset)
	}
	return b, nil
}

// fetch resuelve, descarga, revalida y activa un target.
func (a *app) fetch(ctx context.Context, targetPath string) error {
	if !validTargetPath(targetPath) {
		return fail("invalid_target", "invalid target path %q", targetPath)
	}
	start := time.Now()
	first, err := a.refresh(ctx, targetPath)
	a.timed("tuf_initial", start)
	if err != nil {
		return err
	}
	a.out.Authorization = map[string]any{"initial": first.identity, "final": nil}
	art, err := a.artifactFrom(targetPath, first.target, first.consistent)
	a.out.Target = &targetOut{targetPath, first.target.Length}
	if err != nil {
		return err
	}
	a.out.Hash = &map[string]string{"sha256": art.sha()}

	unlock, err := lockFile(ctx, a.path("locks", art.sha()+".lock"), false)
	if err != nil {
		return err
	}
	defer unlock()

	dir, partialDir, err := openDir(a.path("partial"))
	if err != nil {
		return err
	}
	defer dir.Close()
	p := &partial{file: partialDir + "/" + art.sha() + ".part", meta: partialDir + "/" + art.sha() + ".json"}
	stored := a.path("store", art.sha())
	haveStored := false
	start = time.Now()
	if d, err := hashFile(ctx, stored, art); err == nil && d.check(art) == nil {
		haveStored = true
		p.keep = true
		a.timed("verify", start)
	} else {
		defer p.cleanup()
		if err := a.download(ctx, art, p); err != nil {
			a.timed("download", start)
			return err
		}
		a.timed("download", start)
		start = time.Now()
		info, err := os.Stat(p.file)
		if err != nil {
			return err
		}
		// Los hashes se calcularon al recibir; aquí se comprueba lo que quedó en disco.
		if info.Size() != art.length {
			return errors.Join(fail("integrity", "partial size changed"), p.discard())
		}
		d, err := hashFile(ctx, p.file, art)
		if err != nil {
			return err
		}
		if err := d.check(art); err != nil {
			return errors.Join(err, p.discard())
		}
		a.timed("verify", start)
	}

	if err := a.pause(ctx, "before_recheck"); err != nil {
		return err
	}
	start = time.Now()
	defer func() {
		if a.out.TimingsMS["tuf_recheck"] == 0 {
			a.timed("tuf_recheck", start)
		}
	}()
	if err := first.stillValid(time.Now().UTC()); err != nil {
		return err
	}
	second, err := a.refresh(ctx, targetPath)
	if err != nil {
		var f *failure
		if errors.As(err, &f) && f.code == "target_not_found" {
			return errors.Join(fail("authorization_changed", "target is no longer authorized"), p.discard())
		}
		return err
	}
	a.out.Authorization["final"] = second.identity
	now, err := a.artifactFrom(targetPath, second.target, second.consistent)
	if err != nil || now.length != art.length || !sameHashes(now.hashes, art.hashes) {
		return errors.Join(fail("authorization_changed", "target content changed during the download"), p.discard())
	}
	if err := first.stillValid(time.Now().UTC()); err != nil {
		return err
	}
	a.timed("tuf_recheck", start)

	if err := a.pause(ctx, "before_publish"); err != nil {
		return err
	}
	if err := ctx.Err(); err != nil {
		return err
	}
	start = time.Now()
	if !haveStored {
		if err := os.Rename(p.file, stored); err != nil {
			return err
		}
		p.keep = true
		if err := remove(p.meta); err != nil {
			return err
		}
	}
	if err := a.activate(ctx, art.sha()); err != nil {
		return err
	}
	a.timed("activate", start)
	a.out.Activated = true
	return nil
}

func sameHashes(a, b map[string]string) bool {
	if len(a) != len(b) {
		return false
	}
	for k, v := range a {
		if b[k] != v {
			return false
		}
	}
	return true
}
