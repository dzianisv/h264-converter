from PIL import Image, ImageDraw, ImageFont

SRC = '/home/hatch/workspace/revid-v048-captures/x/tool/smoke-screenshots/latest/screenshots/'
OUT = '/home/hatch/workspace/revid-cards-v2/'
FONT = '/usr/share/fonts/truetype/noto/NotoSans-Bold.ttf'
BG = (26, 26, 26)
W, H = 1080, 1920
CAP_W, CAP_X, CAP_Y, RADIUS = 936, 72, 400, 28
font = ImageFont.truetype(FONT, 72)

CARDS = [
    ('store-01-hero.png',      'Convert any video, no ads',      '06-queue-done.png'),
    ('store-02-settings.png',  'Choose format, codec, quality',  '03b-settings-selected.png'),
    ('store-03-converting.png','Converts on your phone only',    '05-converting.png'),
    ('store-04-queue.png',     'A whole queue, one tap',         '02b-queue-2-entries.png'),
    ('store-05-trim.png',      'Trim with a real preview',       '04-detail-screen.png'),
]

def wrap(text, max_w):
    words, lines, cur = text.split(), [], ''
    for wd in words:
        t = (cur + ' ' + wd).strip()
        if font.getlength(t) <= max_w or not cur:
            cur = t
        else:
            lines.append(cur); cur = wd
    if cur:
        lines.append(cur)
    return lines

for out_name, headline, src_name in CARDS:
    card = Image.new('RGB', (W, H), BG)
    d = ImageDraw.Draw(card)
    y = 112
    for line in wrap(headline, 936):
        d.text((72, y), line, font=font, fill=(255, 255, 255))
        y += 84
    cap = Image.open(SRC + src_name).convert('RGB')
    cap_h = round(cap.height * CAP_W / cap.width)
    cap = cap.resize((CAP_W, cap_h), Image.LANCZOS)
    mask = Image.new('L', (CAP_W, cap_h), 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle([0, 0, CAP_W - 1, cap_h - 1], radius=RADIUS, fill=255)
    card.paste(cap, (CAP_X, CAP_Y), mask)
    card.save(OUT + out_name)
    print(out_name, '<-', src_name)
