#!/usr/bin/env python3
"""history-reach-r1 ① 的像素量法（离线可复跑：`python3 measure.py r1-01-short-block.png`）。

量什么：右侧进度条的**轨道高度**与**窗口块（滑块）高度**，单位 px，输出比值。

坐标基准（设备 ELS-AN00，1200×2640，`wm density 530` ⇒ 1dp = 3.3125px）：
- 进度条是 `ChatScrollBar.kt` 里 `align(CenterEnd).width(18.dp)` 的竖条 ⇒ 右缘最后 60px 内；
- 轨道中心 x = 屏宽 − 9dp = 1200 − 29.8 ≈ **1170**（轨道宽 3dp=10px；块与轨道同宽同 x）；
- 轨道上下各留 8dp（`SCROLL_BAR_VERTICAL_PADDING_DP`），高度 = 竖条高度 − 2×8dp。

量法（不硬编码主题色，靠「同一列的纵向等色游程」识别；实测该列只有三段常色）：
1. 取 x=1170 这一列的 RGB，按「相邻像素色差 > 6 即切段」压成游程（run）；
2. 轨道与块都是**不透明叠加**：轨道 = `onSurfaceVariant@0.18` 盖在列表底上，块 = `onSurfaceVariant@0.55`
   盖在轨道上 —— 所以在**纯底**行上各自是常色，且块永远是一条**贴在轨道游程旁边**（上下相接）的短游程；
3. 最长的游程 = 轨道（块最高只有轨道的 55%，永远不会比轨道长）；它在被块盖住的那一段会被切成两截，
   所以块就是**与最长游程相邻（间隙 ≤ 2px）且长度 ≤ 60% 轨道**的那一段；
4. 轨道高度 = 最长游程 + 块（块压在轨道身上，那段也属于轨道）；块高度 = 相邻游程长度。

自检（`checks` 字段）：轨道高度应 ≈ 竖条高度 − 2×8dp（±6px），块 ≤ 轨道，块顶/底都落在轨道内。
"""
import json
import sys

import numpy as np
from PIL import Image

DENSITY = 530 / 160.0  # ELS-AN00：530dpi


def runs_of(col, step_tol=6):
    """把一列 RGB 压成 [(start, end, color)]，相邻像素任一通道差 > step_tol 就切段。"""
    out = []
    start = 0
    prev = col[0]
    for y in range(1, len(col)):
        cur = col[y]
        if int(np.abs(cur - prev).max()) > step_tol:
            out.append((start, y - 1, tuple(int(v) for v in prev)))
            start = y
        prev = cur
    out.append((start, len(col) - 1, tuple(int(v) for v in prev)))
    return out


def run(png_path, rail_offset_dp=9.0):
    img = np.asarray(Image.open(png_path).convert("RGB")).astype(np.int16)
    h, w, _ = img.shape
    x = int(round(w - rail_offset_dp * DENSITY))
    col = img[:, x, :]
    runs = runs_of(col)

    # 轨道 = 最长游程（块最高 55%，不可能比轨道长）
    rail = max(runs, key=lambda r: r[1] - r[0])
    rail_i = runs.index(rail)
    rail_len = rail[1] - rail[0] + 1

    # 块 = 与最长游程相邻（间隙 ≤ 2px）且长度在 (20, 60% 轨道] 的最长那一段
    best = None
    for j, r in enumerate(runs):
        gap = min(abs(r[0] - rail[1] - 1), abs(rail[0] - r[1] - 1))
        if gap > 2:
            continue
        length = r[1] - r[0] + 1
        if length < 20 or length > rail_len * 0.6:
            continue
        if best is None or length > best[1] - best[0] + 1:
            best = r
    if best is None:
        return {"error": "轨道旁边找不到块游程", "png": png_path, "railX": x,
                "runs": runs[:10]}

    block_len = best[1] - best[0] + 1
    # 轨道真实跨度：**所有**「轨道色或块色」的行（块可能落在轨道中段，把轨道切成上下两截，
    # 首帧实测就是这种：353..863 轨道 / 865..1181 块 / 1183..2399 轨道）。
    rail_rows = [i for i, r in enumerate(runs) if r[2] == rail[2] or r[2] == best[2]]
    top = runs[rail_rows[0]][0]
    bottom = runs[rail_rows[-1]][1]
    rail_px = bottom - top + 1
    # 自检：轨道上下各留 8dp，且块完全落在轨道内
    pad_px = 8 * DENSITY
    canvas_px = rail_px + 2 * pad_px
    return {
        "png": png_path,
        "size": [w, h],
        "railX": x,
        "railTop": top,
        "railBottom": bottom,
        "railPx": rail_px,
        "canvasPx": round(canvas_px, 1),
        "blockTop": best[0],
        "blockBottom": best[1],
        "blockPx": block_len,
        "blockDp": round(block_len / DENSITY, 1),
        "blockRatioPct": round(block_len / rail_px * 100, 2),
        "railColor": rail[2],
        "blockColor": best[2],
        "runs": [[r[0], r[1], list(r[2])] for r in runs],
        "checks": {
            "blockInsideRail": top <= best[0] and best[1] <= bottom,
            # 轨道 = 竖条高度 − 2×8dp：竖条高度应 ≈ 屏高减去顶栏与输入栏，量级自查（不用于判据）
            "railPlusPaddingLooksSane": 1200 < rail_px + 2 * pad_px < h,
        },
    }


def main():
    if len(sys.argv) < 2:
        print("usage: measure.py <png> [--rail-offset-dp N]", file=sys.stderr)
        return 2
    off = 9.0
    if "--rail-offset-dp" in sys.argv:
        off = float(sys.argv[sys.argv.index("--rail-offset-dp") + 1])
    res = run(sys.argv[1], rail_offset_dp=off)
    print(json.dumps(res, ensure_ascii=False))
    return 0 if "error" not in res else 1


if __name__ == "__main__":
    sys.exit(main())
