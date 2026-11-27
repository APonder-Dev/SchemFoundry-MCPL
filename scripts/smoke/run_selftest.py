#!/usr/bin/env python3
"""Real-server integration test for SchemFoundry.

Starts a prepared Paper server directory, waits for startup, runs the destructive in-plugin self-test
(`sf admin selftest confirm`), waits for its summary line, optionally restarts the server once to verify
that the plugin re-enables cleanly with persisted state, then stops the server.

Usage: run_selftest.py <server-dir> <java-executable> [--restart]
Exit code 0 only if the server started, the self-test reported 0 failures and (with --restart) the second
start also enabled SchemFoundry. The full console log is written to <server-dir>/selftest-console.log.
"""
import os
import re
import subprocess
import sys
import threading
import time

START_TIMEOUT = 420
TEST_TIMEOUT = 600
STOP_TIMEOUT = 120


def run_once(server_dir, java, commands, wait_for, log):
    names = os.listdir(server_dir)
    jar = "server.jar" if "server.jar" in names else next(
        f for f in names if f.startswith("paper-") and f.endswith(".jar"))
    proc = subprocess.Popen([java, "-Xms1G", "-Xmx3G", "-jar", jar, "--nogui"], cwd=server_dir,
                            stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                            text=True, encoding="utf-8", errors="replace")
    ready = threading.Event()
    matched = threading.Event()
    result = {}

    def reader():
        for line in proc.stdout:
            log.append(line)
            sys.stdout.write(line)
            if "Done (" in line and "For help" in line:
                ready.set()
            if wait_for is not None:
                m = re.search(wait_for, line)
                if m:
                    result["match"] = m
                    matched.set()

    t = threading.Thread(target=reader, daemon=True)
    t.start()
    started = ready.wait(START_TIMEOUT)
    if started:
        for cmd in commands:
            log.append(">>> " + cmd + "\n")
            proc.stdin.write(cmd + "\n")
            proc.stdin.flush()
        if wait_for is not None:
            matched.wait(TEST_TIMEOUT)
        time.sleep(2)
        proc.stdin.write("stop\n")
        proc.stdin.flush()
    else:
        log.append(">>> TIMEOUT waiting for startup\n")
        proc.kill()
    try:
        proc.wait(timeout=STOP_TIMEOUT)
    except subprocess.TimeoutExpired:
        log.append(">>> TIMEOUT waiting for stop\n")
        proc.kill()
    t.join(timeout=5)
    return started, result.get("match")


def main():
    server_dir, java = sys.argv[1], sys.argv[2]
    restart = "--restart" in sys.argv[3:]
    log = []
    started, m = run_once(server_dir, java, ["sf admin selftest confirm"],
                          r"Finished: (\d+) passed, (\d+) failed|You do not have permission|self-test is disabled", log)
    ok = started and m is not None and m.lastindex == 2 and int(m.group(2)) == 0
    summary = "started=%s selftest=%s" % (started, m.group(0) if m else "no result")
    if "--benchmark" in sys.argv[3:]:
        log.append("\n===== BENCHMARK =====\n")
        started_b, mb = run_once(server_dir, java, ["sf admin benchmark confirm"],
                                 r"benchmark\] Finished|benchmark\] FAILED|deployment refused", log)
        ok = ok and started_b and mb is not None and "Finished" in mb.group(0)
        summary += " benchmark=%s" % (mb.group(0) if mb else "no result")
    if restart:
        log.append("\n===== RESTART =====\n")
        started2, m2 = run_once(server_dir, java, ["sf admin history"], r"Deployment history", log)
        enabled = any("SchemFoundry" in l and "enabled on" in l for l in log[log.index("\n===== RESTART =====\n"):])
        ok = ok and started2 and enabled
        summary += " restart_enabled=%s" % enabled
    with open(os.path.join(server_dir, "selftest-console.log"), "w", encoding="utf-8") as f:
        f.writelines(log)
    errors = [l for l in log if "SchemFoundry" in l and ("ERROR" in l or "SEVERE" in l or "Exception" in l)]
    print("\nRESULT:", summary, "plugin_errors=%d" % len(errors), "=>", "PASS" if ok else "FAIL")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
