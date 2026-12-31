"""The rehearsal tests/emulator/run.sh runs inside its container: the real scripts against a real Android TV 10.

Every command goes through a proxy on port 6555 that can drop the connection right after a chosen command reached
the TV, which is the failure the scripts have to survive. Steps run in order and share one TV; the first failure
stops the run, because later steps would only report its consequences.
"""
import os
from pathlib import Path
import re
import shutil
import signal
import socket
import subprocess
import sys
import threading
import time

SRC, WORK, OUT = Path("/src"), Path("/tmp/h/repo"), Path("/out")
PORT = 6555
STOCK, OURS = "com.google.android.tvlauncher", "com.gathin.tvhome"
STOCK_HOME = f"{STOCK}/.MainActivity"
# Some packages the owner keeps: they must be exactly as they were at the end of every step.
KEEP = ["com.sony.dtv.tvx", "com.vewd.core.service", "com.sony.dtv.airplayapp", "com.google.android.apps.mediashell"]
RESOLVE = "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME"


class Proxy:
    """Forwards to the emulator's ADB port. `cut_after` drops the link once that text went to the TV."""

    def __init__(self):
        self.cut_after = self.on_cut = None
        self.cuts = 0
        self.server = socket.create_server(("127.0.0.1", PORT))
        threading.Thread(target=self.accept, daemon=True).start()

    def arm(self, text, on_cut=None):
        self.cut_after, self.on_cut, self.cuts = text.encode(), on_cut, 0

    def accept(self):
        while True:
            client, _ = self.server.accept()
            try:
                tv = socket.create_connection(("127.0.0.1", 5555), timeout=5)
            except OSError:
                client.close()
                continue
            tv.settimeout(None)
            threading.Thread(target=self.pump, args=(client, tv, True), daemon=True).start()
            threading.Thread(target=self.pump, args=(tv, client, False), daemon=True).start()

    def pump(self, source, target, to_tv):
        try:
            while data := source.recv(65536):
                target.sendall(data)
                if to_tv and self.cut_after and self.cut_after in data:
                    self.cut_after, self.cuts = None, self.cuts + 1
                    if self.on_cut:
                        self.on_cut()
                        continue
                    time.sleep(1)   # the TV has the command and runs it; only the answer is lost
                    break
        except OSError:
            pass
        for s in (source, target):
            try:
                s.shutdown(socket.SHUT_RDWR)
            except OSError:
                pass


proxy = Proxy()


def adb(command):
    return subprocess.run(["adb", "shell", command], capture_output=True, text=True, timeout=120).stdout.replace("\r", "")


def packages(flag=""):
    return {line[8:] for line in adb(f"pm list packages {flag} --user 0").splitlines() if line.startswith("package:")}


def home():
    lines = adb(RESOLVE).split()
    return lines[-1] if lines else ""


def run(*argv, env=None):
    result = subprocess.run([str(a) for a in argv], cwd=WORK, capture_output=True, text=True, timeout=400,
                            env={**os.environ, "TV_HOST": "127.0.0.1", "TV_PORT": str(PORT), **(env or {})})
    result.said = result.stdout + result.stderr
    return result


def check(condition, message, result=None):
    if not condition:
        print(f"  FAILED: {message}\n  Home: {home()}\n  disabled: {sorted(packages('-d'))}", flush=True)
        if result is not None:
            print("  --- the script said ---\n" + result.said[-4000:], flush=True)
        sys.exit(1)


def wait_for_boot():
    for _ in range(120):
        if adb("getprop sys.boot_completed").strip() == "1" and packages():
            time.sleep(8)   # Home and the package manager settle
            return
        time.sleep(2)
    check(False, "the TV did not come back after a restart")


def restart():
    time.sleep(12)   # Android writes package states a few seconds late; a restart sooner can lose them
    subprocess.run(["adb", "reboot"], timeout=60)
    time.sleep(10)
    wait_for_boot()


def screenshot(name):
    with open(OUT / f"{name}.png", "wb") as f:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, timeout=60)


def crashes():
    """Crashes of the launcher since the log was last cleared."""
    log = adb("logcat -d -b crash")
    return [line for line in log.splitlines() if f"Process: {OURS}" in line]


def focused_tile():
    """Where the focused tile is on the screen, or None."""
    adb("uiautomator dump /sdcard/ui.xml")
    for node in re.findall(r"<node [^>]*>", adb("cat /sdcard/ui.xml; rm /sdcard/ui.xml")):
        if 'focused="true"' in node and f'{OURS}:id/card"' in node:
            return re.search(r'bounds="([^"]*)"', node)[1]
    return None


def stub(name, folder):
    """An installable app with this package name and no code."""
    manifest = folder / "AndroidManifest.xml"
    manifest.write_text(f'<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{name}">'
                        '<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="29"/>'
                        f'<application android:hasCode="false" android:label="{name}"/></manifest>')
    sdk = Path(os.environ["ANDROID_HOME"])
    tools, jar, apk = sdk / "build-tools/34.0.0", sdk / "platforms/android-34/android.jar", folder / f"{name}.apk"
    subprocess.run([tools / "aapt2", "link", "-o", apk, "--manifest", manifest, "-I", jar], check=True)
    subprocess.run([tools / "apksigner", "sign", "--ks", folder / "key", "--ks-pass", "pass:android", apk], check=True)
    done = subprocess.run(["adb", "install", "-r", apk], capture_output=True, text=True)
    if "Success" not in done.stdout:
        sys.exit(f"could not install the stand-in for {name}: {done.stdout}{done.stderr}")


def step(title):
    print(f"[{time.strftime('%H:%M:%S')}] {title}", flush=True)


def main():
    shutil.copytree(SRC, WORK, ignore=shutil.ignore_patterns(".git", "work", "venv", "build", ".gradle"))
    (WORK / "tools" / "venv").symlink_to("/opt/venv")
    apk = WORK / "launcher/app/build/outputs/apk/release/app-release.apk"
    apk.parent.mkdir(parents=True)
    shutil.copy2("/launcher.apk", apk)

    a8h = WORK / "tv/xbr-65a8h/debloat.txt"
    listed = [w[0] for w in (line.split("#")[0].split() for line in a8h.read_text().splitlines()) if w]
    rehearsal = WORK / "tv/xbr-65a8h/rehearsal.txt"
    rehearsal.write_text(a8h.read_text().replace("requires-device: BRAVIA_UR3", "requires-device: generic_x86"))
    disable = ["tools/disable.sh", rehearsal]
    restore = ["tools/restore.sh", rehearsal]
    install = ["launcher/build-and-install.sh"]
    prebuilt = {"SKIP_BUILD": "1"}

    step("stand-in apps with the Sony package names")
    folder = Path("/tmp/h/stubs")
    folder.mkdir()
    subprocess.run(["keytool", "-genkeypair", "-keystore", folder / "key", "-storepass", "android", "-keypass", "android",
                    "-alias", "k", "-keyalg", "RSA", "-dname", "CN=stub", "-validity", "9999"], check=True,
                   capture_output=True)
    for name in [*listed, *KEEP]:
        if name not in packages():
            stub(name, folder)
    before = {"disabled": packages("-d"), "home": home()}
    check(before["home"] == STOCK_HOME, "the emulator should start on the stock launcher")
    check(not before["disabled"] & set(listed), "every listed package should start enabled")

    def as_before(message, result=None):
        off = packages("-d")
        check(off == before["disabled"], f"{message}: package states differ: {sorted(off ^ before['disabled'])}", result)
        check(home() == STOCK_HOME, f"{message}: Home is not the stock launcher", result)

    step("the list refuses a TV it is not for")
    r = run("tools/disable.sh", a8h)
    check(r.returncode == 1 and "it is for BRAVIA_UR3" in r.said, "the list ran on another device", r)
    as_before("after the refusal", r)

    step("the connection drops in the middle of the list")
    proxy.arm(f"pm disable-user --user 0 {listed[7]}")
    r = run(*disable)
    check(proxy.cuts == 1 and r.returncode not in (0, 3), "a cut batch has to fail the run", r)
    check(0 < len(packages("-d") & set(listed)) < len(listed), "the list should be half applied here", r)
    r = run(*disable)
    check(r.returncode == 0, "running the list again finishes it", r)

    step("the whole list is off, nothing else is, and a restart keeps it so")
    check(packages("-d") - before["disabled"] == set(listed), "exactly the listed packages are off", r)
    restart()
    check(packages("-d") - before["disabled"] == set(listed), "the list did not survive a restart")
    check(home() == STOCK_HOME, "Home moved without the launcher")

    step("undo puts everything back")
    r = run(*restore)
    check(r.returncode == 0, "restore failed", r)
    as_before("after restore", r)

    step("launcher: terminated while the stock launcher is being disabled")
    started = {}

    def terminate():
        os.kill(started["process"].pid, signal.SIGTERM)

    proxy.arm(f"pm disable-user --user 0 {STOCK}", on_cut=terminate)
    log = open("/tmp/h/terminated.log", "w+")
    started["process"] = subprocess.Popen(install, cwd=WORK, stdout=log, stderr=subprocess.STDOUT, env={
        **os.environ, **prebuilt, "TV_HOST": "127.0.0.1", "TV_PORT": str(PORT)})
    code = started["process"].wait(timeout=400)
    log.seek(0)
    r.said = log.read()
    check(proxy.cuts == 1 and code == 143, f"expected status 143, got {code}", r)
    as_before("after the interrupted install", r)

    step("launcher: the answer to the disable is lost")
    adb("logcat -c -b crash")
    proxy.arm(f"pm disable-user --user 0 {STOCK}")
    r = run(*install, env=prebuilt)
    check(proxy.cuts == 1 and r.returncode == 0, "the install should carry on to the Home check", r)
    check(home().startswith(f"{OURS}/") and STOCK in packages("-d"), "the launcher is not Home", r)
    check(not list(Path.home().glob("cleanyourtv-handover-*.txt")), "a finished handover left its recovery file", r)

    step("list on top of the launcher, theme, restart")
    r = run(*disable)
    check(r.returncode == 0, "the list failed on top of the launcher", r)
    r = run("tools/theme.sh", "tv/xbr-65a8h")
    check(r.returncode == 0, "the theme did not go on", r)
    restart()
    check(home().startswith(f"{OURS}/"), "Home did not survive a restart")
    adb("input keyevent KEYCODE_HOME")
    time.sleep(4)
    screenshot("home")
    for key in "DPAD_DOWN DPAD_RIGHT DPAD_RIGHT DPAD_UP DPAD_UP DPAD_LEFT DPAD_DOWN DPAD_DOWN BACK MENU BACK HOME".split():
        adb(f"input keyevent KEYCODE_{key}")
        time.sleep(0.4)
    check(not crashes(), f"the launcher crashed: {crashes()}")

    step("memory runs short behind another app, Home comes back with its tiles and the focus")
    adb("input keyevent KEYCODE_HOME; sleep 2; input keyevent KEYCODE_DPAD_RIGHT; sleep 1")
    had = focused_tile()
    check(had is not None, "no tile has the focus on Home")
    adb("am start -a android.settings.SETTINGS")
    time.sleep(3)
    check("Exception" not in adb(f"am send-trim-memory {OURS} COMPLETE 2>&1"), "could not ask for the memory back")
    time.sleep(1)
    adb("input keyevent KEYCODE_HOME")
    time.sleep(3)
    check(focused_tile() == had, f"focus was on {had}, now on {focused_tile()}")
    screenshot("after-memory")
    check(not crashes(), f"the launcher crashed: {crashes()}")

    step("hostile and broken input does not take Home down")
    for intent in ("-a android.intent.action.VIEW -d mailto:x", "-a android.intent.action.VIEW -d tvhome:x",
                   "-a android.intent.action.VIEW"):
        adb(f"am start -n {OURS}/.AppLaunchActivity {intent}")
    config = f"/sdcard/Android/data/{OURS}/files/config.json"
    for text in ("{", "[]", '{"columns":"x","dock_apps":7,"app_keys":[1,null]}'):
        adb(f"echo '{text}' > {config}; am force-stop {OURS}; input keyevent KEYCODE_HOME")
        time.sleep(3)
        check(adb(f"pidof {OURS}").strip() != "" and not crashes(), f"config {text!r} took Home down: {crashes()}")
    run("tools/theme.sh", "tv/xbr-65a8h")

    step("a firmware update turns things back on, check.py sees and fixes it")
    check_py = ["tools/venv/bin/python", "-I", "tools/check.py"]
    r = run(*check_py, rehearsal)
    check(r.returncode == 0, "check.py reports drift on a clean TV", r)
    for name in listed[:3]:
        adb(f"pm enable {name}")
    r = run(*check_py, rehearsal)
    check(r.returncode == 1, "check.py missed the drift", r)
    r = run(*check_py, "--fix", rehearsal)
    check(r.returncode == 0 and set(listed) <= packages("-d"), "check.py --fix did not repair it", r)

    step("undo with the launcher installed first, and the stock launcher comes back")
    r = run(*restore)
    check(r.returncode == 0, "restore failed", r)
    as_before("after the full undo", r)
    restart()
    as_before("after the full undo and a restart")
    adb(f"pm uninstall {OURS}")
    check(home() == STOCK_HOME, "removing the launcher after the undo left no Home")
    screenshot("restored")
    r = run(*check_py, "--fix", rehearsal)
    check(r.returncode == 2 and not packages("-d") & set(listed), "--fix ran on a TV that was restored", r)
    print("REHEARSAL PASSED")


if __name__ == "__main__":
    main()
