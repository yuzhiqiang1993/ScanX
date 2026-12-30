#!/usr/bin/env python3
"""
Generate localized, high-DPI README screenshots for ScanX 3.0.

Renders 6 core scenarios (home, multi-code, ios-tracking, oned-barcode,
continuous-dedup, generate-logo) for every configured locale (en, zh, ...)
with real scannable QR codes (including ScanX logo overlay) and real Code 128B
barcodes via headless Google Chrome, then downscales cleanly for lightweight Git assets.

Usage:
    python3 scripts/generate-readme-screenshots.py
    python3 scripts/generate-readme-screenshots.py --locales en zh
"""

from __future__ import annotations

import argparse
import base64
import html
import io
import os
import pathlib
import shutil
import subprocess
import tempfile
from typing import Any

import qrcode
from PIL import Image, ImageDraw
from qrcode.constants import ERROR_CORRECT_H

REPO_ROOT = pathlib.Path(__file__).resolve().parent.parent
ICON_PATH = REPO_ROOT / "assets" / "icon.png"
OUT_ROOT = REPO_ROOT / "assets" / "screenshots"

LOGICAL_W = 390
LOGICAL_H = 812
SCALE = 2
FINAL_W = 440

CHROME_CANDIDATES = [
    "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
    "/Applications/Chromium.app/Contents/MacOS/Chromium",
    shutil.which("google-chrome") or "",
    shutil.which("chromium") or "",
]

# ISO/IEC 15417 Code 128 patterns (indices 0..106)
CODE128_PATTERNS = [
    "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312",
    "132212", "221213", "221312", "231212", "112232", "122132", "122231", "113222",
    "123122", "123221", "223211", "221132", "221231", "213212", "223112", "312131",
    "311222", "321122", "321221", "312212", "322112", "322211", "212123", "212321",
    "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
    "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121",
    "313121", "211331", "231131", "213113", "213311", "213131", "311123", "311321",
    "331121", "312113", "312311", "332111", "314111", "221411", "431111", "111224",
    "111422", "121124", "121421", "141122", "141221", "112214", "112412", "122114",
    "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
    "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112",
    "421211", "212141", "214121", "412121", "111143", "111341", "131141", "114113",
    "114311", "411113", "411311", "113141", "114131", "311141", "411131", "211412",
    "211214", "211232", "2331112",
]

LOCALES: dict[str, dict[str, Any]] = {
    "en": {
        "lang": "en",
        "font": '-apple-system, BlinkMacSystemFont, "SF Pro Text", "Helvetica Neue", Arial, sans-serif',
        "home": {
            "start_scan": "Start Scanning",
            "group_scenarios": "Scan Scenarios",
            "group_integration": "Integration & Custom UI",
            "scenarios": [
                ("multi", "Multi-Code Selection", "Freeze frame & tap markers to pick"),
                ("tracking", "iOS Live Tracking", "Maskless preview & floating capsule"),
                ("barcode", "1D Wide Frame", "1080p analysis, portrait & landscape"),
                ("zoom", "Auto-Zoom", "Zoom distant codes, double-tap 1× / 2×"),
            ],
            "integrations": [
                ("layers", "Embedded Continuous Scan", "4 dedup strategies & session reset"),
                ("compose", "Jetpack Compose Native", "CameraXViewfinder & custom overlay slot"),
                ("layers", "Custom Overlay", "Subclass CaptureActivity, no source copy"),
            ],
        },
        "multi": {
            "title": "Scan Code",
            "badge": "Frozen · 3 Codes",
            "card1_tag": "OPEN SOURCE",
            "card1_title": "ScanX 3.0",
            "card2_tag": "WI-FI ACCESS",
            "card2_title": "ScanX-Lab 5G",
            "card3_tag": "ASSET TAG",
            "card3_title": "INV-2026-08",
            "hint": "Found 3 codes, tap a marker to select",
            "rescan": "Scan Again",
        },
        "ios": {
            "badge": "iOS Tracking · Tap to Confirm",
            "card_sub": "ANDROID MULTI-ENGINE SCANNER",
            "card_title": "ScanX 3.0",
            "capsule": "github.com/yuzhiqiang1993/ScanX",
            "hint": "Point camera at a QR code or barcode",
        },
        "oned": {
            "title": "1D Barcode Scan",
            "pkg_title": "PRIORITY EXPRESS",
            "pkg_route": "SFO → NRT · HUB 04",
            "code_text": "SCANX-300-EXP",
            "zoom_pill": "Auto-Zoom · 2.0×",
            "hint": "Align barcode within the wide frame (1080p)",
            "gallery": "Gallery",
            "flash": "Flashlight",
        },
        "continuous": {
            "title": "Continuous Scan",
            "engine": "ZXing-C++",
            "status_live": "Live · 3 unique scanned",
            "scanned_tag": "Scanned",
            "new_tag": "New",
            "dedup_tabs": ["Cooldown", "Session", "Until Gone", "None"],
            "dedup_active": 1,
            "btn_reset": "Reset",
            "btn_pause": "Pause",
            "btn_torch": "Torch",
            "items": [
                ("CODE_128", "TEXT", "PKG-884210-CN", "11ms"),
                ("QR_CODE", "URL", "https://github.com/yuzhiqiang1993/ScanX", "9ms"),
                ("QR_CODE", "WI-FI", "ScanX-Warehouse-5G (WPA2)", "14ms"),
            ],
        },
        "generate": {
            "title": "Generate & Verify",
            "input_label": "URL or text payload",
            "input_value": "https://github.com/yuzhiqiang1993/ScanX",
            "modes": ["QR Code", "With Logo", "CODE_128", "Dual QR"],
            "active_mode": 1,
            "btn_verify": "Verify with Active Engine",
            "meta": "QR_CODE · URL · GALLERY · mlkit · 48ms",
            "content": "https://github.com/yuzhiqiang1993/ScanX",
        },
    },
    "zh": {
        "lang": "zh-CN",
        "font": '-apple-system, BlinkMacSystemFont, "PingFang SC", "Hiragino Sans GB", "Helvetica Neue", sans-serif',
        "home": {
            "start_scan": "开始扫一扫",
            "group_scenarios": "扫码场景",
            "group_integration": "集成与定制",
            "scenarios": [
                ("multi", "多码同屏选择", "同帧识别多个码，冻结画面点圆点选码"),
                ("tracking", "iOS 贴附确认", "无遮罩沉浸预览，贴附四角框后轻触确认"),
                ("barcode", "一维码宽框", "1080p 清晰度，兼容横竖方向条码"),
                ("zoom", "远距离自动变焦", "小码自动拉近放大，支持双击 1× / 2× 切换"),
            ],
            "integrations": [
                ("layers", "内嵌 View 连续扫码", "4 种去重策略热切换与盘点重置"),
                ("compose", "Compose 原生扫码", "CameraXViewfinder 搭配自定义插槽 HUD"),
                ("layers", "自定义覆盖层", "继承 CaptureActivity 替换覆盖层"),
            ],
        },
        "multi": {
            "title": "扫一扫",
            "badge": "已定格 · 3 个码",
            "card1_tag": "开源仓库",
            "card1_title": "ScanX 3.0",
            "card2_tag": "访客 WI-FI",
            "card2_title": "ScanX-Lab 5G",
            "card3_tag": "资产标签",
            "card3_title": "INV-2026-08",
            "hint": "发现 3 个码，轻触圆点选择",
            "rescan": "重新扫描",
        },
        "ios": {
            "badge": "iOS 贴附 · 轻触确认",
            "card_sub": "ANDROID 多引擎扫码框架",
            "card_title": "ScanX 3.0",
            "capsule": "github.com/yuzhiqiang1993/ScanX",
            "hint": "对准二维码或条形码，轻触标点即可确认",
        },
        "oned": {
            "title": "一维码宽框",
            "pkg_title": "极速标快 · 电子面单",
            "pkg_route": "SHANGHAI → BEIJING · 04",
            "code_text": "SCANX-300-EXP",
            "zoom_pill": "自动变焦 · 2.0×",
            "hint": "将一维条码对准宽框（1080p 高清帧）",
            "gallery": "相册",
            "flash": "手电筒",
        },
        "continuous": {
            "title": "内嵌连续扫码",
            "engine": "ZXing-C++",
            "status_live": "实时扫描中 · 已盘点 3 条",
            "scanned_tag": "已扫过",
            "new_tag": "新命中",
            "dedup_tabs": ["冷却 1.5s", "会话唯一", "移出再扫", "不去重"],
            "dedup_active": 1,
            "btn_reset": "清空去重",
            "btn_pause": "暂停",
            "btn_torch": "手电筒",
            "items": [
                ("CODE_128", "单号", "PKG-884210-CN", "11ms"),
                ("QR_CODE", "网址", "https://github.com/yuzhiqiang1993/ScanX", "9ms"),
                ("QR_CODE", "WI-FI", "ScanX-Warehouse-5G (WPA2)", "14ms"),
            ],
        },
        "generate": {
            "title": "生码与多码验码",
            "input_label": "输入网址或任意文本",
            "input_value": "https://github.com/yuzhiqiang1993/ScanX",
            "modes": ["二维码", "带 Logo", "CODE_128", "双码测试图"],
            "active_mode": 1,
            "btn_verify": "用当前引擎验码",
            "meta": "QR_CODE · URL · GALLERY · mlkit · 48ms",
            "content": "https://github.com/yuzhiqiang1993/ScanX",
        },
    },
}


def find_chrome() -> str:
    for path in CHROME_CANDIDATES:
        if path and os.path.isfile(path):
            return path
    raise RuntimeError("Google Chrome or Chromium not found.")


def make_qr_data_uri(
    data: str,
    size_px: int = 320,
    with_logo: bool = False,
    border: int = 2,
    fg: str = "#0F172A",
    bg: str = "#FFFFFF",
) -> str:
    qr = qrcode.QRCode(
        version=None,
        error_correction=ERROR_CORRECT_H,
        box_size=10,
        border=border,
    )
    qr.add_data(data)
    qr.make(fit=True)
    img = qr.make_image(fill_color=fg, back_color=bg).convert("RGBA")
    img = img.resize((size_px, size_px), Image.Resampling.NEAREST)

    if with_logo and ICON_PATH.exists():
        logo_size = int(size_px * 0.23)
        pad = max(6, int(size_px * 0.022))
        box = logo_size + pad * 2
        backing = Image.new("RGBA", (box, box), (0, 0, 0, 0))
        draw = ImageDraw.Draw(backing)
        draw.rounded_rectangle([0, 0, box - 1, box - 1], radius=int(box * 0.24), fill=(255, 255, 255, 255))
        logo = Image.open(ICON_PATH).convert("RGBA").resize((logo_size, logo_size), Image.Resampling.LANCZOS)
        backing.paste(logo, (pad, pad), logo)
        offset = ((size_px - box) // 2, (size_px - box) // 2)
        img.paste(backing, offset, backing)

    buf = io.BytesIO()
    img.save(buf, format="PNG", optimize=True)
    return "data:image/png;base64," + base64.b64encode(buf.getvalue()).decode("ascii")


def make_code128_svg(text: str, height: int = 72, bar_color: str = "#0F172A") -> str:
    codes = [104]  # Start Code B
    for ch in text:
        val = ord(ch) - 32
        if not (0 <= val <= 94):
            raise ValueError(f"Unsupported Code 128B char: {ch!r}")
        codes.append(val)
    checksum = codes[0]
    for idx, code in enumerate(codes[1:], start=1):
        checksum += idx * code
    codes.append(checksum % 103)
    codes.append(106)  # Stop

    bars: list[str] = []
    x = 10  # quiet zone
    for code in codes:
        pattern = CODE128_PATTERNS[code]
        for i, ch_w in enumerate(pattern):
            w = int(ch_w)
            if i % 2 == 0:
                bars.append(f'<rect x="{x}" y="0" width="{w}" height="{height}" fill="{bar_color}"/>')
            x += w
    total_w = x + 10
    return (
        f'<svg viewBox="0 0 {total_w} {height}" width="100%" height="{height}" '
        f'preserveAspectRatio="none" xmlns="http://www.w3.org/2000/svg">{"".join(bars)}</svg>'
    )


def icon_svg(name: str, color: str = "currentColor", size: int = 18) -> str:
    paths = {
        "scan": (
            '<path d="M4 7V5a1 1 0 0 1 1-1h2M17 4h2a1 1 0 0 1 1 1v2M20 17v2a1 1 0 0 1-1 1h-2M7 20H5a1 1 0 0 1-1-1v-2"/>'
            '<line x1="6" y1="12" x2="18" y2="12"/>'
        ),
        "multi": (
            '<rect x="4" y="4" width="6.5" height="6.5" rx="1.4"/>'
            '<rect x="13.5" y="4" width="6.5" height="6.5" rx="1.4"/>'
            '<rect x="4" y="13.5" width="6.5" height="6.5" rx="1.4"/>'
            '<circle cx="16.75" cy="16.75" r="3.2"/>'
        ),
        "tracking": (
            '<path d="M4 8V5.5A1.5 1.5 0 0 1 5.5 4H8M16 4h2.5A1.5 1.5 0 0 1 20 5.5V8M20 16v2.5a1.5 1.5 0 0 1-1.5 1.5H16M8 20H5.5A1.5 1.5 0 0 1 4 18.5V16"/>'
            '<circle cx="12" cy="12" r="2.8"/>'
        ),
        "barcode": (
            '<path d="M4 6v12M7.5 6v12M10.5 6v12M14 6v12M17 6v12M20 6v12"/>'
        ),
        "zoom": (
            '<circle cx="11" cy="11" r="6.5"/><path d="M16 16l4 4M11 8v6M8 11h6"/>'
        ),
        "layers": (
            '<path d="M12 4l8 4.2-8 4.2-8-4.2L12 4z"/><path d="M4 12.2l8 4.2 8-4.2"/><path d="M4 16.2l8 4.2 8-4.2"/>'
        ),
        "compose": (
            '<rect x="4" y="4" width="6.5" height="6.5" rx="1.6"/>'
            '<rect x="13.5" y="4" width="6.5" height="6.5" rx="1.6"/>'
            '<rect x="4" y="13.5" width="6.5" height="6.5" rx="1.6"/>'
            '<rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1.6"/>'
        ),
        "chevron": '<path d="M9 6l6 6-6 6"/>',
        "back": '<path d="M15 5l-7 7 7 7"/>',
        "arrow": '<path d="M5 12h14M13 6l6 6-6 6"/>',
        "flash": '<path d="M13 2L4.5 13H11l-1 9 9.5-11.5H13L13 2z"/>',
        "gallery": (
            '<rect x="3.5" y="4.5" width="17" height="15" rx="2.2"/>'
            '<circle cx="8.8" cy="9.5" r="1.5"/><path d="M4.5 17l4.8-4.8 3.2 3.2 2.4-2.4 4.6 4"/>'
        ),
        "link": '<path d="M10 14l9-9M13 5h6v6M19 14v4a1.5 1.5 0 0 1-1.5 1.5h-11A1.5 1.5 0 0 1 5 18V7.5A1.5 1.5 0 0 1 6.5 6H10"/>',
        "bolt": '<path d="M13 2L4 14h7l-1 8 9-12h-7l1-8z"/>',
    }
    return (
        f'<svg width="{size}" height="{size}" viewBox="0 0 24 24" fill="none" '
        f'stroke="{color}" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">'
        f'{paths[name]}</svg>'
    )


def status_bar_html(dark: bool = False) -> str:
    fg = "#FFFFFF" if dark else "#0F172A"
    sub = "rgba(255,255,255,0.85)" if dark else "#0F172A"
    return f"""
    <div class="status-bar" style="color:{fg};">
      <span class="sb-time">9:41</span>
      <div class="sb-icons">
        <svg width="15" height="11" viewBox="0 0 15 11" fill="{sub}">
          <rect x="0" y="7" width="2.4" height="4" rx="0.7"/>
          <rect x="3.8" y="5" width="2.4" height="6" rx="0.7"/>
          <rect x="7.6" y="2.5" width="2.4" height="8.5" rx="0.7"/>
          <rect x="11.4" y="0" width="2.4" height="11" rx="0.7"/>
        </svg>
        <svg width="15" height="11" viewBox="0 0 16 12" fill="none" stroke="{sub}" stroke-width="1.5" stroke-linecap="round">
          <path d="M1.5 4.2C5.2 0.8 10.8 0.8 14.5 4.2"/>
          <path d="M4.2 7C6.4 5 9.6 5 11.8 7"/>
          <circle cx="8" cy="10" r="1.2" fill="{sub}" stroke="none"/>
        </svg>
        <svg width="23" height="11" viewBox="0 0 24 12" fill="none">
          <rect x="0.8" y="1" width="19.4" height="10" rx="2.6" stroke="{sub}" stroke-width="1.3"/>
          <rect x="2.8" y="3" width="14.2" height="6" rx="1.2" fill="{sub}"/>
          <path d="M21.8 4.2v3.6" stroke="{sub}" stroke-width="1.6" stroke-linecap="round"/>
        </svg>
      </div>
    </div>
    """


def brackets_html(color: str = "#10B981", thickness: int = 3, corner: int = 20, radius: int = 8) -> str:
    return f"""
    <span class="br br-tl" style="border-color:{color};border-width:{thickness}px 0 0 {thickness}px;width:{corner}px;height:{corner}px;border-top-left-radius:{radius}px;"></span>
    <span class="br br-tr" style="border-color:{color};border-width:{thickness}px {thickness}px 0 0;width:{corner}px;height:{corner}px;border-top-right-radius:{radius}px;"></span>
    <span class="br br-bl" style="border-color:{color};border-width:0 0 {thickness}px {thickness}px;width:{corner}px;height:{corner}px;border-bottom-left-radius:{radius}px;"></span>
    <span class="br br-br" style="border-color:{color};border-width:0 {thickness}px {thickness}px 0;width:{corner}px;height:{corner}px;border-bottom-right-radius:{radius}px;"></span>
    """


def base_shell(locale: dict[str, Any], body: str, extra_css: str = "", dark: bool = False) -> str:
    bg = "#0B1117" if dark else "#F4F6F8"
    border = "rgba(255,255,255,0.12)" if dark else "#E2E8F0"
    return f"""<!DOCTYPE html>
<html lang="{locale['lang']}">
<head>
<meta charset="utf-8">
<style>
  * {{ box-sizing: border-box; margin: 0; padding: 0; }}
  html, body {{
    width: {LOGICAL_W}px;
    height: {LOGICAL_H}px;
    overflow: hidden;
    background: transparent;
    font-family: {locale['font']};
    -webkit-font-smoothing: antialiased;
    text-rendering: optimizeLegibility;
  }}
  .screen {{
    position: relative;
    width: {LOGICAL_W}px;
    height: {LOGICAL_H}px;
    border-radius: 30px;
    overflow: hidden;
    background: {bg};
    border: 1px solid {border};
    display: flex;
    flex-direction: column;
  }}
  .status-bar {{
    height: 40px;
    padding: 12px 22px 0;
    display: flex;
    align-items: center;
    justify-content: space-between;
    font-size: 13px;
    font-weight: 600;
    letter-spacing: -0.01em;
    flex-shrink: 0;
    position: relative;
    z-index: 30;
  }}
  .sb-icons {{
    display: flex;
    align-items: center;
    gap: 6px;
  }}
  .home-indicator {{
    position: absolute;
    bottom: 8px;
    left: 50%;
    transform: translateX(-50%);
    width: 118px;
    height: 4px;
    border-radius: 99px;
    background: {'rgba(255,255,255,0.36)' if dark else 'rgba(15,23,42,0.18)'};
    z-index: 40;
  }}
  .br {{ position: absolute; border-style: solid; pointer-events: none; }}
  .br-tl {{ top: 0; left: 0; }}
  .br-tr {{ top: 0; right: 0; }}
  .br-bl {{ bottom: 0; left: 0; }}
  .br-br {{ bottom: 0; right: 0; }}
  {extra_css}
</style>
</head>
<body>
  <div class="screen">
    {status_bar_html(dark=dark)}
    {body}
    <div class="home-indicator"></div>
  </div>
</body>
</html>"""


def render_home(locale: dict[str, Any]) -> str:
    t = locale["home"]

    def build_rows(items: list[tuple[str, str, str]], accent: bool) -> str:
        html_rows = []
        for idx, (ico, title, desc) in enumerate(items):
            sep = '<div class="row-sep"></div>' if idx > 0 else ""
            bg_cls = "ico-accent" if accent else "ico-neutral"
            ico_color = "#047857" if accent else "#334155"
            html_rows.append(
                f"""{sep}
                <div class="route-row">
                  <div class="route-ico {bg_cls}">{icon_svg(ico, ico_color, 18)}</div>
                  <div class="route-copy">
                    <div class="route-title">{html.escape(title)}</div>
                    <div class="route-desc">{html.escape(desc)}</div>
                  </div>
                  <div class="route-chev">{icon_svg("chevron", "#94A3B8", 16)}</div>
                </div>"""
            )
        return "".join(html_rows)

    css = """
    .home-wrap { padding: 10px 18px 20px; display: flex; flex-direction: column; gap: 14px; }
    .hero-head { display: flex; align-items: center; justify-content: space-between; padding: 2px 2px 0; }
    .brand { font-size: 26px; font-weight: 800; color: #0F172A; letter-spacing: -0.03em; }
    .ver-pill { background: #E6F7F1; color: #047857; font-size: 12px; font-weight: 700; padding: 4px 10px; border-radius: 99px; }
    .seg-track { background: #E9EEF4; border-radius: 14px; padding: 4px; display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 2px; }
    .seg-item { text-align: center; padding: 8px 4px; font-size: 12.5px; font-weight: 500; color: #475569; border-radius: 10px; }
    .seg-item.active { background: #FFFFFF; color: #047857; font-weight: 700; box-shadow: 0 1px 3px rgba(15,23,42,0.08); }
    .cta-card { background: #FFFFFF; border-radius: 20px; padding: 12px; box-shadow: 0 1px 2px rgba(15,23,42,0.04); }
    .cta-btn {
      background: #10B981; color: #FFFFFF; border-radius: 14px; height: 50px;
      display: flex; align-items: center; justify-content: center; gap: 8px;
      font-size: 15.5px; font-weight: 700; letter-spacing: -0.01em;
    }
    .sec-title { font-size: 12px; font-weight: 600; color: #64748B; padding: 0 4px; margin-bottom: -6px; }
    .group-card { background: #FFFFFF; border-radius: 18px; padding: 4px 14px; box-shadow: 0 1px 2px rgba(15,23,42,0.04); }
    .route-row { display: flex; align-items: center; gap: 12px; padding: 10px 0; }
    .row-sep { height: 1px; background: #EEF2F6; margin-left: 48px; }
    .route-ico { width: 36px; height: 36px; border-radius: 11px; display: flex; align-items: center; justify-content: center; flex-shrink: 0; }
    .ico-accent { background: #E6F7F1; }
    .ico-neutral { background: #EDF1F5; }
    .route-copy { flex: 1; min-width: 0; }
    .route-title { font-size: 14px; font-weight: 700; color: #0F172A; line-height: 1.25; }
    .route-desc { font-size: 11.5px; color: #64748B; margin-top: 2px; line-height: 1.3; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .route-chev { flex-shrink: 0; display: flex; align-items: center; }
    """
    body = f"""
    <div class="home-wrap">
      <div class="hero-head">
        <div class="brand">ScanX</div>
        <div class="ver-pill">3.0</div>
      </div>
      <div class="seg-track">
        <div class="seg-item active">ZXing-C++</div>
        <div class="seg-item">ML Kit</div>
        <div class="seg-item">ZXing Java</div>
      </div>
      <div class="cta-card">
        <div class="cta-btn">
          {icon_svg("scan", "#FFFFFF", 19)}
          <span>{html.escape(t['start_scan'])}</span>
        </div>
      </div>
      <div class="sec-title">{html.escape(t['group_scenarios'])}</div>
      <div class="group-card">{build_rows(t['scenarios'], accent=True)}</div>
      <div class="sec-title">{html.escape(t['group_integration'])}</div>
      <div class="group-card">{build_rows(t['integrations'], accent=False)}</div>
    </div>
    """
    return base_shell(locale, body, extra_css=css, dark=False)


def render_multi_code(locale: dict[str, Any]) -> str:
    t = locale["multi"]
    qr1 = make_qr_data_uri("https://github.com/yuzhiqiang1993/ScanX", size_px=240, border=1)
    qr2 = make_qr_data_uri("WIFI:T:WPA;S:ScanX-Lab;P:20260300;;", size_px=240, border=1)
    qr3 = make_qr_data_uri("SCANX:ASSET:INV-2026-08", size_px=240, border=1)

    css = """
    .cam-scene {
      position: absolute; inset: 0;
      background:
        radial-gradient(circle at 22% 24%, rgba(56,189,248,0.12), transparent 44%),
        radial-gradient(circle at 78% 72%, rgba(16,185,129,0.14), transparent 48%),
        linear-gradient(155deg, #1E293B 0%, #0F172A 52%, #17212B 100%);
    }
    .desk-grid {
      position: absolute; inset: 0; opacity: 0.14;
      background-image:
        linear-gradient(rgba(255,255,255,0.22) 1px, transparent 1px),
        linear-gradient(90deg, rgba(255,255,255,0.22) 1px, transparent 1px);
      background-size: 32px 32px;
    }
    .frozen-bg-mask {
      position: absolute; inset: 0;
      background: rgba(5, 10, 16, 0.44);
      z-index: 5;
    }
    /* Slot pairs physical QR card + dim cover + pixel-exact tracking overlay */
    .qr-slot {
      position: absolute; z-index: 15;
    }
    .s1 { top: 126px; left: 26px; width: 158px; transform: rotate(-2.5deg); }
    .s2 { top: 242px; right: 24px; width: 160px; transform: rotate(2.6deg); }
    .s3 { top: 428px; left: 48px; width: 154px; transform: rotate(-1.6deg); }

    .qr-card {
      position: relative;
      background: #FFFFFF;
      border-radius: 16px;
      padding: 12px 12px 11px;
      box-shadow: 0 18px 34px rgba(0,0,0,0.45);
      display: flex; flex-direction: column; align-items: center; gap: 8px;
      overflow: hidden;
    }
    .qr-card::after {
      content: "";
      position: absolute; inset: 0;
      background: rgba(6, 12, 20, 0.42);
      pointer-events: none;
      z-index: 2;
    }
    .qr-stage {
      position: relative;
      width: 100%;
      aspect-ratio: 1 / 1;
    }
    .qr-stage img {
      display: block; width: 100%; height: 100%;
      border-radius: 4px;
    }
    .qr-card-meta { width: 100%; text-align: left; }
    .qr-tag { font-size: 8.5px; font-weight: 700; letter-spacing: 0.08em; color: #10B981; }
    .qr-name { font-size: 12px; font-weight: 700; color: #0F172A; margin-top: 1px; }

    /* Overlay sits above card dim mask at exact same coordinates as .qr-stage */
    .marker-overlay {
      position: absolute;
      top: 8px; left: 8px; right: 8px;
      aspect-ratio: 1 / 1;
      z-index: 20;
      pointer-events: none;
    }

    .top-bar {
      position: relative; z-index: 25;
      padding: 10px 18px;
      display: flex; align-items: center; justify-content: space-between;
    }
    .circle-btn {
      width: 36px; height: 36px; border-radius: 99px;
      background: rgba(15,23,42,0.58);
      border: 1px solid rgba(255,255,255,0.14);
      display: flex; align-items: center; justify-content: center;
    }
    .top-pill {
      background: rgba(15,23,42,0.74);
      border: 1px solid rgba(16,185,129,0.45);
      color: #ECFDF5;
      font-size: 12px; font-weight: 600;
      padding: 6px 13px; border-radius: 99px;
      display: flex; align-items: center; gap: 6px;
    }
    .live-dot { width: 7px; height: 7px; border-radius: 99px; background: #10B981; }

    .pulse-ring {
      position: absolute; top: 50%; left: 50%;
      width: 58px; height: 58px;
      transform: translate(-50%, -50%);
      border-radius: 99px;
      background: rgba(16, 185, 129, 0.30);
      border: 1.5px solid rgba(16, 185, 129, 0.55);
    }
    .marker-dot {
      position: absolute; top: 50%; left: 50%;
      width: 38px; height: 38px;
      transform: translate(-50%, -50%);
      border-radius: 99px;
      background: #10B981;
      border: 2.5px solid #FFFFFF;
      box-shadow: 0 6px 18px rgba(16, 185, 129, 0.58);
      display: flex; align-items: center; justify-content: center;
    }
    .bottom-hud {
      position: absolute; left: 0; right: 0; bottom: 36px; z-index: 25;
      display: flex; flex-direction: column; align-items: center; gap: 14px;
      padding: 0 24px;
    }
    .multi-hint {
      color: #FFFFFF; font-size: 13.5px; font-weight: 600;
      text-shadow: 0 2px 10px rgba(0,0,0,0.6);
      text-align: center;
    }
    .rescan-btn {
      background: rgba(30, 41, 59, 0.88);
      border: 1px solid rgba(255,255,255,0.2);
      color: #FFFFFF; font-size: 13.5px; font-weight: 600;
      padding: 10px 28px; border-radius: 99px;
      box-shadow: 0 6px 18px rgba(0,0,0,0.35);
    }
    """

    def slot_html(cls: str, qr_uri: str, tag: str, title: str) -> str:
        return f"""
        <div class="qr-slot {cls}">
          <div class="qr-card">
            <div class="qr-stage"><img src="{qr_uri}" alt="{html.escape(title)}"></div>
            <div class="qr-card-meta">
              <div class="qr-tag">{html.escape(tag)}</div>
              <div class="qr-name">{html.escape(title)}</div>
            </div>
          </div>
          <div class="marker-overlay">
            {brackets_html("#10B981", thickness=3, corner=20, radius=7)}
            <div class="pulse-ring"></div>
            <div class="marker-dot">{icon_svg("arrow", "#FFFFFF", 18)}</div>
          </div>
        </div>
        """

    body = f"""
    <div class="cam-scene">
      <div class="desk-grid"></div>
    </div>
    <div class="frozen-bg-mask"></div>
    <div class="top-bar">
      <div class="circle-btn">{icon_svg("back", "#FFFFFF", 18)}</div>
      <div class="top-pill"><span class="live-dot"></span><span>{html.escape(t['badge'])}</span></div>
      <div style="width:36px;"></div>
    </div>
    {slot_html("s1", qr1, t["card1_tag"], t["card1_title"])}
    {slot_html("s2", qr2, t["card2_tag"], t["card2_title"])}
    {slot_html("s3", qr3, t["card3_tag"], t["card3_title"])}
    <div class="bottom-hud">
      <div class="multi-hint">{html.escape(t['hint'])}</div>
      <div class="rescan-btn">{html.escape(t['rescan'])}</div>
    </div>
    """
    return base_shell(locale, body, extra_css=css, dark=True)


def render_ios_tracking(locale: dict[str, Any]) -> str:
    t = locale["ios"]
    qr = make_qr_data_uri("https://github.com/yuzhiqiang1993/ScanX", size_px=300, border=1)

    css = """
    /* Maskless bright-studio camera feed (iOS Camera feel) */
    .ios-scene {
      position: absolute; inset: 0;
      background:
        radial-gradient(circle at 75% 18%, rgba(255,255,255,0.42), transparent 40%),
        linear-gradient(160deg, #CBD5E1 0%, #94A3B8 48%, #64748B 100%);
    }
    .table-surface {
      position: absolute; left: -30px; right: -30px; bottom: -20px; height: 640px;
      background: linear-gradient(170deg, #E2E8F0 0%, #CBD5E1 55%, #B8C4D4 100%);
      border-top: 1px solid rgba(255,255,255,0.65);
      transform: skewY(-5deg);
    }
    .stand-card {
      position: absolute; top: 186px; left: 50%;
      width: 264px;
      transform: translateX(-50%) rotate(-1.2deg);
      background: #FFFFFF;
      border-radius: 22px;
      padding: 20px 20px 22px;
      box-shadow: 0 24px 50px rgba(15,23,42,0.22), 0 4px 12px rgba(15,23,42,0.08);
      display: flex; flex-direction: column; align-items: center;
    }
    .stand-eyebrow { font-size: 9px; font-weight: 700; letter-spacing: 0.12em; color: #10B981; }
    .stand-title { font-size: 18px; font-weight: 800; color: #0F172A; margin-top: 2px; margin-bottom: 14px; letter-spacing: -0.02em; }
    .stand-qr-wrap { position: relative; padding: 10px; }
    .stand-qr { display: block; width: 176px; height: 176px; border-radius: 4px; }
    .track-inner {
      position: absolute; inset: 2px;
      pointer-events: none;
    }

    .top-bar {
      position: relative; z-index: 25;
      padding: 10px 18px;
      display: flex; align-items: center; justify-content: space-between;
    }
    .glass-circle {
      width: 36px; height: 36px; border-radius: 99px;
      background: rgba(15,23,42,0.52);
      border: 1px solid rgba(255,255,255,0.18);
      display: flex; align-items: center; justify-content: center;
    }
    .top-pill {
      background: rgba(15,23,42,0.62);
      border: 1px solid rgba(255,255,255,0.16);
      color: #FFFFFF; font-size: 11.5px; font-weight: 600;
      padding: 6px 13px; border-radius: 99px;
    }
    /* Floating iOS action capsule from OverlayTrackingRenderer (0xD9111827) */
    .action-capsule {
      position: absolute; top: 486px; left: 50%;
      transform: translateX(-50%);
      z-index: 25;
      background: rgba(17, 24, 39, 0.90);
      border: 1px solid rgba(16, 185, 129, 0.55);
      color: #FFFFFF;
      padding: 10px 16px;
      border-radius: 99px;
      font-size: 12.5px; font-weight: 600;
      white-space: nowrap;
      display: flex; align-items: center; gap: 7px;
      box-shadow: 0 12px 28px rgba(15,23,42,0.34);
    }
    .cap-dot {
      width: 20px; height: 20px; border-radius: 99px;
      background: #10B981;
      display: flex; align-items: center; justify-content: center;
    }
    .bottom-bar {
      position: absolute; left: 0; right: 0; bottom: 38px; z-index: 25;
      display: flex; flex-direction: column; align-items: center; gap: 16px;
      padding: 0 24px;
    }
    .ios-hint {
      background: rgba(15,23,42,0.56);
      color: #FFFFFF; font-size: 12px; font-weight: 500;
      padding: 7px 14px; border-radius: 99px;
      text-align: center;
    }
    .quick-actions { display: flex; gap: 56px; }
    .qa-circle {
      width: 46px; height: 46px; border-radius: 99px;
      background: rgba(15,23,42,0.54);
      border: 1px solid rgba(255,255,255,0.18);
      display: flex; align-items: center; justify-content: center;
    }
    """
    body = f"""
    <div class="ios-scene">
      <div class="table-surface"></div>
      <div class="stand-card">
        <div class="stand-eyebrow">{html.escape(t['card_sub'])}</div>
        <div class="stand-title">{html.escape(t['card_title'])}</div>
        <div class="stand-qr-wrap">
          <img class="stand-qr" src="{qr}" alt="ScanX QR">
          <div class="track-inner">
            {brackets_html("#10B981", thickness=3.5, corner=26, radius=9)}
          </div>
        </div>
      </div>
    </div>
    <div class="top-bar">
      <div class="glass-circle">{icon_svg("back", "#FFFFFF", 18)}</div>
      <div class="top-pill">{html.escape(t['badge'])}</div>
      <div style="width:36px;"></div>
    </div>
    <div class="action-capsule">
      <span class="cap-dot">{icon_svg("link", "#FFFFFF", 12)}</span>
      <span>{html.escape(t['capsule'])}</span>
    </div>
    <div class="bottom-bar">
      <div class="ios-hint">{html.escape(t['hint'])}</div>
      <div class="quick-actions">
        <div class="qa-circle">{icon_svg("gallery", "#FFFFFF", 20)}</div>
        <div class="qa-circle">{icon_svg("flash", "#FFFFFF", 20)}</div>
      </div>
    </div>
    """
    return base_shell(locale, body, extra_css=css, dark=True)


def render_oned_barcode(locale: dict[str, Any]) -> str:
    t = locale["oned"]
    barcode_svg = make_code128_svg(t["code_text"], height=78, bar_color="#0F172A")

    css = """
    .scene-1d {
      position: absolute; inset: 0;
      background: linear-gradient(155deg, #273240 0%, #151E28 100%);
    }
    /* Crisp shipping parcel label positioned behind the wide 2.2:1 viewfinder */
    .parcel-label {
      position: absolute; top: 196px; left: 22px; right: 22px;
      background: #F8FAFC;
      border-radius: 16px;
      padding: 16px 18px 18px;
      box-shadow: 0 24px 50px rgba(0,0,0,0.45);
    }
    .parcel-head {
      display: flex; align-items: center; justify-content: space-between;
      border-bottom: 1.5px solid #0F172A;
      padding-bottom: 10px; margin-bottom: 22px;
    }
    .parcel-brand { font-size: 13px; font-weight: 800; color: #0F172A; letter-spacing: 0.04em; }
    .parcel-route { font-size: 10.5px; font-weight: 600; color: #475569; }
    .barcode-area {
      background: #FFFFFF;
      border-radius: 8px;
      padding: 18px 16px 14px;
      text-align: center;
    }
    .barcode-text {
      margin-top: 8px;
      font-family: ui-monospace, "SF Mono", Menlo, monospace;
      font-size: 12.5px; font-weight: 700; letter-spacing: 0.16em;
      color: #0F172A;
    }
    .parcel-foot {
      margin-top: 22px;
      display: flex; justify-content: space-between;
      font-size: 10px; color: #64748B; font-weight: 600;
    }

    /* Viewfinder cutout using huge box-shadow for razor-sharp 2.2:1 rounded window */
    .vf-window {
      position: absolute;
      top: 262px; left: 28px; width: 334px; height: 148px;
      border-radius: 14px;
      box-shadow: 0 0 0 999px rgba(6, 11, 17, 0.64);
      border: 1px solid rgba(255,255,255,0.22);
      overflow: hidden;
      z-index: 15;
    }
    .vf-corners {
      position: absolute;
      top: 262px; left: 28px; width: 334px; height: 148px;
      z-index: 18;
    }
    .scan-tail {
      position: absolute; left: 10px; right: 10px; top: 22px; height: 48px;
      background: linear-gradient(180deg, rgba(16,185,129,0) 0%, rgba(16,185,129,0.26) 100%);
    }
    .scan-beam {
      position: absolute; left: 10px; right: 10px; top: 70px; height: 2.5px;
      background: linear-gradient(90deg, rgba(16,185,129,0.05) 0%, #34D399 22%, #6EE7B7 50%, #34D399 78%, rgba(16,185,129,0.05) 100%);
      box-shadow: 0 0 12px rgba(16,185,129,0.9), 0 0 24px rgba(16,185,129,0.45);
      border-radius: 99px;
    }

    .top-bar {
      position: relative; z-index: 25;
      padding: 10px 18px;
      display: flex; align-items: center; justify-content: space-between;
    }
    .circle-btn {
      width: 36px; height: 36px; border-radius: 99px;
      background: rgba(15,23,42,0.58);
      border: 1px solid rgba(255,255,255,0.16);
      display: flex; align-items: center; justify-content: center;
    }
    .top-title { color: #FFFFFF; font-size: 15px; font-weight: 700; }

    .mid-meta {
      position: absolute; top: 472px; left: 0; right: 0; z-index: 25;
      display: flex; flex-direction: column; align-items: center; gap: 11px;
      padding: 0 24px;
    }
    .zoom-pill {
      background: rgba(16, 185, 129, 0.22);
      border: 1px solid rgba(52, 211, 153, 0.55);
      color: #D1FAE5;
      font-size: 12px; font-weight: 700;
      padding: 5px 13px; border-radius: 99px;
      display: flex; align-items: center; gap: 5px;
    }
    .hint-1d {
      color: rgba(255,255,255,0.88);
      font-size: 12.5px; font-weight: 500;
      text-align: center;
    }
    .bottom-actions {
      position: absolute; left: 0; right: 0; bottom: 50px; z-index: 25;
      display: flex; justify-content: center; gap: 68px;
    }
    .act-item { display: flex; flex-direction: column; align-items: center; gap: 7px; }
    .act-circle {
      width: 48px; height: 48px; border-radius: 99px;
      background: rgba(255,255,255,0.12);
      border: 1px solid rgba(255,255,255,0.18);
      display: flex; align-items: center; justify-content: center;
    }
    .act-label { color: rgba(255,255,255,0.84); font-size: 11.5px; font-weight: 500; }
    """
    body = f"""
    <div class="scene-1d">
      <div class="parcel-label">
        <div class="parcel-head">
          <div class="parcel-brand">{html.escape(t['pkg_title'])}</div>
          <div class="parcel-route">{html.escape(t['pkg_route'])}</div>
        </div>
        <div class="barcode-area">
          {barcode_svg}
          <div class="barcode-text">{html.escape(t['code_text'])}</div>
        </div>
        <div class="parcel-foot">
          <span>WT 1.4 KG · BAY B2</span>
          <span>1D · HIGH ACCURACY</span>
        </div>
      </div>
    </div>
    <div class="vf-window">
      <div class="scan-tail"></div>
      <div class="scan-beam"></div>
    </div>
    <div class="vf-corners">
      {brackets_html("#10B981", thickness=3.5, corner=24, radius=10)}
    </div>
    <div class="top-bar">
      <div class="circle-btn">{icon_svg("back", "#FFFFFF", 18)}</div>
      <div class="top-title">{html.escape(t['title'])}</div>
      <div style="width:36px;"></div>
    </div>
    <div class="mid-meta">
      <div class="zoom-pill">{icon_svg("bolt", "#6EE7B7", 13)}<span>{html.escape(t['zoom_pill'])}</span></div>
      <div class="hint-1d">{html.escape(t['hint'])}</div>
    </div>
    <div class="bottom-actions">
      <div class="act-item">
        <div class="act-circle">{icon_svg("gallery", "#FFFFFF", 20)}</div>
        <div class="act-label">{html.escape(t['gallery'])}</div>
      </div>
      <div class="act-item">
        <div class="act-circle">{icon_svg("flash", "#FFFFFF", 20)}</div>
        <div class="act-label">{html.escape(t['flash'])}</div>
      </div>
    </div>
    """
    return base_shell(locale, body, extra_css=css, dark=True)


def render_continuous_dedup(locale: dict[str, Any]) -> str:
    t = locale["continuous"]
    qr_new = make_qr_data_uri("PKG-884210-CN", size_px=180, border=1)
    qr_old = make_qr_data_uri("WIFI:T:WPA;S:ScanX-Warehouse-5G;P:12345678;;", size_px=180, border=1)

    tabs_html = "".join(
        f'<div class="d-tab{" active" if i == t["dedup_active"] else ""}">{html.escape(lbl)}</div>'
        for i, lbl in enumerate(t["dedup_tabs"])
    )
    items_html = []
    for idx, (fmt, kind, val, ms) in enumerate(t["items"]):
        items_html.append(
            f"""<div class="log-item">
              <div class="log-idx">{len(t['items']) - idx}</div>
              <div class="log-body">
                <div class="log-meta">
                  <span class="log-chip">{html.escape(fmt)} · {html.escape(kind)}</span>
                  <span class="log-ms">{html.escape(ms)}</span>
                </div>
                <div class="log-val">{html.escape(val)}</div>
              </div>
            </div>"""
        )

    css = """
    .top-nav {
      background: #FFFFFF;
      padding: 6px 16px 10px;
      display: flex; align-items: center; justify-content: space-between;
      border-bottom: 1px solid #EEF2F6;
    }
    .nav-left { display: flex; align-items: center; gap: 8px; }
    .nav-title { font-size: 16px; font-weight: 700; color: #0F172A; }
    .eng-pill { background: #E6F7F1; color: #047857; font-size: 11px; font-weight: 700; padding: 3px 9px; border-radius: 99px; }

    .embed-cam {
      position: relative;
      height: 306px;
      background:
        radial-gradient(circle at 25% 30%, rgba(16,185,129,0.14), transparent 50%),
        linear-gradient(150deg, #1E293B 0%, #0F172A 100%);
      overflow: hidden;
    }
    .cam-pill {
      position: absolute; top: 12px; left: 50%; transform: translateX(-50%);
      background: rgba(15,23,42,0.72);
      border: 1px solid rgba(255,255,255,0.14);
      color: #F8FAFC; font-size: 11.5px; font-weight: 600;
      padding: 5px 12px; border-radius: 99px;
      display: flex; align-items: center; gap: 6px;
      white-space: nowrap; z-index: 15;
    }
    .dot-live { width: 6px; height: 6px; border-radius: 99px; background: #10B981; }

    .mini-pkg {
      position: absolute; background: #FFFFFF; border-radius: 12px; padding: 9px;
      box-shadow: 0 12px 26px rgba(0,0,0,0.38);
    }
    .mini-pkg img { display: block; width: 96px; height: 96px; border-radius: 3px; }
    .pkg-old { top: 82px; left: 36px; transform: rotate(-3deg); opacity: 0.85; }
    .pkg-new { top: 110px; right: 34px; transform: rotate(2.4deg); }

    .trk-old { position: absolute; top: 82px; left: 36px; width: 114px; height: 114px; transform: rotate(-3deg); z-index: 10; }
    .trk-new { position: absolute; top: 110px; right: 34px; width: 114px; height: 114px; transform: rotate(2.4deg); z-index: 10; }
    .trk-badge {
      position: absolute; bottom: -24px; left: 50%; transform: translateX(-50%);
      font-size: 10px; font-weight: 700; padding: 3px 8px; border-radius: 99px; white-space: nowrap;
    }
    .tb-old { background: rgba(71,85,105,0.92); color: #E2E8F0; }
    .tb-new { background: #10B981; color: #FFFFFF; box-shadow: 0 4px 12px rgba(16,185,129,0.45); }

    .ctrl-sheet {
      flex: 1; background: #F4F6F8; padding: 14px 16px 24px;
      display: flex; flex-direction: column; gap: 11px;
    }
    .d-track {
      background: #E7EDF3; border-radius: 12px; padding: 3px;
      display: grid; grid-template-columns: repeat(4, 1fr); gap: 2px;
    }
    .d-tab {
      text-align: center; padding: 7px 2px; font-size: 11px; font-weight: 600;
      color: #475569; border-radius: 9px; white-space: nowrap;
    }
    .d-tab.active { background: #FFFFFF; color: #047857; font-weight: 700; box-shadow: 0 1px 2px rgba(15,23,42,0.08); }
    .btn-row { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; }
    .s-btn {
      background: #FFFFFF; border: 1px solid #E5EAF0; border-radius: 11px;
      height: 36px; display: flex; align-items: center; justify-content: center;
      font-size: 12px; font-weight: 600; color: #0F172A;
    }
    .log-list { display: flex; flex-direction: column; gap: 8px; }
    .log-item {
      background: #FFFFFF; border-radius: 13px; padding: 9px 11px;
      display: flex; align-items: center; gap: 10px;
      box-shadow: 0 1px 2px rgba(15,23,42,0.04);
    }
    .log-idx {
      width: 24px; height: 24px; border-radius: 8px;
      background: #E6F7F1; color: #047857;
      font-size: 11.5px; font-weight: 700;
      display: flex; align-items: center; justify-content: center; flex-shrink: 0;
    }
    .log-body { flex: 1; min-width: 0; }
    .log-meta { display: flex; align-items: center; justify-content: space-between; }
    .log-chip { font-size: 10px; font-weight: 700; color: #047857; }
    .log-ms { font-size: 10px; font-weight: 600; color: #64748B; }
    .log-val {
      font-size: 12.5px; font-weight: 600; color: #0F172A; margin-top: 2px;
      white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
    }
    """
    body = f"""
    <div class="top-nav">
      <div class="nav-left">
        {icon_svg("back", "#0F172A", 19)}
        <div class="nav-title">{html.escape(t['title'])}</div>
      </div>
      <div class="eng-pill">{html.escape(t['engine'])}</div>
    </div>
    <div class="embed-cam">
      <div class="cam-pill"><span class="dot-live"></span><span>{html.escape(t['status_live'])}</span></div>
      <div class="mini-pkg pkg-old"><img src="{qr_old}" alt="Scanned QR"></div>
      <div class="trk-old">
        {brackets_html("#94A3B8", thickness=3, corner=18, radius=6)}
        <div class="trk-badge tb-old">✓ {html.escape(t['scanned_tag'])}</div>
      </div>
      <div class="mini-pkg pkg-new"><img src="{qr_new}" alt="New QR"></div>
      <div class="trk-new">
        {brackets_html("#10B981", thickness=3.5, corner=18, radius=6)}
        <div class="trk-badge tb-new">{html.escape(t['new_tag'])}</div>
      </div>
    </div>
    <div class="ctrl-sheet">
      <div class="d-track">{tabs_html}</div>
      <div class="btn-row">
        <div class="s-btn">{html.escape(t['btn_reset'])}</div>
        <div class="s-btn">{html.escape(t['btn_pause'])}</div>
        <div class="s-btn">{html.escape(t['btn_torch'])}</div>
      </div>
      <div class="log-list">{''.join(items_html)}</div>
    </div>
    """
    return base_shell(locale, body, extra_css=css, dark=False)


def render_generate_logo(locale: dict[str, Any]) -> str:
    t = locale["generate"]
    qr_logo = make_qr_data_uri(t["input_value"], size_px=340, with_logo=True, border=2)

    modes_html = "".join(
        f'<div class="mode-btn{" active" if i == t["active_mode"] else ""}">{html.escape(lbl)}</div>'
        for i, lbl in enumerate(t["modes"])
    )

    css = """
    .top-nav {
      background: #FFFFFF;
      padding: 6px 16px 11px;
      display: flex; align-items: center; gap: 10px;
      border-bottom: 1px solid #EEF2F6;
    }
    .nav-title { font-size: 16.5px; font-weight: 700; color: #0F172A; }
    .gen-wrap { padding: 14px 18px 24px; display: flex; flex-direction: column; gap: 13px; }
    .seg-track { background: #E9EEF4; border-radius: 13px; padding: 4px; display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 2px; }
    .seg-item { text-align: center; padding: 7px 4px; font-size: 12px; font-weight: 500; color: #475569; border-radius: 9px; }
    .seg-item.active { background: #FFFFFF; color: #047857; font-weight: 700; box-shadow: 0 1px 2px rgba(15,23,42,0.08); }
    .card { background: #FFFFFF; border-radius: 18px; padding: 14px; box-shadow: 0 1px 2px rgba(15,23,42,0.04); display: flex; flex-direction: column; gap: 11px; }
    .input-box { background: #EEF2F6; border-radius: 12px; padding: 9px 12px; }
    .input-lbl { font-size: 10.5px; color: #64748B; font-weight: 500; }
    .input-val { font-size: 12.5px; color: #0F172A; font-weight: 600; margin-top: 2px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .mode-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; }
    .mode-btn {
      background: #EEF2F6; color: #0F172A; font-size: 12.5px; font-weight: 600;
      height: 36px; border-radius: 11px;
      display: flex; align-items: center; justify-content: center;
    }
    .mode-btn.active { background: #E6F7F1; color: #047857; font-weight: 700; border: 1px solid rgba(16,185,129,0.35); }
    .preview-stage {
      background: #EEF2F6; border-radius: 14px; padding: 18px;
      display: flex; align-items: center; justify-content: center;
    }
    .preview-stage img {
      width: 176px; height: 176px; border-radius: 10px;
      box-shadow: 0 6px 16px rgba(15,23,42,0.08);
    }
    .verify-btn {
      background: #10B981; color: #FFFFFF; border-radius: 13px; height: 44px;
      display: flex; align-items: center; justify-content: center;
      font-size: 14px; font-weight: 700;
    }
    .result-box { background: #EEF2F6; border-radius: 12px; padding: 10px 12px; }
    .res-chip {
      display: inline-block; background: #E6F7F1; color: #047857;
      font-size: 10.5px; font-weight: 700; padding: 3px 8px; border-radius: 99px;
    }
    .res-val { font-size: 12.5px; font-weight: 600; color: #0F172A; margin-top: 6px; word-break: break-all; }
    """
    body = f"""
    <div class="top-nav">
      {icon_svg("back", "#0F172A", 19)}
      <div class="nav-title">{html.escape(t['title'])}</div>
    </div>
    <div class="gen-wrap">
      <div class="seg-track">
        <div class="seg-item">ZXing-C++</div>
        <div class="seg-item active">ML Kit</div>
        <div class="seg-item">ZXing Java</div>
      </div>
      <div class="card">
        <div class="input-box">
          <div class="input-lbl">{html.escape(t['input_label'])}</div>
          <div class="input-val">{html.escape(t['input_value'])}</div>
        </div>
        <div class="mode-grid">{modes_html}</div>
      </div>
      <div class="card">
        <div class="preview-stage">
          <img src="{qr_logo}" alt="QR Code with ScanX Logo">
        </div>
        <div class="verify-btn">{html.escape(t['btn_verify'])}</div>
        <div class="result-box">
          <div class="res-chip">{html.escape(t['meta'])}</div>
          <div class="res-val">{html.escape(t['content'])}</div>
        </div>
      </div>
    </div>
    """
    return base_shell(locale, body, extra_css=css, dark=False)


SCENES = [
    ("home", render_home),
    ("multi-code", render_multi_code),
    ("ios-tracking", render_ios_tracking),
    ("oned-barcode", render_oned_barcode),
    ("continuous-dedup", render_continuous_dedup),
    ("generate-logo", render_generate_logo),
]


def render_png(chrome: str, html_str: str, out_path: pathlib.Path, tmp_dir: pathlib.Path) -> int:
    html_file = tmp_dir / f"{out_path.parent.name}_{out_path.stem}.html"
    raw_png = tmp_dir / f"{out_path.parent.name}_{out_path.stem}_raw.png"
    html_file.write_text(html_str, encoding="utf-8")

    cmd = [
        chrome,
        "--headless=new",
        "--disable-gpu",
        "--hide-scrollbars",
        "--default-background-color=00000000",
        f"--window-size={LOGICAL_W},{LOGICAL_H}",
        f"--force-device-scale-factor={SCALE}",
        f"--screenshot={raw_png}",
        html_file.as_uri(),
    ]
    res = subprocess.run(cmd, capture_output=True, text=True)
    if res.returncode != 0 or not raw_png.exists():
        raise RuntimeError(f"Chrome render failed for {out_path}: {res.stderr.strip()}")

    im = Image.open(raw_png).convert("RGBA")
    target_h = int(round(im.height * FINAL_W / im.width))
    im = im.resize((FINAL_W, target_h), Image.Resampling.LANCZOS)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    im.save(out_path, format="PNG", optimize=True, compress_level=9)
    return out_path.stat().st_size


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate localized ScanX README screenshots.")
    parser.add_argument("--locales", nargs="*", default=list(LOCALES.keys()), help="Locales to generate")
    args = parser.parse_args()

    chrome = find_chrome()
    total_bytes = 0
    with tempfile.TemporaryDirectory(prefix="scanx-shots-") as tmp:
        tmp_dir = pathlib.Path(tmp)
        for lang in args.locales:
            if lang not in LOCALES:
                raise SystemExit(f"Unknown locale: {lang}. Available: {', '.join(LOCALES)}")
            locale = LOCALES[lang]
            print(f"=== Generating locale: {lang} ===")
            for name, renderer in SCENES:
                out_path = OUT_ROOT / lang / f"{name}.png"
                size = render_png(chrome, renderer(locale), out_path, tmp_dir)
                total_bytes += size
                print(f"  {out_path.relative_to(REPO_ROOT)} ({size // 1024} KB)")
    print(f"Done. Total generated size: {total_bytes // 1024} KB")


if __name__ == "__main__":
    main()
