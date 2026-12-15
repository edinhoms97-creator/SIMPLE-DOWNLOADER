#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Gera os icones PNG legados (Android 5.0-7.1) e o banner de TV (Android TV / Fire TV)
do Simple Downloader, usando a mesma paleta (preto, branco e cinza) e a fonte Poppins
do site de referencia.

Uso:
    pip install pillow
    python3 tools/generate_icons.py

Os arquivos gerados sao versionados no repositorio; so e necessario rodar de novo
se a paleta, a logo ou a fonte mudarem.
"""
import os
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT_DIR = os.path.join(ROOT, "app", "src", "main", "assets", "fonts")
RES = os.path.join(ROOT, "app", "src", "main", "res")

# Paleta (mesma do site de referencia): apenas preto, branco e cinza.
BG = (4, 4, 4, 255)
SURFACE = (13, 13, 13, 255)
SURFACE_2 = (22, 22, 22, 255)
BORDER = (46, 46, 46, 255)
TEXT = (246, 245, 243, 255)
SILVER = (196, 196, 196, 255)
GRAY = (120, 120, 120, 255)


def font(name, size):
    return ImageFont.truetype(os.path.join(FONT_DIR, name), size)


def stroke_polyline(points, width):
    """Poligono de um tracado com juntas em esquadria e pontas quadradas."""
    half = width / 2.0
    dirs, normals = [], []
    for (x0, y0), (x1, y1) in zip(points, points[1:]):
        dx, dy = x1 - x0, y1 - y0
        length = (dx * dx + dy * dy) ** 0.5
        dx, dy = dx / length, dy / length
        dirs.append((dx, dy))
        normals.append((-dy, dx))

    left, right = [], []
    n = len(points)
    for i, (px, py) in enumerate(points):
        if i == 0:
            dx, dy = dirs[0]
            nx, ny = normals[0]
            ox, oy = px - dx * half, py - dy * half
            left.append((ox + nx * half, oy + ny * half))
            right.append((ox - nx * half, oy - ny * half))
        elif i == n - 1:
            dx, dy = dirs[-1]
            nx, ny = normals[-1]
            ox, oy = px + dx * half, py + dy * half
            left.append((ox + nx * half, oy + ny * half))
            right.append((ox - nx * half, oy - ny * half))
        else:
            n0, n1 = normals[i - 1], normals[i]
            dot = n0[0] * n1[0] + n0[1] * n1[1]
            k = half / (1.0 + dot)
            mx, my = px + (n0[0] + n1[0]) * k, py + (n0[1] + n1[1]) * k
            left.append((mx, my))
            right.append((2 * px - mx, 2 * py - my))
    return left + right[::-1]


def draw_glyph(draw, box, stroke):
    """Glifo de download (seta + bandeja) dentro de `box` = (x0, y0, tamanho)."""
    x0, y0, size = box
    u = size / 108.0
    w = stroke

    def p(x, y):
        return (x0 + x * u, y0 + y * u)

    # haste da seta (termina dentro da ponta para nao criar rebarba)
    draw.polygon(stroke_polyline([p(54, 24), p(54, 57)], w), fill=TEXT)
    # ponta da seta
    draw.polygon(stroke_polyline([p(37, 46), p(54, 63), p(71, 46)], w), fill=TEXT)
    # bandeja (destaque em prata)
    draw.polygon(stroke_polyline([p(32, 80), p(76, 80)], w), fill=SILVER)


def rounded(draw, box, radius, fill, outline=None, width=1):
    draw.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width)


def legacy_icon(size):
    """Icone legado: fundo escuro + glifo. Desenhado em 4x e reduzido (antialias)."""
    scale = 4
    s = size * scale
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    radius = int(s * 0.22)
    rounded(d, (0, 0, s - 1, s - 1), radius, SURFACE_2, BORDER, max(1, int(s * 0.02)))
    inset = int(s * 0.12)
    draw_glyph(d, (inset, inset, s - 2 * inset), stroke=s * 0.085)
    return img.resize((size, size), Image.LANCZOS)


def spaced_text(draw, xy, text, fnt, fill, spacing):
    x, y = xy
    for ch in text:
        draw.text((x, y), ch, font=fnt, fill=fill)
        x += fnt.getlength(ch) + spacing
    return x


def text_width(text, fnt, spacing):
    return sum(fnt.getlength(ch) for ch in text) + spacing * (len(text) - 1)


def fit_font(name, text, max_width, start_size, spacing_ratio, step=2):
    """Reduz a fonte ate o texto caber na largura disponivel."""
    size = start_size
    while size > 8:
        fnt = font(name, size)
        if text_width(text, fnt, int(size * spacing_ratio)) <= max_width:
            return fnt, int(size * spacing_ratio)
        size -= step
    return font(name, size), int(size * spacing_ratio)


def tv_banner(width=320, height=180):
    """Banner 320x180 exigido pelo Android TV / Fire TV (drawable-xhdpi)."""
    scale = 4
    w, h = width * scale, height * scale
    img = Image.new("RGBA", (w, h), BG)
    d = ImageDraw.Draw(img)

    # bloco do glifo
    gs = int(h * 0.44)
    gx = int(w * 0.075)
    gy = (h - gs) // 2
    rounded(d, (gx, gy, gx + gs, gy + gs), int(gs * 0.18), SURFACE_2, BORDER, int(h * 0.008))
    inset = int(gs * 0.12)
    draw_glyph(d, (gx + inset, gy + inset, gs - 2 * inset), stroke=gs * 0.085)

    # texto (ajustado para caber na largura restante)
    tx = gx + gs + int(w * 0.045)
    avail = w - tx - int(w * 0.045)
    title_font, title_spacing = fit_font("poppins_extrabold.ttf", "SMARTED", avail, int(h * 0.26), -0.02)
    label_font, label_spacing = fit_font("poppins_semibold.ttf", "SIMPLE DOWNLOADER", avail, int(h * 0.085), 0.14)
    title_size = title_font.size
    ty = int(h * 0.315)
    spaced_text(d, (tx, ty), "SMARTED", title_font, TEXT, title_spacing)
    # linha de destaque (branco -> cinza)
    ly = ty + int(title_size * 1.12)
    line_h = max(2, int(h * 0.014))
    line_w = min(avail, int(w * 0.22))
    for i in range(line_w):
        t = i / float(line_w)
        color = tuple(int(TEXT[k] + (GRAY[k] - TEXT[k]) * t) for k in range(3)) + (255,)
        d.rectangle((tx + i, ly, tx + i, ly + line_h), fill=color)
    spaced_text(d, (tx, ly + int(h * 0.04)), "SIMPLE DOWNLOADER", label_font, SILVER, label_spacing)
    return img.resize((width, height), Image.LANCZOS)


def main():
    densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for density, size in densities.items():
        out_dir = os.path.join(RES, "mipmap-" + density)
        os.makedirs(out_dir, exist_ok=True)
        legacy_icon(size).save(os.path.join(out_dir, "ic_launcher.png"), optimize=True)
        print("ok", os.path.relpath(os.path.join(out_dir, "ic_launcher.png"), ROOT))

    banner_dir = os.path.join(RES, "drawable-xhdpi")
    os.makedirs(banner_dir, exist_ok=True)
    tv_banner().save(os.path.join(banner_dir, "tv_banner.png"), optimize=True)
    print("ok", os.path.relpath(os.path.join(banner_dir, "tv_banner.png"), ROOT))


if __name__ == "__main__":
    main()
