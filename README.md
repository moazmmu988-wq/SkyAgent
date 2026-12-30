# SkyAgent

An on-device Android screen agent. A local LLM reads the screen and acts on it. The app has no `INTERNET` permission.

## Architecture

```mermaid
flowchart LR
  M[MainActivity: model + permissions] --> L[LlmEngine: MediaPipe, GPU then CPU]
  O[OverlayService: goal, log, STOP, Allow] --> C[AgentController]
  A[AgentAccessibilityService] -- screen JSON --> C
  C -- prompt --> L
  L -- one JSON action --> C
  C -- click, type, scroll, back, home --> A
```

## Build from an Android phone (Termux)

Save `setup_project.sh` to Downloads, then:

```bash
pkg install git gh
termux-setup-storage
cd ~ && bash ~/storage/downloads/setup_project.sh
cd skyagent
git config --global user.name "Your Name"
git config --global user.email "you@example.com"
git init && git add . && git commit -m "SkyAgent"
gh auth login -s workflow
gh repo create skyagent --public --source=. --push
```

When the Actions run turns green, download `skyagent.apk` from **Releases → latest**.
On a computer you can open the folder in Android Studio instead.

## Install on Samsung

1. If the install is blocked, turn off Settings → Security and privacy → Auto Blocker, then turn it back on afterwards.
2. If the accessibility switch is greyed out: open App info for SkyAgent → ⋮ → **Allow restricted settings**.

## Get a model

Download a **Gemma 3 1B IT int4 `.task`** file from `litert-community/Gemma3-1B-IT` on Hugging Face (sign in and accept the license), then import it in the app. A file with `ekv2048` or `ekv4096` in its name lets the agent see more of each screen. Larger models (Gemma 3n, 3B class) need more free RAM than a 5–6 GB phone usually has.

Converting your own model needs a computer. Export it to `.tflite` with LiteRT Torch, then bundle it:

```python
from mediapipe.tasks.python.genai import bundler
bundler.create_bundle(bundler.BundleConfig(
    tflite_model="model.tflite", tokenizer_model="tokenizer.model",
    start_token="<bos>", stop_tokens=["<eos>", "<end_of_turn>"],
    output_filename="model.task"))
```

## Safety and limits

- STOP cancels the loop. A reply still being generated is thrown away.
- Targets labelled send, pay, delete, إرسال, دفع, حذف and similar ask first. An unlabelled icon can slip through, so watch the agent and keep it away from banking apps.
- Password field text is never sent to the model.
- Small models make mistakes. Give short, concrete goals.
- Google has deprecated the MediaPipe LLM Inference API on Android. `LlmEngine.kt` is the only file to replace when moving to LiteRT-LM.

MIT licensed.
