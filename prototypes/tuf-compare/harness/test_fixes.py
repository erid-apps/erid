"""Propiedades que deben cumplirse tras corregir los defectos 1, 3, 4 y 5 (ambos prototipos)."""

import json
import os
import threading
import unittest
from pathlib import Path

import test_block_b as b
import test_poc as poc
from tufrepo import Repo, sha256

SIZE = poc.SIZE


class Root(b.AttackerBase):
    def rotated(self):
        """Estado legítimo que ya siguió una rotación con claves nuevas."""
        self.repo.rotate_root(new_keys=("root", "targets", "snapshot", "timestamp"))
        self.repo.publish()
        self.ok()

    def history(self):
        return self.cache("root_history/2.root.json")

    def test_planted_root_is_ignored_and_repaired(self):
        self.ok()
        legitimate, before = self.repo, self.active()
        hostile = self.attacker_repo()
        for name in ("root.json", "root_history/1.root.json", "root_history/2.root.json"):
            self.cache(name).parent.mkdir(exist_ok=True)
            self.cache(name).write_bytes(hostile.trusted_root)
        self.server.repo = hostile
        self.rejected("signature", "metadata")
        self.assertEqual(self.active(), before)
        self.server.repo = legitimate
        self.ok()
        if self.cache("root.json").exists():
            self.assertEqual(self.cache("root.json").read_bytes(), legitimate.trusted_root)

    def test_rotation_survives_withdrawal_of_old_roots(self):
        self.rotated()
        del self.repo.files["metadata/2.root.json"]
        report = self.ok()
        self.assertEqual(report["authorization"]["initial"]["root"]["version"], 2)

    def test_corrupt_root_json_keeps_rotation(self):
        self.rotated()
        del self.repo.files["metadata/2.root.json"]  # solo la historia local permite llegar a la versión 2
        self.cache("root.json").write_bytes(b"not json")
        report = self.ok()
        self.assertEqual(report["authorization"]["initial"]["root"]["version"], 2)

    def recovers(self, content):
        self.rotated()
        data = self.history().read_bytes()
        if content == "tampered":
            document = json.loads(data)
            document["signed"]["expires"] = "2099-01-01T00:00:00Z"
            damaged = json.dumps(document).encode()
        else:
            damaged = {"truncated": data[: len(data) // 2], "not_json": b"not json", "empty": b""}[content]
        for name in ("root.json", "root_history/2.root.json"):
            self.cache(name).write_bytes(damaged)
        self.assertEqual(self.ok()["authorization"]["initial"]["root"]["version"], 2)
        self.ok()

    def test_recovers_truncated(self):
        self.recovers("truncated")

    def test_recovers_not_json(self):
        self.recovers("not_json")

    def test_recovers_empty(self):
        self.recovers("empty")

    def test_recovers_tampered(self):
        self.recovers("tampered")

    def test_forged_history_cannot_extend_the_chain(self):
        self.ok()
        before = self.active()
        hostile = self.attacker_repo(rotations=1)
        self.history().parent.mkdir(exist_ok=True)
        self.history().write_bytes(hostile.files["metadata/2.root.json"])
        self.server.repo = hostile
        self.rejected("signature", "metadata", "rollback")
        self.assertEqual(self.active(), before)

    def test_new_pinned_root_takes_precedence(self):
        self.ok()
        replacement = self.attacker_repo()
        (self.dir / "root.json").write_bytes(replacement.trusted_root)
        self.server.repo = replacement
        self.ok()
        self.assertEqual(self.active(), sha256(self.evil) + "\n")


class Symlinks(b.Base):
    CONTENT = b"do not touch"

    def setUp(self):
        super().setUp()
        self.outside = self.dir / "outside"
        self.outside.mkdir()
        self.victim = self.outside / "victim"
        self.victim.write_bytes(self.CONTENT)

    def untouched(self):
        self.assertEqual(self.victim.read_bytes(), self.CONTENT)
        self.assertEqual(sorted(p.name for p in self.outside.iterdir()), ["victim"])

    def partial(self, suffix=".part"):
        (self.state / "partial").mkdir(parents=True, exist_ok=True)
        return self.part_path(self.v1).with_suffix(suffix)

    def completes(self):
        self.ok()
        self.assertEqual(self.active(), sha256(self.v1) + "\n")
        self.assertFalse((self.state / "store" / sha256(self.v1)).is_symlink())
        self.untouched()

    def test_part_link_with_valid_sidecar(self):
        self.interrupt_download()
        self.partial().unlink()
        self.partial().symlink_to(self.victim)
        self.completes()

    def test_dangling_part_link(self):
        self.ok(verb="refresh")
        self.partial().symlink_to(self.outside / "created")
        self.completes()

    def test_sidecar_link(self):
        self.ok(verb="refresh")
        self.partial(".json").symlink_to(self.victim)
        self.completes()

    def test_hard_link_as_part(self):
        self.interrupt_download()
        self.partial().unlink()
        os.link(self.victim, self.partial())
        self.completes()

    def test_partial_directory_link(self):
        self.ok(verb="refresh")
        directory = self.state / "partial"
        if directory.exists():
            directory.rmdir()
        directory.symlink_to(self.outside)
        self.rejected("disk")
        self.untouched()

    def race(self, plant, *, resume):
        """El enlace aparece mientras el cliente espera la respuesta.

        Al reanudar (206) el cliente abre lo que haya y debe rechazarlo. En una descarga
        nueva (200) vuelve a descartar antes de abrir: puede terminar o rechazar.
        """
        part = self.partial()

        def swap():
            part.unlink(missing_ok=True)
            plant(part)
        self.server.faults["before_reply"] = swap
        code, report = self.run_poc()
        self.untouched()
        if resume or code:
            self.assertEqual((report["error"] or {}).get("code"), "disk", report)
            self.assertIsNone(self.active())
        self.completes()

    def test_race_symlink_on_new_download(self):
        self.race(lambda part: part.symlink_to(self.victim), resume=False)

    def test_race_hard_link_on_new_download(self):
        self.race(lambda part: os.link(self.victim, part), resume=False)

    def test_race_symlink_on_resume(self):
        self.interrupt_download()
        self.race(lambda part: part.symlink_to(self.victim), resume=True)

    def test_race_dangling_symlink_on_resume(self):
        self.interrupt_download()
        self.race(lambda part: part.symlink_to(self.outside / "created"), resume=True)

    def test_race_hard_link_on_resume(self):
        self.interrupt_download()
        self.race(lambda part: os.link(self.victim, part), resume=True)

    def hammer(self, makers, stop):
        """Crea y borra enlaces en el lugar del .part hasta que se pida parar."""
        part = self.part_path(self.v1)

        def loop():
            turn = 0
            while not stop.is_set():
                turn += 1
                try:
                    makers[turn % len(makers)](part)
                except OSError:
                    part.unlink(missing_ok=True)
        thread = threading.Thread(target=loop)
        thread.start()
        return thread

    def stress(self, name, makers):
        """Muchas descargas nuevas con el atacante activo. Probabilística."""
        self.ok(verb="refresh")
        part = self.partial()
        stop = threading.Event()
        thread = self.hammer(makers, stop)
        codes = {}
        try:
            for _ in range(100):
                (self.state / "store" / sha256(self.v1)).unlink(missing_ok=True)
                # Sin sidecar no hay reanudación: se mide solo la ruta de descarga nueva.
                self.part_path(self.v1).with_suffix(".json").unlink(missing_ok=True)
                code, _report = self.run_poc()
                codes[str(code)] = codes.get(str(code), 0) + 1
                self.assertEqual(self.victim.read_bytes(), self.CONTENT, f"tras {codes}")
                self.assertFalse((self.outside / "created").exists())
        finally:
            stop.set()
            thread.join()
            poc.OBSERVATIONS[f"stress {name} exit codes"] = codes
        part.unlink(missing_ok=True)
        self.completes()

    def test_race_stress_symlinks(self):
        self.stress("symlinks", [lambda part: part.symlink_to(self.victim),
                                 lambda part: part.symlink_to(self.outside / "created")])

    def test_race_stress_hard_links(self):
        self.stress("hard links", [lambda part: os.link(self.victim, part)])

    def test_observe_hard_link_race_on_resume(self):
        """Solo registra: al reanudar hay que escribir en un archivo que ya existía."""
        stop = threading.Event()
        threads = []
        modified = 0
        for _ in range(100):
            (self.state / "store" / sha256(self.v1)).unlink(missing_ok=True)
            self.part_path(self.v1).unlink(missing_ok=True)
            self.interrupt_download()
            stop.clear()
            self.server.faults["before_reply"] = lambda: threads.append(
                self.hammer([lambda part: os.link(self.victim, part)], stop))
            try:
                self.run_poc()
            finally:
                stop.set()
                while threads:
                    threads.pop().join()
            if self.victim.read_bytes() != self.CONTENT:
                modified += 1
                self.victim.write_bytes(self.CONTENT)
            (self.state / "active").unlink(missing_ok=True)
        poc.OBSERVATIONS["hard link race on resume: victim modified"] = f"{modified}/100"


class Storage(b.Base):
    """Un fallo del almacenamiento local se informa como tal y no destruye lo que hay."""

    def setUp(self):
        super().setUp()
        self.ok()
        self.before = self.active()
        self.v2 = self.next_version()

    def disk_error(self):
        self.rejected("disk")
        self.assertEqual(self.active(), self.before)

    def recovers(self):
        self.ok()
        self.assertEqual(self.active(), sha256(self.v2) + "\n")

    def test_non_empty_directory_as_part(self):
        inside = self.part_path(self.v2) / "keep"
        inside.parent.mkdir()
        inside.write_bytes(b"x")
        self.disk_error()
        self.assertEqual(inside.read_bytes(), b"x")
        inside.unlink()
        inside.parent.rmdir()
        self.recovers()

    def test_unreadable_part_is_preserved(self):
        self.interrupt_download()
        part = self.part_path(self.v2)
        part.chmod(0)
        self.disk_error()
        part.chmod(0o600)
        self.assertEqual(part.stat().st_size, SIZE // 2)
        self.assertEqual(self.ok()["bytes"]["resumed_from"], SIZE // 2)

    def read_only(self, directory):
        directory.chmod(0o500)
        try:
            self.disk_error()
        finally:
            directory.chmod(0o700)
        self.recovers()

    def test_read_only_partial(self):
        self.read_only(self.state / "partial")

    def test_read_only_store(self):
        self.read_only(self.state / "store")

    def test_read_only_state(self):
        self.read_only(self.state)

    def test_directory_as_metadata_lock(self):
        lock = self.state / "metadata.lock"
        lock.unlink()
        lock.mkdir()
        self.disk_error()
        lock.rmdir()
        self.recovers()


def tearDownModule():
    if "POC_OBSERVATIONS" in os.environ:
        Path(os.environ["POC_OBSERVATIONS"]).write_text(json.dumps(poc.OBSERVATIONS, indent=2) + "\n")


def load_tests(loader, tests, pattern):
    # Solo las clases de este módulo; las importadas como base no traen pruebas propias.
    return unittest.TestSuite(loader.loadTestsFromTestCase(c) for c in (Root, Symlinks, Storage))
