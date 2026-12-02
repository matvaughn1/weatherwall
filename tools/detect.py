#!/usr/bin/env python3
"""Doors, windows, steps, porches and railings in a photo (OWLv2 open-vocabulary
detector), cached as JSON. SegFormer calls a whole house front "building", so
this is what lets props.py hang a wreath on the actual door.

    detections_for(folder) -> [{"what": "door", "score": 0.4, "box": [x0, y0, x1, y1]}, ...]
                              boxes in photo.jpg pixels, overlaps removed
    python detect.py PHOTO_DIR [...]   fill the cache
"""
import json
import os
import sys

from PIL import Image

CACHE = os.path.join(os.path.dirname(os.path.abspath(__file__)), ".cache", "detect")
MODEL = "google/owlv2-base-patch16-ensemble"
QUERIES = {"door": "a door", "window": "a window", "steps": "outdoor steps", "porch": "a porch",
           "railing": "a balcony railing", "fence": "a fence"}
MIN_SCORE = 0.18

_m = None


def _iou(a, b):
    ix = max(0, min(a[2], b[2]) - max(a[0], b[0]))
    iy = max(0, min(a[3], b[3]) - max(a[1], b[1]))
    inter = ix * iy
    area = lambda r: (r[2] - r[0]) * (r[3] - r[1])
    return inter / max(1e-6, min(area(a), area(b))), inter / max(1e-6, area(a) + area(b) - inter)


def dedupe(dets):
    """Per kind: drop a box mostly inside, or mostly overlapping, a better one."""
    out = []
    for d in sorted(dets, key=lambda d: -d["score"]):
        if all(o["what"] != d["what"] or (_iou(o["box"], d["box"])[0] < 0.6 and _iou(o["box"], d["box"])[1] < 0.3)
               for o in out):
            out.append(d)
    return out


def compute(photo_path):
    global _m
    import torch
    from transformers import Owlv2ForObjectDetection, Owlv2Processor
    if _m is None:
        torch.set_num_threads(max(1, os.cpu_count() - 2))
        _m = (Owlv2Processor.from_pretrained(MODEL), Owlv2ForObjectDetection.from_pretrained(MODEL).eval())
    proc, model = _m
    img = Image.open(photo_path).convert("RGB")
    kinds = list(QUERIES)
    x = proc(text=[[QUERIES[k] for k in kinds]], images=img, return_tensors="pt")
    with torch.no_grad():
        o = model(**x)
    s = max(img.size)                   # OWLv2 pads to a square at the bottom/right
    r = proc.post_process_grounded_object_detection(o, threshold=MIN_SCORE, target_sizes=torch.tensor([[s, s]]))[0]
    dets = []
    for b, sc, l in zip(r["boxes"], r["scores"], r["labels"]):
        x0, y0, x1, y1 = [float(v) for v in b]
        x0, y0, x1, y1 = max(0, x0), max(0, y0), min(img.width, x1), min(img.height, y1)
        if x1 - x0 > 2 and y1 - y0 > 2:
            dets.append({"what": kinds[int(l)], "score": round(float(sc), 3), "box": [round(x0), round(y0), round(x1), round(y1)]})
    return dedupe(dets)


def detections_for(folder):
    folder = folder.rstrip("/")
    os.makedirs(CACHE, exist_ok=True)
    p = os.path.join(CACHE, os.path.basename(folder) + ".json")
    photo = os.path.join(folder, "photo.jpg")
    if os.path.exists(p) and os.path.getmtime(p) >= os.path.getmtime(photo):
        with open(p) as f:
            return json.load(f)
    dets = compute(photo)
    with open(p, "w") as f:
        json.dump(dets, f)
    return dets


if __name__ == "__main__":
    for d in sys.argv[1:]:
        dets = detections_for(d)
        count = {}
        for x in dets:
            count[x["what"]] = count.get(x["what"], 0) + 1
        print(os.path.basename(d.rstrip("/")), count, flush=True)
