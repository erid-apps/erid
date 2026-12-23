"""Bloque B: SIGTERM, HTTPS, proxy, redirects, protocolo, expiración y estado manipulado.

Una prueba que falla indica que la conducta no cumple lo esperado; no se corrige el prototipo.
"""

import json
import os
import signal
import time
import unittest
from pathlib import Path

import test_poc as poc
from server import Server
from support_b import ConnectProxy, certificates, clean_env
from tufrepo import Repo, later, sha256

SIZE = poc.SIZE


class Base(poc.Base):
    def setUp(self):
        super().setUp()
        self.env = clean_env()

    def temporaries(self):
        return sorted(str(p.relative_to(self.state)) for p in self.state.rglob(".tmp*"))

    def observe(self, key, value):
        poc.OBSERVATIONS[key] = value

    def outcome(self, **options):
        code, report = self.run_poc(**options)
        error = report["error"]
        return {"exit": code, "code": error and error["code"], "message": error and error["message"][:200],
                "activated": report["activated"]}


class Sigterm(Base):
    def terminate(self, process):
        process.send_signal(signal.SIGTERM)
        code, report = self.finish(process)
        self.assertEqual((code, report["error"]["code"]), (130, "cancelled"), report)
        self.assertEqual(self.temporaries(), [])

    def test_during_refresh(self):
        self.server.faults["meta_delay"] = 10
        process = self.start()
        self.wait_for(lambda: self.server.log, "petición de metadata")
        self.terminate(process)
        self.assertIsNone(self.active())

    def test_during_download(self):
        self.server.faults["stall_after"] = SIZE // 2
        process = self.start()
        part = self.part_path(self.v1)
        self.wait_for(lambda: part.exists() and part.stat().st_size > 0, "parcial")
        self.terminate(process)
        self.assertEqual(len(self.parts()), 1)

    def test_during_download_without_etag(self):
        self.server.faults.update(stall_after=SIZE // 2, etag=None)
        process = self.start()
        part = self.part_path(self.v1)
        self.wait_for(lambda: part.exists() and part.stat().st_size > 0, "parcial")
        self.terminate(process)
        self.assertEqual(self.parts(), [])

    def at_point(self, point):
        self.ok()
        before = self.active()
        v2 = self.next_version()
        self.terminate(self.paused(point))
        self.assertEqual(self.active(), before)
        (self.state / f"paused.{point}").unlink()
        self.ok()
        self.assertEqual(self.active(), sha256(v2) + "\n")

    def test_before_recheck(self):
        self.at_point("before_recheck")

    def test_before_publish(self):
        self.at_point("before_publish")

    def test_before_active_rename(self):
        self.at_point("before_active_rename")


class Https(Base):
    def tls(self, *, trusted=True, **certificate):
        ca, pair = certificates(self.dir, **certificate)
        self.server.close()
        self.server = Server(self.repo, tls=pair)
        if trusted:
            self.env = clean_env(SSL_CERT_FILE=ca)

    def test_trusted_ca(self):
        self.tls()
        self.ok()

    def test_resume_over_https(self):
        self.tls()
        self.interrupt_download()
        self.assertEqual(self.ok()["bytes"]["resumed_from"], SIZE // 2)

    def test_untrusted_ca(self):
        self.tls(trusted=False)
        self.rejected("network")

    def test_wrong_host_name(self):
        self.tls(names=("other.test",))
        self.rejected("network")

    def test_expired_certificate(self):
        self.tls(expired=True)
        self.rejected("network")


class Proxy(Base):
    def use_proxy(self, url, **extra):
        self.env = clean_env(HTTP_PROXY=url, http_proxy=url, **extra)
        self.real_url, self.server.url = self.server.url, f"http://repo.test:{self.server.port}"

    def test_http_through_proxy(self):
        self.use_proxy(self.server.url)
        self.ok()
        self.assertTrue(all(h.get("Host", "").startswith("repo.test") for _, h in self.server.log))

    def test_no_proxy_is_respected(self):
        self.use_proxy(self.server.url, NO_PROXY="repo.test", no_proxy="repo.test")
        self.rejected("network")
        self.assertEqual(self.server.log, [])

    def test_https_through_connect_proxy(self):
        ca, pair = certificates(self.dir)
        self.server.close()
        self.server = Server(self.repo, tls=pair)
        proxy = ConnectProxy(self.server.port)
        self.addCleanup(proxy.close)
        self.env = clean_env(SSL_CERT_FILE=ca, HTTPS_PROXY=proxy.url, https_proxy=proxy.url)
        self.server.url = f"https://repo.test:{self.server.port}"
        self.ok()
        self.assertTrue(proxy.log and all(line.startswith("CONNECT repo.test:") for line in proxy.log), proxy.log)

    def test_proxy_auth_failure_does_not_leak_credentials(self):
        secret = "s3cretPocPassword"
        self.use_proxy(self.server.url.replace("//", f"//user:{secret}@"))
        self.server.faults["proxy_status"] = 407
        result = self.outcome()
        self.observe("proxy 407", result)
        self.assertNotEqual(result["exit"], 0)
        self.assertNotIn(secret.encode(), self.last_output)


class Protocol(Base):
    def test_redirect_on_target_is_refused(self):
        self.server.faults["redirect"] = True
        self.rejected("http")
        self.assertEqual([p for p, _ in self.server.log if p.startswith("mirror/")], [])

    def test_redirect_on_metadata(self):
        self.server.faults["redirect_metadata"] = True
        result = self.outcome()
        result["followed"] = any(p.startswith("mirror/") for p, _ in self.server.log)
        self.observe("redirect on metadata", result)

    def test_gzip_on_metadata(self):
        self.server.faults["gzip_metadata"] = True
        self.observe("Content-Encoding gzip on metadata", self.outcome())

    def bad_206(self, **faults):
        self.interrupt_download()
        self.server.faults.update(faults)
        self.rejected("http")
        self.assertEqual(self.parts(), [])
        self.server.faults.clear()
        self.ok()

    def test_multipart_206(self):
        self.bad_206(multipart=True)

    def test_206_with_different_etag(self):
        self.bad_206(etag_206='"different"')

    def test_206_with_weak_form_of_etag(self):
        self.bad_206(etag_206=f'W/"{sha256(self.v1)}"')

    def test_206_without_etag_is_accepted(self):
        self.interrupt_download()
        self.server.faults["etag_206"] = None
        self.assertEqual(self.ok()["bytes"]["resumed_from"], SIZE // 2)

    def test_content_encoding_on_target(self):
        self.server.faults["content_encoding"] = "gzip"
        self.rejected("http")
        self.assertEqual(self.parts(), [])

    def test_content_encoding_on_resume(self):
        self.bad_206(content_encoding="br")

    def test_unsolicited_206(self):
        self.server.faults["unsolicited_206"] = True
        self.rejected("http")


class DuringDownload(Base):
    """El cambio ocurre con el cuerpo a medias, no después de la descarga."""

    def change_mid_body(self, change, target="tools/a.bin", size=SIZE):
        self.server.faults["gate_after"] = size // 2
        process = self.start(target=target)
        self.assertTrue(self.server.gated.wait(15), "la descarga no llegó a la mitad")
        change()
        self.server.gate.set()
        return self.finish(process)

    def assert_expired(self, result):
        code, report = result
        self.assertNotEqual(code, 0, report)
        self.assertEqual(report["error"]["code"], "expired", report["error"])
        self.assertIsNone(self.active())
        self.assertEqual(len(self.parts()), 1)

    def test_root_expires(self):
        self.repo.rotate_root(expires=later(5))
        self.repo.publish()
        self.assert_expired(self.change_mid_body(lambda: time.sleep(7)))

    def delegated(self):
        content = os.urandom(SIZE)
        self.repo.delegate("dev", ["dev/*"])
        self.repo.add_target("dev/tool.bin", content, role="dev")
        return content

    def test_delegated_role_expires(self):
        self.delegated()
        self.repo.publish(expires={"dev": later(5)})

        def wait():
            self.repo.publish()  # la nueva metadata es válida; la original caducó
            time.sleep(7)
        self.assert_expired(self.change_mid_body(wait, target="dev/tool.bin"))

    def test_delegation_removed(self):
        self.delegated()
        self.repo.publish()

        def remove():
            self.repo.remove_target("dev/tool.bin", role="dev")
            self.repo.publish()
        code, report = self.change_mid_body(remove, target="dev/tool.bin")
        self.assertEqual(report["error"]["code"], "authorization_changed", report)
        self.assertIsNone(self.active())


class CacheCorruption(Base):
    """Daño en la caché de metadata con el repositorio legítimo: debe recuperarse sin limpieza manual."""

    FILES = ("root", "timestamp", "snapshot", "targets", "dev")
    KINDS = ("truncated", "not_json", "empty", "tampered")

    def check(self, role, kind):
        content = os.urandom(1000)
        self.repo.delegate("dev", ["dev/*"])
        self.repo.add_target("dev/tool.bin", content, role="dev")
        self.repo.publish()
        self.ok(target="dev/tool.bin")
        path = self.state / "metadata" / f"{role}.json"
        data = path.read_bytes()
        if kind == "tampered":
            document = json.loads(data)
            document["signed"]["expires"] = "2099-01-01T00:00:00Z"
            path.write_bytes(json.dumps(document).encode())
        else:
            path.write_bytes({"truncated": data[: len(data) // 2], "not_json": b"not json", "empty": b""}[kind])
        self.repo.publish()
        result = self.outcome(target="dev/tool.bin")
        self.observe(f"cache {role}.json {kind}", result)
        self.assertEqual(result["exit"], 0, result)


for role in CacheCorruption.FILES:
    for kind in CacheCorruption.KINDS:
        setattr(CacheCorruption, f"test_{role}_{kind}",
                lambda self, role=role, kind=kind: self.check(role, kind))


class AttackerBase(Base):
    def attacker_repo(self, rotations=0):
        repo = Repo()
        for _ in range(rotations):
            repo.rotate_root()
        self.evil = os.urandom(SIZE)
        repo.add_target("tools/a.bin", self.evil)
        repo.publish()
        return repo

    def cache(self, name):
        return self.state / "metadata" / name

    def clear_cache(self, *names):
        for name in names:
            self.cache(name).unlink(missing_ok=True)


class MetadataOnlyAttacker(AttackerBase):
    """T1: el atacante escribe solo en state/metadata/. store/ y active quedan intactos."""

    def test_planted_root_with_hostile_repository(self):
        self.ok()
        before = self.active()
        hostile = self.attacker_repo()
        self.cache("root.json").write_bytes(hostile.trusted_root)
        self.clear_cache("timestamp.json", "snapshot.json", "targets.json")
        self.server.repo = hostile
        result = self.outcome()
        result["hostile_content_activated"] = self.active() == sha256(self.evil) + "\n"
        self.observe("T1 planted root + hostile repository", result)
        self.assertNotEqual(result["exit"], 0, result)
        self.assertEqual(self.active(), before)

    def test_planted_root_history_with_hostile_repository(self):
        self.ok()
        before = self.active()
        hostile = self.attacker_repo(rotations=1)
        (self.state / "metadata" / "root_history").mkdir(exist_ok=True)
        self.cache("root_history/2.root.json").write_bytes(hostile.files["metadata/2.root.json"])
        self.clear_cache("timestamp.json", "snapshot.json", "targets.json")
        self.server.repo = hostile
        self.assertNotEqual(self.outcome()["exit"], 0)
        self.assertEqual(self.active(), before)

    def test_planted_root_with_legitimate_repository(self):
        self.ok()
        self.cache("root.json").write_bytes(self.attacker_repo().trusted_root)
        self.next_version()
        self.observe("T1 planted root + legitimate repository", self.outcome())

    def test_older_signed_root_replayed(self):
        self.repo.rotate_root(new_keys=("root", "timestamp"))
        self.repo.publish()
        self.ok()
        self.cache("root.json").write_bytes(self.repo.trusted_root)
        self.ok()

    def test_deleted_cache_removes_rollback_floor(self):
        old = dict(self.repo.files)
        self.next_version()
        self.ok()
        self.clear_cache("timestamp.json", "snapshot.json", "targets.json")
        self.repo.files["metadata/timestamp.json"] = old["metadata/timestamp.json"]
        result = self.outcome()
        result["old_version_activated"] = self.active() == sha256(self.v1) + "\n"
        self.observe("T1 deleted cache + old timestamp", result)


class PinnedRootAndCache(AttackerBase):
    """La raíz distribuida con la aplicación cambia respecto a la de la caché."""

    def test_new_pinned_root_chained(self):
        self.ok()
        self.repo.rotate_root(new_keys=("root",))
        self.repo.publish()
        (self.dir / "root.json").write_bytes(self.repo.files["metadata/2.root.json"])
        self.ok()

    def test_new_pinned_root_unrelated(self):
        self.ok()
        replacement = self.attacker_repo(rotations=2)
        (self.dir / "root.json").write_bytes(replacement.files["metadata/3.root.json"])
        self.server.repo = replacement
        self.observe("new pinned root not chained to cache", self.outcome())


class FullStateAttacker(AttackerBase):
    """T2: además escribe en store/, partial/ y active."""

    def test_tampered_store_is_downloaded_again(self):
        self.ok()
        (self.state / "store" / sha256(self.v1)).write_bytes(os.urandom(SIZE))
        self.assertEqual(self.ok()["bytes"]["transferred"], SIZE)

    def plant_part(self, data, etag):
        self.ok(verb="refresh")
        part = self.part_path(self.v1)
        part.parent.mkdir(exist_ok=True)
        part.write_bytes(data)
        part.with_suffix(".json").write_text(json.dumps({
            "schema": 1, "repo": self.server.url, "path": "tools/a.bin",
            "sha256": sha256(self.v1), "length": SIZE, "etag": etag}))
        return part

    def test_planted_complete_partial(self):
        self.plant_part(os.urandom(SIZE), '"planted"')
        self.assertEqual(self.ok()["bytes"]["transferred"], SIZE)

    def test_planted_half_partial_with_matching_etag(self):
        self.plant_part(os.urandom(SIZE // 2), f'"{sha256(self.v1)}"')
        self.rejected("integrity")
        self.ok()

    def test_garbage_in_active(self):
        self.ok()
        (self.state / "active").write_text("garbage\n")
        code, _ = self.run_poc(verb="refresh")
        self.observe("T2 garbage in active", {"refresh_exit": code, "active_after_refresh": self.active()})
        self.ok()

    def test_partial_replaced_by_symlink(self):
        part = self.plant_part(b"x", f'"{sha256(self.v1)}"')
        victim = self.dir / "victim"
        victim.write_bytes(b"do not touch")
        part.unlink()
        part.symlink_to(victim)
        result = self.outcome()
        result["victim_size"] = victim.stat().st_size if victim.exists() else None
        result["victim_modified"] = not victim.exists() or victim.read_bytes() != b"do not touch"
        self.observe("T2 symlinked .part", result)


class Concurrency(Base):
    def test_different_targets_at_once(self):
        other = os.urandom(SIZE)
        self.repo.add_target("tools/b.bin", other)
        self.repo.publish()
        processes = [self.start(), self.start(target="tools/b.bin")]
        for process in processes:
            code, report = self.finish(process)
            self.assertEqual(code, 0, report)
        self.assertIn(self.active(), (sha256(self.v1) + "\n", sha256(other) + "\n"))
        self.assertEqual(self.temporaries(), [])


class ReviewFindings(Base):
    """Reproduce hallazgos de la revisión independiente que solo estaban confirmados por lectura."""

    def lower_targets_in_snapshot(self):
        self.repo.version = 3
        self.repo.publish_snapshot({"targets.json": poc.MetaFile(version=1)})
        self.repo.publish_timestamp()

    def check_floor(self, interrupted):
        self.next_version()
        self.ok()
        before = self.active()
        if interrupted:
            # Timestamp nuevo aceptado, pero su snapshot no llega.
            self.repo.publish_timestamp(snapshot_meta=poc.MetaFile(version=3))
            self.assertNotEqual(self.outcome()["exit"], 0)
        self.lower_targets_in_snapshot()
        result = self.outcome()
        result["old_version_activated"] = self.active() == sha256(self.v1) + "\n"
        self.observe(f"targets rollback, interrupted refresh={interrupted}", result)
        self.assertNotEqual(result["exit"], 0, result)
        self.assertEqual(self.active(), before)

    def test_targets_rollback_direct(self):
        self.check_floor(False)

    def test_targets_rollback_after_interrupted_refresh(self):
        self.check_floor(True)

    def test_local_file_error_is_classified_as_disk(self):
        self.ok(verb="refresh")
        self.part_path(self.v1).mkdir(parents=True)
        (self.part_path(self.v1) / "x").touch()  # vacío se podría borrar
        result = self.outcome()
        self.observe("directory in place of .part", result)
        self.assertEqual(result["code"], "disk", result)


def tearDownModule():
    if "POC_OBSERVATIONS" in os.environ:
        Path(os.environ["POC_OBSERVATIONS"]).write_text(json.dumps(poc.OBSERVATIONS, indent=2) + "\n")
