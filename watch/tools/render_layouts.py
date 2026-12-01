"""Render captured native widget coordinates on a PC for layout review.

This is NOT a Zepp emulator or a watch screenshot. Font rasterization and
native widget behavior still need validation on a physical GTR 4.
Requires Pillow. A locally installed CJK font is passed explicitly, not bundled.
"""
import argparse
import json
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

parser = argparse.ArgumentParser()
parser.add_argument('layouts', type=Path)
parser.add_argument('--font', type=Path, required=True)
parser.add_argument('--output', type=Path, required=True)
parser.add_argument('--sheet', type=Path)
parser.add_argument('--version', default='0.1.1')
args = parser.parse_args()
args.output.mkdir(parents=True, exist_ok=True)
layouts = json.loads(args.layouts.read_text(encoding='utf-8'))
assets = Path(__file__).resolve().parents[1] / 'assets' / 'gtr4'
SCALE = 2

def color(value):
    return f'#{value:06x}'

def font(size):
    return ImageFont.truetype(str(args.font), int(size * SCALE))

def text_lines(draw, text, f, width, wrap):
    lines = []
    for paragraph in text.split('\n'):
        if wrap:
            line = ''
            for char in paragraph:
                if line and draw.textlength(line + char, font=f) > width:
                    lines.append(line)
                    line = char
                else:
                    line += char
            lines.append(line)
        else:
            line = paragraph
            if draw.textlength(line, font=f) > width:
                while line and draw.textlength(line + '…', font=f) > width:
                    line = line[:-1]
                line += '…'
            lines.append(line)
    return lines

def render(items):
    image = Image.new('RGB', (466 * SCALE, 466 * SCALE), '#080f20')
    draw = ImageDraw.Draw(image)
    for item in items:
        x, y, w, h = [int(item[k] * SCALE) for k in ['x', 'y', 'w', 'h']]
        if item['type'] == 'FILL_RECT':
            draw.rectangle((x, y, x + w, y + h), fill=color(item['color']))
        elif item['type'] == 'IMG':
            icon = Image.open(assets / item['src']).convert('RGBA').resize((w, h), Image.Resampling.LANCZOS)
            image.paste(icon, (x, y), icon)
        elif item['type'] in ['TEXT', 'BUTTON']:
            if item['type'] == 'BUTTON':
                draw.rounded_rectangle((x, y, x + w, y + h), radius=item['radius'] * SCALE, fill=color(item['normal_color']))
            tile = Image.new('RGBA', (w, h))
            td = ImageDraw.Draw(tile)
            size = item.get('text_size', 24)
            f = font(size)
            lines = text_lines(td, item['text'], f, w, item.get('text_style') == 'wrap')
            height = size * SCALE
            spacing = item.get('line_space', 0) * SCALE
            start_y = (h - len(lines) * height - (len(lines) - 1) * spacing) / 2
            for i, line in enumerate(lines):
                td.text((w / 2, start_y + i * (height + spacing) + height / 2), line,
                        font=f, fill=color(item['color']), anchor='mm')
            image.paste(tile, (x, y), tile)
    mask = Image.new('L', image.size)
    ImageDraw.Draw(mask).ellipse((0, 0, 466 * SCALE - 1, 466 * SCALE - 1), fill=255)
    outside = Image.new('RGB', image.size, '#03060d')
    outside.paste(image, (0, 0), mask)
    return outside.resize((466, 466), Image.Resampling.LANCZOS)

images = {}
for name, items in layouts.items():
    images[name] = render(items)
    images[name].save(args.output / (name + '.png'))

if args.sheet:
    chosen = [('home-missing', '未连接 · 真实缺失状态'),
              ('home-running-synthetic', '记录中 · 合成布局样例'),
              ('history-synthetic', '本机记录 · 合成布局样例'),
              ('detail-synthetic', '点击详情 · 合成布局样例')]
    sheet = Image.new('RGB', (1040, 1210), '#03060d')
    draw = ImageDraw.Draw(sheet)
    draw.text((42, 24), f'骑伴 C1 · GTR 4 手表版 {args.version}', font=ImageFont.truetype(str(args.font), 30), fill='#d7e8ff')
    draw.text((42, 72), '原生控件坐标的电脑布局预览 · 非手表 / 模拟器截图', font=ImageFont.truetype(str(args.font), 22), fill='#abbdd5')
    for i, (key, label) in enumerate(chosen):
        x, y = 35 + i % 2 * 510, 125 + i // 2 * 530
        sheet.paste(images[key], (x, y))
        draw.text((x + 233, y + 487), label, font=ImageFont.truetype(str(args.font), 22), fill='#abbdd5', anchor='mm')
    args.sheet.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(args.sheet)
print(f'Rendered {len(images)} PC-only layout checks; not device evidence.')
