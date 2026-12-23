"""Escenarios de caja negra. El binario a probar llega en la variable POC_BIN."""

import hashlib
import json
import os
import shlex
import signal
import subprocess
import tempfile
import time
import unittest
from pathlib import Path

from server import Server
from tufrepo import Repo, later, sha256
from tuf.api.metadata import MetaFile

BIN = os.path.abspath(os.environ["POC_BIN"])
OBSERVATIONS = {}
SIZE = 1 << 20


class Base(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.dir = Path(self.temporary.name)
        self.state = self.dir / "state"
        self.repo = Repo()
        self.v1 = os.urandom(SIZE)
        self.repo.add_target("tools/a.bin", self.v1)
        self.repo.publish()
        (self.dir / "root.json").write_bytes(self.repo.trusted_root)
        self.server = Server(self.repo)
        self.processes = []

    def tearDown(self):
        for process in self.processes:
            if process.poll() is None:
                process.kill()
            process.communicate()
        self.server.close()
        self.check_active()
        self.temporary.cleanup()

    # --- ejecución ---
    def command(self, verb="fetch", target="tools/a.bin", pause=None):
        args = [BIN, verb, "--repo", self.server.url, "--root", str(self.dir / "root.json"), "--state", str(self.state)]
        if verb == "fetch":
            args += ["--target", target]
        if pause:
            args += ["--pause-at", pause]
        return args

    env = None

    def start(self, **options):
        process = subprocess.Popen(self.command(**options), stdout=subprocess.PIPE, stderr=subprocess.PIPE, env=self.env)
        self.processes.append(process)
        return process

    def finish(self, process):
        out, err = process.communicate(timeout=200)
        self.last_output = out + err
        self.assertTrue(out, f"sin salida JSON (exit {process.returncode}): {err.decode()[-2000:]}")
        return process.returncode, json.loads(out)

    def run_poc(self, **options):
        return self.finish(self.start(**options))

    def ok(self, **options):
        code, report = self.run_poc(**options)
        self.assertEqual((code, report["result"]), (0, "ok"), report["error"])
        self.check_active()
        return report

    def rejected(self, *codes, **options):
        code, report = self.run_poc(**options)
        self.assertNotEqual(code, 0, report)
        self.assertIn(report["error"]["code"], codes, report["error"])
        self.assertFalse(report["activated"])
        self.check_active()
        return report

    def wait_for(self, condition, what):
        deadline = time.monotonic() + 20
        while not condition():
            self.assertLess(time.monotonic(), deadline, f"no llegó: {what}")
            time.sleep(0.02)

    def paused(self, point):
        process = self.start(pause=point)
        self.wait_for(lambda: (self.state / f"paused.{point}").exists() or process.poll() is not None, point)
        self.assertIsNone(process.poll(), f"terminó antes de {point}")
        return process

    def resume(self, process, point):
        (self.state / f"resume.{point}").touch()
        return self.finish(process)

    # --- estado ---
    def active(self):
        path = self.state / "active"
        return path.read_text() if path.exists() else None

    def check_active(self):
        value = self.active()
        if value is not None:
            self.assertRegex(value, r"^[0-9a-f]{64}\n$")
            stored = self.state / "store" / value.strip()
            self.assertEqual(sha256(stored.read_bytes()), value.strip(), "active apunta a contenido inválido")

    def parts(self):
        return list((self.state / "partial").glob("*.part"))

    def part_path(self, content):
        return self.state / "partial" / f"{sha256(content)}.part"

    def next_version(self):
        v2 = os.urandom(SIZE)
        self.repo.add_target("tools/a.bin", v2)
        self.repo.publish()
        return v2

    def interrupt_download(self, after=SIZE // 2):
        self.server.faults["cut_after"] = after
        self.rejected("network")


class Trust(Base):
    def test_bootstrap_and_fetch(self):
        report = self.ok()
        self.assertEqual(self.active(), sha256(self.v1) + "\n")
        self.assertEqual(report["bytes"], {"transferred": SIZE, "resumed_from": 0})
        self.assertIn("sha256", report["authorization"]["initial"]["snapshot"])
        self.assertEqual(self.server.target_requests()[0].get("Accept-Encoding"), "identity")

    def test_refresh_only(self):
        report = self.ok(verb="refresh")
        self.assertIsNone(report["authorization"]["final"])
        self.assertEqual(self.server.target_requests(), [])

    def test_stored_artifact_is_not_downloaded_again(self):
        self.ok()
        report = self.ok()
        self.assertEqual(report["bytes"]["transferred"], 0)
        self.assertEqual(len(self.server.target_requests()), 1)

    def test_update(self):
        self.ok()
        v2 = self.next_version()
        self.ok()
        self.assertEqual(self.active(), sha256(v2) + "\n")

    def test_root_rotation_with_new_keys(self):
        self.ok()
        self.repo.rotate_root(new_keys=("root", "targets", "snapshot", "timestamp"))
        v2 = self.next_version()
        report = self.ok()
        self.assertEqual(report["authorization"]["initial"]["root"]["version"], 2)
        self.assertEqual(self.active(), sha256(v2) + "\n")

    def test_delegation(self):
        content = os.urandom(1000)
        self.repo.delegate("dev", ["dev/*"])
        self.repo.add_target("dev/tool.bin", content, role="dev")
        self.repo.publish()
        self.ok(target="dev/tool.bin")
        self.assertEqual(self.active(), sha256(content) + "\n")

    def test_target_not_listed(self):
        self.rejected("target_not_found", target="tools/missing.bin")


class Attacks(Base):
    def reject_publication(self, *codes, **publication):
        self.repo.publish(**publication)
        self.rejected(*codes)
        self.assertIsNone(self.active())

    def test_bad_signature_timestamp(self):
        self.reject_publication("signature", bad_signature=("timestamp",))

    def test_bad_signature_snapshot(self):
        self.reject_publication("signature", bad_signature=("snapshot",))

    def test_bad_signature_targets(self):
        self.reject_publication("signature", bad_signature=("targets",))

    def test_bad_signature_delegated(self):
        self.repo.delegate("dev", ["dev/*"])
        self.repo.add_target("dev/tool.bin", b"x" * 10, role="dev")
        self.repo.publish(bad_signature=("dev",))
        self.rejected("signature", target="dev/tool.bin")

    def test_bad_signature_new_root(self):
        self.repo.signers["root"] = type(self.repo.signers["root"]).generate_ed25519()
        root_signer = self.repo.signers["root"]
        self.repo.rotate_root()
        self.assertIs(self.repo.signers["root"], root_signer)
        self.rejected("signature")

    def test_threshold_not_met(self):
        self.repo.require_second_signature("timestamp")
        self.reject_publication("signature")

    def test_expired_root(self):
        self.repo.rotate_root(expires=later(-60))
        self.reject_publication("expired")

    def test_expired_timestamp(self):
        self.reject_publication("expired", expires={"timestamp": later(-60)})

    def test_expired_snapshot(self):
        self.reject_publication("expired", expires={"snapshot": later(-60)})

    def test_expired_targets(self):
        self.reject_publication("expired", expires={"targets": later(-60)})

    def test_expired_delegated(self):
        self.repo.delegate("dev", ["dev/*"])
        self.repo.add_target("dev/tool.bin", b"x" * 10, role="dev")
        self.repo.publish(expires={"dev": later(-60)})
        self.rejected("expired", target="dev/tool.bin")

    def test_timestamp_rollback_across_runs(self):
        old = self.repo.files["metadata/timestamp.json"]
        self.next_version()
        self.ok()
        before = self.active()
        self.repo.files["metadata/timestamp.json"] = old
        self.rejected("rollback")
        self.assertEqual(self.active(), before)

    def test_snapshot_rollback_across_runs(self):
        self.next_version()
        self.ok()
        self.repo.publish_timestamp(snapshot_meta=MetaFile(version=1))
        self.rejected("rollback")

    def test_snapshot_version_differs_from_pin(self):
        self.repo.publish()
        self.repo.publish_snapshot({"targets.json": MetaFile(version=2)}, version=1)
        self.rejected("rollback", "metadata")

    def test_unknown_hash_in_metadata_pin(self):
        snapshot = self.repo.files[f"metadata/{self.repo.version}.snapshot.json"]
        pin = MetaFile(version=self.repo.version, hashes={"sha256": sha256(snapshot), "md5": "0" * 32})
        self.repo.publish_timestamp(snapshot_meta=pin)
        self.rejected("metadata", "unsupported_hash", "integrity")


class Artifact(Base):
    def reject_target(self, code, **target):
        self.repo.add_target("tools/a.bin", self.v1, **target)
        self.repo.publish()
        self.rejected(code)
        self.assertEqual(self.parts(), [])

    def test_corrupt_content(self):
        self.server.faults["corrupt"] = True
        self.rejected("integrity")
        self.assertEqual(self.parts(), [])

    def test_longer_body(self):
        self.server.faults["extra"] = b"garbage"
        self.rejected("integrity")
        self.assertEqual(self.parts(), [])

    def test_declared_length_too_big(self):
        self.reject_target("integrity", length=SIZE + 1)

    def test_unknown_hash_algorithm(self):
        self.reject_target("unsupported_hash", extra_hashes={"blake2b-256": "0" * 64})

    def test_missing_sha256(self):
        self.reject_target("unsupported_hash", hashes={"sha512": hashlib.sha512(self.v1).hexdigest()})

    def test_sha512_is_verified(self):
        self.reject_target("integrity", extra_hashes={"sha512": "0" * 128})

    def test_invalid_target_path(self):
        self.rejected("invalid_target", target="../escape")


class Http(Base):
    def resumes(self):
        self.interrupt_download()
        self.assertEqual(self.part_path(self.v1).stat().st_size, SIZE // 2)

    def completes(self):
        report = self.ok()
        self.assertEqual(self.active(), sha256(self.v1) + "\n")
        return report

    def test_resume_with_strong_etag(self):
        self.resumes()
        report = self.completes()
        self.assertEqual(report["bytes"], {"transferred": SIZE // 2, "resumed_from": SIZE // 2})
        headers = self.server.target_requests()[-1]
        self.assertEqual(headers.get("Range"), f"bytes={SIZE // 2}-")
        self.assertTrue(headers.get("If-Range", "").startswith('"'))

    def test_changed_etag_restarts(self):
        self.resumes()
        self.server.faults["etag"] = '"other"'
        self.assertEqual(self.completes()["bytes"], {"transferred": SIZE, "resumed_from": 0})

    def test_ignored_range_restarts(self):
        self.resumes()
        self.server.faults["ignore_range"] = True
        self.assertEqual(self.completes()["bytes"]["transferred"], SIZE)

    def test_weak_etag_is_not_kept(self):
        self.server.faults["etag"] = 'W/"weak"'
        self.interrupt_download()
        self.assertEqual(self.parts(), [])
        self.completes()
        self.assertNotIn("Range", self.server.target_requests()[-1])

    def test_missing_etag_is_not_kept(self):
        self.server.faults["etag"] = None
        self.interrupt_download()
        self.assertEqual(self.parts(), [])

    def bad_partial_response(self, **faults):
        self.resumes()
        self.server.faults.update(faults)
        self.rejected("http")
        self.assertEqual(self.parts(), [])
        self.server.faults.clear()
        self.completes()

    def test_wrong_range_start(self):
        self.bad_partial_response(range_delta=1)

    def test_wrong_range_total(self):
        self.bad_partial_response(range_total=SIZE + 1)

    def test_partial_206_continues(self):
        self.resumes()
        self.server.faults["chunk_206"] = SIZE // 8
        self.assertEqual(self.completes()["bytes"]["transferred"], SIZE // 2)
        self.assertEqual(len(self.server.target_requests()), 5)

    def test_too_many_continuations(self):
        self.resumes()
        self.server.faults["chunk_206"] = 1000
        self.rejected("http")

    def test_416_restarts_once(self):
        self.resumes()
        self.server.faults["force_416"] = True
        self.assertEqual(self.completes()["bytes"]["transferred"], SIZE)

    def test_redirect_is_not_followed(self):
        self.server.faults["redirect"] = True
        self.rejected("http")


class Recovery(Base):
    def test_complete_partial_needs_no_request(self):
        self.ok(verb="refresh")
        (self.state / "partial").mkdir(exist_ok=True)
        self.part_path(self.v1).write_bytes(self.v1)
        report = self.ok()
        self.assertEqual(report["bytes"]["transferred"], 0)
        self.assertEqual(self.server.target_requests(), [])

    def test_corrupt_partial_fails_then_recovers(self):
        self.interrupt_download()
        part = self.part_path(self.v1)
        part.write_bytes(bytes(part.stat().st_size))
        self.rejected("integrity")
        self.assertEqual(self.parts(), [])
        self.ok()

    def test_broken_sidecar(self):
        self.interrupt_download()
        self.part_path(self.v1).with_suffix(".json").write_text("{")
        self.assertEqual(self.ok()["bytes"]["transferred"], SIZE)

    def stalled(self, etag=True):
        if not etag:
            self.server.faults["etag"] = None
        self.server.faults["stall_after"] = SIZE // 2
        process = self.start()
        part = self.part_path(self.v1)
        self.wait_for(lambda: part.exists() and part.stat().st_size > 0, "parcial")
        return process

    def test_sigint_keeps_resumable_partial(self):
        process = self.stalled()
        process.send_signal(signal.SIGINT)
        code, report = self.finish(process)
        self.assertEqual((code, report["error"]["code"]), (130, "cancelled"))
        self.assertEqual(len(self.parts()), 1)
        self.server.release.set()
        self.assertGreater(self.ok()["bytes"]["resumed_from"], 0)

    def test_sigint_discards_partial_without_etag(self):
        process = self.stalled(etag=False)
        process.send_signal(signal.SIGINT)
        code, _ = self.finish(process)
        self.assertEqual(code, 130)
        self.assertEqual(self.parts(), [])

    def test_sigkill_during_download(self):
        process = self.stalled()
        process.kill()
        process.wait()
        self.server.release.set()
        self.assertGreater(self.ok()["bytes"]["resumed_from"], 0)

    def test_sigkill_at_each_point(self):
        for point in ("after_headers", "before_recheck", "before_publish", "before_active_rename"):
            with self.subTest(point):
                v2 = self.next_version()
                before = self.active()
                process = self.paused(point)
                process.kill()
                process.wait()
                self.assertEqual(self.active(), before)
                (self.state / f"paused.{point}").unlink()
                self.ok()
                self.assertEqual(self.active(), sha256(v2) + "\n")

    def test_concurrent_writer_is_refused(self):
        process = self.paused("after_headers")
        self.rejected("locked")
        code, report = self.resume(process, "after_headers")
        self.assertEqual(code, 0, report)

    def disk_script(self, script):
        """Ejecuta el script con el estado en un tmpfs de 4 MiB, en un namespace propio."""
        self.state.mkdir()
        prelude = (f"set -u\nS={shlex.quote(str(self.state))}\n"
                   'mount -t tmpfs -o size=4m none "$S" || exit 99\n')
        result = subprocess.run(["unshare", "-Urm", "sh", "-c", prelude + script], capture_output=True, text=True, timeout=90)
        self.assertEqual(result.returncode, 0, result.stderr)
        return result.stdout.splitlines()

    def test_disk_full_during_download(self):
        self.v1 = os.urandom(512 * 1024)
        self.repo.add_target("tools/a.bin", self.v1)
        big = os.urandom(SIZE + SIZE // 2)
        self.repo.add_target("tools/big.bin", big)
        self.repo.publish()
        small = shlex.join(self.command())
        large = shlex.join(self.command(target="tools/big.bin"))
        lines = self.disk_script(
            'dd if=/dev/zero of="$S/filler" bs=1M count=3 2>/dev/null\n'
            f'{small}; cat "$S/active"\n{large}; echo $?; cat "$S/active"\n'
            f'rm "$S/filler"\n{large}; cat "$S/active"\n')
        first, active1, failed, code, active2, retried, active3 = lines
        self.assertEqual(json.loads(failed)["error"]["code"], "disk", failed)
        self.assertEqual((code, active1, active2), ("40", sha256(self.v1), sha256(self.v1)))
        self.assertGreater(json.loads(retried)["bytes"]["resumed_from"], 0)
        self.assertEqual(active3, sha256(big))

    def test_disk_full_writing_active(self):
        """Se reactiva un artefacto ya almacenado: así publicar no libera espacio."""
        self.v1 = os.urandom(256 * 1024)
        self.repo.add_target("tools/a.bin", self.v1)
        v2 = os.urandom(256 * 1024)
        self.repo.add_target("tools/v2.bin", v2)
        self.repo.publish()
        fetch_v1 = shlex.join(self.command())
        fetch_v2 = shlex.join(self.command(target="tools/v2.bin"))
        paused = shlex.join(self.command(pause="before_publish"))
        lines = self.disk_script(
            f'{fetch_v1}; {fetch_v2}; cat "$S/active"\n{paused} & pid=$!\n'
            'while [ ! -e "$S/paused.before_publish" ]; do sleep 0.02; done\n'
            'dd if=/dev/zero of="$S/filler" bs=4096 2>/dev/null\n'
            ': > "$S/resume.before_publish"; wait $pid; echo $?; cat "$S/active"\n'
            f'rm "$S/filler"\n{fetch_v1}; cat "$S/active"\nls -A "$S" | grep -c "^.tmp" || true\n')
        first, second, active1, failed, code, active2, retried, active3, temporaries = lines
        self.assertEqual(json.loads(failed)["error"]["code"], "disk", failed)
        self.assertEqual((code, active1, active2), ("40", sha256(v2), sha256(v2)))
        self.assertEqual((active3, temporaries), (sha256(self.v1), "0"))


class Recheck(Base):
    def during_download(self, change):
        process = self.paused("before_recheck")
        change()
        return self.resume(process, "before_recheck")

    def refused(self, code, change):
        exit_code, report = self.during_download(change)
        self.assertNotEqual(exit_code, 0, report)
        self.assertEqual(report["error"]["code"], code, report["error"])
        self.assertIsNone(self.active())

    def test_target_content_changed(self):
        self.refused("authorization_changed", self.next_version)
        self.assertEqual(self.parts(), [])

    def test_target_removed(self):
        def remove():
            self.repo.remove_target("tools/a.bin")
            self.repo.publish()
        self.refused("authorization_changed", remove)

    def test_renewed_timestamp_is_accepted(self):
        code, report = self.during_download(self.repo.publish_timestamp)
        self.assertEqual(code, 0, report)
        initial, final = report["authorization"]["initial"], report["authorization"]["final"]
        self.assertLess(initial["timestamp"]["version"], final["timestamp"]["version"])

    def test_offline_keeps_partial_and_does_not_activate(self):
        self.refused("network", lambda: self.server.faults.update(offline=True))
        self.assertEqual(len(self.parts()), 1)
        self.server.faults.clear()
        (self.state / "paused.before_recheck").unlink()
        self.assertEqual(self.ok()["bytes"]["transferred"], 0)

    def expiry(self, role, target="tools/a.bin"):
        self.repo.publish(expires={role: later(4)})

        def wait():
            self.repo.publish()  # hay metadata nueva válida: la original expiró igualmente
            time.sleep(5)
        self.refused("expired", wait)

    def test_original_timestamp_expires(self):
        self.expiry("timestamp")

    def test_original_targets_expires(self):
        self.expiry("targets")


class Characterization(Base):
    """Registra la conducta de cada biblioteca; no aprueba ni suspende."""

    def observe(self, name, **options):
        code, report = self.run_poc(**options)
        OBSERVATIONS[name] = {
            "exit": code,
            "error": report["error"],
            "root_version": (report["authorization"] or {}).get("initial", {}).get("root", {}).get("version"),
        }

    def test_root_rotations(self):
        for rotations in (1, 31, 32, 33, 256, 257):
            self.state = self.dir / f"state-{rotations}"
            self.repo = self.server.repo = Repo()
            (self.dir / "root.json").write_bytes(self.repo.trusted_root)
            for _ in range(rotations):
                self.repo.rotate_root()
            self.repo.publish()
            self.observe(f"rotations={rotations} run=1", verb="refresh")
            self.observe(f"rotations={rotations} run=2", verb="refresh")

    def test_403_on_next_root(self):
        self.server.faults["root_403"] = True
        self.observe("403 on next root", verb="refresh")

    def test_delegated_role_missing_from_snapshot(self):
        self.repo.delegate("first", ["dev/*"])
        self.repo.delegate("second", ["dev/*"])
        self.repo.add_target("dev/tool.bin", b"x" * 10, role="second")
        self.repo.publish(omit_from_snapshot=("first",))
        self.observe("delegated role missing from snapshot", target="dev/tool.bin")


def tearDownModule():
    if "POC_OBSERVATIONS" in os.environ:
        Path(os.environ["POC_OBSERVATIONS"]).write_text(json.dumps(OBSERVATIONS, indent=2) + "\n")
