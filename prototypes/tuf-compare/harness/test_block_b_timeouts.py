"""Bloque B: plazos. Límites acordados: 120 s de refresh; descarga con 10 s de conexión y 30 s de inactividad.

Los segundos anotados comprueban plazos; no son benchmarks.
"""

import fcntl
import json
import os
import socket
import time
from pathlib import Path

import test_poc as poc
from support_b import clean_env, fill_backlog

SIZE = poc.SIZE


class Timeouts(poc.Base):
    def setUp(self):
        super().setUp()
        self.env = clean_env()
        self.held = []

    def tearDown(self):
        for client in self.held:
            client.close()
        super().tearDown()

    def timed(self, key, **options):
        started = time.monotonic()
        code, report = self.run_poc(**options)
        elapsed = round(time.monotonic() - started, 1)
        error = report["error"]
        poc.OBSERVATIONS[key] = {
            "seconds": elapsed, "exit": code, "code": error and error["code"],
            "message": error and error["message"][:250],
            "download_seconds": round(report["timings_ms"]["download"] / 1000, 1),
        }
        return code, report, elapsed

    def expect(self, key, low, high, **options):
        code, report, elapsed = self.timed(key, **options)
        self.assertNotEqual(code, 0, report)
        self.assertEqual(report["error"]["code"], "network", report["error"])
        self.assertTrue(low <= elapsed <= high, f"{elapsed} s fuera de [{low}, {high}]")
        self.assertIsNone(self.active())

    def test_connect_during_refresh(self):
        listener = socket.create_server(("127.0.0.1", 0))
        self.addCleanup(listener.close)
        self.held = fill_backlog(listener)
        self.server.url = f"http://127.0.0.1:{listener.getsockname()[1]}"
        self.expect("connect, refresh", 0, 125, verb="refresh")

    def test_connect_during_download(self):
        def blackhole():
            self.server.http.shutdown()  # deja de aceptar; el socket sigue a la escucha
            self.held = fill_backlog(self.server.http.socket)
        self.server.faults.update(blackhole_after="targets.json", blackhole=blackhole)
        code, report, elapsed = self.timed("connect, download (limit 10 s)")
        self.assertEqual(report["error"]["code"], "network", report)
        seconds = report["timings_ms"]["download"] / 1000
        self.assertTrue(9 <= seconds <= 15, f"descarga: {seconds} s")

    def test_idle_before_headers(self):
        self.server.faults["silent"] = 45
        self.expect("idle before headers (limit 30 s)", 29, 36)

    def test_idle_during_body(self):
        self.server.faults.update(stall_after=SIZE // 2, stall_seconds=45)
        self.expect("idle during body (limit 30 s)", 29, 36)
        self.assertEqual(len(self.parts()), 1)

    def test_slow_but_active_download_is_not_cut(self):
        self.server.faults["drip"] = (4, 12)
        code, report, _ = self.timed("36 s download with 12 s gaps")
        self.assertEqual(code, 0, report["error"])

    def test_single_stalled_metadata_response(self):
        self.server.faults["stall_metadata"] = "timestamp.json"
        self.expect("one stalled metadata response", 0, 125, verb="refresh")

    def test_refresh_total(self):
        self.server.faults["meta_delay"] = 45  # tres respuestas con contenido (el 404 no espera): 135 s
        self.expect("refresh total (limit 120 s)", 117, 128, verb="refresh")

    def test_wait_for_metadata_lock(self):
        self.ok(verb="refresh")
        with open(self.state / "metadata.lock", "w") as holder:
            fcntl.flock(holder, fcntl.LOCK_EX)
            process = self.start(verb="refresh")
            time.sleep(125)
            still_waiting = process.poll() is None
        code, _ = self.finish(process)
        poc.OBSERVATIONS["125 s waiting for metadata lock"] = {"still_waiting_at_125s": still_waiting, "exit": code}


def tearDownModule():
    if "POC_OBSERVATIONS" in os.environ:
        Path(os.environ["POC_OBSERVATIONS"]).write_text(json.dumps(poc.OBSERVATIONS, indent=2) + "\n")
