#!/usr/bin/env python3
"""Fine-tune a YOLO detector; only report metrics emitted by Ultralytics."""
import argparse
from pathlib import Path

import yaml


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--data", default="data/processed/hazards/data.yaml")
    p.add_argument("--weights", default="yolo11n.pt", help="pretrained initialization or local checkpoint")
    p.add_argument("--epochs", type=int, default=100)
    p.add_argument("--imgsz", type=int, default=640)
    p.add_argument("--batch", type=int, default=16)
    p.add_argument("--device", default="", help="Ultralytics device, e.g. 0 or cpu")
    p.add_argument("--project", default="runs/detect")
    p.add_argument("--name", default="pathsense-hazards")
    a=p.parse_args()
    data=Path(a.data)
    if not data.is_file(): p.error(f"Dataset config not found: {data}")
    cfg=yaml.safe_load(data.read_text())
    required=[cfg.get(k) for k in ("train","val")]
    for rel in required:
        folder=Path(rel); folder=folder if folder.is_absolute() else Path(cfg.get("path",data.parent))/folder
        if not folder.exists(): p.error(f"Required split is missing: {folder}")
    try:
        from ultralytics import YOLO
    except ImportError as e: raise SystemExit("Install dependencies with: pip install -e '.[train]'") from e
    model=YOLO(a.weights)
    model.train(data=str(data), epochs=a.epochs, imgsz=a.imgsz, batch=a.batch,
                device=a.device or None, project=a.project, name=a.name,
                pretrained=True, seed=17, deterministic=True, plots=True)
    print(f"Best checkpoint: {Path(a.project)/a.name/'weights'/'best.pt'}")


if __name__ == "__main__": main()
