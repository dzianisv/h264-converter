#!/usr/bin/env python3
"""Render wireframes.png for the v0.4 Premiere-style design (PIL, no browser on this VM).
Source of truth for content: wireframes.html in the same folder.
Structure = v0.3 simplified (frames a-f) + Detail concept strip (g). Skin only:
Premiere charcoal panels, GRAYSCALE accent only (owner: no blue — white/black/grays), monospace timecode/numbers."""
from PIL import Image, ImageDraw, ImageFont
import os

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "wireframes.png")
W, H = 560, 800
GAP, MARGIN, TOP = 30, 30, 140
PITCH = H + 84
COLS, ROWS = 3, 2
STRIP_H = 470
IMG_W = MARGIN * 2 + COLS * W + (COLS - 1) * GAP
IMG_H = TOP + ROWS * PITCH + STRIP_H + MARGIN
img = Image.new("RGB", (IMG_W, IMG_H), (236, 236, 236))
d = ImageDraw.Draw(img)

def font(sz, bold=False):
    path = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf" if bold else "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
    return ImageFont.truetype(path, sz)

def mono(sz, bold=False):
    path = "/usr/share/fonts/truetype/dejavu/DejaVuSansMono-Bold.ttf" if bold else "/usr/share/fonts/truetype/dejavu/DejaVuSansMono.ttf"
    return ImageFont.truetype(path, sz)

F_TITLE, F_CAP, F_H, F_B, F_S = font(34, True), font(21, True), font(22, True), font(19), font(16)
F_CAPS = font(14, True)
F_M, F_MB, F_TC = mono(15), mono(15, True), mono(21, True)

# Premiere tokens
PAGE_TXT = (30, 30, 30)
APP = (26, 26, 26)        # #1a1a1a
PANEL = (35, 35, 35)      # #232323
HEADER = (42, 42, 42)     # #2a2a2a
BORD = (58, 58, 58)       # #3a3a3a
OUTLINE = (74, 74, 74)
TXT = (214, 214, 214)
SUB = (154, 154, 154)
FAINT = (138, 138, 138)
BLUE = (242, 242, 242)   # grayscale: near-white (was Adobe blue, removed per owner)
BLUE_L = (235, 235, 235)
TRACK = (61, 61, 61)
ERR = (255, 180, 171)     # M3 dark error, text only
DONE = (235, 235, 235)  # grayscale: DONE is white too (owner: no color)
DARKBOX = (16, 16, 16)

d.text((MARGIN, 26), "ReVid - v0.4 Premiere-style wireframes", fill=PAGE_TXT, font=F_TITLE)
d.text((MARGIN, 64), "v0.3 simplified structure, Premiere skin: charcoal panels #1a1a1a/#232323, grayscale only (white/black/grays), mono timecode. Stock Material 3 only.", fill=(90, 90, 90), font=F_S)
d.text((MARGIN, 90), "Progress only on the queue row + notification. Error = dark surface, error-colored text only, no pink fill.", fill=(90, 90, 90), font=F_S)

def caps(x, y, text, fill=FAINT, fnt=F_CAPS, spacing=3):
    cx = x
    for ch in text.upper():
        d.text((cx, y), ch, fill=fill, font=fnt)
        cx += d.textlength(ch, font=fnt) + spacing
    return cx

def phone(i, caption):
    x = MARGIN + (i % COLS) * (W + GAP)
    y = TOP + (i // COLS) * PITCH
    d.text((x, y - 34), caption, fill=PAGE_TXT, font=F_CAP)
    d.rounded_rectangle([x, y, x + W, y + H], 26, outline=OUTLINE, width=3, fill=APP)
    return x, y

def topbar(x, y, title="ReVid"):
    d.rounded_rectangle([x + 3, y + 3, x + W - 3, y + 46], 20, fill=PANEL)
    d.rectangle([x + 3, y + 26, x + W - 3, y + 46], fill=PANEL)
    d.text((x + 22, y + 14), "9:41", fill=SUB, font=F_S)
    d.text((x + W - 96, y + 14), "sig  wifi", fill=SUB, font=F_S)
    d.line([x + 3, y + 46, x + W - 3, y + 46], fill=BORD, width=2)
    d.rectangle([x + 3, y + 47, x + W - 3, y + 96], fill=HEADER)
    d.line([x + 3, y + 96, x + W - 3, y + 96], fill=BORD, width=2)
    d.text((x + 22, y + 58), title, fill=(232, 232, 232), font=F_H)
    if title == "ReVid":
        for k in range(3):
            d.ellipse([x + W - 32, y + 60 + k * 10, x + W - 26, y + 66 + k * 10], fill=SUB)

def summary_row(x, y):
    d.rounded_rectangle([x + 22, y + 112, x + W - 22, y + 178], 10, outline=BORD, width=2, fill=PANEL)
    caps(x + 36, y + 120, "Output")
    d.text((x + 36, y + 142), "MP4 - H.264 - Medium - 5 Mbps", fill=(232, 232, 232), font=F_MB)
    d.rounded_rectangle([x + W - 132, y + 126, x + W - 36, y + 164], 8, outline=BLUE, width=2)
    d.text((x + W - 106, y + 136), "Change", fill=BLUE_L, font=F_S)

def queue_head(x, y):
    caps(x + 22, y, "Queue")

def queue_row(x, y, name, src, out, status, status_color, thumb=">"):
    d.rounded_rectangle([x + 22, y, x + 78, y + 56], 6, fill=(0, 0, 0), outline=BORD, width=2)
    d.text((x + 44, y + 17), thumb, fill=BLUE_L, font=F_H)
    d.text((x + 92, y + 0), name, fill=(232, 232, 232), font=F_B)
    d.text((x + 92, y + 27), src, fill=SUB, font=F_M)
    if out:
        d.text((x + 92, y + 50), out, fill=(205, 205, 205), font=F_M)
    tw = d.textlength(status.upper(), font=F_CAPS)
    d.text((x + W - 24 - tw, y + 2), status.upper(), fill=status_color, font=F_CAPS)
    d.line([x + 22, y + 82, x + W - 22, y + 82], fill=(46, 46, 46), width=2)

def big_button(x, y, label="Convert"):
    d.rounded_rectangle([x + 22, y, x + W - 22, y + 52], 10, fill=BLUE)
    tw = d.textlength(label, font=font(19, True))
    d.text((x + (W - tw) / 2, y + 14), label, fill="black", font=font(19, True))

def fab(x, y):
    d.rounded_rectangle([x + W - 86, y + H - 86, x + W - 22, y + H - 22], 16, fill=BLUE)
    d.text((x + W - 63, y + H - 74), "+", fill="black", font=font(30, True))

def foot(i, lines):
    x = MARGIN + (i % COLS) * (W + GAP)
    y = TOP + (i // COLS) * PITCH + H + 12
    for j, t in enumerate(lines):
        d.text((x, y + j * 20), t, fill=(90, 90, 90), font=F_S)

# ---------- (a) empty ----------
x, y = phone(0, "(a) Home - empty")
topbar(x, y)
d.rounded_rectangle([x + 30, y + 240, x + W - 30, y + 520], 12, outline=OUTLINE, width=2, fill=(30, 30, 30))
# dashed effect: corner ticks
for cx0, cy0 in [(x + 30, y + 240), (x + W - 30, y + 240), (x + 30, y + 520), (x + W - 30, y + 520)]:
    d.ellipse([cx0 - 3, cy0 - 3, cx0 + 3, cy0 + 3], fill=BLUE_L)
d.ellipse([x + W/2 - 42, y + 290, x + W/2 + 42, y + 374], outline=BLUE, width=3)
d.text((x + W/2 - 13, y + 306), "+", fill=BLUE_L, font=font(42, True))
t = "Select Video to Convert"
d.text((x + (W - d.textlength(t, font=F_H)) / 2, y + 400), t, fill=(232, 232, 232), font=F_H)
t = "Try sample clip"
d.text((x + (W - d.textlength(t, font=F_B)) / 2, y + 448), t, fill=BLUE_L, font=F_B)
caps(x + 60, y + 560, "Overflow: History - Add folder (Pro)", FAINT, font(13, True))
caps(x + 60, y + 586, "Get ReVid Pro - Rate - Clear queue", FAINT, font(13, True))
foot(0, ["(a) Drop-zone panel. No settings card,", "no controls on an empty screen."])

# ---------- (b) file added ----------
x, y = phone(1, "(b) Home - file added, ready")
topbar(x, y); summary_row(x, y)
queue_head(x, y + 196)
queue_row(x, y + 224, "VID_20261223_205613_786.mp4", "00:25 - 161.4 MB - MP4/HEVC/AAC", "-> MP4 - H.264 - AAC - 5 Mbps", "Ready", SUB)
d.text((x + 92, y + 316), "Tap row: Detail - monitor, trim, settings", fill=SUB, font=F_S)
d.text((x + W - 46, y + 262), "x", fill=SUB, font=F_H)
big_button(x, y + 356)
caps(x + 22, y + 448, "Recent")
queue_row(x, y + 478, "clip_h264.mp4", "Done - tap to open - Share in row", "-> MP4 - H.264 - AAC - 5 Mbps", "Done", DONE, thumb="OK")
fab(x, y)
foot(1, ["(b) Media Encoder queue row: source -> output", "+ STATUS column. One summary row + Change."])

# ---------- (c) converting ----------
x, y = phone(2, "(c) Home - converting")
topbar(x, y); summary_row(x, y)
queue_head(x, y + 196)
queue_row(x, y + 224, "VID_20261223_205613_786.mp4", "00:25 - 161.4 MB - MP4/HEVC/AAC", "-> MP4 - H.264 - AAC - 5 Mbps", "Encoding", BLUE_L)
py = y + 330
d.rounded_rectangle([x + 22, py, x + W - 22, py + 6], 3, fill=TRACK)
d.rounded_rectangle([x + 22, py, x + 22 + int((W - 44) * 0.42), py + 6], 3, fill=BLUE)
d.text((x + 22, py + 14), "00:10 / 00:25 - elapsed 00:24", fill=SUB, font=F_M)
t = "42%"; d.text((x + W - 22 - d.textlength(t, font=F_MB), py + 14), t, fill=BLUE_L, font=F_MB)
d.rounded_rectangle([x + W - 140, py + 44, x + W - 22, py + 80], 8, outline=OUTLINE, width=2)
d.text((x + W - 116, py + 53), "Cancel", fill=BLUE_L, font=F_S)
queue_row(x, y + 452, "next_clip.mov", "MP4 - H.264 - AAC", "", "Queued", SUB)
d.text((x + 22, y + 580), "Pause queue: in overflow menu", fill=BLUE_L, font=F_S)
fab(x, y)
foot(2, ["(c) Progress ONLY on the row: thin white bar,", "mono %, elapsed, Cancel. No status card."])

# ---------- (d) settings ----------
x, y = phone(3, "(d) Settings - Export settings")
topbar(x, y, title="<-  Export settings")
yy = y + 112
caps(x + 22, yy, "Format (Container) - dropdown"); yy += 24
d.rounded_rectangle([x + 22, yy, x + W - 22, yy + 42], 8, outline=OUTLINE, width=2, fill=PANEL)
d.text((x + 36, yy + 10), "MP4", fill=(232, 232, 232), font=F_B)
d.text((x + W - 52, yy + 10), "v", fill=SUB, font=F_B)
yy += 58
caps(x + 22, yy, "Quality - slider, 3 steps"); yy += 24
d.rounded_rectangle([x + 22, yy + 8, x + W - 190, yy + 13], 2, fill=TRACK)
d.rounded_rectangle([x + 22, yy + 8, x + 22 + int((W - 212) * 0.5), yy + 13], 2, fill=BLUE)
kx = x + 22 + int((W - 212) * 0.5)
d.ellipse([kx - 9, yy + 1, kx + 9, yy + 19], fill=BLUE_L, outline=APP, width=2)
d.rounded_rectangle([x + W - 168, yy - 4, x + W - 22, yy + 30], 5, fill=DARKBOX, outline=BORD, width=2)
t = "Medium - 5 Mbps"; d.text((x + W - 36 - d.textlength(t, font=F_M), yy + 3), t, fill=(232, 232, 232), font=F_M)
yy += 48
d.rounded_rectangle([x + 22, yy, x + W - 22, yy + 58], 10, outline=BORD, width=2, fill=PANEL)
d.text((x + 36, yy + 7), "Advanced", fill=(232, 232, 232), font=F_B)
d.text((x + 36, yy + 33), "Codec - preset - custom bitrate (collapsed)", fill=SUB, font=F_S)
d.text((x + W - 52, yy + 16), "v", fill=SUB, font=F_B)
yy += 74
caps(x + 22, yy, "- expanded Advanced: -"); yy += 26
for label, val in [("Video codec", "H.264"), ("Audio codec", "AAC"), ("Encoder preset", "veryfast"), ("Custom bitrate", "Custom... (dialog)")]:
    caps(x + 22, yy, label); yy += 22
    d.rounded_rectangle([x + 22, yy, x + W - 22, yy + 40], 7, outline=OUTLINE, width=2, fill=PANEL)
    d.text((x + 36, yy + 9), val, fill=(232, 232, 232), font=F_B)
    d.text((x + W - 52, yy + 9), "v", fill=SUB, font=F_B)
    yy += 50
big_button(x, yy + 2, "Done")
foot(3, ["(d) Export-settings panel: Format dropdown,", "Quality Slider + mono readout, Advanced collapsed."])

# ---------- (e) failed, native ----------
x, y = phone(4, "(e) Home - failed row + error dialog")
topbar(x, y); summary_row(x, y)
queue_head(x, y + 196)
queue_row(x, y + 224, "VID_20261223_205613_786.mp4", "00:25 - 161.4 MB", "", "Failed", ERR, thumb="!")
d.text((x + 92, y + 282), "Failed: encoder error (tap for details)", fill=ERR, font=F_S)
ey = y + 330
# Error as a stock AlertDialog (rev 3): shadow + dialog surface.
d.rounded_rectangle([x + 44, ey + 6, x + W - 38, ey + 174], 16, fill=(10, 10, 10))
d.rounded_rectangle([x + 38, ey, x + W - 44, ey + 168], 16, outline=OUTLINE, width=2, fill=PANEL)
d.text((x + 58, ey + 16), "Encoder error", fill=ERR, font=font(19, True))
d.text((x + 58, ey + 52), "ffmpeg exited with code 1 - full log,", fill=SUB, font=F_M)
d.text((x + 58, ey + 76), "monospace, selectable, scrollable.", fill=SUB, font=F_M)
ax = x + W - 58
for label in ["Dismiss", "Try again", "Copy error"]:
    tw = d.textlength(label, font=F_B)
    ax -= tw
    d.text((ax, ey + 124), label, fill=BLUE_L, font=F_B)
    ax -= 22
d.text((x + 84, ey + 184), "Stock M3 AlertDialog - NO errorContainer pink fill.", fill=SUB, font=F_S)
big_button(x, y + 580)
fab(x, y)
foot(4, ["(e) Error = AlertDialog: summary title in error", "color, full log body, Copy / Try again / Dismiss."])

# ---------- (f) notification ----------
x, y = phone(5, "(f) Notification - converting")
d.rounded_rectangle([x + 3, y + 3, x + W - 3, y + 110], 24, fill=(18, 18, 18))
d.text((x + 22, y + 16), "9:41", fill=SUB, font=F_S)
caps(x + 22, y + 52, "Notification shade", TXT)
ny = y + 140
for title, text, pct in [("Converting VID_20261223_205613...", "00:10 / 00:25 - hardware (MediaCodec)", 42),
                          ("Converting clip.mp4", "Encoder has not reported % yet", None)]:
    d.rounded_rectangle([x + 22, ny, x + W - 22, ny + 132], 16, outline=BORD, width=2, fill=(31, 31, 31))
    d.text((x + 38, ny + 12), "ReVid - now", fill=(232, 232, 232), font=F_B)
    d.text((x + 38, ny + 44), title, fill=TXT, font=F_M)
    d.text((x + 38, ny + 68), text, fill=SUB, font=F_M)
    d.rounded_rectangle([x + 38, ny + 100, x + W - 38, ny + 106], 3, fill=TRACK)
    if pct is not None:
        d.rounded_rectangle([x + 38, ny + 100, x + 38 + int((W - 76) * pct / 100), ny + 106], 3, fill=BLUE)
        t = "42%"; d.text((x + W - 38 - d.textlength(t, font=F_MB), ny + 72), t, fill=BLUE_L, font=F_MB)
    else:
        d.rounded_rectangle([x + 38, ny + 100, x + 38 + int((W - 76) * 0.3), ny + 106], 3, fill=(90, 90, 90))
    ny += 154
d.text((x + 22, ny + 8), "Determinate setProgress(100, %) when known;", fill=SUB, font=F_S)
d.text((x + 22, ny + 32), "indeterminate until then - never a fake 0%.", fill=SUB, font=F_S)
d.text((x + 22, ny + 68), "Bar is white on charcoal (grayscale).", fill=BLUE_L, font=F_S)
foot(5, ["(f) Foreground-service notification (Pro bg", "runs) with a real progress bar, v0.2.12."])

# ---------- (g) Detail concept strip ----------
gy = TOP + ROWS * PITCH + 6
gx = MARGIN
gw = IMG_W - 2 * MARGIN
d.text((gx, gy), "(g) Detail - program monitor + timeline trim (concept)", fill=PAGE_TXT, font=F_CAP)
py = gy + 40
d.rounded_rectangle([gx, py, gx + gw, py + STRIP_H - 60], 14, outline=OUTLINE, width=3, fill=APP)
# monitor
mx, my = gx + 26, py + 24
caps(mx, my, "Program monitor", BLUE_L)
d.rounded_rectangle([mx, my + 30, mx + 620, my + 30 + 300], 6, outline=BORD, width=2, fill=(0, 0, 0))
# play button
cxm, cym = mx + 310, my + 30 + 150
d.ellipse([cxm - 36, cym - 36, cxm + 36, cym + 36], fill=BLUE)
d.polygon([(cxm - 10, cym - 16), (cxm - 10, cym + 16), (cxm + 18, cym)], fill="black")
d.text((mx + 14, my + 30 + 262), "00:00:10:12", fill=BLUE_L, font=F_TC)
t = "00:00:25:00"; d.text((mx + 620 - 14 - d.textlength(t, font=F_TC), my + 30 + 262), t, fill=SUB, font=F_TC)
# transport
ty = my + 30 + 300 + 14
tx = mx
for label, wdt, blue in [("|<", 54, False), (">", 54, False), (">|", 54, False), ("Mark In", 110, True), ("Mark Out", 118, True)]:
    d.rounded_rectangle([tx, ty, tx + wdt, ty + 40], 7, outline=BLUE if blue else OUTLINE, width=2, fill=PANEL)
    tw = d.textlength(label, font=F_B)
    d.text((tx + (wdt - tw) / 2, ty + 9), label, fill=BLUE_L if blue else TXT, font=F_B)
    tx += wdt + 10
# right column: readouts + timeline
rx = mx + 660
rw = gx + gw - 26 - rx
caps(rx, my, "Timeline - trim", BLUE_L)
d.text((rx, my + 30), "IN  00:00:02:00", fill=TXT, font=mono(19, True))
d.text((rx, my + 62), "OUT 00:00:20:00", fill=TXT, font=mono(19, True))
d.text((rx, my + 94), "DUR 00:00:18:00", fill=SUB, font=mono(19, True))
ry = my + 150
d.rounded_rectangle([rx, ry, rx + rw, ry + 120], 6, outline=BORD, width=2, fill=PANEL)
ticks = ["00:00", "05", "10", "15", "20", "25"]
for i, t in enumerate(ticks):
    txp = rx + 16 + i * (rw - 32) / 5
    d.text((txp - 14, ry + 10), t, fill=FAINT, font=F_M)
    d.line([txp, ry + 34, txp, ry + 44], fill=FAINT, width=2)
track_y = ry + 56
in_x = rx + 16 + (rw - 32) * 0.08
out_x = rx + 16 + (rw - 32) * 0.80
head_x = rx + 16 + (rw - 32) * 0.41
d.rounded_rectangle([rx + 16, track_y, rx + rw - 16, track_y + 34], 4, fill=DARKBOX)
d.rectangle([in_x, track_y, out_x, track_y + 34], fill=(95, 95, 95))
d.rectangle([in_x - 3, track_y - 6, in_x + 3, track_y + 40], fill=BLUE_L)
d.rectangle([out_x - 3, track_y - 6, out_x + 3, track_y + 40], fill=BLUE_L)
d.line([head_x, track_y - 12, head_x, track_y + 46], fill=BLUE_L, width=3)
d.polygon([(head_x - 7, track_y - 14), (head_x + 7, track_y - 14), (head_x, track_y - 4)], fill=BLUE_L)
d.text((rx, ry + 140), "Stock M3 RangeSlider under the ruler; frame re-extracts as handles move;", fill=SUB, font=F_S)
d.text((rx, ry + 164), "exact-time dialog unchanged. Per-file Settings = frame (d).", fill=SUB, font=F_S)

img.save(OUT)
print("saved", OUT, img.size)
