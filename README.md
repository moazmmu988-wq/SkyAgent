# SkyAgent

An on-device Android screen agent. A local LLM reads the screen and acts on it.
The model runs inside the app; the only network use is downloading a model file
the user asked for.

## Architecture

```mermaid
flowchart LR
  M[MainActivity: model list + download + permissions] --> L[LlmEngine: llama.cpp in-process]
  O[OverlayService: goal, log, STOP, Allow] --> C[AgentController]
  A[AgentAccessibilityService] -- screen elements --> C
  C -- prompt + allowed actions --> S[Selector: scores, threshold]
  S --> L
  L -- log P of each action --> S
  S -- one allowed action, or a question --> C
  C -- click, type, scroll, back, home, open app --> A
  C -- did the screen change? --> A
```

### The engine

llama.cpp is compiled from source into the APK by CMake (`app/src/main/cpp`), so
there is no NDK build step to run by hand and no server process. The version is
pinned in `app/src/main/cpp/CMakeLists.txt` and the tarball is checked against its
sha256 at build time:

| What | Value |
|---|---|
| llama.cpp | `v1.2.0` |
| tarball sha256 | `37b7738ab4410424bc0534720c39b9cfd0157f2ee99f971b2428f512c386f895` |
| ABIs | `arm64-v8a` for the phone, `x86_64` only for the emulator run |

A checkout under `third_party/llama.cpp` is used instead of the download when it
exists, which is what you want if you are working on the engine itself.

### Why scoring, not generation

A small model asked to write JSON writes garbage. So the app never asks for text:
it builds the list of actions that make sense on this screen, and asks the model
only *which one*. Every candidate is scored by log-likelihood, turned into
probabilities with the temperature the model was calibrated at, and taken only if
the top one clears the published threshold. Below it, the step goes to the user.

That is the design of [Andy-Select v2 2B](https://huggingface.co/corbanyax/andy-select-v2-2b-GGUF)
(Apache-2.0), which the app ships as its default model, and the prompt in
`ActionPrompt.kt` is a port of its `andy_select.py`, checked against the original
by a unit test.

### What a step costs

One prompt (the goal, six steps of history, up to 80 screen elements and the
allowed actions) plus a short continuation per candidate. The prompt is evaluated
once per step and its state restored for each candidate, because the model's
linear-attention layers cannot be rewound token by token.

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
