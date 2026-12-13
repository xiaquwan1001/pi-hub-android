#!/usr/bin/env python3
"""history-reach-r1 真机取证用的**隔离夹具会话**（只写临时 hub 的 session 目录，不碰真实会话库）。

会话文件格式与服务端 `src/sessions-index.mjs#parseHistoryText` 对齐：每行一条
`{"type":"message","id":<entryId>,"message":{"role":..,"content":[{"type":"text","text":..}]}}`，
另加一条 `{"type":"session",...}`（id/cwd）与一条 `{"type":"session_info","name":..}`（列表标题）。

四个夹具（文本里的 `HR1Q000` / `HR1A119` 这类 token 是 UI 断言的锚点，唯一且可 grep）：

| 文件 | 轮数 | 消息条数 | marks | 用途 |
|---|---|---|---|---|
| HR1-A 两轮短会话 | 2 | 4 | 4 | 滑块块高像素上限（≤3 轮，改前块高恒为轨道 55%） |
| HR1-B 八轮中会话 | 8 | 80 | 16 | 「↑ 最早」一次到开头（>60 条 ⇒ 首屏被截断） |
| HR1-C 一百二十轮 | 120 | 240 | 240 | 拖滑块到轨顶不丢中间段（≥200 条） |
| HR1-D 超门1300条 | 650 | 1300 | 1300 | 超门说明条（`FULL_MAX_ENTRIES=1200`） |

用法：`python3 fixtures.py --dir <hub>/sessions --cwd <ws>`（幂等：已存在则覆盖）。
"""
import argparse
import json
import os


def msg_line(entry_id, role, text, ts):
    rec = {
        "type": "message",
        "id": entry_id,
        "timestamp": ts,
        "message": {"role": role, "content": [{"type": "text", "text": text}], "timestamp": ts},
    }
    return json.dumps(rec, ensure_ascii=False)


def write_session(path, sid, cwd, name, turns):
    """turns = [[(role, text), ...], ...]；entryId = `<sid>-e<n>`。"""
    lines = [
        json.dumps({"type": "session", "id": sid, "cwd": cwd, "timestamp": "2026-12-13T10:00:00.000Z"},
                   ensure_ascii=False),
        json.dumps({"type": "session_info", "name": name}, ensure_ascii=False),
    ]
    n = 0
    for turn in turns:
        for role, text in turn:
            lines.append(msg_line(f"{sid}-e{n:04d}", role, text,
                                  f"2026-12-13T10:{(n // 60) % 60:02d}:{n % 60:02d}.000Z"))
            n += 1
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")
    return n


def body(tag, lines=6):
    return "\n".join(f"{tag} 第 {i} 行正文，用来把这条消息撑到两屏以上。" for i in range(lines))


def build(dir_path, cwd):
    os.makedirs(dir_path, exist_ok=True)
    made = []

    # A：两轮（4 条消息，4 个刻度）—— 块高像素闸的靶子。
    a_turns = [
        [("user", "HR1Q000 这是短会话的第一问（只有两条，滑块块高上限就靠这一个夹具看）"),
         ("assistant", "HR1A000 第一答。\n" + body("A000"))],
        [("user", "HR1Q001 这是短会话的第二问"),
         ("assistant", "HR1A001 第二答。\n" + body("A001"))],
    ]
    made.append(("hr1-a", "HR1-A 两轮短会话", write_session(
        os.path.join(dir_path, "hr1-a.jsonl"), "hr1-a", cwd, "HR1-A 两轮短会话", a_turns)))

    # B：八轮（80 条 > 一页 60 ⇒ 首屏截断，「↑ 最早」可见）。
    b_turns = []
    for t in range(8):
        turn = [("user", f"HR1Q{t:03d} 中会话第 {t} 问")]
        for k in range(9):
            turn.append(("assistant", f"HR1A{t:03d}-{k} 第 {t} 轮第 {k} 段。\n" + body(f"A{t:03d}-{k}", 3)))
        b_turns.append(turn)
    made.append(("hr1-b", "HR1-B 八轮中会话", write_session(
        os.path.join(dir_path, "hr1-b.jsonl"), "hr1-b", cwd, "HR1-B 八轮中会话", b_turns)))

    # C：一百二十轮（240 条 ≥200）—— 拖到轨顶不丢中间段。
    c_turns = []
    for t in range(120):
        c_turns.append([("user", f"HR1Q{t:03d} 长会话第 {t} 问"),
                        ("assistant", f"HR1A{t:03d} 长会话第 {t} 答。\n" + body(f"A{t:03d}", 2))])
    made.append(("hr1-c", "HR1-C 一百二十轮", write_session(
        os.path.join(dir_path, "hr1-c.jsonl"), "hr1-c", cwd, "HR1-C 一百二十轮", c_turns)))

    # D：超门（1300 条 > FULL_MAX_ENTRIES=1200；正文刻意极短，体积门不过、条数门过）。
    d_turns = []
    for t in range(650):
        d_turns.append([("user", f"HR1DQ{t:04d}"), ("assistant", f"HR1DA{t:04d}")])
    made.append(("hr1-d", "HR1-D 超门1300条", write_session(
        os.path.join(dir_path, "hr1-d.jsonl"), "hr1-d", cwd, "HR1-D 超门1300条", d_turns)))

    return made


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--dir", required=True)
    ap.add_argument("--cwd", required=True)
    args = ap.parse_args()
    for sid, name, n in build(args.dir, args.cwd):
        print(f"{sid}\t{n} 条消息\t{name}")


if __name__ == "__main__":
    main()
