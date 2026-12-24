"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The moves made are read back from the app's own save, so a touch that only looks right does not pass.
Where the stones lie is read from what the game tells a screen reader. The stone that waits sways by the clock, and a tap from here lets it go wherever it then is:
the rules are checked on wherever that was, and the helping hand is used where a stone has to stay.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.doltap.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="cairn" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "가운데에 놓아 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="cairn" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.doltap.ui.MainActivity"); began = time.time()
    while "번째 돌탑" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
def find(words, xml=None):
    """The middle of the thing on the screen that says exactly these words, or None."""
    m = re.search(rf'(?:text|content-desc)="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2) if m else None
_start = start
def start(n=None):
    """Starts the game and finds its two buttons where the screen says they are."""
    global bulb, again
    _start(n); xml = screen(); bulb = find(BULB, xml) or bulb; again = find("하나 되돌리기", xml) or again
def pile(xml=None):
    """The pile as the screen tells it, in the units of the board (1000 wide, the rock on the ground 560 wide in its middle): how many stones the cairn has, how many lie on it and how many slipped off,
    every stone on it with its middle, its width and how far it lies off the one under it, and what the next stone has to land on. None once the cairn is finished, or while the screen is not all there."""
    xml = xml or screen()
    m = re.search(r'content-desc="\d+번째 돌탑, 돌 (\d+)개 가운데 (\d+)개 쌓음(?:, 미끄러진 돌 (\d+)번)?"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    b = re.search(r'content-desc="받침돌"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not b: return None
    scale = (int(b[3]) - int(b[1])) / 560; middle = (int(b[1]) + int(b[3])) / 2; stones = []
    for k in re.finditer(r'content-desc="(\d+)번째 돌, (반듯이 놓임|왼쪽으로 (\d+)|오른쪽으로 (\d+))"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        stones.append({"n": int(k[1]), "neat": k[2] == "반듯이 놓임", "off": -int(k[3]) if k[3] else int(k[4]) if k[4] else 0, "mid": 500 + ((int(k[5]) + int(k[7])) / 2 - middle) / scale, "wide": (int(k[7]) - int(k[5])) / scale, "top": int(k[6]), "bottom": int(k[8])})
    stones.sort(key=lambda s: s["n"])
    if len(stones) != int(m[2]) or [s["n"] for s in stones] != list(range(1, len(stones) + 1)): return None
    l, t, r, bottom = (int(m[i]) for i in (4, 5, 6, 7))
    return {"total": int(m[1]), "count": int(m[2]), "slips": int(m[3] or 0), "stones": stones, "top": (stones[-1]["mid"], stones[-1]["wide"]) if stones else (500, 560),
            "rock": int(b[2]), "tap": ((l + r) / 2, t + (bottom - t) * .1)}
def settled():
    """The pile once the screen tells of every stone that was let go: a stone still on its way down is not yet told of as lying or as slipped off."""
    p = pile(); return p if p and p["count"] + p["slips"] == len(steps()) else None
def read(what, total=None):
    p = wait(settled, 14)
    if p is None:
        # What the screen did tell is said and kept, so that a failure here can be told apart.
        xml = screen(); (OUT / "failed.xml").write_text(xml, "utf-8")
        print(f"{what}: {len(steps())} stones were let go; the screen told {len(xml)} characters, the cairn as {re.findall(r'content-desc=.(\d+번째 돌탑[^>]{0,50})', xml)[:2]}, {len(re.findall(r'받침돌', xml))} ground rock and {len(re.findall(r'번째 돌, ', xml))} stones", flush=True)
    check(p is not None, f"{what}: the game tells a screen reader the cairn, the rock on the ground and every stone on it")
    if total: check(p["total"] == total, f"{what} is a cairn of {total} stones")
    under, floor, good = (500, 560), p["rock"], True
    for s in p["stones"]:
        # Every stone lies over the flat of the one under it, and sits right on top of it.
        good = good and abs(s["mid"] - under[0]) <= under[1] * .45 + 4 and abs(s["bottom"] - floor) <= 3 and (s["neat"] or abs(s["off"] - (s["mid"] - under[0])) <= 4)
        under, floor = (s["mid"], s["wide"]), s["top"]
    check(good, f"{what}: every stone lies on the one under it, over its flat, as far off it as the game says ({[s['off'] for s in p['stones']]})")
    return p
def straight(p):
    """How straight the pile stands, reckoned here from where the stones lie."""
    under, lean = 560, 0
    for s in p["stones"]: lean += min(1, abs(s["off"]) / (under * .45)); under = s["wide"]
    return 100 * (1 - lean / len(p["stones"])) if p["stones"] else 100
xs = []
def let_go(what, p):
    """One tap: the stone comes down wherever it is just then. Whether it stays is reckoned here from where that was and checked against the game. Gives the pile after it."""
    n = len(steps()); tap(p["tap"]); check(lambda: len(steps()) == n + 1, f"{what}: a tap let the stone go, and where it came down was written down", 10)
    x = int(steps()[-1]); xs.append(x); q = read(what); under, wide = p["top"]; edge = wide * .45; stays = abs(x - under) <= edge
    check(120 <= x <= 880, f"{what}: the stone came down at {x}, on the way it sways along")
    if abs(abs(x - under) - edge) > 6:
        check(q["count"] == p["count"] + (1 if stays else 0) and q["slips"] == p["slips"] + (0 if stays else 1), f"{what}: at {x} it was {'over' if stays else 'off'} the flat of what lay under it ({under:.0f} ± {edge:.0f}), and it {'stayed' if stays else 'slipped off'}")
    else: check(q["count"] + q["slips"] == p["count"] + p["slips"] + 1, f"{what}: at {x} it came down at the very edge of the flat ({under:.0f} ± {edge:.0f}), and stayed or slipped off")
    if q["count"] > p["count"]: check(abs(q["stones"][-1]["mid"] - x) <= 4, f"{what}: it lies where it came down")
    return q
def help_one(what, p, last=False):
    """The helping hand lets the stone go right over the pile. For the last stone of a cairn the pile can no longer be read afterwards, and nothing is given."""
    n = len(steps()); press(bulb, lambda: len(steps()) == n + 1, f"{what}: the helping hand let a stone go", 10)
    check(abs(int(steps()[-1]) - p["top"][0]) <= 2, f"{what}: it came down at {steps()[-1]}, right over what lay under it")
    if last: return None
    q = read(what); check(q["count"] == p["count"] + 1 and q["slips"] == p["slips"] and q["stones"][-1]["neat"], f"{what}: it stayed, and lies right over the one under it")
    return q

settle(); start()
shot("1-start")
p = read("cairn 1", 4); check(p["count"] == 0 and p["slips"] == 0, "nothing lies on the rock yet")
tries = 0
while p["count"] < 1 and tries < 14: p = let_go("cairn 1", p); tries += 1
check(p["count"] == 1, f"a stone stayed on the rock after {tries} taps"); shot("2-one-stone")
# What was let go, slips and all, is still there after a restart.
kept = steps(); start(); check(lambda: steps() == kept, "what was let go is still written down after a restart", 10)
r = read("cairn 1 after a restart"); check(r["count"] == p["count"] and r["slips"] == p["slips"] and abs(r["stones"][0]["mid"] - p["stones"][0]["mid"]) <= 2, "and the stone lies where it lay")
p = help_one("cairn 1", r)
while p["count"] < p["total"] - 1: p = help_one("cairn 1", p)
mine = straight(p); help_one("cairn 1", p, last=True)
check(lambda: "다 쌓았어요" in screen(), "the cairn is finished once its last stone lies on it", 12); time.sleep(2.5); shot("3-done")
told = re.search(r'반듯함 (\d+)%', screen()); check(told and abs(int(told[1]) - mine * 3 / 4 - 25) <= 4, f"it stands {told[1] if told else '?'} in a hundred straight, as reckoned here from the stones ({mine * 3 / 4 + 25:.0f})")
check(len(steps()) == 4 + p["slips"], "every stone let go is written down, those that slipped off too")
tap(find("다음 돌탑으로")); time.sleep(1.5); check(lambda: number() == 2 and steps() == [], "the next cairn came")

for number_, total in ((5, 7), (12, 10), (20, 12), (33, 12)):
    start(number_); p = read(f"cairn {number_}", total); check(p["count"] == 0, f"cairn {number_}: nothing lies on the rock yet")
    for _ in range(3): p = let_go(f"cairn {number_}", p)
    for _ in range(2): p = help_one(f"cairn {number_}", p)
    shot(f"cairn-{number_:02d}")
check(len(set(xs)) >= 5, f"the stone was somewhere else at the taps: {sorted(set(xs))}")
# A cairn piled up by taps alone as far as the taps go; the helping hand does what is left, and the last stone.
start(3); p = read("cairn 3", 6); taps = 0
while p["count"] < 5 and taps < 45: p = let_go("cairn 3", p); taps += 1
by_tap = p["count"]
while p["count"] < 5: p = help_one("cairn 3", p)
print(f"cairn 3: {by_tap} stones stayed in {taps} taps, {p['slips']} slipped off", flush=True); check(by_tap >= 2, f"{by_tap} stones were piled up by taps alone")
shot("cairn-03"); mine = (straight(p) * 5 + 100) / 6; help_one("cairn 3", p, last=True)
check(lambda: "다 쌓았어요" in screen(), "cairn 3 is finished", 12); time.sleep(2.5); shot("cairn-03-done")
told = re.search(r'반듯함 (\d+)%', screen()); check(told and abs(int(told[1]) - mine) <= 4, f"it stands {told[1] if told else '?'} in a hundred straight, as reckoned here from the stones ({mine:.0f})")
start(14); tap(find("쌓은 돌탑 보기")); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(27); shot(f"size-{size}")
    if size == "2400x1080":
        # On its side the pile stands to the left: a tap there still lets the stone go, and the rules hold as before.
        p = read("cairn 27 on a phone on its side", 12); p = let_go("cairn 27 on its side", p); p = help_one("cairn 27 on its side", p); shot("size-2400x1080-piled")
    sw, shh = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * sw, y * shh))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 60 --pct-motion 30 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse"); sh("input keyevent 4")  # the monkey sometimes leaves the shade of the system, or a dialog opened from it, over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Doltap:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.doltap/.ui.MainActivity")
check(lambda: "com.jeiel85.doltap/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("5-release")
