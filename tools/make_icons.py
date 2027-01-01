"""產生 app 圖示與通知列圖示的 PNG。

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

BACKGROUND = (0x24, 0x30, 0x3C)
ACCENT = (0xFF, 0x8A, 0x00)
WHITE = (0xFF, 0xFF, 0xFF)


def in_rounded_square(x, y, radius):
    """(x, y) 在 0..1 的單位正方形內，且不在圓角外。"""
    if not (0 <= x <= 1 and 0 <= y <= 1):
        return False
    cx = min(max(x, radius), 1 - radius)
    cy = min(max(y, radius), 1 - radius)
    return (x - cx) ** 2 + (y - cy) ** 2 <= radius**2


def in_play_triangle(x, y, left, right, half_height):
    """尖端朝右的三角形，垂直置中。"""
    if not (left <= x <= right):
        return False
    return abs(y - 0.5) <= half_height * (right - x) / (right - left)


def launcher_pixel(x, y):
    if not in_rounded_square(x, y, 0.2):
        return None
    if in_play_triangle(x, y, 0.36, 0.74, 0.24):
        return ACCENT
    return BACKGROUND


def notification_pixel(x, y):
    # 通知列圖示只看透明度，一律用白色
    return WHITE if in_play_triangle(x, y, 0.25, 0.83, 0.34) else None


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
        write_png(folder / "ic_stat_playing.png", round(24 * scale), notification_pixel)


if __name__ == "__main__":
    main()
