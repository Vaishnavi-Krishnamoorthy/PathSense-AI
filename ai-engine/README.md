# PathSense AI Engine

Python computer vision engine for sidewalk hazard detection, YOLO fine-tuning,
webcam inference, JSON output, and ONNX export. Data and trained weights are not
checked in. The repository initially contained no datasets or model checkpoints;
this implementation does not claim trained-model performance.

## Supported label schema

`open_manhole`, `pothole`, `broken_pavement`, `parked_motorcycle`,
`construction_barrier`, `stairs`, and `other_sidewalk_obstacle`. Datasets rarely
use identical definitions. Use the preparation script and inspect its mapping
caveats; a covered manhole is not an open manhole, and a traffic cone is not
always a construction barrier.

## Quick start

See [development setup](docs/DEVELOPMENT.md), [datasets and preprocessing](docs/DATASETS.md),
[training/evaluation](docs/TRAINING.md), and [Android integration](docs/ANDROID.md).

```bash
python -m venv .venv
source .venv/bin/activate
python -m pip install --upgrade pip
python -m pip install -e '.[train,onnx]'
python scripts/prepare_dataset.py --source data/raw/rod --source data/raw/urban-issues
python scripts/train.py --data data/processed/hazards/data.yaml
python scripts/evaluate.py --model runs/detect/pathsense-hazards/weights/best.pt \
  --data data/processed/hazards/data.yaml --split test
python scripts/export_onnx.py --model runs/detect/pathsense-hazards/weights/best.pt
pathsense-detect --model runs/detect/pathsense-hazards/weights/best.onnx --source 0
```

The two dataset source paths above are examples; download and arrange licensed
datasets as described in `docs/DATASETS.md` first. Use `q` to exit webcam mode.

## Inference contract

Each frame emits a JSON object with schema version, image dimensions, inference
time, and objects containing class, confidence, pixel `xyxy` box, direction
(`left`/`center`/`right` thirds of the image), heuristic severity, and optional
distance in meters. Severity is a transparent rule based on class, image-space
box height, direction, and optional calibrated distance. It is not a learned
risk score. Distance is `null` unless per-class physical height and camera focal
length have been calibrated. See Android notes for deployment limits.
