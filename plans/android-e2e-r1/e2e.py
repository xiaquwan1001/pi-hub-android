#!/usr/bin/env python3
"""pi-hub 真机端到端（android-e2e-r1）。

一条命令跑完「配对码 → 连 hub → 新建会话 → 收到流式增量 → 停止 → 重连 since 去重」，
全部对着**隔离的临时 hub**（临时 config / upload / session 目录 + 非 6768 端口），
不碰生产 hub、不碰真实会话库；设备侧通过 `adb reverse` 连回环端口。

用法（推荐用同目录 run.sh，它会先拿 dev-lease + 构建）：
    python3 e2e.py --serial MDX5T20730009849 [--keep] [--skip-build-check]

退出码：0=PASS / 1=FAIL / 2=用法错误 / 77=环境前提缺失（无设备/无 atouch/APK 不存在）。

落地判据（为什么不选 androidTest）见同目录 README.md。
"""
import argparse
import json
import os
import re
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent
ANDROID = HERE.parents[1]          # …/pi-hub-android
SUITE = HERE.parents[2]            # …/pi-hub-suite
HUB = SUITE / "pi-hub"
APK = ANDROID / "app/build/outputs/apk/debug/app-debug.apk"
PKG = "dev.pi.hub"

FAILS = []
STEPS = []


def log(msg):
    print(msg, flush=True)


def ok(name, detail=""):
    STEPS.append((name, True, detail))
    log(f"PASS {name}" + (f" — {detail}" if detail else ""))


def bad(name, detail=""):
    STEPS.append((name, False, detail))
    log(f"FAIL {name}" + (f" — {detail}" if detail else ""))


def need(cond, name, detail=""):
    if cond:
        ok(name, detail)
    else:
        bad(name, detail)
    return cond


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
        rc, out, err = self.atouch("tap", int(x), int(y), timeout=30)
        if rc != 0:
            raise RuntimeError(f"tap failed: {err[-200:]}")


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


def wait_for(cmd, pred, timeout, what, interval=0.45, guard=True):
    """轮询 UI 直到 pred 成立。

    guard=True 时每次先看前台：不是 dev.pi.hub 就 `ensure_front` 后重试。
    这既挡住别的 lane 抢焦点，也挡住「进程被系统/清理动作收走后界面消失」——
    否则后面所有断言都会在错误窗口上做（真机实测：`pm clear` 后首次启动曾出现）。
    """
    end = time.time() + timeout
    last = None
    while time.time() < end:
        if guard and not focus_is_ours(current_focus(cmd)):
            ensure_front(cmd)
            time.sleep(0.4)
            continue
        try:
            last = cmd.ui()
        except Exception as e:  # noqa: BLE001
            last = None
            _ = e
        if last is not None and pred(last):
            return last
        time.sleep(interval)
    raise RuntimeError(f"等待超时（{timeout}s）：{what}；前台={current_focus(cmd)}")


def tap_label(cmd, text, *, cls=None, exact=False, timeout=10):
    ui = wait_for(cmd, lambda u: find(u, text, cls=cls, exact=exact) is not None, timeout, f"出现 {text!r}")
    n = find(ui, text, cls=cls, exact=exact)
    cx, cy = n["center"]
    cmd.tap(cx, cy)
    return n


def edit_texts(ui):
    return [n for n in nodes_flat(ui) if (n.get("cls") or "").endswith("EditText")]


def clear_and_type(cmd, field_node, value, expect=None):
    """点字段 → 清空 → 输入，并回读校验（模态框/焦点丢失时重试一次）。"""
    expect = expect or (str(value)[:12] if value else "")
    for attempt in range(2):
        cmd.tap(*field_node["center"])
        time.sleep(0.25)
        cmd.adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
        for _ in range(64):
            cmd.adb("shell", "input", "keyevent", "KEYCODE_DEL")
        if value:
            # `input text` 只吃 ASCII；空格用 %s。本测试的提示词刻意保持 ASCII。
            cmd.adb("shell", "input", "text", str(value).replace(" ", "%s"))
        time.sleep(0.3)
        ui = cmd.ui()
        if any(expect in (n.get("text") or "") for n in edit_texts(ui)):
            return True
        # 输入没落到字段：多半是模态框把点击吃了；关掉再试
        if not dismiss_dialogs(cmd):
            time.sleep(0.4)
        ui = cmd.ui()
        cands = [n for n in edit_texts(ui) if n["bounds"] != field_node["bounds"]]
        if cands:
            field_node = cands[0]
    return False


# ------------------------------- hub 侧 -------------------------------


class Hub:
    def __init__(self, root, port):
        self.root = Path(root)
        self.port = port
        self.proc = None
        self.token = None
        self.env = {
            **os.environ,
            "PI_HUB_CONFIG_DIR": str(self.root / "config"),
            "PI_HUB_UPLOAD_DIR": str(self.root / "uploads"),
            "PI_CODING_AGENT_SESSION_DIR": str(self.root / "sessions"),
            "PI_HUB_HOST": "127.0.0.1",
            "PI_HUB_PORT": str(port),
            "PI_HUB_WEB": "off",
        }

    def start(self):
        for d in ("config", "uploads", "sessions", "ws"):
            (self.root / d).mkdir(parents=True, exist_ok=True)
        logf = open(self.root / "hub.log", "w")
        self.proc = subprocess.Popen(
            ["node", str(HUB / "bin/pi-hub.mjs"), "serve"],
            cwd=str(HUB), env=self.env, stdout=logf, stderr=subprocess.STDOUT,
        )
        end = time.time() + 20
        token_file = self.root / "config/token"
        while time.time() < end:
            if token_file.exists() and token_file.read_text().strip():
                break
            time.sleep(0.2)
        else:
            raise RuntimeError("hub 20s 内没起来（无 token 文件）；见 %s/hub.log" % self.root)
        self.token = token_file.read_text().strip()
        while time.time() < end:
            try:
                self.request("GET", "/v1/health")
                break
            except Exception:  # noqa: BLE001
                time.sleep(0.3)
        else:
            raise RuntimeError("hub 20s 内没应答 /v1/health；见 %s/hub.log" % self.root)
        return self

    def stop(self):
        if not self.proc:
            return
        try:
            self.proc.send_signal(signal.SIGTERM)
            self.proc.wait(timeout=8)
        except Exception:  # noqa: BLE001
            try:
                self.proc.kill()
            except Exception:  # noqa: BLE001
                pass
        self.proc = None

    def cli(self, *args):
        p = subprocess.run(
            ["node", str(HUB / "bin/pi-hub.mjs"), *args],
            cwd=str(HUB), env=self.env, capture_output=True, text=True, timeout=30,
        )
        if p.returncode != 0:
            raise RuntimeError(f"pi-hub {' '.join(args)} rc={p.returncode}: {p.stderr[-400:]}")
        return p.stdout

    def pair_code(self):
        out = self.cli("token", "--pair")
        m = re.search(r"\b(\d{6})\b", out)
        if not m:
            raise RuntimeError(f"配对码解析失败：{out!r}")
        return m.group(1)

    def request(self, method, path, body=None, auth=True, timeout=10):
        data = None if body is None else json.dumps(body).encode()
        req = urllib.request.Request(f"http://127.0.0.1:{self.port}{path}", data=data, method=method)
        if auth and self.token:
            req.add_header("Authorization", f"Bearer {self.token}")
        if data is not None:
            req.add_header("Content-Type", "application/json")
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return json.loads(r.read().decode() or "{}")

    def live_sessions(self):
        return self.request("GET", "/v1/sessions?live=1")["sessions"]

    def wait_live(self, pred, timeout=30):
        end = time.time() + timeout
        while time.time() < end:
            for s in self.live_sessions():
                if pred(s):
                    return s
            time.sleep(0.2)
        raise RuntimeError("等待 live 会话超时")


class SseCapture(threading.Thread):
    """收集一条 SSE 连接里的 data 帧（含 seq），供流式/去重断言。"""

    def __init__(self, hub, sid, since=0):
        super().__init__(daemon=True)
        self.hub, self.sid, self.since = hub, sid, since
        self.frames = []
        self.errors = []
        self.stopped = False

    def run(self):
        url = f"http://127.0.0.1:{self.hub.port}/v1/sessions/{self.sid}/events?since={self.since}"
        req = urllib.request.Request(url)
        req.add_header("Authorization", f"Bearer {self.hub.token}")
        try:
            # 读超时给足一整轮：socket timeout 一到 http.client 会把这个 response 标死
            # （再读就是 "cannot read from timed out object"），不能靠 continue 续读。
            with urllib.request.urlopen(req, timeout=300) as r:
                while not self.stopped:
                    try:
                        raw = r.readline()
                    except (socket.timeout, TimeoutError):
                        continue
                    if not raw:
                        break
                    line = raw.decode().strip()
                    if not line.startswith("data:"):
                        continue
                    try:
                        self.frames.append(json.loads(line[5:].strip()))
                    except json.JSONDecodeError:
                        pass
        except Exception as e:  # noqa: BLE001
            if not self.stopped:
                self.errors.append(str(e))

    def wait_frame(self, pred, timeout=120):
        end = time.time() + timeout
        while time.time() < end:
            for f in self.frames:
                if pred(f):
                    return f
            time.sleep(0.2)
        return None

    def stop(self):
        self.stopped = True


# ------------------------------- 设备侧 -------------------------------


def device_alive(cmd):
    rc, out, _ = cmd.adb("get-state", timeout=15)
    return rc == 0 and "device" in out


def current_focus(cmd):
    rc, out, _ = cmd.adb("shell", "dumpsys", "window")
    for line in out.splitlines():
        if "mCurrentFocus=" in line:
            return line.strip()
    return ""


def focus_is_ours(focus):
    """前台属于本 App（含 Compose 的弹出式窗口）才不抢；别的包/无焦点才重新拉起。"""
    if PKG in focus:
        return True
    if "弹出式窗口" in focus or "Popup" in focus:
        return True
    return False


def ensure_front(cmd, tries=5):
    for _ in range(tries):
        cmd.adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
        cmd.adb("shell", "wm", "dismiss-keyguard")
        cmd.adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
        time.sleep(0.9)
        focus = current_focus(cmd)
        if PKG in focus:
            return True
        time.sleep(0.6)
    return False


def wake_and_launch(cmd):
    cmd.adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    cmd.adb("shell", "input", "swipe", "600", "2100", "600", "500", "150")
    cmd.adb("shell", "am", "force-stop", PKG)
    ok_front = ensure_front(cmd)
    return ok_front


def ime_snapshot(cmd):
    _, out, _ = cmd.adb("shell", "settings", "get", "secure", "enabled_input_methods")
    return out.strip()


def ime_disable(cmd, original):
    for ime in [x for x in original.split(":") if x.strip()]:
        cmd.adb("shell", "ime", "disable", ime.strip())
    return original


def ime_restore(cmd, original):
    if original:
        cmd.adb("shell", "settings", "put", "secure", "enabled_input_methods", original)


def dismiss_dialogs(cmd):
    """关掉首启/版本提示这类模态框（`pm clear` 后首次启动必弹「已更新到 vX」）。"""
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


def pair_and_connect(cmd, url, code):
    time.sleep(2.0)
    for _ in range(3):
        if not dismiss_dialogs(cmd):
            break
    # URL 输入框 = 第一个 EditText
    ui = wait_for(cmd, lambda u: len([n for n in nodes_flat(u) if (n.get("cls") or "").endswith("EditText")]) >= 1,
                  20, "首连页 URL 输入框")
    url_field = [n for n in nodes_flat(ui) if (n.get("cls") or "").endswith("EditText")][0]
    clear_and_type(cmd, url_field, url)
    # 配对码输入框 = 按屏幕纵向排序的**第二个** EditText。
    # 不能按「6 位配对码」定位：上方提示段落里也有这四个字，会点到提示文本（真机踩过）。
    ui = wait_for(cmd, lambda u: len(edit_texts(u)) >= 2, 10, "配对码输入框")
    fields = sorted(edit_texts(ui), key=lambda n: n["bounds"][1])
    code_field = fields[1]
    need(clear_and_type(cmd, code_field, code), "输入配对码")

    def is_main(u):
        return (find(u, "新对话") is not None or find(u, "会话列表") is not None
                or find(u, "有什么可以帮您的？") is not None)

    def pairing_done(u):
        return find(u, "已配对") is not None or is_main(u)

    tapped = False
    for _ in range(2):
        dismiss_dialogs(cmd)
        ui = cmd.ui()
        if is_main(ui):
            return  # 配对成功后 app 可能自动建档并直接进主界面
        btn = find(ui, "配对", exact=True)
        if btn is None:
            ui = wait_for(cmd, lambda u: is_main(u) or find(u, "配对", exact=True) is not None,
                          10, "配对按钮或主界面")
            if is_main(ui):
                return
            btn = find(ui, "配对", exact=True)
        cmd.tap(*btn["center"])
        tapped = True
        try:
            ui = wait_for(cmd, pairing_done, 25, "配对完成")
            break
        except RuntimeError:
            continue
    if not tapped:
        raise RuntimeError("没找到配对按钮")
    ui = cmd.ui()
    if not is_main(ui):
        # 已配对但还没进主界面：点「连接」
        tap_label(cmd, "连接", exact=True)
        wait_for(cmd, is_main, 25, "进入主界面")


def pick_workspace(cmd, ws):
    tap_label(cmd, "新对话")
    time.sleep(0.6)
    tap_label(cmd, "切换工作目录")
    tap_label(cmd, "手动输入路径")
    ui = wait_for(cmd, lambda u: find(u, "切换工作目录") is not None and
                 len([n for n in nodes_flat(u) if (n.get("cls") or "").endswith("EditText")]) >= 1,
                 10, "工作目录输入框")
    fields = [n for n in nodes_flat(ui) if (n.get("cls") or "").endswith("EditText")]
    clear_and_type(cmd, fields[-1], ws)
    tap_label(cmd, "切换", exact=True)
    time.sleep(0.6)


def send_prompt(cmd, text):
    ui = wait_for(cmd, lambda u: find(u, "给 Pi 发送消息") is not None or len(edit_texts(u)) > 0,
                  15, "输入框（给 Pi 发送消息）")
    node = find(ui, "给 Pi 发送消息")
    if node is None:
        # 占位符被聚焦态/草稿藏起来时，取屏上最靠下的 EditText（输入栏在底部）
        node = sorted(edit_texts(ui), key=lambda n: n["bounds"][1])[-1]
    cmd.tap(*node["center"])
    time.sleep(0.2)
    cmd.adb("shell", "input", "text", text.replace(" ", "%s"))
    time.sleep(0.3)
    # exact：不能按子串匹配——「运行中发送方式：排队」也含「发送」，先点到它就没发出去（真机踩过）
    tap_label(cmd, "发送", exact=True)


def ui_text(ui):
    return "\n".join(label(n) for n in nodes_flat(ui) if label(n))


def scroll_to_bottom(cmd, times=3):
    for _ in range(times):
        cmd.atouch("fling", "600", "2000", "600", "700", "--velocity", "5000", timeout=30)
    cmd.atouch("wait-still", "--timeout", "4", timeout=30)


def count_text(ui, needle):
    return sum(1 for n in nodes_flat(ui) if needle in label(n))


def free_port():
    s = socket.socket()
    s.bind(("127.0.0.1", 0))
    p = s.getsockname()[1]
    s.close()
    return p


# ------------------------------- 主流程 -------------------------------


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--serial", default=os.environ.get("PI_ADB_SERIAL") or os.environ.get("SERIAL"))
    ap.add_argument("--port", type=int, default=0, help="隔离 hub 端口（0=自动挑空闲口）")
    ap.add_argument("--keep", action="store_true", help="保留临时目录与现场（截图/日志）")
    ap.add_argument("--skip-apk-check", action="store_true")
    ap.add_argument("--root", default=None, help="隔离 hub 的临时根（默认 mktemp）")
    args = ap.parse_args()
    if not args.serial:
        log("用法错误：缺 --serial（或 PI_ADB_SERIAL）")
        return 2
    if not APK.exists() and not args.skip_apk_check:
        log(f"SKIP 77：debug APK 不存在（{APK}）；先构建")
        return 77
    cmd = Cmd(args.serial)
    if not device_alive(cmd):
        log(f"SKIP 77：设备 {args.serial} 不在位（adb devices）")
        return 77
    rc, _, _ = cmd.run(["which", "atouch"], timeout=10)
    if rc != 0:
        log("SKIP 77：atouch 不在 PATH")
        return 77

    root = Path(args.root) if args.root else Path(tempfile.mkdtemp(prefix="pi-hub-e2e-"))
    port = args.port or free_port()
    hub = Hub(root, port)
    original_ime = None
    screens = root / "shots"
    screens.mkdir(parents=True, exist_ok=True)
    sse = None
    try:
        hub.start()
        ok("hub 隔离启动", f"port={port} root={root}")
        code = hub.pair_code()
        ok("配对码生成", f"code={code}")

        rc, out, err = cmd.adb("reverse", f"tcp:{port}", f"tcp:{port}")
        need(rc == 0, "adb reverse 回环端口", out.strip() or err.strip())

        if not args.skip_apk_check:
            # 设备上可能是 CI 签名的 release 包：debug 签名不同，必须卸载旧包再装（数据随 pm clear 一并清）。
            cmd.adb("uninstall", PKG, timeout=120)
            rc, out, err = cmd.adb("install", "-r", str(APK), timeout=180)
            tail = (out.strip() + "\n" + err.strip()).strip().splitlines()
            need(rc == 0 and any("Success" in x for x in tail), "安装 debug APK", tail[-1] if tail else "")

        original_ime = ime_snapshot(cmd)
        ime_disable(cmd, original_ime)
        cmd.adb("shell", "pm", "clear", PKG)
        if not wake_and_launch(cmd):
            bad("App 回到前台", current_focus(cmd))
            cmd.atouch("shot", str(screens / "00-launch-failed.png"), timeout=60)
            raise RuntimeError("app 启动后 5 次尝试仍不在前台（可能被别的 lane 抢焦点）")
        ok("App 回到前台", current_focus(cmd))
        for _ in range(3):
            if not dismiss_dialogs(cmd):
                break

        url = f"http://127.0.0.1:{port}"
        try:
            pair_and_connect(cmd, url, code)
            ok("真机配对 + 连接", f"{url} · code={code}")
        finally:
            cmd.atouch("shot", str(screens / "01-connected.png"), timeout=60)

        ws = str(root / "ws")
        pick_workspace(cmd, ws)
        ok("新建会话窗口 + 选定工作区", ws)

        # ---- 第一轮：流式增量 ----
        # marker 刻意**不**逐字出现在用户消息里（会话标题 = 首条用户消息），
        # 这样重启后 UI 里出现 marker 只可能来自助手回答，计数才有判别力。
        marker = "PIHUBE2EOK"
        send_prompt(cmd, "Join the strings PIHUB and E2EOK with no separator, output only that.")
        # 新建会话刚出现时可能还没开始跑：取最新一条 cwd=ws 的会话
        live = hub.wait_live(lambda s: s.get("cwd") == ws, timeout=30)
        sid = live["id"]
        ok("会话已创建", f"id={sid}")
        sse = SseCapture(hub, sid, since=0)
        sse.start()
        f = sse.wait_frame(lambda e: e.get("type") == "text_delta"
                           or (e.get("type") == "assistant_message" and (e.get("text") or e.get("message"))),
                           timeout=150)
        types = sorted({e.get("type") for e in sse.frames})
        need(f is not None, "SSE 收到流式增量", f"frames={len(sse.frames)} types={types} errors={sse.errors[:1]}")
        # UI：答案可能被思考卡片挤到视口外（uiautomator 默认只列屏内），先滚到底再找
        for _ in range(4):
            scroll_to_bottom(cmd)
            ui = cmd.ui()
            if marker in ui_text(ui):
                break
        need(marker in ui_text(ui), "界面出现助手回答", f"marker={marker}")
        ok("界面收到流式回答", marker)
        endf = sse.wait_frame(lambda e: e.get("type") in ("turn_end", "agent_end"), timeout=90)
        need(endf is not None, "SSE 收到 turn_end/agent_end")
        deltas = [e for e in sse.frames if e.get("type") == "text_delta"]
        seqs = [e.get("seq") for e in sse.frames if isinstance(e.get("seq"), int)]
        need(len(deltas) >= 1, "流式增量 ≥1 帧 text_delta", f"deltas={len(deltas)}")
        need(seqs == sorted(seqs), "SSE seq 单调递增", f"n={len(seqs)}")
        sse.stop()

        # ---- 第二轮：停止 ----
        # 要的是「长到足以在流式中点停止」的回合：让它输出 200 行完整句子（不是数字，避免秒回）。
        send_prompt(cmd, "Write 200 lines. Each line starts with its number, a colon, then the sentence: "
                         "the quick brown fox jumps over the lazy dog")
        sse2 = SseCapture(hub, sid, since=max(seqs) if seqs else 0)
        sse2.start()
        # 停止键只在 streaming 时出现：等它出现就点，不预先 sleep（否则短回合会先结束）
        tap_label(cmd, "停止", exact=True, timeout=90)
        hub.wait_live(lambda s: s["id"] == sid and not s.get("isStreaming") and s.get("status") == "idle", timeout=60)
        ok("停止后会话回到 idle")
        sse2.stop()
        got = sse2.wait_frame(lambda e: e.get("type") in ("text_delta", "thinking_delta", "tool_start",
                                                         "assistant_message", "message_update"), timeout=5)
        need(got is not None, "第二轮开始出增量", f"frames={len(sse2.frames)} types={sorted({e.get('type') for e in sse2.frames})}")
        ok("停止轮 SSE 已记录", f"frames={len(sse2.frames)}")

        # ---- 重连 since 去重（协议层）----
        seqs2 = [e.get("seq") for e in sse2.frames if isinstance(e.get("seq"), int)]
        last_seq = max(seqs + seqs2) if (seqs or seqs2) else 0
        sse3 = SseCapture(hub, sid, since=last_seq)
        sse3.start()
        livef = sse3.wait_frame(lambda e: e.get("type") == "live", timeout=15)
        need(livef is not None, "重连带 since 收到 live 边界帧", json.dumps(livef) if livef else "timeout")
        time.sleep(2.0)
        sse3.stop()
        late = [e for e in sse3.frames if isinstance(e.get("seq"), int) and e["seq"] <= last_seq]
        need(not late, "重连不回放已应用帧（since 去重）", f"late={len(late)} since={last_seq}")

        # ---- 客户端重连：重启 App 后同一条回答不重复 ----
        cmd.adb("shell", "am", "force-stop", PKG)
        if not ensure_front(cmd):
            raise RuntimeError("重启后 app 不在前台（可能被别的 lane 抢焦点）：" + current_focus(cmd))
        wait_for(cmd, lambda u: find(u, "新对话") is not None or find(u, "会话列表") is not None, 30, "App 重启回到主界面")
        for _ in range(3):
            if not dismiss_dialogs(cmd):
                break
        tap_label(cmd, "会话列表")
        time.sleep(1.0)
        # 会话标题 = 首条用户消息（不含连续 marker）；按开头短语找回这条会话
        tap_label(cmd, "Join the strings")
        time.sleep(2.0)
        for _ in range(4):
            scroll_to_bottom(cmd)
            ui = cmd.ui()
            if marker in ui_text(ui):
                break
        n = count_text(ui, marker)
        need(n == 1, "重启后回答不重复（客户端去重）", f"marker 出现 {n} 次")
        cmd.atouch("shot", str(screens / "02-after-reconnect.png"), timeout=60)
    except Exception as e:  # noqa: BLE001
        bad("流程中断", str(e))
        try:
            ui = cmd.ui()
            (screens / "99-failure-ui.json").write_text(json.dumps(ui, ensure_ascii=False, indent=1))
            labels = [label(n) for n in nodes_flat(ui) if label(n)]
            (screens / "99-failure-ui.txt").write_text("\n".join(labels) + "\n")
        except Exception:  # noqa: BLE001
            pass
        try:
            cmd.atouch("shot", str(screens / "99-failure.png"), timeout=60)
        except Exception:  # noqa: BLE001
            pass
    finally:
        if sse:
            sse.stop()
        hub.stop()
        try:
            cmd.adb("reverse", "--remove", f"tcp:{port}")
            cmd.adb("shell", "am", "force-stop", PKG)
        except Exception:  # noqa: BLE001
            pass
        if original_ime is not None:
            ime_restore(cmd, original_ime)
        if args.keep:
            log(f"现场保留：{root}")
        else:
            shutil.rmtree(root, ignore_errors=True)

    total = len(STEPS)
    failed = [s for s in STEPS if not s[1]]
    log(f"\n== android-e2e-r1: {total - len(failed)}/{total} PASS ==")
    if failed:
        for name, _, detail in failed:
            log(f"  FAIL {name} — {detail}")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
