#!/usr/bin/env python3
"""Per-pixel scene labels (SegFormer, ADE20K classes) for a photo, cached.

props.py uses these to put decorations where people really put them: wreaths
on doors and windows, little trees beside doors and along house fronts,
pumpkins on steps and porches, baubles low in a real tree. The labels are a
build-time input only, so they live in tools/.cache, not in the package.

    labels_for(folder) -> uint8 array (H, W) at LABEL_W wide
    python labels.py PHOTO_DIR [...]   fill the cache
"""
import os
import sys

import numpy as np
from PIL import Image

LABEL_W = 1280
CACHE = os.path.join(os.path.dirname(os.path.abspath(__file__)), ".cache", "labels")

# ADE20K ids by name (see the model's config.id2label)
ADE = {n: i for i, n in enumerate([
    "wall", "building", "sky", "floor", "tree", "ceiling", "road", "bed", "windowpane", "grass",
    "cabinet", "sidewalk", "person", "earth", "door", "table", "mountain", "plant", "curtain", "chair",
    "car", "water", "painting", "sofa", "shelf", "house", "sea", "mirror", "rug", "field",
    "armchair", "seat", "fence", "desk", "rock", "wardrobe", "lamp", "bathtub", "railing", "cushion",
    "base", "box", "column", "signboard", "chest of drawers", "counter", "sand", "sink", "skyscraper", "fireplace",
    "refrigerator", "grandstand", "path", "stairs", "runway", "case", "pool table", "pillow", "screen door", "stairway",
    "river", "bridge", "bookcase", "blind", "coffee table", "toilet", "flower", "book", "hill", "bench",
    "countertop", "stove", "palm", "kitchen island", "computer", "swivel chair", "boat", "bar", "arcade machine", "hovel",
    "bus", "towel", "light", "truck", "tower", "chandelier", "awning", "streetlight", "booth", "television receiver",
    "airplane", "dirt track", "apparel", "pole", "land", "bannister", "escalator", "ottoman", "bottle", "buffet",
    "poster", "stage", "van", "ship", "fountain", "conveyer belt", "canopy", "washer", "plaything", "swimming pool",
    "stool", "barrel", "basket", "waterfall", "tent", "bag", "minibike", "cradle", "oven", "ball",
    "food", "step", "tank", "trade name", "microwave", "pot", "animal", "bicycle", "lake", "dishwasher",
    "screen", "blanket", "sculpture", "hood", "sconce", "vase", "traffic light", "tray", "ashcan", "fan",
    "pier", "crt screen", "plate", "monitor", "bulletin board", "shower", "radiator", "glass", "clock", "flag"])}


def ids(*names):
    return [ADE[n] for n in names]


def is_(labels, *names):
    return np.isin(labels, ids(*names))


_model = None


def compute(photo_path):
    global _model
    import torch
    from transformers import SegformerForSemanticSegmentation
    if _model is None:
        torch.set_num_threads(max(1, os.cpu_count() - 2))
        _model = SegformerForSemanticSegmentation.from_pretrained("nvidia/segformer-b4-finetuned-ade-512-512").eval()
    img = Image.open(photo_path).convert("RGB")
    h = round(img.height * LABEL_W / img.width)
    img = img.resize((LABEL_W, h), Image.LANCZOS)
    # keep the aspect ratio (the stock processor squashes to 512x512, which
    # loses doors and windows); 1024 on the long side is a good detail/speed
    # balance for this model, then upsample the logits back
    s = 1024 / max(img.size)
    iw, ih = (round(img.width * s / 32) * 32, round(img.height * s / 32) * 32)
    x = np.asarray(img.resize((iw, ih), Image.BICUBIC), np.float32) / 255
    x = (x - [0.485, 0.456, 0.406]) / [0.229, 0.224, 0.225]
    t = torch.from_numpy(x.transpose(2, 0, 1)[None].astype(np.float32))
    with torch.no_grad():
        logits = _model(pixel_values=t).logits
        logits = torch.nn.functional.interpolate(logits, size=(h, LABEL_W), mode="bilinear")
    return logits.argmax(1)[0].numpy().astype(np.uint8)


def labels_for(folder):
    folder = folder.rstrip("/")
    os.makedirs(CACHE, exist_ok=True)
    p = os.path.join(CACHE, os.path.basename(folder) + ".png")
    photo = os.path.join(folder, "photo.jpg")
    if os.path.exists(p) and os.path.getmtime(p) >= os.path.getmtime(photo):
        return np.asarray(Image.open(p))
    lab = compute(photo)
    Image.fromarray(lab, "L").save(p, optimize=True)
    return lab


if __name__ == "__main__":
    for d in sys.argv[1:]:
        lab = labels_for(d)
        top = np.bincount(lab.ravel(), minlength=150).argsort()[::-1][:6]
        names = {v: k for k, v in ADE.items()}
        print(os.path.basename(d.rstrip("/")), [names[i] for i in top], flush=True)
