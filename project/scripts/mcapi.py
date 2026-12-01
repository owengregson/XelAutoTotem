#!/usr/bin/env python3
"""Reads Minecraft's real API out of the jars Loom has cached, for every version in the support matrix.

Never claim from memory that a method exists on some version: look.

  python project/scripts/mcapi.py show 1.20.1 net.minecraft.client.gui.screens.Screen
      javap -p of one class on one version

  python project/scripts/mcapi.py grep 'net.minecraft.world.entity.player.Inventory' 'selected|getSelected'
      the matching member lines of a class on every version, grouped by the
      versions that share the same answer. This is how seam boundaries are found.

  python project/scripts/mcapi.py find 26.3 'ContainerInput'
      class names in one version's jar that contain the text

Needs the versions to have been set up once (any Gradle run that configures them).
"""
import glob
import json
import os
import re
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LOOM = Path.home() / ".gradle" / "caches" / "fabric-loom" / "minecraftMaven" / "net" / "minecraft"
CACHE = ROOT / "build" / "mcapi"


def versions():
    return [e["minecraft"] for e in json.loads((ROOT / "project" / "support-matrix.json").read_text())["versions"]]


def jar(version):
    """The Mojang-named jar Loom compiles against for a version."""
    patterns = [
        str(LOOM / "minecraft-merged-deobf" / version / "*.jar"),
        str(LOOM / "minecraft-merged" / f"{version}-loom.mappings.*" / "*.jar"),
    ]
    for pattern in patterns:
        hits = [h for h in glob.glob(pattern) if not h.endswith("-sources.jar")]
        if hits:
            return hits[0]
    return None


def javap(version, cls):
    out = CACHE / version / (cls + ".txt")
    if out.exists():
        return out.read_text(encoding="utf-8")
    path = jar(version)
    if path is None:
        return None
    java_home = os.environ.get("JAVA_HOME")
    exe = str(Path(java_home) / "bin" / "javap") if java_home else "javap"
    result = subprocess.run([exe, "-p", "-cp", path, cls], capture_output=True, text=True)
    text = result.stdout if result.returncode == 0 else "<absent>\n"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(text, encoding="utf-8")
    return text


def cmd_show(version, cls):
    print(javap(version, cls) or f"no jar cached for {version}")


def cmd_grep(cls, pattern):
    rx = re.compile(pattern)
    groups = []  # (answer, [versions])
    for version in versions():
        text = javap(version, cls)
        if text is None:
            answer = "<no jar>"
        elif text.startswith("<absent>"):
            answer = "<class absent>"
        else:
            lines = [re.sub(r"\s+", " ", line.strip()) for line in text.splitlines() if rx.search(line)]
            answer = "\n".join(lines) if lines else "<no match>"
        if groups and groups[-1][0] == answer:
            groups[-1][1].append(version)
        else:
            groups.append((answer, [version]))
    print(f"== {cls}  /{pattern}/")
    for answer, vs in groups:
        span = vs[0] if len(vs) == 1 else f"{vs[0]} .. {vs[-1]}"
        print(f"-- {span}")
        for line in answer.splitlines():
            print(f"     {line}")


def cmd_find(version, text):
    path = jar(version)
    if path is None:
        print(f"no jar cached for {version}")
        return
    with zipfile.ZipFile(path) as z:
        for name in sorted(z.namelist()):
            if name.endswith(".class") and "$" not in name and text.lower() in name.lower():
                print(name[:-6].replace("/", "."))


def main(argv):
    if len(argv) >= 3 and argv[0] == "show":
        cmd_show(argv[1], argv[2])
    elif len(argv) >= 3 and argv[0] == "grep":
        cmd_grep(argv[1], argv[2])
    elif len(argv) >= 3 and argv[0] == "find":
        cmd_find(argv[1], argv[2])
    elif len(argv) == 1 and argv[0] == "jars":
        for version in versions():
            print(f"{version:9} {jar(version)}")
    else:
        print(__doc__)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
