# Development environment

Use Python 3.10–3.12 in a dedicated environment. PyTorch wheel selection depends
on host OS and accelerator; install the matching wheel from the official PyTorch
selector before installing the project extras. On a CPU-only machine:

```bash
python3.11 -m venv .venv
source .venv/bin/activate
python -m pip install --upgrade pip
python -m pip install torch torchvision
python -m pip install -e '.[train,onnx,dev]'
```

`requirements.txt` is a compact alternative. To keep Torch installation
platform-specific, `pyproject.toml` lists it in the optional `train` extra.
OpenCV provides camera capture and drawing. ONNX Runtime provides CPU inference;
install a platform-specific accelerator package when required. Check versions
with `python -c 'import torch, cv2, ultralytics, onnxruntime; print(torch.__version__, cv2.__version__, ultralytics.__version__, onnxruntime.__version__)'`.

The current execution host was inspected but has no Torch, OpenCV, ONNX Runtime,
or Ultralytics installation. No training or model export could be run here.
