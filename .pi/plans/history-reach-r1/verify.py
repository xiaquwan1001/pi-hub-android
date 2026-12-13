#!/usr/bin/env python3
"""history-reach-r1 安卓真机取证（只取证，不改产品代码）。

三条待验：①短会话滑块块高像素上限；②长会话拖滑块到轨顶不丢中间段；
③「↑ 最早」在（分页）会话里一次到第 0 问、在超门（>1200 条）会话里只出说明条。

所有读数落 `.pi/plans/history-reach-r1/`：`r1-NN-*.png`（`adb exec-out screencap -p` 真从设备拉）、
`r1-NN-*.xml`（uiautomator dump）、`run.log`。

流程按 stage 拆开（每步都能单独重跑，state.json 记住隔离 hub 的端口/根）：
    python3 verify.py --stage up     # 起隔离 hub + 夹具 + adb reverse + 装 APK + 配对
    python3 verify.py --stage short  # ① 块高像素读数
    python3 verify.py --stage long   # ② 拖到轨顶 / 回到底部 / ↑ 最早
    python3 verify.py --stage mid    # ③(短) 八轮会话 ↑ 最早
    python3 verify.py --stage over   # ③(超门) 1300 条会话只出说明条
    python3 verify.py --stage down   # 移除 reverse、停隔离 hub（只杀自己记的 pid）

隔离与纪律：hub 的 config/upload/session 全在 /tmp 临时根（不碰生产 6768、不碰真实会话库）；
设备侧只加本端口的 `adb reverse`，结束时移除；只杀自己记录的 pid（不 pkill）。
"""
import argparse
import importlib.util
import json
import os
import re
import signal
import socket
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
ANDROID = HERE.parents[2]                       # …/pi-hub-android
SUITE = HERE.parents[3]                         # …/pi-hub-suite
HUB = SUITE / "pi-hub"
APK = ANDROID / "app/build/outputs/apk/debug/app-debug.apk"
PKG = "dev.pi.hub"
STATE = HERE / "state.json"
LOG = HERE / "run.log"

RESULTS = []


# ------------------------------- 记录 -------------------------------
def log(msg):
    print(msg, flush=True)
    with open(LOG, "a", encoding="utf-8") as f:
        f.write(msg + "\n")


def record(key, verdict, reading):
    """verdict ∈ PASS/SKIP/FAIL；reading = 关键读数（人话）。"""
    RESULTS.append((key, verdict, reading))
    log(f"[{verdict}] {key} — {reading}")


# ------------------------------- 设备（与 android-e2e-r1/e2e.py 同款，抄来避免跨 lane 依赖） -------------------------------
class Cmd:
    def __init__(self, serial):
        self.serial = serial

    def run(self, argv, timeout=60, env=None):
        p = subprocess.run(argv, capture_output=True, text=True, timeout=timeout, env=env)
        return p.returncode, p.stdout, p.stderr

    def adb(self, *args, timeout=60):
        return self.run(["adb", "-s", self.serial, *map(str, args)], timeout=timeout)

    def atouch(self, *args, timeout=90):
        return self.run(["atouch", "-s", self.serial, *map(str, args)], timeout=timeout)

    def ui(self):
        rc, out, err = self.atouch("ui", "--json", timeout=60)
        if rc != 0:
            raise RuntimeError(f"atouch ui failed rc={rc}: {err[-300:]}")
        return json.loads(out)

    def tap(self, x, y):
        rc, _, err = self.atouch("tap", int(x), int(y), timeout=30)
        if rc != 0:
            raise RuntimeError(f"tap failed: {err[-200:]}")

    def screencap(self, path):
        """真从设备取帧（任务书要求 `adb exec-out screencap -p`，不用任何截图工具的替代路径）。"""
        p = subprocess.run(["adb", "-s", self.serial, "exec-out", "screencap", "-p"],
                           capture_output=True, timeout=90)
        if p.returncode != 0 or not p.stdout:
            raise RuntimeError(f"screencap 失败 rc={p.returncode} err={p.stderr[-200:]!r}")
        Path(path).write_bytes(p.stdout)
        return len(p.stdout)


def nodes_flat(ui, out=None):
    out = out if out is not None else []
    for n in ui:
        out.append(n)
        kids = n.get("children") or n.get("nodes")
        if isinstance(kids, list):
            nodes_flat(kids, out)
    return out


def label(n):
    return ((n.get("text") or "") + " " + (n.get("desc") or "")).strip()


def find(ui, text, *, cls=None, index=0, exact=False):
    hits = []
    for n in nodes_flat(ui):
        hay = label(n)
        if cls and not (n.get("cls") or "").endswith(cls):
            continue
        hit = (hay == text) if exact else (text in hay)
        if hit:
            hits.append(n)
    return hits[index] if len(hits) > index else None


def edit_texts(ui):
    return [n for n in nodes_flat(ui) if (n.get("cls") or "").endswith("EditText")]


def current_focus(cmd):
    rc, out, _ = cmd.adb("shell", "dumpsys", "window")
    for line in out.splitlines():
        if "mCurrentFocus=" in line:
            return line.strip()
    return ""


def ensure_front(cmd, tries=5):
    for _ in range(tries):
        cmd.adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
        cmd.adb("shell", "wm", "dismiss-keyguard")
        cmd.adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
        time.sleep(0.9)
        if PKG in current_focus(cmd):
            return True
        time.sleep(0.6)
    return False


def wait_for(cmd, pred, timeout, what, interval=0.45, guard=True):
    end = time.time() + timeout
    last = None
    while time.time() < end:
        if guard and PKG not in current_focus(cmd) and "Popup" not in current_focus(cmd):
            ensure_front(cmd)
            time.sleep(0.4)
            continue
        try:
            last = cmd.ui()
        except Exception:  # noqa: BLE001
            last = None
        if last is not None and pred(last):
            return last
        time.sleep(interval)
    raise RuntimeError(f"等待超时（{timeout}s）：{what}；前台={current_focus(cmd)}")


def tap_label(cmd, text, *, exact=False, timeout=10):
    ui = wait_for(cmd, lambda u: find(u, text, exact=exact) is not None, timeout, f"出现 {text!r}")
    n = find(ui, text, exact=exact)
    cmd.tap(*n["center"])
    return n


def dismiss_dialogs(cmd):
    try:
        ui = cmd.ui()
    except Exception:  # noqa: BLE001
        return False
    for text in ("知道了", "关闭", "稍后", "取消"):
        n = find(ui, text, exact=True)
        if n is not None:
            cmd.tap(*n["center"])
            time.sleep(0.6)
            return True
    return False


def clear_and_type(cmd, field_node, value, expect=None):
    expect = expect or (str(value)[:12] if value else "")
    for _ in range(2):
        cmd.tap(*field_node["center"])
        time.sleep(0.25)
        cmd.adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
        for _ in range(64):
            cmd.adb("shell", "input", "keyevent", "KEYCODE_DEL")
        if value:
            cmd.adb("shell", "input", "text", str(value).replace(" ", "%s"))
        time.sleep(0.3)
        ui = cmd.ui()
        if any(expect in (n.get("text") or "") for n in edit_texts(ui)):
            return True
        if not dismiss_dialogs(cmd):
            time.sleep(0.4)
        ui = cmd.ui()
        cands = [n for n in edit_texts(ui) if n["bounds"] != field_node["bounds"]]
        if cands:
            field_node = cands[0]
    return False


def ui_text(ui):
    return "\n".join(label(n) for n in nodes_flat(ui) if label(n))


def scroll_to_bottom(cmd, times=3):
    for _ in range(times):
        cmd.atouch("fling", "600", "2100", "600", "700", "--velocity", "5000", timeout=30)
    cmd.atouch("wait-still", "--timeout", "4", timeout=30)


def dump(cmd, path):
    rc, out, err = cmd.adb("shell", "uiautomator", "dump", "/sdcard/r1.xml")
    rc, xml, _ = cmd.adb("shell", "cat", "/sdcard/r1.xml")
    Path(path).write_text(xml, encoding="utf-8")
    return len(xml)


# ------------------------------- 隔离 hub -------------------------------
class Hub:
    def __init__(self, root, port):
        self.root = Path(root)
        self.port = port
        self.token = None
        self.env = {
            **os.environ,
            "PI_HUB_CONFIG_DIR": str(self.root / "config"),
            "PI_HUB_UPLOAD_DIR": str(self.root / "uploads"),
            "PI_CODING_AGENT_SESSION_DIR": str(self.root / "sessions"),
            "PI_HUB_HOST": "127.0.0.1",
            "PI_HUB_PORT": str(port),
            "PI_HUB_WEB": "off",
            # 宿主 shell 里带着生产的 `PI_HUB_EXTRA_SESSION_DIRS`（y700-elden/.pi/sessions）：
            # 不清掉就会把真实会话库扫进隔离 hub（实测 95 条 = 91 真 + 4 夹具），抽屉里跑出别人的会话。
            "PI_HUB_EXTRA_SESSION_DIRS": "",
            "PI_HUB_ALLOW_SELF_UPDATE": "0",
        }

    def start_detached(self):
        for d in ("config", "uploads", "sessions", "ws"):
            (self.root / d).mkdir(parents=True, exist_ok=True)
        logf = open(self.root / "hub.log", "w")
        p = subprocess.Popen(["node", str(HUB / "bin/pi-hub.mjs"), "serve"], cwd=str(HUB),
                             env=self.env, stdout=logf, stderr=subprocess.STDOUT,
                             start_new_session=True)
        (self.root / "hub.pid").write_text(str(p.pid))
        token_file = self.root / "config/token"
        end = time.time() + 30
        while time.time() < end:
            if token_file.exists() and token_file.read_text().strip():
                break
            time.sleep(0.2)
        else:
            raise RuntimeError(f"hub 30s 内没写出 token；见 {self.root}/hub.log")
        self.token = token_file.read_text().strip()
        while time.time() < end:
            try:
                self.request("GET", "/v1/health")
                break
            except Exception:  # noqa: BLE001
                time.sleep(0.3)
        else:
            raise RuntimeError(f"hub 30s 内没应答 /v1/health；见 {self.root}/hub.log")
        return p.pid

    def stop_detached(self):
        pidf = self.root / "hub.pid"
        if not pidf.exists():
            return None
        pid = int(pidf.read_text().strip())
        try:
            os.kill(pid, signal.SIGTERM)
        except ProcessLookupError:
            pidf.unlink()
            return pid
        for _ in range(50):
            try:
                os.kill(pid, 0)
            except ProcessLookupError:
                break
            time.sleep(0.2)
        pidf.unlink()
        return pid

    def cli(self, *args):
        p = subprocess.run(["node", str(HUB / "bin/pi-hub.mjs"), *args], cwd=str(HUB),
                           env=self.env, capture_output=True, text=True, timeout=60)
        if p.returncode != 0:
            raise RuntimeError(f"pi-hub {' '.join(args)} rc={p.returncode}: {p.stderr[-400:]}")
        return p.stdout

    def pair_code(self):
        out = self.cli("token", "--pair")
        m = re.search(r"\b(\d{6})\b", out)
        if not m:
            raise RuntimeError(f"配对码解析失败：{out!r}")
        return m.group(1)

    def request(self, method, path, body=None, auth=True, timeout=20):
        data = None if body is None else json.dumps(body).encode()
        req = urllib.request.Request(f"http://127.0.0.1:{self.port}{path}", data=data, method=method)
        if auth and self.token:
            req.add_header("Authorization", f"Bearer {self.token}")
        if data is not None:
            req.add_header("Content-Type", "application/json")
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return json.loads(r.read().decode() or "{}")


def free_port():
    s = socket.socket()
    s.bind(("127.0.0.1", 0))
    p = s.getsockname()[1]
    s.close()
    return p


# ------------------------------- 步骤 -------------------------------
def open_session(cmd, name):
    """抽屉 → 点会话名。**必须走抽屉**：已经打开的那个会话标题也在顶栏里，靠 `find(name)` 会误判。"""
    tap_label(cmd, "会话列表", timeout=20)
    time.sleep(1.2)
    ui = cmd.ui()
    if find(ui, name) is None:
        # 抽屉每个工作区只列前 3 个，第 4 个要进「全部会话（N）」二级页（实测 HR1-A 就在这里）。
        more = find(ui, "查看全部")
        if more is not None:
            cmd.tap(*more["center"])
            time.sleep(2.0)
            ui = cmd.ui()
    for _ in range(5):
        n = find(ui, name)
        if n is not None:
            cmd.tap(*n["center"])
            time.sleep(2.5)
            return True
        cmd.atouch("fling", "600", "1800", "600", "900", "--velocity", "3000", timeout=30)
        time.sleep(0.8)
        ui = cmd.ui()
    return False


def first_marker(ui):
    """dump 里的节点顺序 = 视觉上下顺序，所以第一条 HR1* 就是**屏幕最上面**那条。"""
    for line in ui_text(ui).splitlines():
        if line.startswith(("HR1Q", "HR1A", "HR1D")):
            return line.split()[0]
    return None


def count_flings_to(cmd, marker, tries=40):
    """朝「更早」方向 fling 直到 marker 可见，返回 (可见?, fling 次数)。"""
    for i in range(tries):
        if marker in ui_text(cmd.ui()):
            return True, i
        cmd.atouch("fling", "600", "700", "600", "2100", "--velocity", "6000", timeout=30)
        time.sleep(0.35)
    return marker in ui_text(cmd.ui()), tries


def scroll_to_tail(cmd, marker, tries=70):
    """滚到会话尾部（断言锚点可见）。返回 (是否到, 用了几次 fling)。"""
    for i in range(tries):
        if marker in ui_text(cmd.ui()):
            return True, i
        cmd.atouch("fling", "600", "2300", "600", "500", "--velocity", "8000", timeout=30)
        time.sleep(0.3)
    return marker in ui_text(cmd.ui()), tries


def install_and_pair(cmd, hub, port, root):
    """adb reverse + 装当前 APK + pm clear + 唤醒到前台 + 首连配对。"""
    rc, out, err = cmd.adb("reverse", f"tcp:{port}", f"tcp:{port}")
    record("adb reverse", "PASS" if rc == 0 else "FAIL", (out or err).strip())
    rc, out, err = cmd.adb("install", "-r", str(APK), timeout=240)
    tail = (out.strip() + "\n" + err.strip()).strip().splitlines()
    record("安装 debug APK 0.27.3", "PASS" if rc == 0 and any("Success" in x for x in tail) else "FAIL",
           tail[-1] if tail else "")
    cmd.adb("shell", "pm", "clear", PKG)
    for _ in range(3):
        cmd.adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
        cmd.adb("shell", "wm", "dismiss-keyguard")
        time.sleep(0.4)
    if not ensure_front(cmd):
        raise RuntimeError("App 不在前台：" + current_focus(cmd))
    time.sleep(2.0)
    for _ in range(3):
        if not dismiss_dialogs(cmd):
            break
    code = hub.pair_code()
    url = f"http://127.0.0.1:{port}"
    ui = wait_for(cmd, lambda u: len(edit_texts(u)) >= 1, 25, "首连页 URL 输入框")
    clear_and_type(cmd, edit_texts(ui)[0], url)
    ui = wait_for(cmd, lambda u: len(edit_texts(u)) >= 2, 15, "配对码输入框")
    fields = sorted(edit_texts(ui), key=lambda n: n["bounds"][1])
    clear_and_type(cmd, fields[1], code)
    tapped = False
    for _ in range(3):
        dismiss_dialogs(cmd)
        ui = cmd.ui()
        if find(ui, "新对话") is not None or find(ui, "会话列表") is not None:
            break
        btn = find(ui, "配对", exact=True)
        if btn is not None:
            cmd.tap(*btn["center"])
            tapped = True
        try:
            wait_for(cmd, lambda u: find(u, "新对话") is not None or find(u, "会话列表") is not None,
                     30, "进入主界面")
            break
        except RuntimeError:
            continue
    else:
        raise RuntimeError("配对后没进主界面")
    ui = cmd.ui()
    if find(ui, "新对话") is None and find(ui, "会话列表") is None:
        tap_label(cmd, "连接", exact=True)
        wait_for(cmd, lambda u: find(u, "新对话") is not None or find(u, "会话列表") is not None,
                 30, "进入主界面")
    record("配对 + 连接隔离 hub", "PASS", f"{url} · code={code} · tapped={tapped}")
    STATE.write_text(json.dumps({"root": str(root), "port": port}, ensure_ascii=False))


def oldest_buttons(ui):
    """页面上「回到最早」**视觉入口**的簇（每簇 = 一颗按钮）。

    一个按钮在 dump 里会出两个带「最早」的节点：TextButton 的 `semantics { contentDescription }`
    （无超门时 = 「一键回到最早」）+ 里面 Text（「↑ 最早」）。所以不能数节点 ——
    把「中心落在另一节点矩形内」的命中并成一簇，簇数才等于视觉个数（web 上轮报的两颗是两处独立入口）。
    """
    hits = [n for n in nodes_flat(ui) if n.get("pkg") == PKG and "最早" in label(n)]
    groups = []
    for n in hits:
        cx, cy = n["center"]
        for g in groups:
            x0, y0, x1, y1 = g["bounds"]
            if x0 <= cx <= x1 and y0 <= cy <= y1:
                g["nodes"].append(n)
                break
        else:
            groups.append({"bounds": list(n["bounds"]), "nodes": [n]})
    for g in groups:
        outer = max(g["nodes"], key=lambda n: n["h"] * (n["bounds"][2] - n["bounds"][0]))
        g["enabled"] = all(n.get("enabled") for n in g["nodes"])
        g["text"] = outer.get("text")
        g["desc"] = outer.get("desc")
    return groups


def bounds_of_xml(a):
    """`bounds="[x1,y1][x2,y2]"` → (x1, y1, x2, y2)。"""
    xs, ys = re.findall(r"\[(\d+),(\d+)\]", a["bounds"])
    (x0, y0), (x1, y1) = [tuple(map(int, p)) for p in (xs, ys)]
    return x0, y0, x1, y1


def xml_oldest_buttons(xml_path):
    """从 **uiautomator XML** 读「回到最早」按钮（可点容器节点），带 `enabled`。

    为什么不用 `atouch ui --json`：超门态下按钮的 `contentDescription` 被换成说明文，
    含「最早」的只剩内层 Text（永远 enabled=true），读不到禁用位；
    uiautomator 的 XML 把可点容器单独报一行：`clickable="true" enabled="false"`。

    做法：按**父子链**找 —— 文案含「最早」的叶子自内向外第一个 `clickable="true"` 祖先就是按钮本体。
    （不能按「哪个可点节点的矩形包住叶子中心」找：底部消息操作条（复制/转发/…）与这颗按钮有
    坐标重叠，按几何会被误判成「复制」。）
    """
    import xml.etree.ElementTree as ET
    out, seen = [], set()

    def walk(node, stack):
        a = node.attrib
        if "最早" in ((a.get("text") or "") + (a.get("content-desc") or "")):
            chain = [s.attrib for s in stack] + [a]
            owner = next((x for x in reversed(chain) if x.get("clickable") == "true"), None)
            if owner is not None:
                key = owner["bounds"]
                if key not in seen:
                    seen.add(key)
                    out.append({"bounds": list(bounds_of_xml(owner)),
                                "enabled": owner.get("enabled") == "true",
                                "desc": owner.get("content-desc"),
                                "label": a.get("text") or a.get("content-desc")})
        for kid in node:
            walk(kid, stack + [node])

    walk(ET.parse(xml_path).getroot(), [])
    return out


def stage_up(cmd, args):
    root = Path(args.root or f"/tmp/history-reach-r1-hub-{int(time.time())}")
    port = args.port or free_port()
    hub = Hub(root, port)
    pid = hub.start_detached()
    log(f"隔离 hub pid={pid} port={port} root={root}")
    fx = subprocess.run([sys.executable, str(HERE / "fixtures.py"), "--dir", str(root / "sessions"),
                         "--cwd", str(root / "ws")], capture_output=True, text=True, timeout=120)
    if fx.returncode != 0:
        raise RuntimeError(f"夹具生成失败：{fx.stderr[-500:]}")
    for line in fx.stdout.strip().splitlines():
        log("  夹具 " + line)
    # 夹具落盘后 hub 的扫描缓存（CACHE_TTL）可能要等；直接打一次 /v1/sessions 确认四条都在
    time.sleep(1.5)
    sids = {s["id"] for s in hub.request("GET", "/v1/sessions?limit=50")["sessions"]}
    missing = {"hr1-a", "hr1-b", "hr1-c", "hr1-d"} - sids
    if missing:
        raise RuntimeError(f"hub 没扫到夹具：缺 {sorted(missing)}（已有 {sorted(sids)}）")
    install_and_pair(cmd, hub, port, root)


def stage_resume(cmd, args):
    """接着用**上一轮已经起好的**隔离 hub（state.json 的 root/port），只重装 APK + 重配对。

    上一轮被网关断流杀掉时 hub 仍活着（pid 在 <root>/hub.pid），夹具也已落盘；
    重起一份会换端口、还要重造夹具，没必要。"""
    st = state()
    root, port = Path(st["root"]), st["port"]
    hub = Hub(root, port)
    hub.token = (root / "config/token").read_text().strip()
    sids = {s["id"] for s in hub.request("GET", "/v1/sessions?limit=50")["sessions"]}
    missing = {"hr1-a", "hr1-b", "hr1-c", "hr1-d"} - sids
    if missing:
        raise RuntimeError(f"沿用 hub {root}:{port} 但缺夹具 {sorted(missing)}（已有 {sorted(sids)}）")
    log(f"沿用隔离 hub pid={(root / 'hub.pid').read_text().strip()} port={port} root={root}")
    install_and_pair(cmd, hub, port, root)


def state():
    return json.loads(STATE.read_text())


def measure_and_record(png, tag):
    out = subprocess.run([sys.executable, str(HERE / "measure.py"), str(png)],
                         capture_output=True, text=True, timeout=120)
    log(out.stdout.strip() or out.stderr.strip())
    (HERE / f"{tag}-measure.json").write_text(out.stdout, encoding="utf-8")
    return json.loads(out.stdout) if out.returncode == 0 else {}


def stage_short(cmd, args):
    """① 短会话（2 轮 / 4 条 / 4 刻度）块高像素读数。"""
    if not open_session(cmd, "HR1-A"):
        record("① 打开短会话", "FAIL", "抽屉里找不到 HR1-A 两轮短会话")
        return
    # 短会话 4 条消息撑到 2 屏：底部看到的是尾部（HR1A001），首条要往上滑才有。
    wait_for(cmd, lambda u: "HR1A001" in ui_text(u), 40, "短会话尾部（HR1A001）出现")
    cmd.atouch("wait-still", "--timeout", "3", timeout=30)
    n = cmd.screencap(HERE / "r1-01-short-block.png")
    dump(cmd, HERE / "r1-01-short-block.xml")
    record("① 短会话截图（首帧）", "PASS", f"r1-01-short-block.png ({n} B)")
    m = measure_and_record(HERE / "r1-01-short-block.png", "r1-01")
    if m and "error" not in m:
        ratio = m["blockRatioPct"]
        record("① 块高 ≤ 轨道 20%（贴底）", "PASS" if ratio <= 20.0 else "FAIL",
               f"block={m['blockPx']}px（{m['blockDp']}dp） rail={m['railPx']}px = {ratio}% "
               f"（改前应 ≈55%；96dp@530dpi 上限=318px）")
    else:
        record("① 块高像素读数", "FAIL", f"量不到：{m.get('error') if m else 'measure.py 失败'}")

    # 第二个读数：往更早方向滑一段再量一次 —— 内容变了、块长应不变（块高与滚动位置无关）。
    for _ in range(4):
        cmd.atouch("fling", "600", "700", "600", "2000", "--velocity", "3000", timeout=30)
        time.sleep(0.4)
    cmd.atouch("wait-still", "--timeout", "4", timeout=40)
    cmd.screencap(HERE / "r1-01b-short-block-scrolled.png")
    dump(cmd, HERE / "r1-01b-short-block-scrolled.xml")
    m2 = measure_and_record(HERE / "r1-01b-short-block-scrolled.png", "r1-01b")
    if m2 and "error" not in m2:
        record("① 块高 ≤ 轨道 20%（滚动后第二帧）", "PASS" if m2["blockRatioPct"] <= 20.0 else "FAIL",
               f"block={m2['blockPx']}px rail={m2['railPx']}px = {m2['blockRatioPct']}%；"
               f"块顶={m2['blockTop']} 轨道顶={m2['railTop']}（4 个刻度全可见 ⇒ 窗口贴轨顶）")
    else:
        record("① 块高像素读数（贴顶）", "FAIL", f"量不到：{m2.get('error') if m2 else 'measure.py 失败'}")


def measure_png(png):
    out = subprocess.run([sys.executable, str(HERE / "measure.py"), str(png)],
                         capture_output=True, text=True, timeout=120)
    try:
        return json.loads(out.stdout)
    except Exception:  # noqa: BLE001
        return {}


def fixture_fingerprint(sid):
    """夹具文件指纹（pi attach 会重写会话文件，指纹变了就说明 marks 会过期）。"""
    import hashlib
    f = Path(state()["root"]) / "sessions" / f"{sid}.jsonl"
    try:
        b = f.read_bytes()
    except OSError:
        return "缺失"
    return f"size={len(b)} md5={hashlib.md5(b).hexdigest()[:12]}"


def stage_long(cmd, args):
    """② 长会话（120 轮 / 240 条）拖滑块到轨顶。"""
    log(f"  hr1-c.jsonl 开场指纹：{fixture_fingerprint('hr1-c')}")
    if not open_session(cmd, "HR1-C"):
        record("② 打开长会话", "FAIL", "抽屉里找不到 HR1-C 一百二十轮")
        return
    # pi 第一次 attach 会把夹具文件重写成自己的 entryId 链（真机实测：第一次的 /marks 立刻过期，
    # 拖拽会得到「该检查点已不存在」）。所以开一次让它落定，再从抽屉重开一次拿一致的 marks。
    time.sleep(3.0)
    if not open_session(cmd, "HR1-C"):
        record("② 重开长会话", "FAIL", "第二次打开 HR1-C 失败")
        return
    time.sleep(2.0)
    wait_for(cmd, lambda u: "HR1" in ui_text(u), 60, "长会话消息出现")
    got, tries = scroll_to_tail(cmd, "HR1A119")
    if not got:
        record("② 长会话尾部锚点", "FAIL", f"fling {tries} 次仍看不到 HR1A119")
        return
    log(f"  长会话尾部锚点：fling {tries} 次")
    cmd.atouch("wait-still", "--timeout", "3", timeout=30)
    cmd.screencap(HERE / "r1-02-long-before.png")
    dump(cmd, HERE / "r1-02-long-before.xml")
    before = cmd.ui()
    before_txt = ui_text(before)
    geo = measure_png(HERE / "r1-02-long-before.png")
    (HERE / "r1-02-measure.json").write_text(json.dumps(geo, ensure_ascii=False), encoding="utf-8")
    if not geo or "error" in geo:
        record("② 拖前基线", "FAIL", f"量不到进度条几何：{geo.get('error')}")
        return
    record("② 拖前基线", "PASS",
           f"尾部 HR1A119 可见={'HR1A119' in before_txt} 首条 HR1Q000 可见={'HR1Q000' in before_txt} "
           f"「↑ 最早」={'在' if find(before, '↑ 最早') else '不在'}；"
           f"块 {geo['blockPx']}px 贴轨底（轨道 {geo['railTop']}..{geo['railBottom']}）")

    # 拖到轨顶：手指必须落在**轨道内**（railTop..railBottom；上一版从 0.92*屏高 起手，落到输入栏里，
    # 手势被输入栏吃掉 ⇒ 实测什么都没发生）。18dp 命中区 = 右缘 1140..1200，轨道中心 x ≈ 1170。
    # 夹具被 pi attach 重写过时第一次拖会得到「该检查点已不存在」（marks 过期），App 会自动重拉刻度再重试。
    x = geo["railX"]
    y0 = (geo["blockTop"] + geo["blockBottom"]) // 2
    y1 = geo["railTop"] + 3
    landed_ok = False
    for attempt in range(3):
        cmd.atouch("swipe", x, y0, x, y1, "--ms", "900", "--hold-before", "400", timeout=60)
        time.sleep(1.5 if attempt == 0 else 3.0)
        try:
            wait_for(cmd, lambda u: "HR1Q000" in ui_text(u) or "HR1A000" in ui_text(u), 25,
                     "拖到轨顶后落在最旧")
            landed_ok = True
            break
        except RuntimeError:
            log(f"  第 {attempt + 1} 次拖到轨顶未落到最旧，重试（marks 可能刚被刷新）")
            g = measure_png(HERE / "r1-03-long-dragged-top.png") if attempt else geo
            ui = cmd.ui()
            if "该检查点已不存在" in ui_text(ui) and "error" not in (g or {}):
                y0 = (g["blockTop"] + g["blockBottom"]) // 2
                y1 = g["railTop"] + 3
    cmd.atouch("wait-still", "--timeout", "4", timeout=40)
    cmd.screencap(HERE / "r1-03-long-dragged-top.png")
    dump(cmd, HERE / "r1-03-long-dragged-top.xml")
    top = cmd.ui()
    txt = ui_text(top)
    g2 = measure_png(HERE / "r1-03-long-dragged-top.png")
    record("② 拖到轨顶后落在最旧", "PASS" if "HR1Q000" in txt else "FAIL",
           f"拖 ({x},{y0})→({x},{y1})（{attempt + 1} 次）；HR1Q000 可见={'HR1Q000' in txt}；"
           f"HR1A119 可见={'HR1A119' in txt}；块顶={g2.get('blockTop')} 轨道顶={geo['railTop']}；"
           f"界面非空={len(txt.strip()) > 20}")

    log(f"  hr1-c.jsonl 拖后指纹：{fixture_fingerprint('hr1-c')}")

    # 反向滚回底部：连续向「更新」方向 fling（手势上滑 = 内容向更近处走），断言尾部锚点可见。
    got_bottom, flings = scroll_to_tail(cmd, "HR1A119", tries=40)
    cmd.atouch("wait-still", "--timeout", "4", timeout=40)
    cmd.screencap(HERE / "r1-04-long-back-to-bottom.png")
    dump(cmd, HERE / "r1-04-long-back-to-bottom.xml")
    back = cmd.ui()
    record("② 能反向滚回底部", "PASS" if got_bottom else "FAIL",
           f"fling {flings} 次后 HR1A119 可见={'HR1A119' in ui_text(back)}；"
           f"「↑ 最早」={'在' if find(back, '↑ 最早') else '不在'}")

    # ③ 拖到顶后点「↑ 最早」→ 到第 0 问。
    btn = find(back, "↑ 最早")
    if btn is None:
        record("② 拖后「↑ 最早」+ 点一下到第 0 问", "SKIP",
               "拖到轨顶后「↑ 最早」不在（按钮判据 historyTruncated 已被 around 页 hasOlder=false 置假）")
        return
    cmd.tap(*btn["center"])
    time.sleep(4.0)
    cmd.atouch("wait-still", "--timeout", "4", timeout=40)
    cmd.screencap(HERE / "r1-05-long-oldest-tap.png")
    dump(cmd, HERE / "r1-05-long-oldest-tap.xml")
    after = cmd.ui()
    at = ui_text(after)
    landed = first_marker(after)
    ok = "HR1Q000" in at
    short_by = ""
    if not ok:
        seen, n = count_flings_to(cmd, "HR1Q000", tries=30)
        short_by = f"落地后还差 {n} 次 fling（{'到' if seen else '仍未到'}）才见 HR1Q000"
        cmd.screencap(HERE / "r1-05b-long-oldest-after-flings.png")
    record("② 点「↑ 最早」到第 0 问", "PASS" if ok else "FAIL",
           f"落地时屏幕最上 = {landed}；HR1Q000 可见={ok}；列表非空={len(at.strip()) > 20}"
           + (f"；{short_by}" if short_by else ""))


def stage_mid(cmd, args):
    """③(短) 八轮会话（80 条，首屏被截断）点「↑ 最早」。"""
    if not open_session(cmd, "HR1-B"):
        record("③ 打开中会话", "FAIL", "抽屉里找不到 HR1-B 八轮中会话")
        return
    wait_for(cmd, lambda u: "HR1" in ui_text(u), 40, "中会话消息出现")
    got, tries = scroll_to_tail(cmd, "HR1A007-8")
    log(f"  中会话尾部锚点：fling {tries} 次 got={got}")
    cmd.atouch("wait-still", "--timeout", "3", timeout=30)
    cmd.screencap(HERE / "r1-06-mid-before.png")
    dump(cmd, HERE / "r1-06-mid-before.xml")
    before = cmd.ui()
    btns = oldest_buttons(before)
    record("③ 「↑ 最早」唯一入口", "PASS" if len(btns) == 1 else "FAIL",
           f"atouch 簇 {len(btns)} 颗：{[{'text': g['text'], 'desc': g['desc'], 'enabled': g['enabled']} for g in btns]}；"
           f"uiautomator XML {xml_oldest_buttons(HERE / 'r1-06-mid-before.xml')}")
    btn = find(before, "↑ 最早")
    record("③ 中会话基线", "PASS",
           f"「↑ 最早」={'在' if btn else '不在'}；HR1Q000 可见={'HR1Q000' in ui_text(before)}")
    if btn is None:
        record("③ 点「↑ 最早」到开头", "SKIP", "首屏未截断或按钮未出现，无法点")
        return
    cmd.tap(*btn["center"])
    time.sleep(3.5)
    cmd.atouch("wait-still", "--timeout", "4", timeout=40)
    cmd.screencap(HERE / "r1-07-mid-oldest-tap.png")
    dump(cmd, HERE / "r1-07-mid-oldest-tap.xml")
    after = cmd.ui()
    at = ui_text(after)
    landed = first_marker(after)
    ok = "HR1Q000" in at
    extra = ""
    if not ok:
        seen, n = count_flings_to(cmd, "HR1Q000", tries=12)
        extra = f"落地后还差 {n} 次 fling（{'到' if seen else '仍未到'}）才见 HR1Q000"
    record("③ 点「↑ 最早」到第 0 问", "PASS" if ok else "FAIL",
           f"落地时屏幕最上 = {landed}；HR1Q000 可见={ok}；列表非空={len(at.strip()) > 20}；"
           f"按钮消失={'↑ 最早' not in at}" + (f"；{extra}" if extra else ""))


def stage_over(cmd, args):
    """③(超门) 1300 条会话点「↑ 最早」→ 只出说明条，不跳。"""
    if not open_session(cmd, "HR1-D"):
        record("③ 打开超门会话", "FAIL", "抽屉里找不到 HR1-D 超门1300条")
        return
    wait_for(cmd, lambda u: "HR1D" in ui_text(u), 60, "超门会话消息出现")
    got, tries = scroll_to_tail(cmd, "HR1DA0649", tries=20)
    log(f"  超门会话尾部锚点：fling {tries} 次 got={got}")
    cmd.atouch("wait-still", "--timeout", "3", timeout=30)
    before = cmd.ui()
    btns = oldest_buttons(before)
    btn = find(before, "↑ 最早")
    record("③ 超门基线", "PASS", f"「↑ 最早」={'在' if btn else '不在'}；"
           f"{len(btns)} 颗={[{'text': g['text'], 'desc': g['desc'], 'enabled': g['enabled']} for g in btns]}")
    if btn is None:
        record("③ 超门只出说明条", "SKIP", "按钮未出现（historyTruncated 未置位）")
        record("③ 超门按钮禁用 + 唯一入口", "SKIP", "按钮未出现")
        return
    cmd.tap(*btn["center"])
    time.sleep(2.5)
    cmd.screencap(HERE / "r1-08-over-gate-banner.png")
    dump(cmd, HERE / "r1-08-over-gate-banner.xml")
    after = cmd.ui()
    at = ui_text(after)
    gate = "不能一次全量放到手机上" in at
    jumped = "HR1DQ0000" in at
    # 超门结论只在**第一次点完之后**才知道（负缓存）：第一次点会真发一次 /history?limit=0、
    # 被拒后把说明写进快照，按钮就变成「↑ 最早（会话过长）」且置灰。所以禁用读数取在点完这一帧。
    btns2 = oldest_buttons(after)
    xml_btns = xml_oldest_buttons(HERE / "r1-08-over-gate-banner.xml")
    record("③ 超门按钮禁用 + 唯一入口",
           "PASS" if len(xml_btns) == 1 and xml_btns[0]["enabled"] is False
           and len(btns2) <= 1 else "FAIL",
           f"uiautomator XML：{len(xml_btns)} 颗 {xml_btns}；atouch 簇 {len(btns2)} 颗 "
           f"{[g['text'] or g['desc'] for g in btns2]}")
    record("③ 超门只出说明条", "PASS" if gate and not jumped else "FAIL",
           f"说明条={'在' if gate else '不在'}；跳到第 0 问={jumped}；"
           f"片段={[l for l in at.splitlines() if '不能一次全量' in l][:1]}")


def stage_longbtn(cmd, args):
    """② 第三分项：长会话（240 条 / 首屏被截断）底端点一次「↑ 最早」→ 落到第 0 问。

    和 `long` 的区别：`long` 的拖滑块会把全量拉下来（`historyTruncated` 随后置假 ⇒ 按钮消失，
    这时没有按钮可点，属正常态）；这里先把 App 的历史缓存删掉再开，回到「首屏截断」的初始态，
    才测得到按钮这条路 —— P1（全量页 sessionRaw 顺序）修的就是它。
    """
    cmd.adb("shell", "run-as", PKG, "rm", "-rf", "files/history-cache")
    cmd.adb("shell", "am", "force-stop", PKG)
    time.sleep(1.5)
    if not ensure_front(cmd):
        raise RuntimeError("App 不在前台：" + current_focus(cmd))
    if not open_session(cmd, "HR1-C"):
        record("② 按钮 打开长会话", "FAIL", "抽屉里找不到 HR1-C 一百二十轮")
        return
    wait_for(cmd, lambda u: "HR1" in ui_text(u), 60, "长会话消息出现")
    time.sleep(2.5)
    got, tries = scroll_to_tail(cmd, "HR1A119")
    if not got:
        record("② 按钮 尾部锚点", "FAIL", f"fling {tries} 次仍看不到 HR1A119")
        return
    cmd.atouch("wait-still", "--timeout", "3", timeout=30)
    cmd.screencap(HERE / "r1-09-long-btn-before.png")
    dump(cmd, HERE / "r1-09-long-btn-before.xml")
    before = cmd.ui()
    btn = find(before, "↑ 最早")
    record("② 按钮 基线（截断态·尾部）", "PASS" if btn else "FAIL",
           f"「↑ 最早」={'在' if btn else '不在'}；HR1Q000 可见={'HR1Q000' in ui_text(before)}；"
           f"缓存已清 + 冷启；fling {tries} 次到底部")
    if btn is None:
        record("② 「↑ 最早」一次到第 0 问（截断态）", "SKIP", "截断态下按钮没出现")
        return
    cmd.tap(*btn["center"])
    time.sleep(4.0)
    cmd.atouch("wait-still", "--timeout", "4", timeout=40)
    cmd.screencap(HERE / "r1-10-long-btn-oldest.png")
    dump(cmd, HERE / "r1-10-long-btn-oldest.xml")
    after = cmd.ui()
    at = ui_text(after)
    landed = [t.split()[0] for t in at.splitlines() if t.startswith("HR1")]
    ok = "HR1Q000" in at
    extra = ""
    if not ok:
        seen, n = count_flings_to(cmd, "HR1Q000", tries=30)
        extra = f"；落地后还差 {n} 次 fling（{'到' if seen else '仍未到'}）才见 HR1Q000"
        cmd.screencap(HERE / "r1-10b-long-btn-after-flings.png")
    record("② 「↑ 最早」一次到第 0 问（截断态）", "PASS" if ok else "FAIL",
           f"点一次后屏幕上的 HR1 条目={landed[:8]}；HR1Q000 可见={ok}；"
           f"列表非空={len(at.strip()) > 20}" + extra)


def stage_diag(cmd, args):
    """诊断：点「↑ 最早」前后逐帧取景 + 读 debug 版 ScrollTrace（TAG=PiScrollR2）。"""
    if not open_session(cmd, "HR1-C"):
        record("诊断 打开长会话", "FAIL", "抽屉里找不到 HR1-C")
        return
    wait_for(cmd, lambda u: "HR1" in ui_text(u), 60, "消息出现")
    got, tries = scroll_to_tail(cmd, "HR1A119")
    log(f"  尾部锚点：fling {tries} 次 got={got}")
    cmd.atouch("wait-still", "--timeout", "3", timeout=30)
    before = cmd.ui()
    record("诊断 基线", "PASS", "HR1A119=" + str("HR1A119" in ui_text(before)) +
           " ↑最早=" + str(find(before, "↑ 最早") is not None))
    cmd.adb("logcat", "-c")
    cmd.tap(*find(before, "↑ 最早")["center"])
    for i, wait in enumerate((0.5, 1.0, 2.0, 4.0)):
        time.sleep(wait)
        ui = cmd.ui()
        ts = [t.split(" ")[0] for t in ui_text(ui).splitlines() if t.startswith("HR1")]
        log(f"  t+{sum((0.5, 1.0, 2.0, 4.0)[:i+1]):.1f}s: {ts[:6]}")
        cmd.screencap(HERE / f"r1-diag-{i}.png")
    rc, out, _ = cmd.adb("logcat", "-d", "-s", "PiScrollR2", timeout=60)
    (HERE / "r1-diag.log").write_text(out, encoding="utf-8")
    lines = [l for l in out.splitlines() if "DISPLAY" in l or "ANCHOR" in l or "PAGE" in l]
    log("  ScrollTrace:\n" + "\n".join(lines[-25:]))
    record("诊断 logcat", "PASS", f"PiScrollR2 {len(out.splitlines())} 行 → r1-diag.log")


def stage_down(cmd, args):
    st = state()
    cmd.adb("reverse", "--remove", f"tcp:{st['port']}")
    cmd.adb("shell", "am", "force-stop", PKG)
    pid = Hub(Path(st["root"]), st["port"]).stop_detached()
    record("收尾", "PASS", f"reverse tcp:{st['port']} 已移除；隔离 hub pid={pid} 已停；"
                            f"临时根保留 {st['root']}")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--serial", default=os.environ.get("PI_ADB_SERIAL") or "MDX5T20730009849")
    ap.add_argument("--stage", default="all",
                    choices=["up", "resume", "short", "long", "longbtn", "mid", "over", "down", "diag", "all"])
    ap.add_argument("--root", default=None)
    ap.add_argument("--port", type=int, default=0)
    args = ap.parse_args()
    if not APK.exists():
        log(f"SKIP：debug APK 不存在（{APK}）")
        return 77
    cmd = Cmd(args.serial)
    rc, out, _ = cmd.adb("get-state", timeout=15)
    if rc != 0 or "device" not in out:
        log(f"SKIP：设备 {args.serial} 不在位")
        return 77
    try:
        if args.stage in ("up", "all"):
            stage_up(cmd, args)
        if args.stage == "resume":
            stage_resume(cmd, args)
        if args.stage in ("short", "all"):
            stage_short(cmd, args)
        if args.stage in ("long", "all"):
            stage_long(cmd, args)
        if args.stage == "longbtn":
            stage_longbtn(cmd, args)
        # 每条 stage 之间把 App 拉回前台（上一步可能留在别的会话里）
        if args.stage in ("mid", "all") and ensure_front(cmd):
            stage_mid(cmd, args)
        if args.stage in ("over", "all") and ensure_front(cmd):
            stage_over(cmd, args)
        if args.stage == "diag":
            stage_diag(cmd, args)
    except Exception as e:  # noqa: BLE001
        record("流程中断", "FAIL", str(e))
        try:
            cmd.screencap(HERE / "r1-99-failure.png")
            dump(cmd, HERE / "r1-99-failure.xml")
        except Exception:  # noqa: BLE001
            pass
    finally:
        if args.stage == "down":
            stage_down(cmd, args)
        log("\n== 汇总 ==")
        for key, verdict, reading in RESULTS:
            log(f"{verdict}\t{key}\t{reading}")
        if args.stage == "down":
            return 0
    return 0 if all(v != "FAIL" for _, v, _ in RESULTS) else 1


if __name__ == "__main__":
    sys.exit(main())
