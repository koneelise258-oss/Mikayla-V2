#!/usr/bin/env python3
"""Prépare les emojis Apple pour l'APK (lancé par GitHub Actions, jamais enregistré dans le dépôt)."""
import io, json, os, sys, time, urllib.request
from concurrent.futures import ThreadPoolExecutor
from PIL import Image

COMMIT = "e77759c296ed37beb0dbd63908b43d8619509c6d"
BASE = f"https://raw.githubusercontent.com/iamcal/emoji-data/{COMMIT}"
OUT = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/assets/emoji/apple"
LIMIT = int(sys.argv[2]) if len(sys.argv) > 2 else 0

def get(path):
    for n in range(4):
        try:
            with urllib.request.urlopen(f"{BASE}/{path}", timeout=20) as r:
                return r.read()
        except Exception:
            if n == 3: raise
            time.sleep(1 + n)

jobs = []
for e in json.loads(get("emoji.json")):
    if e.get("has_img_apple"): jobs.append((e["image"], 112))
    for s in (e.get("skin_variations") or {}).values():
        if s.get("has_img_apple"): jobs.append((s["image"], 72))
total = len(jobs)
if LIMIT: jobs = jobs[:: max(1, total // LIMIT)][:LIMIT]
os.makedirs(OUT, exist_ok=True)

def one(job):
    name, size = job
    try:
        img = Image.open(io.BytesIO(get(f"img-apple-160/{name}"))).convert("RGBA")
        img.resize((size, size), Image.LANCZOS).save(f"{OUT}/{name[:-4]}.webp", quality=82, method=4)
        return name[:-4]
    except Exception as ex:
        print("ignoré", name, ex); return None

with ThreadPoolExecutor(32) as pool:
    done = sorted(x for x in pool.map(one, jobs) if x)
# L'application lit cet index : si le fichier manque, elle garde les emojis Noto.
with open(f"{OUT}/index.txt", "w", encoding="utf-8") as f: f.write("\n".join(done))
print(f"{len(done)} emojis préparés sur {len(jobs)} (catalogue : {total})")
if not LIMIT and len(done) < total * 0.95: sys.exit("Trop d'emojis manquants")
