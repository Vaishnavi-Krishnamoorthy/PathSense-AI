from __future__ import annotations

import argparse
import json

import cv2

from .engine import HazardDetector, dumps_detection


def main() -> None:
    parser = argparse.ArgumentParser(prog="pathsense-detect")
    parser.add_argument("--model", required=True)
    parser.add_argument("--source", default="0", help="webcam index or image/video path")
    parser.add_argument("--conf", type=float, default=0.35)
    parser.add_argument("--imgsz", type=int, default=640)
    parser.add_argument("--jsonl", help="append structured output to this JSONL file")
    args = parser.parse_args()
    detector = HazardDetector(args.model, args.conf, args.imgsz)
    source: int | str = int(args.source) if args.source.isdecimal() else args.source
    cap = cv2.VideoCapture(source)
    if not cap.isOpened():
        raise SystemExit(f"Could not open source: {args.source}")
    sink = open(args.jsonl, "a", encoding="utf-8") if args.jsonl else None
    frame_no = 0
    try:
        while True:
            ok, frame = cap.read()
            if not ok:
                break
            result = detector.detect_json(frame, str(frame_no))
            line = dumps_detection(result)
            print(line)
            if sink:
                sink.write(line + "\n"); sink.flush()
            for item in result["objects"]:
                x1,y1,x2,y2 = item["bbox_xyxy"]
                color = (0,0,255) if item["severity"] == "high" else (0,180,255)
                cv2.rectangle(frame, (x1,y1), (x2,y2), color, 2)
                label = f'{item["class_name"]} {item["confidence"]:.2f} {item["direction"]} {item["severity"]}'
                cv2.putText(frame, label, (x1,max(20,y1-8)), cv2.FONT_HERSHEY_SIMPLEX, .5, color, 2)
            cv2.imshow("PathSense AI hazards", frame)
            frame_no += 1
            if cv2.waitKey(1) & 0xFF == ord("q"):
                break
    finally:
        cap.release(); cv2.destroyAllWindows()
        if sink:
            sink.close()
