"""Compara webview-demo con el vertical slice, ambos en Native Image y alternando ejecuciones.

Uso, desde la raíz: ./vertical-slice/env.sh python3 -I framework/measure.py
Mismo criterio que vertical-slice/scripts/measure.py: arranque hasta que React avisa de su primer
fotograma; suma de PSS y RSS del árbol de procesos 10 s después de lanzar.
"""

import glob
import json
import os
import statistics
import subprocess
import time
from pathlib import Path

root = Path(__file__).resolve().parent.parent
APPS = {
    "vertical-slice": root / "vertical-slice/target/erid-slice",
    "webview-demo": root / "framework/webview-demo/target/erid-demo",
}
env = {k: v for k, v in os.environ.items() if k != "ERID_SELF_TEST"}


def tree(pid):
    children = {}
    for stat in glob.glob("/proc/[0-9]*/stat"):
        try:
            data = Path(stat).read_text()
        except OSError:
            continue
        parent = int(data[data.rindex(")") + 2:].split()[1])
        children.setdefault(parent, []).append(int(stat.split("/")[2]))
    pids, pending = [], [pid]
    while pending:
        current = pending.pop()
        pids.append(current)
        pending += children.get(current, [])
    return pids


def stop(process):
    process.terminate()
    process.wait(timeout=20)
    time.sleep(1)


def startup(binary):
    started = time.monotonic()
    process = subprocess.Popen([binary], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, env=env)
    try:
        for line in process.stdout:
            if line.strip() == "READY":
                elapsed = (time.monotonic() - started) * 1000
                time.sleep(1)  # cerrar en pleno arranque puede tumbar al slice, que no lo gestiona
                return elapsed
        raise AssertionError("terminó sin READY")
    finally:
        stop(process)


def idle(binary):
    process = subprocess.Popen([binary], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, env=env)
    try:
        time.sleep(10)
        assert process.poll() is None, "la aplicación terminó sola"
        pids = tree(process.pid)
        memory = {"pss": 0.0, "rss": 0.0, "main_pss": 0.0}
        for pid in pids:
            values = dict(line.split(":") for line in Path(f"/proc/{pid}/smaps_rollup").read_text().splitlines()[1:])
            pss, rss = (int(values[key].split()[0]) / 1024 for key in ("Pss", "Rss"))
            memory["pss"] += pss
            memory["rss"] += rss
            if pid == process.pid:
                memory["main_pss"] = pss
        listening = subprocess.run(["ss", "-H", "-lntup"], capture_output=True, text=True, check=True).stdout
        memory["ports"] = sum(listening.count(f"pid={pid},") for pid in pids)
        return memory
    finally:
        stop(process)


def spread(values):
    return {"median": round(statistics.median(values), 1), "min": round(min(values), 1), "max": round(max(values), 1)}


starts = {name: [] for name in APPS}
idles = {name: [] for name in APPS}
for _ in range(7):
    for name, binary in APPS.items():
        starts[name].append(startup(binary))
for _ in range(5):
    for name, binary in APPS.items():
        idles[name].append(idle(binary))

report = {
    "utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
    "apps": {
        name: {
            "ready_ms": spread(starts[name]),
            "pss_mib": spread([i["pss"] for i in idles[name]]),
            "main_pss_mib": spread([i["main_pss"] for i in idles[name]]),
            "rss_mib": spread([i["rss"] for i in idles[name]]),
            "listening_ports": [i["ports"] for i in idles[name]],
            "binary_bytes": binary.stat().st_size,
        }
        for name, binary in APPS.items()
    },
}
(root / "framework/results.json").write_text(json.dumps(report, indent=2) + "\n")
print(json.dumps(report["apps"], indent=1))
