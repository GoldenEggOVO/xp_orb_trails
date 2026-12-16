"""Run local checks in one or more XP Orb Trails checkouts with Python 3.10+."""

import argparse
import json
import os
from pathlib import Path
import subprocess
import sys
import time
import xml.etree.ElementTree as ET


LOADERS = ("fabric", "forge", "neoforge")
SCENARIOS = ("client", "restart", "advanced", "all", "gallery", "bench")


def verify(root, options):
    props = dict(line.split("=", 1) for line in (root / "gradle.properties").read_text().splitlines()
                 if "=" in line and not line.startswith("#"))
    mc = props["minecraft_version"]
    out = root / "build/verification"
    out.mkdir(exist_ok=True, parents=True)
    rows = []

    def record(loader, scenario, status, detail):
        rows.append(dict(minecraft=mc, loader=loader, scenario=scenario, status=status, detail=detail))
        print(mc, loader, scenario, status, detail, flush=True)
        (out / "results.json").write_text(json.dumps(rows, indent=2) + "\n", encoding="utf-8")

    def run(name, *tasks):
        path = out / (name + ".log")
        wrapper = root / ("gradlew.bat" if os.name == "nt" else "gradlew")
        cmd = [str(wrapper), "--console=plain", "--max-workers=3", *tasks]
        if options.offline:
            cmd.append("--offline")
        with path.open("wb") as log:
            result = subprocess.run(cmd, stdout=log, stderr=subprocess.STDOUT, cwd=root)
        return result.returncode, path.read_text(encoding="utf-8", errors="replace")

    checks = [f":{loader}:verifyReleaseJar" for loader in LOADERS]
    start = time.time_ns()
    rc, log = run("build", "--continue", ":common:test", "--rerun", *checks)
    suites = [ET.parse(path).getroot() for path in (root / "common/build/test-results/test").glob("TEST-*.xml")
              if path.stat().st_mtime_ns >= start]
    total, failures, errors, skipped = [sum(int(s.get(field, 0)) for s in suites)
                                        for field in ("tests", "failures", "errors", "skipped")]
    passed = total - failures - errors - skipped
    record("common", "junit", "PASS" if total and passed == total else "FAIL",
           f"{passed}/{total} passed, {skipped} skipped")
    record("common", "build", "FAIL" if rc else "PASS", str(out / "build.log"))
    for loader, task in zip(LOADERS, checks):
        jar = root / loader / "build/libs" / f"xp_orb_trails-{loader}-{props['version']}+{mc}.jar"
        checked = any(line.strip() == "> Task " + task for line in log.splitlines())
        record(loader, "jar", "PASS" if checked and jar.is_file() else "FAIL", str(jar))

    def fabric(scenario, *args):
        code, output = run("fabric-" + scenario, "-Ploaders=fabric", "-PclientTests", *args,
                           ":fabric:runClientGameTest")
        observed = any(line.rstrip().endswith("XOT-PASS " + scenario) for line in output.splitlines())
        record("fabric", scenario, "PASS" if not code and observed else "FAIL",
               str(out / f"fabric-{scenario}.log"))

    keep = ("-x", ":fabric:deleteGameTestRunDir")
    if options.clients and not rc:
        fabric("client")
        if rows[-1]["status"] == "PASS":
            fabric("restart", "-PprobeRestart", *keep)
        else:
            record("fabric", "restart", "SKIP", "initial client check failed")
        for scenario in SCENARIOS[2:]:
            fabric(scenario, "-PeffectCollectionProbe=" + scenario)
    else:
        for scenario in SCENARIOS:
            record("fabric", scenario, "SKIP", "build failed" if rc else "--clients not requested")

    for loader, task in (("forge", ":forge:runClientTestClient"), ("neoforge", ":neoforge:runClientProbe")):
        directory = root / loader / "build/run/clientProbe"
        ready = (directory / "saves/Probe World/level.dat").is_file()
        ready &= (directory / "config/xp_orb_trails.json").is_file()
        reason = ("build failed" if rc else "--clients not requested" if not options.clients else
                  "missing disposable Probe World or seeded config" if not ready else "")
        for scenario, receipt in (("client", "probe-result.json"), ("restart", "probe-restart.json")):
            if reason:
                record(loader, scenario, "SKIP", reason)
                continue
            since = time.time_ns()
            flags = ["-PprobeRestart"] if scenario == "restart" else []
            code, _ = run(f"{loader}-{scenario}", f"-Ploaders={loader}", "-PclientTests", *flags, task)
            result = directory / receipt
            data = {}
            if result.exists() and result.stat().st_mtime_ns >= since:
                try:
                    data = json.loads(result.read_text(encoding="utf-8"))
                except ValueError:
                    pass
            ok = not code and data.get("success") and data.get("assertions", 0) > 0
            record(loader, scenario, "PASS" if ok else "FAIL", data or "no fresh receipt")
            if not ok:
                reason = "initial client check failed"

    for state in ("true", "false"):
        if not rc and options.shader_mods and options.expect_shaders == state:
            fabric("shaders-" + state, "-I", "gradle/shader-probe.gradle",
                   "-PshaderProbeMods=" + str(options.shader_mods.resolve()), "-PexpectShaders=" + state, *keep)
        else:
            record("fabric", "shaders-" + state, "SKIP", "build failed" if rc else "shader state not requested")
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("roots", type=Path, nargs="*", default=[Path(__file__).resolve().parents[1]])
    parser.add_argument("--offline", action="store_true")
    parser.add_argument("--clients", action="store_true", help="launch graphical probes in disposable checkouts")
    parser.add_argument("--shader-mods", type=Path)
    parser.add_argument("--expect-shaders", choices=("true", "false"))
    options = parser.parse_args()
    if bool(options.shader_mods) != bool(options.expect_shaders) or options.shader_mods and options.clients:
        parser.error("run shader probes separately with --shader-mods and --expect-shaders")
    rows = [row for root in options.roots for row in verify(root.resolve(), options)]
    return int(any(row["status"] == "FAIL" or options.clients and row["status"] == "SKIP"
                   and not row["scenario"].startswith("shaders-") for row in rows))


if __name__ == "__main__":
    sys.exit(main())
