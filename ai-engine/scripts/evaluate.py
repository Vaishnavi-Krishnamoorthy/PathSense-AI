#!/usr/bin/env python3
"""Run Ultralytics validation and save its actual measured metrics."""
import argparse
import json
from pathlib import Path

import yaml


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--model", required=True)
    p.add_argument("--data", default="data/processed/hazards/data.yaml")
    p.add_argument("--split", choices=["val","test"], default="test")
    p.add_argument("--imgsz", type=int, default=640)
    p.add_argument("--output", default="runs/evaluation/metrics.json")
    a=p.parse_args()
    if not Path(a.model).is_file(): p.error(f"Model missing: {a.model}")
    cfg=yaml.safe_load(Path(a.data).read_text())
    if a.split not in cfg: p.error(f"No {a.split} split configured in {a.data}")
    try:
        from ultralytics import YOLO
    except ImportError as e: raise SystemExit("Install dependencies with: pip install -e '.[train]'") from e
    metrics=YOLO(a.model).val(data=a.data, split=a.split, imgsz=a.imgsz, plots=True)
    names=metrics.names
    box=metrics.box
    result={"model":str(Path(a.model)),"data":str(Path(a.data)),"split":a.split,
            "metrics":{k:float(v) for k,v in metrics.results_dict.items()},
            "per_class":{str(names.get(i,i)): {
                "precision":float(box.p[i]), "recall":float(box.r[i]),
                "map50":float(box.ap50[i]), "map50_95":float(box.ap[i].mean())}
                for i in range(len(box.p))}}
    out=Path(a.output); out.parent.mkdir(parents=True,exist_ok=True)
    out.write_text(json.dumps(result,indent=2,allow_nan=False)+"\n")
    print(json.dumps(result,indent=2))


if __name__ == "__main__": main()
