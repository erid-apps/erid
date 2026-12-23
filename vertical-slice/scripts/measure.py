"""Mide el slice. Uso (dentro de ./env.sh): python3 scripts/measure.py {native|jvm|tauri}
(tauri, dentro de tauri-ref/env.sh).

Arranque: desde lanzar el proceso hasta que React avisa de su primer fotograma (línea READY).
Memoria: suma de RSS y PSS de todo el árbol de procesos, 10 s después de lanzar, sin interacción.
"""

import glob
import json
import os
import statistics
import subprocess
import sys
import time
from pathlib import Path

root = Path(__file__).resolve().parent.parent
mode = sys.argv[1]
if mode == "tauri":
    command = [str(root / ".cache/tauri-target/release/erid-tauri-ref")]
elif mode == "native":
    command = [str(root / "target/erid-slice")]
else:
    jars = glob.glob(str(root / ".cache/m2/io/avaje/webview/**/*.jar"), recursive=True)
    jars += glob.glob(str(root / ".cache/m2/org/jspecify/**/*.jar"), recursive=True)
    jars += glob.glob(str(root / "target/erid-slice-*.jar"))
    command = ["java", "--enable-native-access=ALL-UNNAMED", "-cp", ":".join(jars), "dev.erid.slice.Main"]


def tree(pid):
    pids, pending = [], [pid]
    children = {}
    for stat in glob.glob("/proc/[0-9]*/stat"):
        try:
            data = Path(stat).read_text()
        except OSError:
            continue
        parent = int(data[data.rindex(")") + 2:].split()[1])
        children.setdefault(parent, []).append(int(stat.split("/")[2]))
    while pending:
        current = pending.pop()
        pids.append(current)
        pending += children.get(current, [])
    return pids


def memory(pid):
    values = {}
    for line in Path(f"/proc/{pid}/smaps_rollup").read_text().splitlines()[1:]:
        key, value = line.split(":")
        values[key] = int(value.split()[0]) / 1024
    return values["Rss"], values["Pss"]


def startup():
    started = time.monotonic()
    process = subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                               env={**os.environ, "ERID_SELF_TEST": "1"})
    ready, output = None, []
    for line in process.stdout:
        if ready is None and line.strip() == "READY":
            ready = (time.monotonic() - started) * 1000
        output.append(line.rstrip())
    code = process.wait(timeout=60)
    passed = sum(line.startswith("OK ") for line in output) == 6 and not any("FALLO" in line for line in output)
    assert code == 0 and passed and ready is not None, f"autoprueba fallida (exit {code}):\n" + "\n".join(output[:20])
    return ready, code, output


def idle():
    process = subprocess.Popen(command, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        time.sleep(10)
        assert process.poll() is None, "la aplicación terminó sola"
        pids = tree(process.pid)
        rows = []
        for pid in pids:
            name = Path(f"/proc/{pid}/comm").read_text().strip()
            try:
                rss, pss = memory(pid)
            except OSError as error:
                rows.append({"name": name, "error": error.strerror})
                continue
            rows.append({"name": name, "rss_mib": round(rss, 1), "pss_mib": round(pss, 1)})
        listening = subprocess.run(["ss", "-H", "-lntup"], capture_output=True, text=True, check=True).stdout
        ports = sum(listening.count(f"pid={pid},") for pid in pids)
        return {"processes": rows, "listening_ports": ports,
                "rss_mib": round(sum(r.get("rss_mib", 0) for r in rows), 1),
                "pss_mib": round(sum(r.get("pss_mib", 0) for r in rows), 1)}
    finally:
        process.terminate()
        process.wait(timeout=20)
        time.sleep(1)


starts = [startup() for _ in range(7)]
idles = [idle() for _ in range(5)]


def spread(values):
    return {"median": round(statistics.median(values), 1), "min": round(min(values), 1), "max": round(max(values), 1)}


def role(name):
    """Mediana de PSS de un proceso del árbol; "main" es el primero (el lanzado)."""
    per_run = []
    for run in idles:
        rows = run["processes"]
        chosen = rows[:1] if name == "main" else [r for r in rows[1:] if r["name"].startswith(name)]
        per_run.append(sum(r.get("pss_mib", 0) for r in chosen))
    return spread(per_run)


report = {
    "mode": mode,
    "utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
    "kernel": os.uname().release,
    "self_test_exit_codes": [code for _, code, _ in starts],
    "self_test_output": starts[0][2],
    "ready_ms": spread([ready for ready, _, _ in starts]),
    "rss_mib": spread([i["rss_mib"] for i in idles]),
    "pss_mib": spread([i["pss_mib"] for i in idles]),
    "pss_by_process_mib": {name: role(name) for name in ("main", "WebKitWebProces", "WebKitNetworkPr", "bwrap", "xdg-dbus-proxy")},
    "unreadable_processes": sum("error" in r for i in idles for r in i["processes"]),
    "listening_ports": [i["listening_ports"] for i in idles],
    "idle_runs": idles,
}
(root / "results" / f"{mode}.json").write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n")
print(json.dumps({k: v for k, v in report.items() if k != "idle_runs"}, ensure_ascii=False))
for row in idles[0]["processes"]:
    print("  ", row)
