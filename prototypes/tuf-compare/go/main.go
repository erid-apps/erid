// PoC experimental: cliente TUF (go-tuf/v2) y descargador streaming. Ver ../SPEC.md.
package main

import (
	"context"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"net"
	"net/url"
	"os"
	"os/signal"
	"path/filepath"
	"syscall"
	"time"
)

// failure es un error con el código común de la SPEC.
type failure struct {
	code string
	msg  string
}

func (f *failure) Error() string { return f.msg }

func fail(code, format string, args ...any) error {
	return &failure{code: code, msg: fmt.Sprintf(format, args...)}
}

var exitCodes = map[string]int{
	"internal": 1, "usage": 2,
	"signature": 10, "expired": 11, "rollback": 12, "metadata": 13,
	"target_not_found": 14,
	"integrity":        20, "unsupported_hash": 20, "invalid_target": 20,
	"authorization_changed": 21,
	"network":               30, "http": 30,
	"disk": 40, "locked": 41, "cancelled": 130,
}

type errorOut struct {
	Code    string `json:"code"`
	Message string `json:"message"`
}

type targetOut struct {
	Path   string `json:"path"`
	Length int64  `json:"length"`
}

type report struct {
	Schema        int                `json:"schema"`
	Command       string             `json:"command"`
	Result        string             `json:"result"`
	Error         *errorOut          `json:"error"`
	Target        *targetOut         `json:"target"`
	Hash          *map[string]string `json:"hash"`
	Bytes         map[string]int64   `json:"bytes"`
	Activated     bool               `json:"activated"`
	Authorization map[string]any     `json:"authorization"`
	TimingsMS     map[string]float64 `json:"timings_ms"`
}

type app struct {
	repo, state, pauseAt string
	root                 []byte
	out                  *report
}

func (a *app) path(parts ...string) string {
	return filepath.Join(append([]string{a.state}, parts...)...)
}

func (a *app) timed(name string, start time.Time) {
	a.out.TimingsMS[name] += float64(time.Since(start).Microseconds()) / 1000
}

// pause detiene la ejecución en un punto de prueba hasta que exista resume.<punto>.
func (a *app) pause(ctx context.Context, point string) error {
	if a.pauseAt != point {
		return nil
	}
	if err := os.WriteFile(a.path("paused."+point), nil, 0o600); err != nil {
		return err
	}
	for {
		if _, err := os.Stat(a.path("resume." + point)); err == nil {
			return nil
		}
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(20 * time.Millisecond):
		}
	}
}

func classify(ctx context.Context, err error) errorOut {
	var f *failure
	var errno syscall.Errno
	var opErr *net.OpError
	var urlErr *url.Error
	remote := errors.As(err, &opErr) || errors.As(err, &urlErr)
	switch {
	case ctx.Err() != nil:
		return errorOut{"cancelled", "cancelled"}
	case errors.As(err, &f):
		return errorOut{f.code, f.msg}
	case errors.Is(err, syscall.ENOSPC), errors.Is(err, syscall.EDQUOT), errors.Is(err, syscall.EIO),
		errors.Is(err, syscall.EACCES), errors.Is(err, syscall.EROFS):
		return errorOut{"disk", err.Error()}
	// syscall.Errno también satisface net.Error: fuera de una operación de red es del almacenamiento.
	case !remote && errors.As(err, &errno) && errno != syscall.ECONNRESET:
		return errorOut{"disk", err.Error()}
	}
	return errorOut{classifyTUF(err), err.Error()}
}

func run(args []string, stdout io.Writer) int {
	started := time.Now()
	out := &report{Schema: 1, Result: "ok", Bytes: map[string]int64{"transferred": 0, "resumed_from": 0},
		TimingsMS: map[string]float64{}}
	for _, k := range []string{"tuf_initial", "download", "verify", "tuf_recheck", "activate", "total"} {
		out.TimingsMS[k] = 0
	}
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	err := func() error {
		if len(args) == 0 || (args[0] != "refresh" && args[0] != "fetch") {
			return fail("usage", "expected refresh or fetch")
		}
		out.Command = args[0]
		fs := flag.NewFlagSet(args[0], flag.ContinueOnError)
		fs.SetOutput(io.Discard)
		repo := fs.String("repo", "", "")
		rootFile := fs.String("root", "", "")
		state := fs.String("state", "", "")
		target := fs.String("target", "", "")
		pauseAt := fs.String("pause-at", "", "")
		if err := fs.Parse(args[1:]); err != nil {
			return fail("usage", "%v", err)
		}
		if *repo == "" || *rootFile == "" || *state == "" || (args[0] == "fetch" && *target == "") {
			return fail("usage", "missing --repo, --root, --state or --target")
		}
		root, err := os.ReadFile(*rootFile)
		if err != nil {
			return fail("usage", "root: %v", err)
		}
		a := &app{repo: *repo, state: *state, pauseAt: *pauseAt, root: root, out: out}
		for _, d := range []string{"metadata", "locks", "partial", "store"} {
			if err := os.MkdirAll(a.path(d), 0o700); err != nil {
				return err
			}
		}
		if args[0] == "refresh" {
			t := time.Now()
			s, err := a.refresh(ctx, "")
			a.timed("tuf_initial", t)
			if err != nil {
				return err
			}
			out.Authorization = map[string]any{"initial": s.identity, "final": nil}
			return nil
		}
		return a.fetch(ctx, *target)
	}()

	code := 0
	if err != nil {
		e := classify(ctx, err)
		out.Result, out.Error, code = "error", &e, exitCodes[e.Code]
	}
	out.TimingsMS["total"] = float64(time.Since(started).Microseconds()) / 1000
	_ = json.NewEncoder(stdout).Encode(out)
	return code
}

func main() { os.Exit(run(os.Args[1:], os.Stdout)) }
