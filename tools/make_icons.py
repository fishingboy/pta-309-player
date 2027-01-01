"""產生 app 圖示的 PNG。

API 17 不支援向量圖與自適應圖示，只能放各密度的點陣圖。
只用 Python 標準函式庫，改了圖示的畫法之後重新執行：

    python tools/make_icons.py
"""

import struct
import zlib
from pathlib import Path

RES = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "res"
DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0}
SUPERSAMPLE = 4

BACKGROUND = (0x18, 0x20, 0x28)
RING = (0x2E, 0x9B, 0xFF)
LETTERS = (0xF2, 0xF2, 0xF2)

# 圓框：圓心在正中，這是線條中心的半徑與線寬
RING_RADIUS = 0.375
RING_WIDTH = 0.0625

# 字母用多邊形畫，不依賴字型，座標是 0..1 的單位正方形
LETTER_L = [(0.285, 0.375), (0.360, 0.375), (0.360, 0.560), (0.465, 0.560), (0.465, 0.625), (0.285, 0.625)]
LETTER_K_STEM = [(0.495, 0.375), (0.570, 0.375), (0.570, 0.625), (0.495, 0.625)]
LETTER_K_UPPER = [(0.570, 0.470), (0.635, 0.375), (0.722, 0.375), (0.570, 0.590)]
LETTER_K_LOWER = [(0.598, 0.528), (0.648, 0.468), (0.735, 0.625), (0.648, 0.625)]
LETTER_SHAPES = [LETTER_L, LETTER_K_STEM, LETTER_K_UPPER, LETTER_K_LOWER]


def in_rounded_square(x, y, radius):
    """(x, y) 在 0..1 的單位正方形內，且不在圓角外。"""
    if not (0 <= x <= 1 and 0 <= y <= 1):
        return False
    cx = min(max(x, radius), 1 - radius)
    cy = min(max(y, radius), 1 - radius)
    return (x - cx) ** 2 + (y - cy) ** 2 <= radius**2


def in_polygon(x, y, points):
    """射線法：從 (x, y) 往右的射線穿過邊的次數是奇數就在裡面。"""
    inside = False
    for (x1, y1), (x2, y2) in zip(points, points[1:] + points[:1]):
        if (y1 > y) != (y2 > y) and x < x1 + (y - y1) * (x2 - x1) / (y2 - y1):
            inside = not inside
    return inside


def in_ring(x, y):
    distance = ((x - 0.5) ** 2 + (y - 0.5) ** 2) ** 0.5
    return abs(distance - RING_RADIUS) <= RING_WIDTH / 2


def launcher_pixel(x, y):
    """深色圓角方塊，中間是藍色圓框包著白色的 LK。"""
    if not in_rounded_square(x, y, 0.2):
        return None
    if any(in_polygon(x, y, shape) for shape in LETTER_SHAPES):
        return LETTERS
    if in_ring(x, y):
        return RING
    return BACKGROUND


def render(size, pixel_at):
    """回傳 size×size 的 RGBA 位元組，用超取樣做出平滑的邊緣。"""
    rows = bytearray()
    samples = SUPERSAMPLE * SUPERSAMPLE
    for py in range(size):
        rows.append(0)  # 每列開頭的 PNG filter type
        for px in range(size):
            r = g = b = covered = 0
            for sy in range(SUPERSAMPLE):
                for sx in range(SUPERSAMPLE):
                    x = (px + (sx + 0.5) / SUPERSAMPLE) / size
                    y = (py + (sy + 0.5) / SUPERSAMPLE) / size
                    color = pixel_at(x, y)
                    if color is not None:
                        r += color[0]
                        g += color[1]
                        b += color[2]
                        covered += 1
            if covered:
                rows += bytes((r // covered, g // covered, b // covered, 255 * covered // samples))
            else:
                rows += b"\x00\x00\x00\x00"
    return bytes(rows)


def write_png(path, size, pixel_at):
    def chunk(kind, data):
        body = kind + data
        return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body))

    header = struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0)
    png = (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", header)
        + chunk(b"IDAT", zlib.compress(render(size, pixel_at), 9))
        + chunk(b"IEND", b"")
    )
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(png)
    print(f"{path.relative_to(RES.parent.parent.parent.parent)}  {size}x{size}")


def main():
    for name, scale in DENSITIES.items():
        folder = RES / f"drawable-{name}"
        write_png(folder / "ic_launcher.png", round(48 * scale), launcher_pixel)


if __name__ == "__main__":
    main()
