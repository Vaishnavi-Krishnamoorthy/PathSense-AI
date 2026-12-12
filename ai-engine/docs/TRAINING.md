# Training, evaluation, and export

Training starts from Ultralytics `yolo11n.pt` by default and fine-tunes using
PyTorch through Ultralytics. Change weights/model size and hyperparameters only
with a recorded experiment configuration. `scripts/train.py` seeds the run and
stores the actual Ultralytics run under `runs/detect/pathsense-hazards/`.

```bash
python scripts/train.py --data data/processed/hazards/data.yaml \
  --weights yolo11n.pt --epochs 100 --imgsz 640 --batch 16 --device 0
```

For CPU, use `--device cpu` and a smaller batch. Training downloads pretrained
weights if not present, so a network connection is needed. Dataset YAML must
provide `train` and `val`; for final evaluation, also provide an independently
held-out `test` split.

```bash
python scripts/evaluate.py --model runs/detect/pathsense-hazards/weights/best.pt \
  --data data/processed/hazards/data.yaml --split test \
  --output runs/evaluation/test-metrics.json
python scripts/export_onnx.py --model runs/detect/pathsense-hazards/weights/best.pt
```

Evaluation stores Ultralytics' measured aggregate metrics and per-class
precision, recall, mAP50, and mAP50-95. Keep the JSON, plots, dataset manifest,
training arguments, package versions, and checkpoint together. No evaluation
numbers should be reported until this script has run on a held-out labeled set.
The repository initially had no dataset/model, and this host lacks the ML
dependencies, so no checkpoint, ONNX file, or measured result is included yet.

ONNX export is supported for a standard Ultralytics detection model. Runtime
currently assumes the usual YOLO detection output with raw box center/size and
per-class scores and applies class-wise NMS. Validate output tensor layout,
preprocessing, and output boxes against the PyTorch model on a representative
test set before shipping, especially if exporting with a different Ultralytics
version or model head. `scripts/export_onnx.py` does not quantize the model.
