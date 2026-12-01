#!/usr/bin/env python3
"""Regenerates project/support-matrix.json.

The matrix is the single source of truth for which Minecraft versions the mod
is built for. settings.gradle, the build, the bootstrap's runtime adapter
lookup, CI and the README table are all derived from it.

For every stable release from FLOOR up to the newest one Fabric knows about,
this looks up the Java level Mojang ships it with, and the newest Fabric API
and Mod Menu builds that Modrinth lists for that exact version. (Fabric API's
own "+1.18" style suffix is not reliable: 1.17.1 and 1.18.1 use the builds
tagged for 1.17 and 1.18.)

Usage: python project/scripts/update-matrix.py
"""
import json
import re
import sys
import urllib.request
from pathlib import Path

FLOOR = "1.17.1"
UA = {"User-Agent": "support-matrix-updater"}
OUT = Path(__file__).resolve().parents[1] / "support-matrix.json"


def get(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=60) as r:
        return r.read().decode("utf-8")


def newest(project, version):
    """Newest build of a Modrinth project for one game version, releases first."""
    found = json.loads(get(
        f"https://api.modrinth.com/v2/project/{project}/version"
        f"?game_versions=%5B%22{version}%22%5D&loaders=%5B%22fabric%22%5D"))
    releases = [v for v in found if v["version_type"] == "release"]
    pick = (releases or found or [None])[0]
    return pick["version_number"] if pick else None


def key(version):
    return tuple(int(p) for p in version.split("."))


def main():
    stable = [v["version"] for v in json.loads(get("https://meta.fabricmc.net/v2/versions/game")) if v["stable"]]
    stable = [v for v in stable if re.fullmatch(r"\d+(\.\d+)+", v) and key(v) >= key(FLOOR)]
    stable.sort(key=key)

    manifest = {v["id"]: v["url"] for v in json.loads(
        get("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"))["versions"]}

    previous = {}
    if OUT.exists():
        previous = {e["minecraft"]: e for e in json.loads(OUT.read_text())["versions"]}

    entries = []
    for version in stable:
        java = json.loads(get(manifest[version]))["javaVersion"]["majorVersion"]
        api = newest("fabric-api", version)
        if not api:
            print(f"!! no Fabric API build for {version}, skipping", file=sys.stderr)
            continue
        entry = {
            "minecraft": version,
            "java": java,
            # 26.1 was the first release shipped without obfuscation.
            "obfuscated": key(version) < (26,),
            "fabricApi": api,
            "modMenu": newest("modmenu", version),
        }
        # Hand-maintained keys survive a regeneration.
        for extra in ("notes",):
            if extra in previous.get(version, {}):
                entry[extra] = previous[version][extra]
        entries.append(entry)
        print(f"{version:8} java {java:<3} fabric-api {entry['fabricApi']:22} modmenu {entry['modMenu']}")

    OUT.write_text(json.dumps({"floor": FLOOR, "versions": entries}, indent="\t") + "\n")
    print(f"wrote {len(entries)} versions to {OUT}")


if __name__ == "__main__":
    main()
