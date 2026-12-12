#!/usr/bin/env python3
import argparse
from pathlib import Path


def main():
    p=argparse.ArgumentParser()
    p.add_argument("--model",required=True)
    p.add_argument("--imgsz",type=int,default=640)
    p.add_argument("--opset",type=int,default=17)
    p.add_argument("--dynamic",action="store_true",help="dynamic input shapes; verify mobile delegate support")
    a=p.parse_args()
    if not Path(a.model).is_file(): p.error(f"Model missing: {a.model}")
    try:
        from ultralytics import YOLO
    except ImportError as e: raise SystemExit("Install dependencies with: pip install -e '.[train]'") from e
    output=YOLO(a.model).export(format="onnx", imgsz=a.imgsz, opset=a.opset,
                                dynamic=a.dynamic, simplify=False)
    print(f"Exported ONNX: {output}")


if __name__ == "__main__": main()
