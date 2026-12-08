#!/usr/bin/env python3
"""Runs the in-game self-test on real Minecraft clients, one version after another.

For every selected version this launches the production game (plain Fabric
Loader, intermediary names, the universal jar in the mods folder) with the
self-test switched on, waits for it to finish, and reads back what it wrote.

A version passes only if all of these hold:
  * the game exited by itself within the time limit,
  * xat-selftest.txt exists and carries the nonce generated for THIS launch
    (a file left over from an earlier run can never pass),
  * it says result=PASS,
  * the game log has no error lines from the mod.

If the JVM dies with a native access violation before the self-test has
written anything, the launch is repeated, up to eight attempts, and the report
says how many it took. Some game versions do this on some machines with no
mods installed at all (see project/docs/verification.md for the measurements
on 26.3); a retry keeps that from being blamed on, or hidden by, the mod.
Nothing else is ever retried.

Usage:
  python project/scripts/matrix.py                       the newest release of each major line
                                                          (1.17, 1.18, 1.19, 1.20, 1.21, 26)
  python project/scripts/matrix.py --all                 every version in the support matrix
  python project/scripts/matrix.py 1.20.1 26.3           just these
  python project/scripts/matrix.py --cursor 1.21.11      also run the scenarios that drive the cursor
  python project/scripts/matrix.py --boot-only           title screen and settings screen only
  python project/scripts/matrix.py --visible --cursor    in a window on your own desktop, moving
                                                          the real pointer; keep the window focused

On Windows the game runs in the background by default: on a hidden desktop, so
no window appears and nothing takes focus, and with the mod's "Move the real
pointer" setting off, so your pointer is not touched. The cursor scenarios
still run, because the mod always tells the game where the cursor is. What a
background run cannot check is the operating-system call that moves the
visible pointer; --visible is for that. See background.py.

The report is printed and written to build/matrix/report.md.
"""
import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import time
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MATRIX = json.loads((ROOT / "project" / "support-matrix.json").read_text())["versions"]
GRADLEW = str(ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew"))

# Written into each instance before launch so nothing waits for a click:
# no accessibility onboarding, no tutorial, no pause when the window loses focus.
OPTIONS = {
    "pauseOnLostFocus": "false",
    "onboardAccessibility": "false",
    "tutorialStep": "none",
    "skipMultiplayerWarning": "true",
    "joinedFirstServer": "true",
    "narrator": "0",
    "fullscreen": "false",
    "guiScale": "2",
    # demo.py sets a window size in the same instance; a test run takes it back.
    "overrideWidth": "0",
    "overrideHeight": "0",
    "soundCategory_master": "0.0",
}

ERROR_LINE = re.compile(r"\[XelAutoTotem\].*(error in|could not|failed|disabled)|Mixin apply .*xelautototem.*failed|"
                        r"xelautototem.*(InvalidMixinException|InjectionError)", re.I)


def prepare(run_dir: Path):
    run_dir.mkdir(parents=True, exist_ok=True)
    for stale in ("saves", "xat-selftest.txt", "crash-reports"):
        target = run_dir / stale
        if target.is_dir():
            shutil.rmtree(target, ignore_errors=True)
        elif target.exists():
            target.unlink()
    config = run_dir / "config" / "xelautototem.json"
    if config.exists():
        config.unlink()
    options = run_dir / "options.txt"
    lines = {}
    if options.exists():
        for line in options.read_text(encoding="utf-8", errors="replace").splitlines():
            if ":" in line:
                key, value = line.split(":", 1)
                lines[key] = value
    lines.update(OPTIONS)
    options.write_text("\n".join(f"{k}:{v}" for k, v in lines.items()) + "\n", encoding="utf-8")


def kill_game(run_dir: Path):
    """Stops a game that did not quit by itself. Matches on the instance directory."""
    if os.name == "nt":
        needle = str(run_dir).replace("\\", "\\\\").replace("'", "''")
        script = ("Get-CimInstance Win32_Process -Filter \"Name='java.exe'\" | "
                  f"Where-Object {{ $_.CommandLine -like '*{run_dir.name}*' -and $_.CommandLine -like '*{run_dir.parent.name}*' }} | "
                  "ForEach-Object { Stop-Process -Id $_.ProcessId -Force }")
        subprocess.run(["powershell", "-NoProfile", "-Command", script], capture_output=True)
    else:
        subprocess.run(["pkill", "-f", str(run_dir)], capture_output=True)


NATIVE_CRASH = re.compile(r"NTSTATUS 0xC0000005|SIGSEGV|EXCEPTION_ACCESS_VIOLATION")
MAX_ATTEMPTS = 8


def run_version(version: str, cursor: bool, boot_only: bool, timeout: int, desktop):
    for attempt in range(1, MAX_ATTEMPTS + 1):
        result = launch(version, cursor, boot_only, timeout, desktop)
        result["attempts"] = attempt
        if not result.pop("native_crash"):
            return result
        print(f"[{version}] the game crashed natively before the test could run (attempt {attempt})", flush=True)
    result["problems"].insert(0, f"the game crashed natively on all {MAX_ATTEMPTS} launches")
    return result


def launch(version: str, cursor: bool, boot_only: bool, timeout: int, desktop):
    # Not the instance a person plays in (run-prod): this one is wiped before every launch.
    run_dir = ROOT / "versions" / version / "run-selftest"
    prepare(run_dir)
    nonce = uuid.uuid4().hex
    args = [GRADLEW, f":mc-{version}:prodClient", f"-Pxat.versions={version}", f"-Pxat.selftest={nonce}", "-q"]
    if cursor:
        args.append("-Pxat.selftest.cursor=1")
    if boot_only:
        args.append("-Pxat.selftest.bootOnly=1")
    if desktop is not None:
        # The game must descend from this process to end up on the hidden
        # desktop, so the build may not be handed to a daemon running elsewhere.
        args += ["-Pxat.selftest.background=1", "--no-daemon"]

    started = time.time()
    out_dir = ROOT / "build" / "matrix"
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / f"{version}.gradle.log", "wb") as out:
        if desktop is not None:
            proc = desktop.start(args, ROOT, out)
        else:
            proc = subprocess.Popen(args, cwd=ROOT, stdout=out, stderr=subprocess.STDOUT)
        try:
            proc.wait(timeout=timeout)
            timed_out = False
        except subprocess.TimeoutExpired:
            timed_out = True
            kill_game(run_dir)
            try:
                proc.wait(timeout=30)
            except subprocess.TimeoutExpired:
                proc.kill()
        if desktop is not None:
            proc.close()
    seconds = round(time.time() - started)

    problems = []
    details = {}
    if timed_out:
        problems.append(f"did not finish within {timeout}s")
    result_file = run_dir / "xat-selftest.txt"
    gradle_log = (out_dir / f"{version}.gradle.log").read_text(encoding="utf-8", errors="replace")
    native_crash = not result_file.exists() and not timed_out and bool(NATIVE_CRASH.search(gradle_log))
    if not result_file.exists():
        problems.append("no result file was written")
    else:
        for line in result_file.read_text(encoding="utf-8").splitlines():
            if "=" in line:
                key, value = line.split("=", 1)
                details[key] = value
        if details.get("nonce") != nonce:
            problems.append("result file carries a different nonce (stale result)")
        elif details.get("result") != "PASS":
            for key, value in details.items():
                if value.startswith("FAIL"):
                    problems.append(f"{key}: {value[5:]}")
            if not problems:
                problems.append("result=" + details.get("result", "missing"))
    log = run_dir / "logs" / "latest.log"
    if log.exists():
        shutil.copyfile(log, out_dir / f"{version}.game.log")
        for line in log.read_text(encoding="utf-8", errors="replace").splitlines():
            if ERROR_LINE.search(line):
                problems.append("log: " + line.strip()[:200])
                break
    return {"version": version, "ok": not problems, "seconds": seconds, "problems": problems, "details": details,
            "native_crash": native_crash}


def majors(versions):
    """The newest release of each major line. 1.x lines are 1.17, 1.18, ...; the yearly scheme is one line per year."""
    newest = {}
    for version in versions:
        parts = version.split(".")
        line = (parts[0], parts[1]) if parts[0] == "1" else (parts[0],)
        newest[line] = version  # the matrix is sorted, so the last one seen wins
    return list(newest.values())


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("versions", nargs="*", help="Minecraft versions; default is one per major line")
    parser.add_argument("--all", action="store_true", help="every version in the support matrix")
    parser.add_argument("--cursor", action="store_true", help="include the scenarios that drive the cursor")
    parser.add_argument("--boot-only", action="store_true", help="stop after the settings-screen check")
    parser.add_argument("--visible", action="store_true",
                        help="run the game on your own desktop, in a window, moving the real pointer")
    parser.add_argument("--timeout", type=int, default=330, help="seconds allowed per version")
    opts = parser.parse_args()

    known = [e["minecraft"] for e in MATRIX]
    versions = opts.versions or (known if opts.all else majors(known))
    unknown = [v for v in versions if v not in known]
    if unknown:
        sys.exit(f"not in the support matrix: {', '.join(unknown)}")

    # Background is the default wherever it is possible: nothing appears on
    # screen and the pointer is left alone.
    desktop = None
    if not opts.visible:
        if os.name == "nt":
            import background
            desktop = background.Desktop().__enter__()
            print("running in the background: hidden desktop, real pointer untouched", flush=True)
        else:
            print("background runs need Windows; running visibly (use xvfb-run on Linux)", flush=True)

    results = []
    for version in versions:
        print(f"[{version}] launching...", flush=True)
        result = run_version(version, opts.cursor, opts.boot_only, opts.timeout, desktop)
        results.append(result)
        verdict = "PASS" if result["ok"] else "FAIL"
        retried = f" (launch attempt {result['attempts']})" if result["attempts"] > 1 else ""
        print(f"[{version}] {verdict} in {result['seconds']}s{retried}", flush=True)
        for problem in result["problems"]:
            print(f"    {problem}", flush=True)
        for key, value in result["details"].items():
            if key.startswith("scenario.") or key in ("settings-screen", "settings-click", "modmenu", "world", "hud",
                                                      "neighbours", "mixins"):
                print(f"    {key}: {value}", flush=True)

    if desktop is not None:
        desktop.__exit__(None, None, None)

    passed = sum(1 for r in results if r["ok"])
    lines = [f"# Self-test matrix: {passed}/{len(results)} passed", "",
             f"Cursor scenarios: {'yes' if opts.cursor else 'no'}. Boot only: {'yes' if opts.boot_only else 'no'}. "
             f"Background: {'yes' if desktop is not None else 'no'}.", "",
             "| Minecraft | Result | Time | Notes |", "| --- | --- | --- | --- |"]
    for r in results:
        if r["ok"]:
            ran = sum(1 for k, v in r["details"].items() if k.startswith("scenario.") and v.startswith("PASS"))
            notes = f"{ran} scenarios" if ran else "boot"
            if r["attempts"] > 1:
                notes += f"; game crashed natively on launch {r['attempts'] - 1}x before this run"
        else:
            notes = "; ".join(r["problems"])[:300].replace("|", "/")
        lines.append(f"| {r['version']} | {'PASS' if r['ok'] else 'FAIL'} | {r['seconds']}s | {notes} |")
    report = ROOT / "build" / "matrix" / "report.md"
    report.write_text("\n".join(lines) + "\n", encoding="utf-8")
    (ROOT / "build" / "matrix" / "report.json").write_text(json.dumps(results, indent="\t"), encoding="utf-8")
    print(f"\n{passed}/{len(results)} passed. Report: {report}")
    sys.exit(0 if passed == len(results) else 1)


if __name__ == "__main__":
    main()
