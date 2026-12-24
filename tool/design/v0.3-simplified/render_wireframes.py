#!/usr/bin/env python3
"""Render wireframes.png from the v0.3 simplified design (PIL, no browser on this VM).
Source of truth for content: wireframes.html in the same folder."""
from PIL import Image, ImageDraw, ImageFont
import os

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "wireframes.png")
W, H = 560, 800
GAP, MARGIN, TOP = 30, 30, 128
COLS, ROWS = 3, 2
img = Image.new("RGB", (MARGIN * 2 + COLS * W + (COLS - 1) * GAP, TOP + ROWS * (H + 70) + MARGIN), "white")
d = ImageDraw.Draw(img)

def font(sz, bold=False):
    path = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf" if bold else "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
    return ImageFont.truetype(path, sz)

F_TITLE, F_CAP, F_H, F_B, F_S = font(34, True), font(21, True), font(22, True), font(19), font(16)
GRAY, DGRAY, LIGHT, RED = (110, 110, 110), (60, 60, 60), (238, 238, 238), (170, 30, 30)

d.text((MARGIN, 28), "ReVid - v0.3 simplified wireframes (rev 2)", fill="black", font=F_TITLE)
d.text((MARGIN, 70), "Top bar = title + overflow only. Progress only on the queue row + notification bar. Error = native surface, red text only.", fill=GRAY, font=F_S)

def phone(i, caption, note):
    x = MARGIN + (i % COLS) * (W + GAP)
    y = TOP + (i // COLS) * (H + 70)
    d.text((x, y - 32), caption, fill="black", font=F_CAP)
    d.rounded_rectangle([x, y, x + W, y + H], 26, outline="black", width=3)
    d.text((x + 18, y + 60), note, fill=GRAY, font=F_S)
    return x, y

def topbar(x, y, title="ReVid"):
    d.text((x + 22, y + 14), "9:41", fill=GRAY, font=F_S)
    d.text((x + W - 90, y + 14), "sig wifi", fill=GRAY, font=F_S)
    d.line([x, y + 44, x + W, y + 44], fill=(200, 200, 200), width=2)
    d.text((x + 22, y + 58), title, fill="black", font=F_H)
    if title == "ReVid":
        d.text((x + W - 34, y + 58), ":", fill="black", font=F_H)

def summary_row(x, y):
    d.rounded_rectangle([x + 22, y + 104, x + W - 22, y + 168], 10, outline=GRAY, width=2)
    d.text((x + 36, y + 112), "Output", fill=GRAY, font=F_S)
    d.text((x + 36, y + 134), "MP4 - H.264 - Medium - 5 Mbps", fill="black", font=F_B)
    d.rounded_rectangle([x + W - 128, y + 118, x + W - 36, y + 154], 16, outline=DGRAY, width=2)
    d.text((x + W - 108, y + 126), "Change", fill=DGRAY, font=F_S)

def file_row(x, y, name="VID_20261223_205613_786.mp4", sub="00:25 - 161.4 MB - MP4/H.264/AAC", thumb=">"):
    d.rounded_rectangle([x + 22, y, x + 78, y + 56], 8, fill=LIGHT)
    d.text((x + 42, y + 16), thumb, fill=DGRAY, font=F_H)
    d.text((x + 92, y + 2), name, fill="black", font=F_B)
    d.text((x + 92, y + 30), sub, fill=GRAY, font=F_S)

def big_button(x, y, label="Convert"):
    d.rounded_rectangle([x + 22, y, x + W - 22, y + 54], 27, fill=DGRAY)
    tw = d.textlength(label, font=F_B)
    d.text((x + (W - tw) / 2, y + 15), label, fill="white", font=F_B)

def fab(x, y):
    d.rounded_rectangle([x + W - 86, y + H - 86, x + W - 22, y + H - 22], 16, fill=DGRAY)
    d.text((x + W - 62, y + H - 72), "+", fill="white", font=F_H)

# (a) empty
x, y = phone(0, "(a) Home - empty", "")
topbar(x, y)
d.ellipse([x + W/2 - 42, y + 250, x + W/2 + 42, y + 334], fill=LIGHT)
d.text((x + W/2 - 12, y + 268), "+", fill=DGRAY, font=font(40, True))
t = "Select Video to Convert"; d.text((x + (W - d.textlength(t, font=F_H)) / 2, y + 370), t, fill="black", font=F_H)
t = "Try sample clip"; d.text((x + (W - d.textlength(t, font=F_B)) / 2, y + 430), t, fill=DGRAY, font=F_B)
d.text((x + 22, y + 560), "Overflow: History - Add folder (Pro)", fill=GRAY, font=F_S)
d.text((x + 22, y + 586), "Get ReVid Pro - Rate - Clear queue", fill=GRAY, font=F_S)
d.text((x, y + H + 12), "(a) No settings card, no controls on an empty screen.", fill=GRAY, font=F_S)

# (b) file added
x, y = phone(1, "(b) Home - file added", "")
topbar(x, y); summary_row(x, y)
file_row(x, y + 196)
d.text((x + 92, y + 258), "Tap row: trim + per-file settings", fill=GRAY, font=F_S)
big_button(x, y + 320)
d.text((x + 22, y + 420), "RECENT", fill=GRAY, font=F_S)
file_row(x, y + 452, name="clip_h264.mp4", sub="Done - tap to open - Share", thumb="OK")
fab(x, y)
d.text((x, y + H + 12), "(b) ONE summary row replaces the 5-dropdown card.", fill=GRAY, font=F_S)

# (c) converting
x, y = phone(2, "(c) Home - converting", "")
topbar(x, y); summary_row(x, y)
file_row(x, y + 196)
d.rounded_rectangle([x + 22, y + 286, x + W - 22, y + 292], 3, fill=(215, 215, 215))
d.rounded_rectangle([x + 22, y + 286, x + 22 + int((W - 44) * 0.42), y + 292], 3, fill=DGRAY)
d.text((x + 22, y + 302), "Converting - 00:10 / 00:25 transcoded", fill=DGRAY, font=F_S)
d.text((x + W - 70, y + 302), "42%", fill="black", font=F_B)
d.text((x + 22, y + 330), "Elapsed 00:24", fill=GRAY, font=F_S)
d.rounded_rectangle([x + W - 150, y + 324, x + W - 36, y + 360], 16, outline=DGRAY, width=2)
d.text((x + W - 128, y + 332), "Cancel", fill=DGRAY, font=F_S)
file_row(x, y + 420, name="next_clip.mov", sub="Queued - MP4 - H.264 - AAC")
d.text((x + 22, y + 540), "Pause queue: in overflow menu", fill=GRAY, font=F_S)
fab(x, y)
d.text((x, y + H + 12), "(c) Progress ONLY on the row. No status card.", fill=GRAY, font=F_S)

# (d) settings
x, y = phone(3, "(d) Settings - separate screen", "")
topbar(x, y, title="<-  Conversion settings")
yy = y + 108
d.text((x + 22, yy), "Format (Container)", fill=GRAY, font=F_S); yy += 28
for i, s in enumerate(["MP4", "MKV", "MOV", "WebM"]):
    bx = x + 22 + i * 128
    d.rounded_rectangle([bx, yy, bx + 118, yy + 44], 8, fill=DGRAY if i == 0 else "white", outline=DGRAY, width=2)
    d.text((bx + 30, yy + 11), s, fill="white" if i == 0 else DGRAY, font=F_B)
yy += 66
d.text((x + 22, yy), "Quality", fill=GRAY, font=F_S); yy += 28
for i, s in enumerate(["Low 2M", "Med 5M", "High 10M"]):
    bx = x + 22 + i * 172
    d.rounded_rectangle([bx, yy, bx + 162, yy + 44], 8, fill=DGRAY if i == 1 else "white", outline=DGRAY, width=2)
    d.text((bx + 26, yy + 11), s, fill="white" if i == 1 else DGRAY, font=F_B)
yy += 70
d.rounded_rectangle([x + 22, yy, x + W - 22, yy + 62], 10, outline=GRAY, width=2)
d.text((x + 36, yy + 8), "Advanced  v", fill="black", font=F_B)
d.text((x + 36, yy + 34), "Codec - preset - custom bitrate (collapsed)", fill=GRAY, font=F_S)
yy += 84
d.text((x + 22, yy), "- expanded Advanced: -", fill=GRAY, font=F_S); yy += 30
for label, val in [("Video codec", "H.264"), ("Audio codec", "AAC"), ("Encoder preset", "veryfast"), ("Custom bitrate", "Custom... (dialog)")]:
    d.text((x + 22, yy), label, fill=GRAY, font=F_S); yy += 24
    d.rounded_rectangle([x + 22, yy, x + W - 22, yy + 44], 8, outline=GRAY, width=2)
    d.text((x + 36, yy + 11), val, fill="black", font=F_B)
    d.text((x + W - 52, yy + 11), "v", fill=GRAY, font=F_B)
    yy += 54
big_button(x, yy + 6, "Done")
d.text((x, y + H + 12), "(d) Segmented simple choices first; expert fields", fill=GRAY, font=F_S)
d.text((x, y + H + 36), "behind Advanced.", fill=GRAY, font=F_S)

# (e) failed — NATIVE: white surface card, red icon+summary text only, no pink fill
x, y = phone(4, "(e) Home - failed row (native)", "")
topbar(x, y); summary_row(x, y)
file_row(x, y + 196, thumb="!")
d.text((x + 92, y + 258), "Failed: encoder error", fill=RED, font=F_S)
ey = y + 300
d.rounded_rectangle([x + 84, ey, x + W - 22, ey + 170], 10, outline=(170, 170, 170), width=2, fill="white")
d.text((x + 100, ey + 14), "(!)  Encoder error", fill=RED, font=F_B)
d.text((x + 100, ey + 48), "Details: monospace log, default", fill=DGRAY, font=F_S)
d.text((x + 100, ey + 72), "surface colors (onSurfaceVariant).", fill=DGRAY, font=F_S)
d.text((x + 100, ey + 104), "Copy error", fill=DGRAY, font=F_B)
d.text((x + 260, ey + 104), "Try again", fill=DGRAY, font=F_B)
d.text((x + 84, ey + 186), "Default Material 3 Card - NO errorContainer pink fill.", fill=GRAY, font=F_S)
big_button(x, y + 560)
fab(x, y)
d.text((x, y + H + 12), "(e) Error carried by icon + red text only.", fill=GRAY, font=F_S)

# (f) notification shade — progress bar present
x, y = phone(5, "(f) Notification - converting", "")
d.rectangle([x + 3, y + 3, x + W - 3, y + 120], fill=(235, 235, 235))
d.text((x + 22, y + 16), "9:41", fill=GRAY, font=F_S)
d.text((x + 22, y + 52), "Notification shade", fill="black", font=F_H)
ny = y + 150
for title, text, pct in [("Converting VID_20261223_205613_786.mp4 - 42%", "00:10 / 00:25 - hardware (MediaCodec)", 42),
                          ("Converting clip.mp4", "Encoder has not reported % yet", None)]:
    d.rounded_rectangle([x + 22, ny, x + W - 22, ny + 128], 16, outline=(150, 150, 150), width=2, fill=(247, 247, 247))
    d.text((x + 38, ny + 12), "ReVid - now", fill="black", font=F_B)
    d.text((x + 38, ny + 42), title, fill=DGRAY, font=F_S)
    d.text((x + 38, ny + 64), text, fill=GRAY, font=F_S)
    d.rounded_rectangle([x + 38, ny + 96, x + W - 38, ny + 104], 4, fill=(210, 210, 210))
    if pct is not None:
        d.rounded_rectangle([x + 38, ny + 96, x + 38 + int((W - 76) * pct / 100), ny + 104], 4, fill=DGRAY)
    else:
        d.rounded_rectangle([x + 38, ny + 96, x + 38 + int((W - 76) * 0.3), ny + 104], 4, fill=(150, 150, 150))
        d.text((x + 38, ny + 108), "", fill=GRAY, font=F_S)
    ny += 150
d.text((x + 22, ny + 6), "Determinate setProgress(100, %) when known;", fill=GRAY, font=F_S)
d.text((x + 22, ny + 30), "indeterminate until then - never a fake 0%.", fill=GRAY, font=F_S)
d.text((x + 22, ny + 66), "Was text-only before v0.2.12 - bar missing.", fill=RED, font=F_S)
d.text((x, y + H + 12), "(f) Foreground-service notification, Pro bg runs.", fill=GRAY, font=F_S)

img.save(OUT)
print("saved", OUT, img.size)
