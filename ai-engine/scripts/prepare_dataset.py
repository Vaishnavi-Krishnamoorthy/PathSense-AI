#!/usr/bin/env python3
"""Validate and merge source YOLO datasets into one seven-class dataset.

Input expects each source dataset to have data.yaml and image/label folders. It
copies data (never silently changes source files), maps known labels, skips
unsupported classes, checks normalized boxes, and creates deterministic splits.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import random
import shutil
from collections import Counter
from pathlib import Path

import yaml

CANONICAL = ["open_manhole", "pothole", "broken_pavement", "parked_motorcycle",
             "construction_barrier", "stairs", "other_sidewalk_obstacle"]
ALIASES = {
    "manhole": "open_manhole", "open manhole": "open_manhole",
    "pothole": "pothole", "crack": "broken_pavement", "cracks": "broken_pavement",
    "broken pavement": "broken_pavement", "motorcycle": "parked_motorcycle",
    "motorbike": "parked_motorcycle", "parked motorcycle": "parked_motorcycle",
    "traffic cone": "construction_barrier", "traffic_cone": "construction_barrier",
    "barrier": "construction_barrier", "construction barrier": "construction_barrier",
    "stairs": "stairs", "staircase": "stairs", "obstacle": "other_sidewalk_obstacle",
    "other obstacle": "other_sidewalk_obstacle", "bench": "other_sidewalk_obstacle",
    "chair": "other_sidewalk_obstacle", "guard rail": "other_sidewalk_obstacle",
    "guardrail": "other_sidewalk_obstacle", "dustbin": "other_sidewalk_obstacle",
    "bicycle rack": "other_sidewalk_obstacle", "plant pot": "other_sidewalk_obstacle",
    "electrical box": "other_sidewalk_obstacle", "electrical pole": "other_sidewalk_obstacle",
    "traffic barrel": "other_sidewalk_obstacle", "fire hydrant": "other_sidewalk_obstacle",
}
EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--source", action="append", required=True, help="source dataset root (repeatable)")
    p.add_argument("--output", default="data/processed/hazards")
    p.add_argument("--seed", type=int, default=17)
    p.add_argument("--val-fraction", type=float, default=.15)
    p.add_argument("--test-fraction", type=float, default=.15)
    a = p.parse_args()
    if a.val_fraction < 0 or a.test_fraction < 0 or a.val_fraction+a.test_fraction >= 1:
        p.error("validation and test fractions must be nonnegative and sum to < 1")
    out = Path(a.output).resolve()
    if out.exists() and any(out.iterdir()):
        p.error(f"Output directory is not empty: {out}")
    files = []
    for dsnum, src_s in enumerate(a.source):
        root = Path(src_s).resolve()
        config = yaml.safe_load((root / "data.yaml").read_text())
        names = config["names"]
        if isinstance(names, list): names = dict(enumerate(names))
        names = {int(k): str(v) for k,v in names.items()}
        base = Path(config.get("path", root))
        if not base.is_absolute(): base = (root / base).resolve()
        image_roots = []
        for split in ("train", "val", "test"):
            value=config.get(split)
            if value:
                image_roots.extend([Path(value)] if isinstance(value,str) else [Path(x) for x in value])
        if not image_roots: image_roots = [Path("images")]
        visited=set()
        for ir in image_roots:
            image_root = ir if ir.is_absolute() else base/ir
            # Accept conventional split roots as well as a flat images directory.
            if not image_root.exists() and (base/"images").exists(): image_root = base/"images"
            for image in sorted(x for x in image_root.rglob("*") if x.suffix.lower() in EXTS):
                if image in visited: continue
                visited.add(image)
                label = _label_path(image, base)
                if label is None: continue
                mapped = []
                for line_no, line in enumerate(label.read_text().splitlines(), 1):
                    if not line.strip(): continue
                    parts = line.split()
                    if len(parts) != 5: raise ValueError(f"{label}:{line_no}: expected 5 YOLO fields")
                    old_id = int(parts[0]); name = names.get(old_id)
                    target = ALIASES.get(name.lower().strip()) if name else None
                    if not target: continue
                    nums = list(map(float, parts[1:]))
                    cx,cy,bw,bh=nums
                    if not (0 <= cx <= 1 and 0 <= cy <= 1 and 0 < bw <= 1 and 0 < bh <= 1):
                        raise ValueError(f"{label}:{line_no}: invalid normalized box {nums}")
                    mapped.append(f"{CANONICAL.index(target)} " + " ".join(f"{x:.6f}" for x in nums))
                digest = hashlib.sha1(f"{dsnum}:{image.relative_to(base)}".encode()).hexdigest()[:12]
                files.append((image, mapped, f"d{dsnum}_{digest}{image.suffix.lower()}"))
    if not files: raise SystemExit("No images with corresponding YOLO labels found")
    random.Random(a.seed).shuffle(files)
    n = len(files); ntest=round(n*a.test_fraction); nval=round(n*a.val_fraction)
    splits = {"test": files[:ntest], "val": files[ntest:ntest+nval], "train": files[ntest+nval:]}
    counts=Counter(); images=Counter()
    for split, rows in splits.items():
        for sub in ("images", "labels"): (out/sub/split).mkdir(parents=True, exist_ok=True)
        for image, labels, name in rows:
            shutil.copy2(image, out/"images"/split/name)
            (out/"labels"/split/(Path(name).stem+".txt")).write_text("\n".join(labels)+("\n" if labels else ""))
            images[split]+=1
            counts[split]+=len(labels)
    config={"path": str(out), "train":"images/train", "val":"images/val", "test":"images/test", "names":CANONICAL}
    (out/"data.yaml").write_text(yaml.safe_dump(config, sort_keys=False))
    report={"images":dict(images),"annotated_instances":dict(counts),"classes":CANONICAL,
            "seed":a.seed,"source_count":len(a.source),"note":"Unsupported source labels and images without labels are excluded."}
    report["mapping_caveat"]="Traffic cones are used as a rough proxy for temporary barriers only when source labels lack a barrier class; validate this mapping for your deployment. Road damage datasets do not distinguish open from covered manholes unless their labels do."
    (out/"preparation_report.json").write_text(json.dumps(report, indent=2)+"\n")
    print(json.dumps(report, indent=2))


def _label_path(image: Path, base: Path) -> Path | None:
    rel=image.relative_to(base)
    parts=list(rel.parts)
    try:
        i=parts.index("images"); parts[i]="labels"
        candidate=base.joinpath(*parts).with_suffix(".txt")
    except ValueError:
        candidate=image.with_suffix(".txt")
    return candidate if candidate.is_file() else None


if __name__ == "__main__": main()
