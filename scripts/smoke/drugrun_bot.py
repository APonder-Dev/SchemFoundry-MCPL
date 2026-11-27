#!/usr/bin/env python3
"""In-game FactionsUUID + Vault test on the DrugRun Paper 26.3 server, with a guaranteed, verified restore.

Safety rules (the server folder may be shared with other tools or sessions):
  * Refuses to start, and refuses to restore, while port 25565 is listening or world/session.lock is held.
  * Never deletes server folders. Changed files are copied back from the backup; files the test created are
    MOVED into run/drugrun-backup/<ts>/post-test/ instead of being deleted.
  * After restoring, compares the server against the backup and fails loudly on any unexpected difference.

Test-only changes that are reverted: online-mode=false, FactionsUUID playerStarting=10, the sf_test_paid
blueprint, the world (test platform and builds), bot player data. Kept on purpose: ViaVersion/ViaBackwards jars
from run/via-download and the freshly built SchemFoundry jar.

Usage: drugrun_bot.py [server-dir] [java25]   (mineflayer must be resolvable; see NODE_PATH below)
"""
import filecmp
import os
import shutil
import socket
import subprocess
import sys
import time

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SERVER = sys.argv[1] if len(sys.argv) > 1 else r"C:\Users\Ghost\Desktop\DrugRun"
JAVA = sys.argv[2] if len(sys.argv) > 2 else r"C:\Program Files\Java\jdk-25.0.3\bin\java.exe"
VIA = os.path.join(ROOT, "run", "via-download")
PLUGIN_JAR_DIR = os.path.join(ROOT, "plugin", "build", "libs")
NODE_MODULES = os.environ.get("NODE_PATH") or os.path.abspath(
    os.path.join(ROOT, "..", "DRCrateReloaded", "smoke", "bot", "node_modules"))
ROOT_FILES = ["server.properties", "ops.json", "whitelist.json", "usercache.json", "banned-players.json",
              "banned-ips.json"]
PAID_BLUEPRINT = """
  # Temporary entry for the in-game Vault test (reverted after the test).
  sf_test_paid:
    enabled: true
    schematic: example_bunker.schem
    item:
      material: PAPER
      name: "<gold>Paid Test Bunker"
    placement:
      allowed-modes: [CUSTOM_Y]
      default-mode: CUSTOM_Y
    consumption:
      single-use: true
    cost:
      money: 250
  # Fault-injection blueprints (the server is started with -Dschemfoundry.test.fail-/halt-blueprint).
  sf_test_fail:
    enabled: true
    schematic: example_bunker.schem
    placement:
      allowed-modes: [CUSTOM_Y]
      default-mode: CUSTOM_Y
    cost:
      money: 250
  sf_test_crash:
    enabled: true
    schematic: example_bunker.schem
    placement:
      allowed-modes: [CUSTOM_Y]
      default-mode: CUSTOM_Y
    cost:
      money: 250
"""


# Owned by other projects that share the DrugRun server (CrateReloaded session): never restored or quarantined.
KEEP_PREFIXES = (os.path.join("plugins", "CrateReloaded") + os.sep,)
LOCK_NAME = ".test-lock"


def is_kept(rel, keep):
    name = os.path.basename(rel)
    if rel in keep or rel.startswith(KEEP_PREFIXES):
        return True
    return os.path.dirname(rel) == "plugins" and name.endswith("-mc26.jar") and (
        name.startswith("CrateReloaded-") or name.startswith("crate-bukkit-"))


def kept_files():
    """Jars intentionally installed (relative to the server folder)."""
    keep = {os.path.join("plugins", f) for f in os.listdir(VIA) if f.endswith(".jar")}
    keep |= {os.path.join("plugins", f) for f in os.listdir(PLUGIN_JAR_DIR)
             if f.startswith("SchemFoundry-") and f.endswith(".jar")}
    return keep


def server_running():
    s = socket.socket()
    s.settimeout(1)
    try:
        if s.connect_ex(("127.0.0.1", 25565)) == 0:
            return "port 25565 is in use"
    finally:
        s.close()
    lock = os.path.join(SERVER, "world", "session.lock")
    if os.path.exists(lock):
        try:
            import msvcrt
            with open(lock, "r+b") as f:
                msvcrt.locking(f.fileno(), msvcrt.LK_NBLCK, 1)
                msvcrt.locking(f.fileno(), msvcrt.LK_UNLCK, 1)
        except ImportError:
            pass
        except OSError:
            return "world/session.lock is held by another process"
    return None


def require_stopped(stage):
    reason = server_running()
    if reason:
        sys.exit(f"ABORT ({stage}): a server appears to be running ({reason}). Nothing was changed at this stage.")


def walk(base):
    out = set()
    for d, _, files in os.walk(base):
        for f in files:
            out.add(os.path.relpath(os.path.join(d, f), base))
    return out


def backup(dest):
    os.makedirs(dest)
    shutil.copytree(os.path.join(SERVER, "world"), os.path.join(dest, "world"))
    shutil.copytree(os.path.join(SERVER, "plugins"), os.path.join(dest, "plugins"))
    for f in ROOT_FILES:
        if os.path.exists(os.path.join(SERVER, f)):
            shutil.copy2(os.path.join(SERVER, f), os.path.join(dest, f))


def apply_test_settings():
    props = os.path.join(SERVER, "server.properties")
    text = open(props, encoding="utf-8").read().replace("online-mode=true", "online-mode=false")
    open(props, "w", encoding="utf-8").write(text)
    conf = os.path.join(SERVER, "plugins", "FactionsUUID", "config", "main.conf")
    text = open(conf, encoding="utf-8").read().replace("playerStarting=0", "playerStarting=10")
    open(conf, "w", encoding="utf-8").write(text)
    with open(os.path.join(SERVER, "plugins", "SchemFoundry", "blueprints.yml"), "a", encoding="utf-8") as f:
        f.write(PAID_BLUEPRINT)
    for rel in kept_files():
        src = os.path.join(VIA, os.path.basename(rel)) if os.path.exists(os.path.join(VIA, os.path.basename(rel))) \
            else os.path.join(PLUGIN_JAR_DIR, os.path.basename(rel))
        shutil.copy2(src, os.path.join(SERVER, rel))


def restore(snapshot):
    """File-level restore: copy back changed/missing files, quarantine files created since the backup."""
    quarantine = os.path.join(snapshot, "post-test")
    keep = kept_files()
    restored = moved = 0
    for top in ["world", "plugins"]:
        bdir = os.path.join(snapshot, top)
        sdir = os.path.join(SERVER, top)
        before = walk(bdir)
        now = walk(sdir)
        for rel in sorted(now - before):
            full = os.path.join(top, rel)
            if is_kept(full, keep):
                continue
            dst = os.path.join(quarantine, full)
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            shutil.move(os.path.join(sdir, rel), dst)
            moved += 1
        for rel in sorted(before):
            src = os.path.join(bdir, rel)
            dst = os.path.join(sdir, rel)
            if is_kept(os.path.join(top, rel), keep):
                continue
            if not os.path.exists(dst) or not filecmp.cmp(src, dst, shallow=False):
                if os.path.exists(dst):
                    q = os.path.join(quarantine, top, rel)
                    os.makedirs(os.path.dirname(q), exist_ok=True)
                    shutil.copy2(dst, q)
                os.makedirs(os.path.dirname(dst), exist_ok=True)
                shutil.copy2(src, dst)
                restored += 1
    for f in ROOT_FILES:
        src = os.path.join(snapshot, f)
        if os.path.exists(src) and not filecmp.cmp(src, os.path.join(SERVER, f), shallow=False):
            shutil.copy2(src, os.path.join(SERVER, f))
            restored += 1
    for rel in keep:
        name = os.path.basename(rel)
        src = os.path.join(VIA, name) if os.path.exists(os.path.join(VIA, name)) else os.path.join(PLUGIN_JAR_DIR, name)
        shutil.copy2(src, os.path.join(SERVER, rel))
    print(f"Restore: {restored} files copied back, {moved} test-created files moved to {quarantine}")


def verify(snapshot):
    keep = kept_files()
    problems = []
    for top in ["world", "plugins"]:
        b, s = walk(os.path.join(snapshot, top)), walk(os.path.join(SERVER, top))
        for rel in (b ^ s):
            if not is_kept(os.path.join(top, rel), keep):
                problems.append(("only in " + ("backup" if rel in b else "server"), os.path.join(top, rel)))
        for rel in b & s:
            if is_kept(os.path.join(top, rel), keep):
                continue
            if not filecmp.cmp(os.path.join(snapshot, top, rel), os.path.join(SERVER, top, rel), shallow=False):
                problems.append(("differs", os.path.join(top, rel)))
    for f in ROOT_FILES:
        if os.path.exists(os.path.join(snapshot, f)) and not filecmp.cmp(
                os.path.join(snapshot, f), os.path.join(SERVER, f), shallow=False):
            problems.append(("differs", f))
    return problems


def main():
    if not os.path.isfile(os.path.join(SERVER, "server.jar")):
        sys.exit("server.jar not found in " + SERVER)
    lock = os.path.join(SERVER, LOCK_NAME)
    if os.path.exists(lock):
        sys.exit("ABORT: " + lock + " exists (another test is using the server): " + open(lock, encoding="utf-8").read())
    require_stopped("before backup")
    with open(lock, "x", encoding="utf-8") as f:
        f.write("SchemFoundry drugrun_bot.py pid %d since %s" % (os.getpid(), time.strftime("%Y-%m-%d %H:%M:%S")))
    try:
        run_locked()
    finally:
        try:
            if open(lock, encoding="utf-8").read().startswith("SchemFoundry"):
                os.remove(lock)
        except OSError:
            pass


def run_locked():
    snapshot = os.path.join(ROOT, "run", "drugrun-backup", "pre-bot-" + time.strftime("%Y%m%d-%H%M%S"))
    backup(snapshot)
    print("Backup:", snapshot)
    require_stopped("before applying test settings")
    apply_test_settings()
    env = dict(os.environ, NODE_PATH=NODE_MODULES)
    code = 1
    try:
        code = subprocess.call(["node", os.path.join(ROOT, "scripts", "smoke", "bot", "scenario-drugrun.js"), SERVER,
                                JAVA, "25565"], env=env)
    finally:
        for _ in range(30):
            if not server_running():
                break
            time.sleep(2)
        require_stopped("before restore (re-run this script's restore manually once the server is stopped)")
        restore(snapshot)
        problems = verify(snapshot)
        if problems:
            print("VERIFY FAILED: the server differs from the backup:")
            for p in problems[:40]:
                print("  ", *p)
            code = 3
        else:
            print("VERIFY OK: server matches the backup (except the intentionally kept jars:",
                  ", ".join(sorted(kept_files())) + ")")
        for name in ["bot-results.json", "bot-server.log"]:
            if os.path.exists(os.path.join(SERVER, name)):
                shutil.copy2(os.path.join(SERVER, name), os.path.join(ROOT, "run", "drugrun-" + name))
    if code:
        sys.exit(code)


if __name__ == "__main__":
    main()
