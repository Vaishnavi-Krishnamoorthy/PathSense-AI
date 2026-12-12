"""YOLO / ONNX Runtime inference and stable JSON serialization."""

from __future__ import annotations

import json
import time
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any

import cv2
import numpy as np

HAZARD_CLASSES = {
    "open_manhole", "pothole", "broken_pavement", "parked_motorcycle",
    "construction_barrier", "stairs", "other_sidewalk_obstacle",
}


@dataclass
class Detection:
    class_name: str
    confidence: float
    bbox_xyxy: list[int]
    direction: str
    severity: str
    distance_m: float | None


class HazardDetector:
    """Inference adapter. Use a trained Ultralytics .pt or exported .onnx model."""

    def __init__(self, model_path: str | Path, confidence: float = 0.35,
                 imgsz: int = 640, distance_reference: dict[str, float] | None = None):
        self.model_path = Path(model_path)
        self.confidence = confidence
        self.imgsz = imgsz
        self.distance_reference = distance_reference or {}
        if not self.model_path.is_file():
            raise FileNotFoundError(f"Model not found: {self.model_path}")
        self._onnx = self.model_path.suffix.lower() == ".onnx"
        self._model: Any = None
        self._session: Any = None
        self._input_name: str | None = None
        self._names: dict[int, str] = {}
        if self._onnx:
            try:
                import onnxruntime as ort
            except ImportError as exc:
                raise RuntimeError("Install onnxruntime to load ONNX models") from exc
            self._session = ort.InferenceSession(str(self.model_path), providers=["CPUExecutionProvider"])
            self._input_name = self._session.get_inputs()[0].name
            try:
                meta = self._session.get_modelmeta().custom_metadata_map
                import ast
                raw_names = ast.literal_eval(meta.get("names", "{}"))
                self._names = {int(k): str(v) for k,v in raw_names.items()}
            except (ValueError, SyntaxError, TypeError):
                self._names = {}
        else:
            try:
                from ultralytics import YOLO
            except ImportError as exc:
                raise RuntimeError("Install the 'train' extra to load Ultralytics models") from exc
            self._model = YOLO(str(self.model_path))

    def predict(self, frame_bgr: np.ndarray) -> list[Detection]:
        if frame_bgr is None or frame_bgr.ndim != 3 or frame_bgr.shape[2] != 3:
            raise ValueError("Expected a BGR HxWx3 OpenCV frame")
        if self._onnx:
            # Ultralytics detection exports generally produce [1,4+classes,N].
            # Runtime expects a compatible YOLO export at 640 square resolution.
            tensor, scale, pad = _letterbox_tensor(frame_bgr, self.imgsz)
            raw = self._session.run(None, {self._input_name: tensor})[0]
            rows = _decode_yolo(raw, self.confidence)
            boxes = _nms(rows, 0.45)
            detections = []
            for x1, y1, x2, y2, conf, cls_id in boxes:
                x1, x2 = (x1 - pad[0]) / scale, (x2 - pad[0]) / scale
                y1, y2 = (y1 - pad[1]) / scale, (y2 - pad[1]) / scale
                detections.append(self._make_detection(int(cls_id), conf, [x1,y1,x2,y2], frame_bgr.shape,
                                                       self._names.get(int(cls_id), str(int(cls_id)))))
            return detections
        results = self._model.predict(frame_bgr, conf=self.confidence, imgsz=self.imgsz, verbose=False)
        result = results[0]
        items: list[Detection] = []
        names = result.names
        if result.boxes is None:
            return items
        for box in result.boxes:
            coords = box.xyxy[0].detach().cpu().numpy().tolist()
            cls_id = int(box.cls[0].item())
            items.append(self._make_detection(cls_id, float(box.conf[0].item()), coords,
                                              frame_bgr.shape, names.get(cls_id, str(cls_id))))
        return items

    def _make_detection(self, class_id: int, confidence: float, coords: list[float],
                        shape: tuple[int, ...], model_name: str | None = None) -> Detection:
        h, w = shape[:2]
        x1, y1, x2, y2 = coords
        x1, x2 = np.clip([x1, x2], 0, w - 1)
        y1, y2 = np.clip([y1, y2], 0, h - 1)
        center_x = (x1 + x2) / 2
        normalized = center_x / w
        direction = "left" if normalized < 1/3 else "right" if normalized >= 2/3 else "center"
        label = _normalize_name(model_name or str(class_id))
        if label not in HAZARD_CLASSES:
            label = "other_sidewalk_obstacle"
        height_fraction = max(0.0, (y2-y1)/h)
        distance = None
        ref = self.distance_reference.get(label)
        # Pinhole approximation: distance = known object height * focal_px / bbox_height_px.
        # Calibration entry contains real object height (m) and focal length (px).
        if ref and height_fraction > 0:
            distance = round(float(ref["height_m"]) * float(ref["focal_px"]) / ((y2-y1)), 2)
        severity = _severity(label, height_fraction, direction, distance)
        return Detection(label, round(float(confidence), 5),
                         [int(round(x1)), int(round(y1)), int(round(x2)), int(round(y2))],
                         direction, severity, distance)

    def detect_json(self, frame_bgr: np.ndarray, frame_id: str | None = None) -> dict[str, Any]:
        started = time.perf_counter()
        objects = [asdict(d) for d in self.predict(frame_bgr)]
        return {
            "schema_version": "1.0",
            "frame_id": frame_id,
            "image": {"width": int(frame_bgr.shape[1]), "height": int(frame_bgr.shape[0])},
            "inference_ms": round((time.perf_counter() - started) * 1000, 2),
            "objects": objects,
        }


def _normalize_name(name: str) -> str:
    s = name.lower().strip().replace(" ", "_").replace("-", "_")
    aliases = {"manhole": "open_manhole", "motorcycle": "parked_motorcycle",
               "motorbike": "parked_motorcycle", "barrier": "construction_barrier",
               "stairs": "stairs", "staircase": "stairs", "potholes": "pothole",
               "crack": "broken_pavement", "road_damage": "broken_pavement"}
    return aliases.get(s, s)


def _severity(label: str, height_fraction: float, direction: str,
              distance_m: float | None) -> str:
    """Transparent heuristic, not a learned clinical/safety risk score."""
    high_class = label in {"open_manhole", "stairs", "pothole", "broken_pavement"}
    near = (distance_m is not None and distance_m < 1.5) or height_fraction > 0.32
    in_path = direction == "center"
    if high_class and near and in_path:
        return "high"
    if in_path or (near and high_class):
        return "medium"
    return "low"


def _letterbox_tensor(image: np.ndarray, size: int):
    h, w = image.shape[:2]
    scale = min(size / h, size / w)
    nw, nh = int(round(w * scale)), int(round(h * scale))
    resized = cv2.resize(image, (nw, nh), interpolation=cv2.INTER_LINEAR)
    px, py = (size-nw)/2, (size-nh)/2
    canvas = np.full((size, size, 3), 114, dtype=np.uint8)
    left, top = int(round(px-0.1)), int(round(py-0.1))
    canvas[top:top+nh, left:left+nw] = resized
    rgb = cv2.cvtColor(canvas, cv2.COLOR_BGR2RGB)
    tensor = np.transpose(rgb.astype(np.float32) / 255.0, (2,0,1))[None]
    return tensor, scale, (left, top)


def _decode_yolo(raw: np.ndarray, confidence: float) -> list[list[float]]:
    pred = np.asarray(raw)
    if pred.ndim == 3:
        pred = pred[0]
    if pred.shape[0] < pred.shape[1] and pred.shape[0] <= 128:
        pred = pred.T
    rows = []
    for p in pred:
        if len(p) < 5:
            continue
        scores = p[4:]
        cls = int(np.argmax(scores))
        conf = float(scores[cls])
        if conf < confidence:
            continue
        cx, cy, w, h = map(float, p[:4])
        rows.append([cx-w/2, cy-h/2, cx+w/2, cy+h/2, conf, cls])
    return rows


def _nms(rows: list[list[float]], threshold: float) -> list[list[float]]:
    kept = []
    rows.sort(key=lambda r: r[4], reverse=True)
    while rows:
        best = rows.pop(0)
        kept.append(best)
        rest = []
        for r in rows:
            if r[5] != best[5]:
                rest.append(r); continue
            xx1, yy1 = max(best[0],r[0]), max(best[1],r[1])
            xx2, yy2 = min(best[2],r[2]), min(best[3],r[3])
            inter = max(0,xx2-xx1)*max(0,yy2-yy1)
            a = max(0,best[2]-best[0])*max(0,best[3]-best[1])
            b = max(0,r[2]-r[0])*max(0,r[3]-r[1])
            if inter / max(a+b-inter,1e-9) <= threshold:
                rest.append(r)
        rows = rest
    return kept


def dumps_detection(payload: dict[str, Any]) -> str:
    """Serialize stable JSON for logs or transport."""
    return json.dumps(payload, separators=(",", ":"), allow_nan=False)
