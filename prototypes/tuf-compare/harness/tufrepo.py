"""Repositorio TUF de prueba, generado en memoria con python-tuf (ni Go ni Rust)."""

import hashlib
from datetime import datetime, timedelta, timezone

from securesystemslib.signer import CryptoSigner
from tuf.api.metadata import (
    DelegatedRole, Delegations, Metadata, MetaFile, Root, Snapshot, TargetFile, Targets, Timestamp,
)
from tuf.api.serialization.json import JSONSerializer


def later(seconds=86400 * 30):
    return datetime.now(timezone.utc).replace(microsecond=0) + timedelta(seconds=seconds)


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def dump(signed, *signers):
    metadata = Metadata(signed)
    for signer in signers:
        metadata.sign(signer, append=True)
    return metadata.to_bytes(JSONSerializer())


class Repo:
    """Los archivos publicados están en self.files, con la ruta que sirve el servidor."""

    def __init__(self):
        self.files = {}
        self.signers = {r: CryptoSigner.generate_ed25519() for r in ("root", "targets", "snapshot", "timestamp")}
        self.targets = {"targets": {}}  # rol -> {ruta: TargetFile}
        self.delegations = []           # (nombre, patrones)
        self.thresholds = {}
        self.root_version = 0
        self.version = 0                # versión común de targets y snapshot
        self.timestamp_version = 0
        self.rotate_root()
        self.trusted_root = self.files["metadata/1.root.json"]

    def rotate_root(self, *, new_keys=(), expires=None):
        old_root_signer = self.signers["root"]
        for role in new_keys:
            self.signers[role] = CryptoSigner.generate_ed25519()
        self.root_version += 1
        root = Root(version=self.root_version, expires=expires or later(), consistent_snapshot=True)
        for role in ("root", "targets", "snapshot", "timestamp"):
            root.add_key(self.signers[role].public_key, role)
            if role in self.thresholds:
                # Se autoriza una segunda clave que nunca firma.
                root.add_key(self.thresholds[role].public_key, role)
                root.roles[role].threshold = 2
        signers = [self.signers["root"]]
        if old_root_signer is not self.signers["root"]:
            signers.append(old_root_signer)
        self.files[f"metadata/{self.root_version}.root.json"] = dump(root, *signers)

    def require_second_signature(self, role):
        self.thresholds[role] = CryptoSigner.generate_ed25519()
        self.rotate_root()

    def add_target(self, path, content, *, role="targets", extra_hashes=None, hashes=None, length=None):
        digests = hashes if hashes is not None else {"sha256": sha256(content), **(extra_hashes or {})}
        self.targets[role][path] = TargetFile(len(content) if length is None else length, digests, path)
        directory, _, name = path.rpartition("/")
        prefix = f"{directory}/" if directory else ""
        self.files[f"targets/{prefix}{sha256(content)}.{name}"] = content

    def remove_target(self, path, role="targets"):
        del self.targets[role][path]

    def delegate(self, name, patterns):
        self.signers[name] = CryptoSigner.generate_ed25519()
        self.targets[name] = {}
        self.delegations.append((name, patterns))

    def publish(self, *, expires=None, bad_signature=(), omit_from_snapshot=()):
        expires = expires or {}
        self.version += 1
        meta = {}
        for role, targets in self.targets.items():
            signed = Targets(version=self.version, expires=expires.get(role) or later(), targets=targets)
            if role == "targets" and self.delegations:
                keys, roles = {}, {}
                for name, patterns in self.delegations:
                    key = self.signers[name].public_key
                    keys[key.keyid] = key
                    roles[name] = DelegatedRole(name, [key.keyid], 1, False, paths=patterns)
                signed.delegations = Delegations(keys, roles)
            signer = self._signer(role, bad_signature)
            self.files[f"metadata/{self.version}.{role}.json"] = dump(signed, signer)
            if role not in omit_from_snapshot:
                meta[f"{role}.json"] = MetaFile(version=self.version)
        self.publish_snapshot(meta, expires=expires.get("snapshot"), bad_signature=bad_signature)
        self.publish_timestamp(expires=expires.get("timestamp"), bad_signature=bad_signature)

    def _signer(self, role, bad_signature):
        return CryptoSigner.generate_ed25519() if role in bad_signature else self.signers[role]

    def publish_snapshot(self, meta, *, expires=None, bad_signature=(), version=None):
        version = version or self.version
        signed = Snapshot(version=version, expires=expires or later(), meta=meta)
        self.files[f"metadata/{self.version}.snapshot.json"] = dump(signed, self._signer("snapshot", bad_signature))

    def publish_timestamp(self, *, snapshot_meta=None, expires=None, bad_signature=()):
        self.timestamp_version += 1
        signed = Timestamp(
            version=self.timestamp_version,
            expires=expires or later(),
            snapshot_meta=snapshot_meta or MetaFile(version=self.version),
        )
        self.files["metadata/timestamp.json"] = dump(signed, self._signer("timestamp", bad_signature))
