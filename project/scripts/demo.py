#!/usr/bin/env python3
"""Records the animation in the README: the mod keeping a player alive through eight end crystals.

Launches the production game with the self-test jar, as matrix.py does, but
asks the self-test to play one staged scene in place of its scenarios and to
save a screenshot about thirty times a second (modules/tester, class Demo).
The frames are then assembled into a GIF by DemoGif.java, which needs nothing
but the JDK.

Usage:
  python project/scripts/demo.py                  record on the newest version, write project/docs/demo.gif
  python project/scripts/demo.py 1.21.11          record on another version (1.19.4 or later)
  python project/scripts/demo.py --encode-only    assemble the frames of the last run again
  python project/scripts/demo.py --from 10 --to 180   keep only these frames (numbers as in xat-demo.txt)
  python project/scripts/demo.py --visible        in a window on your own desktop; keep it focused

Like the matrix, this runs in the background on Windows: no window appears
and the real pointer is left alone. That is also why the pointer in the
animation is drawn in afterwards, at the positions the game was given.

The world is new every time, with a random seed, so the scenery differs from
run to run. Look at the result before keeping it.
"""
import argparse
import os
import subprocess
import sys
import time
import uuid
from pathlib import Path

import matrix

ROOT = matrix.ROOT
SIZE = (640, 480)


def record(version: str, visible: bool, timeout: int) -> Path:
    run_dir = ROOT / "versions" / version / "run-selftest"
    # A window of the size the animation will have. The smallest at which the
    # game still uses the GUI scale people play with.
    matrix.OPTIONS.update({"overrideWidth": str(SIZE[0]), "overrideHeight": str(SIZE[1])})
    matrix.prepare(run_dir)
    shots = run_dir / "screenshots"
    if shots.is_dir():
        for stale in shots.glob("xat-demo-*.png"):
            stale.unlink()
    index = run_dir / "xat-demo.txt"
    if index.exists():
        index.unlink()

    nonce = uuid.uuid4().hex
    args = [matrix.GRADLEW, f":mc-{version}:prodClient", f"-Pxat.versions={version}", f"-Pxat.selftest={nonce}",
            "-Pxat.selftest.cursor=1", "-Pxat.jvmArgs=-Dxelautototem.selftest.demo=true", "-q"]
    desktop = None
    if not visible and os.name == "nt":
        import background
        desktop = background.Desktop().__enter__()
        args += ["-Pxat.selftest.background=1", "--no-daemon"]

    out_dir = ROOT / "build" / "demo"
    out_dir.mkdir(parents=True, exist_ok=True)
    started = time.time()
    with open(out_dir / f"{version}.gradle.log", "wb") as out:
        proc = desktop.start(args, ROOT, out) if desktop else subprocess.Popen(args, cwd=ROOT, stdout=out,
                                                                                stderr=subprocess.STDOUT)
        try:
            proc.wait(timeout=timeout)
        except subprocess.TimeoutExpired:
            matrix.kill_game(run_dir)
            try:
                proc.wait(timeout=30)
            except subprocess.TimeoutExpired:
                proc.kill()
            sys.exit(f"the game did not finish within {timeout}s; see {out_dir / (version + '.gradle.log')}")
        finally:
            if desktop:
                proc.close()
                desktop.__exit__(None, None, None)

    result = run_dir / "xat-selftest.txt"
    details = {}
    if result.exists():
        for line in result.read_text(encoding="utf-8").splitlines():
            if "=" in line:
                key, value = line.split("=", 1)
                details[key] = value
    if details.get("nonce") != nonce:
        sys.exit(f"no result from this launch; see {out_dir / (version + '.gradle.log')}")
    print(f"[{version}] demo: {details.get('demo', 'missing')} ({round(time.time() - started)}s)", flush=True)
    if not details.get("demo", "").startswith("PASS"):
        sys.exit(1)
    return run_dir


def encode(run_dir: Path, output: Path, first, last):
    java_home = os.environ.get("JAVA_HOME")
    java = str(Path(java_home) / "bin" / "java") if java_home else "java"
    args = [java, "-Xmx2g", str(ROOT / "project" / "scripts" / "DemoGif.java"), str(run_dir), str(output)]
    if first is not None:
        args += ["--from", str(first)]
    if last is not None:
        args += ["--to", str(last)]
    subprocess.run(args, check=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("version", nargs="?", help="Minecraft version; default is the newest in the support matrix")
    parser.add_argument("--visible", action="store_true", help="run the game on your own desktop, in a window")
    parser.add_argument("--encode-only", action="store_true", help="skip the game and use the frames already there")
    parser.add_argument("--from", dest="first", type=int, help="first frame to keep")
    parser.add_argument("--to", dest="last", type=int, help="last frame to keep")
    parser.add_argument("--output", type=Path, default=ROOT / "project" / "docs" / "demo.gif")
    parser.add_argument("--timeout", type=int, default=330, help="seconds allowed for the game")
    opts = parser.parse_args()

    known = [e["minecraft"] for e in matrix.MATRIX]
    version = opts.version or known[-1]
    if version not in known:
        sys.exit(f"not in the support matrix: {version}")

    if opts.encode_only:
        run_dir = ROOT / "versions" / version / "run-selftest"
    else:
        run_dir = record(version, opts.visible, opts.timeout)
    encode(run_dir, opts.output, opts.first, opts.last)


if __name__ == "__main__":
    main()
