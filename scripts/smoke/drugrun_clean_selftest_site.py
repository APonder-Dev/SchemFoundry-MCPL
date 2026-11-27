#!/usr/bin/env python3
"""Removes the self-test site region files from the DrugRun world (they did not exist before the self-test).

Moves (never deletes) world/dimensions/minecraft/overworld/{region,entities,poi}/r.<x>.<z>.mca for the given
regions into run/drugrun-backup/selftest-site-<ts>/, so the chunks regenerate naturally. Honours the shared
DrugRun/.test-lock and refuses to run while the server is up.

Usage: drugrun_clean_selftest_site.py [server-dir] [regions...]   (default regions: 3.3 3.4 4.3 4.4)
"""
import os
import shutil
import sys
import time

sys.path.insert(0, os.path.dirname(__file__))
import drugrun_bot as d  # noqa: E402  (reuses the lock / running-server checks)

SERVER = sys.argv[1] if len(sys.argv) > 1 else d.SERVER
REGIONS = sys.argv[2:] or ["3.3", "3.4", "4.3", "4.4"]
d.SERVER = SERVER


def main():
    lock = os.path.join(SERVER, d.LOCK_NAME)
    if os.path.exists(lock):
        sys.exit("ABORT: " + lock + " exists: " + open(lock, encoding="utf-8").read())
    d.require_stopped("before cleanup")
    with open(lock, "x", encoding="utf-8") as f:
        f.write("SchemFoundry drugrun_clean_selftest_site.py since " + time.strftime("%Y-%m-%d %H:%M:%S"))
    try:
        dest = os.path.join(d.ROOT, "run", "drugrun-backup", "selftest-site-" + time.strftime("%Y%m%d-%H%M%S"))
        base = os.path.join(SERVER, "world", "dimensions", "minecraft", "overworld")
        moved = 0
        for kind in ["region", "entities", "poi"]:
            for r in REGIONS:
                src = os.path.join(base, kind, "r." + r + ".mca")
                if os.path.exists(src):
                    os.makedirs(os.path.join(dest, kind), exist_ok=True)
                    shutil.move(src, os.path.join(dest, kind, "r." + r + ".mca"))
                    moved += 1
                    print("moved", os.path.join(kind, "r." + r + ".mca"))
        print(f"{moved} files moved to {dest}")
    finally:
        os.remove(lock)


if __name__ == "__main__":
    main()
