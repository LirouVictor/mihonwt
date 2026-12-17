"""Confronta os modelos ONNX locais com blocos exportados pelo MihonWT."""

import argparse
import csv
import io
import itertools
import json
import math
import re
import zipfile
from collections import Counter
from pathlib import Path

import cv2
import numpy as np
import onnxruntime as ort
from PIL import Image

ASSETS = Path(__file__).resolve().parents[2] / "app/src/main/assets"
EXTENSIONS = {".png", ".webp", ".jpg", ".jpeg", ".bmp"}


def natural(name):
    return [int(part) if part.isdigit() else part.casefold() for part in re.split(r"([0-9]+)", name)]


def pages(path):
    if path.suffix.lower() in EXTENSIONS:
        yield path.name, path.read_bytes()
        return
    with zipfile.ZipFile(path) as archive:
        for item in sorted(archive.infolist(), key=lambda entry: natural(entry.filename)):
            name = Path(item.filename)
            if name.suffix.lower() not in EXTENSIONS or "__MACOSX" in name.parts or name.name.startswith("._"):
                continue
            if item.file_size > 100_000_000:
                raise ValueError(f"Imagem acima de 100 MB: {name}")
            yield item.filename, archive.read(item)


def intersection_over_union(a, b):
    x, y, right, bottom = a
    u, v, end, base = b
    intersection = max(0, min(right, end) - max(x, u)) * max(0, min(bottom, base) - max(y, v))
    union = (right - x) * (bottom - y) + (end - u) * (base - v) - intersection
    return intersection / union if union > 0 else 0


def pairs(boxes, blocks):
    candidates = sorted(
        ((intersection_over_union(a, b), i, j) for i, a in enumerate(boxes) for j, b in enumerate(blocks)),
        reverse=True,
    )
    used_boxes, used_blocks = set(), set()
    for score, i, j in candidates:
        if score >= 0.25 and i not in used_boxes and j not in used_blocks:
            used_boxes.add(i)
            used_blocks.add(j)
            yield i, j, round(float(score), 3)
    for i in range(len(boxes)):
        if i not in used_boxes:
            yield i, None, None
    for j in range(len(blocks)):
        if j not in used_blocks:
            yield None, j, None


def ascon_boxes(rows, scale):
    """Mesmos índices, limiares e supressão por classe de BubbleText.kt."""
    labels = rows[:, 5:8].argmax(axis=1)
    scores = rows[:, 4] * rows[np.arange(len(rows)), 5 + labels]
    candidates = {}
    for i in np.flatnonzero((labels != 0) & (scores >= 0.4)):
        cx, cy, width, height = rows[i, :4]
        if width <= 0 or height <= 0:
            continue
        box = tuple(coord * scale for coord in
                    (cx - width/2, cy - height/2, cx + width/2, cy + height/2))
        candidates.setdefault(labels[i], []).append((scores[i], box))
    for group in candidates.values():
        kept = []
        for _, box in sorted(group, key=lambda pair: pair[0], reverse=True):
            if all(intersection_over_union(box, other) < 0.5 for other in kept):
                kept.append(box)
                yield box


class Models:
    def __init__(self):
        options = ort.SessionOptions()
        options.intra_op_num_threads = 2

        def load(name):
            return ort.InferenceSession(str(ASSETS / name), options, providers=["CPUExecutionProvider"])

        self.detector = load("ascon-bubble-tiny-int8.onnx")
        self.lines = load("ppocrv6_small_det.onnx")
        self.reader = load("ppocrv6_small_rec.onnx")
        keys = (ASSETS / "ppocrv6_keys.txt").read_text(encoding="utf-8").splitlines()
        self.chars = [""] + [key for key in keys if key] + [" "]

    def boxes(self, rgb):
        h, w = rgb.shape[:2]
        scale = np.float32(max(w, h) / 448)
        width, height = (max(1, min(448, int(size / scale + 0.5))) for size in (w, h))
        pixels = np.zeros((1, 3, 448, 448), dtype="float32")
        image = cv2.resize(rgb, (width, height))
        pixels[0, :, :height, :width] = image[:, :, ::-1].transpose(2, 0, 1)
        rows = self.detector.run(None, {"images": pixels})[0][0]
        return list(ascon_boxes(rows, scale))

    def read_line(self, crop):
        h, w = crop.shape[:2]
        if h >= 1.5 * w:
            crop = np.rot90(crop)
            h, w = w, h
        width = min(3200, math.ceil(48 * w / h))
        tensor = np.zeros((1, 3, 48, max(width, 200)), dtype="float32")
        tensor[0, :, :, :width] = cv2.resize(crop, (width, 48)).transpose(2, 0, 1) / 127.5 - 1
        probs = self.reader.run(None, {"x": tensor})[0][0]
        return "".join(self.chars[i] for i, _ in itertools.groupby(probs.argmax(axis=1)) if i).strip()

    def text(self, rgb, boxes):
        h, w = rgb.shape[:2]
        scale = min(1280 / max(w, h), max(1, 736 / min(w, h)))
        dw, dh = (max(32, round(n * scale / 32) * 32) for n in (w, h))
        bgr = cv2.cvtColor(rgb, cv2.COLOR_RGB2BGR)
        pixels = cv2.resize(bgr, (dw, dh)).transpose(2, 0, 1)[None].astype("float32") / 127.5 - 1
        probs = self.lines.run(None, {"x": pixels})[0].squeeze()
        mask = cv2.dilate((probs > 0.3).astype("uint8"), np.ones((2, 2), dtype="uint8"))
        stats = cv2.connectedComponentsWithStats(mask)[2][1:]
        output = [[] for _ in boxes]
        for x, y, width, height, _ in sorted(stats.tolist(), key=lambda row: (row[1], row[0])):
            if min(width, height) < 3 or probs[y:y+height, x:x+width].mean() < 0.5:
                continue
            cx, cy = (x + width / 2) * w / dw, (y + height / 2) * h / dh
            for index, (left, top, right, bottom) in enumerate(boxes):
                if left <= cx <= right and top <= cy <= bottom:
                    pad = 0.8 * width * height / (width + height)
                    a, b = max(0, round((x - pad) * w / dw)), max(0, round((y - pad) * h / dh))
                    c, d = round((x + width + pad) * w / dw), round((y + height + pad) * h / dh)
                    if c > a and d > b:
                        output[index].append(self.read_line(bgr[b:d, a:c]))
                    break
        return [" ".join(filter(None, lines)) for lines in output]


def compare(models, rgb, page):
    h, w = rgb.shape[:2]
    blocks = page.get("blocks", [])
    sx, sy = w / (page.get("imgWidth") or w), h / (page.get("imgHeight") or h)
    areas = [(b["x"]*sx, b["y"]*sy, (b["x"]+b["width"])*sx, (b["y"]+b["height"])*sy) for b in blocks]
    boxes = models.boxes(rgb)
    texts = models.text(rgb, boxes)
    for i, j, score in pairs(boxes, areas):
        block = blocks[j] if j is not None else {}
        status = "pareado" if score else ("só JSON" if i is None else "só detector")
        area = boxes[i] if i is not None else areas[j]
        yield [status, score, *map(round, area), texts[i] if i is not None else "",
               block.get("text", ""), block.get("translation", ""), page.get("language", "pt-BR") if block else ""]


def normalized(text):
    return "".join(c for c in text.casefold() if c.isalnum())


def csv_cell(value):
    if isinstance(value, str) and value.lstrip().startswith(("=", "+", "-", "@")):
        return "'" + value
    return value


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("capitulo", type=Path)
    parser.add_argument("traducao", nargs="?", type=Path)
    parser.add_argument("--saida", type=Path, required=True)
    parser.add_argument("--reler", action="store_true", help="Reler recortes divergentes ou sem texto")
    parser.add_argument("--inicio", type=int, default=1, help="Número da primeira imagem no JSON")
    args = parser.parse_args()
    data = json.loads(args.traducao.read_text(encoding="utf-8-sig")) if args.traducao else {}
    if not isinstance(data, dict) or not all(isinstance(p, dict) and isinstance(p.get("blocks", []), list) for p in data.values()):
        parser.error("Use o JSON do capítulo, organizado por nome de página.")
    by_stem = {}
    for key in data:
        stem = Path(key).stem
        page_id = str(int(stem)) if stem.isdecimal() else stem
        if page_id in by_stem:
            parser.error(f"Página ambígua no JSON: {key}")
        by_stem[page_id] = key
    models = Models()
    counts = Counter()
    with args.saida.open("x", encoding="utf-8-sig", newline="") as output:
        writer = csv.writer(output)
        writer.writerow(["imagem", "página JSON", "estado", "IoU", "x", "y", "direita", "base", "PP-OCRv6",
                         "original JSON", "tradução JSON", "idioma", "comparação", "releitura"])
        for number, (name, content) in enumerate(pages(args.capitulo), args.inicio):
            key = by_stem.pop(str(number), None)
            if key is None and not Path(name).stem.isdecimal():
                key = by_stem.pop(Path(name).stem, None)
            with Image.open(io.BytesIO(content)) as image:
                rgb = np.asarray(image.convert("RGB"))
            counts["páginas"] += 1
            rows = list(compare(models, rgb, data.get(key, {})))
            for row in rows or [["sem blocos"]]:
                counts[row[0]] += 1
                comparison = ""
                if row[0] == "pareado":
                    comparison = "igual" if normalized(row[6]) == normalized(row[7]) else "diferente"
                    counts[comparison] += 1
                reread = ""
                if args.reler and (comparison == "diferente" or (row[0] == "só detector" and not row[6])):
                    x, y, right, bottom = row[2:6]
                    crop = rgb[max(0, y-5):max(0, bottom+5), max(0, x-5):max(0, right+5)]
                    if crop.size:
                        reread = models.text(crop, [(0, 0, crop.shape[1], crop.shape[0])])[0]
                fields = [name, key, *row] + [""] * (10 - len(row)) + [comparison, reread]
                writer.writerow([csv_cell(cell) for cell in fields])
        for key in by_stem.values():
            counts["páginas sem imagem"] += 1
            writer.writerow(["", csv_cell(key), "sem imagem"] + [""] * 11)
    if not counts["páginas"]:
        parser.error("Nenhuma página compatível no arquivo.")
    print(dict(counts))


if __name__ == "__main__":
    main()
