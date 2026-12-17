# Third-party notices

This document lists every third-party component that ships in the APK or is downloaded by the
app, with its authors and license. It complements [NOTICE.md](NOTICE.md) (fork provenance and
required source-code notice) and [docs/MODELS.md](docs/MODELS.md) (what each model does). The
same information is available inside the app under *About → Open source licenses*, which lists
these components plus every Gradle dependency. Verified 2026-12-07/08; see the "License notes"
column for components whose license markings need care.

## Components bundled into the APK

### Voice stack

| Component | Author | Version | License | License notes |
|---|---|---|---|---|
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) — speech inference runtime (Apache-2.0 AAR, also used for VAD) | Xiaomi Corporation / k2-fsa contributors | 1.13.8 | Apache-2.0 | contains [ONNX Runtime](https://github.com/microsoft/onnxruntime) (MIT) |
| [Silero VAD](https://github.com/snakers4/silero-vad) v5 — voice activity detection model | Silero Team | v5 | MIT | |
| [SenseVoice Small](https://github.com/FunAudioLLM/SenseVoice) (int8, 2024-07-17) — speech recognition model, **bundled** | FunAudioLLM, Alibaba Group | 2024-07-17 | Apache-2.0, MIT | see [License notes for SenseVoice](#license-notes-for-sensevoice) |
| [MacBERT4CSC](https://huggingface.co/shibing624/macbert4csc-base-chinese) (int8 ONNX) — optional whole-sentence AI correction model | shibing624 (model), Xenova (ONNX export) | 2024-01 | Apache-2.0 | [ModelScope `Xenova/macbert4csc-base-chinese`](https://www.modelscope.cn/models/Xenova/macbert4csc-base-chinese) |
| [DPDFNet2](https://github.com/Xiaobin-Rong/dpdfnet) — speech enhancement (denoising) model, **bundled** | Xiaobin Rong | 2025 | Apache-2.0 | [sherpa-onnx release `speech-enhancement-models`](https://github.com/k2-fsa/sherpa-onnx/releases/tag/speech-enhancement-models) |
| [jieba word list](https://github.com/fxsjy/jieba) — two-character word subset used as the AI-correction gate dictionary, **bundled** | Sun Junyi | dict.txt | MIT | |
| [ONNX Runtime (Android Java API)](https://github.com/microsoft/onnxruntime) — inference runtime for the AI correction model | Microsoft | 1.22.0 | MIT | its `libonnxruntime.so` also serves sherpa-onnx |

### Input method engine (forked from fcitx5-android)

| Component | Author | Version | License |
|---|---|---|---|
| [fcitx5](https://github.com/fcitx/fcitx5) | The Fcitx Project | 5.1.21 | LGPL-2.1-or-later |
| [fcitx5-chinese-addons](https://github.com/fcitx/fcitx5-chinese-addons) (Pinyin) | The Fcitx Project | 5.1.14 | GPL-2.0-or-later, LGPL-2.1-or-later |
| [libime](https://github.com/fcitx/libime) (incl. kenlm) | The Fcitx Project | 1.1.16 | LGPL-2.1-or-later |
| [fcitx5-lua](https://github.com/fcitx/fcitx5-lua) | The Fcitx Project | 5.0.18 | LGPL-2.1-or-later |

### RIME stack (bundled into the main APK)

| Component | Author | Version | License |
|---|---|---|---|
| [fcitx5-rime](https://github.com/fcitx/fcitx5-rime) (bridge) | The Fcitx Project | 5.1.16 | LGPL-2.1-or-later |
| [librime](https://github.com/rime/librime) (Rime core) | The Rime Project | 1.16.1 | BSD-3-Clause |
| [librime-lua](https://github.com/hchunhui/librime-lua) | hchunhui | 68f9c36 | BSD-3-Clause |
| [librime-octagram](https://github.com/lotem/librime-octagram) (grammar engine, statically linked into librime.so) | lotem | dfcc151 | **GPL-3.0-only** |
| [librime-predict](https://github.com/rime/librime-predict) | The Rime Project | 920bd41 | BSD-3-Clause |
| [rime-prelude](https://github.com/rime/rime-prelude) | The Rime Project | 541e03e | LGPL-3.0-only |
| [rime-essay](https://github.com/rime/rime-essay) | The Rime Project | 054920d | LGPL-3.0-only |
| [rime-luna-pinyin](https://github.com/rime/rime-luna-pinyin) | The Rime Project | 0c6d8e3 | LGPL-3.0-or-later |
| [rime-stroke](https://github.com/rime/rime-stroke) | The Rime Project | 1e8fff9 | LGPL-3.0-or-later |
| [rime-frost](https://github.com/gaboolic/rime-frost) 白霜拼音 (dictionary set, grammar `zh-moqi.gram`, own OpenCC config) | gaboolic | snapshot inlined in this repository (`lib/rime/src/main/cpp/rime-frost`) | **GPL-3.0-only** — sources are part of this repository |

### Native support libraries

| Component | Author | Version | License |
|---|---|---|---|
| [OpenCC](https://github.com/BYVoid/OpenCC) | BYVoid | 1.2.0 | Apache-2.0 |
| [Boost](https://www.boost.org/) | Boost contributors | 1.90.0 | BSL-1.0 |
| [glog](https://github.com/google/glog) | Google | 0.7.1 | BSD-3-Clause |
| [leveldb](https://github.com/google/leveldb) | Google | 1.23 | BSD-3-Clause |
| [yaml-cpp](https://github.com/jbeder/yaml-cpp) | jbeder | 0.9.0 | MIT |
| [zstd](https://github.com/facebook/zstd) | Facebook | 1.5.7 | BSD-3-Clause, GPL-2.0-only |
| [libuv](https://github.com/libuv/libuv) | libuv contributors | 1.52.0 | MIT |
| [Lua](https://www.lua.org/) | PUC-Rio | 5.4.7 | MIT |
| [marisa-trie](https://github.com/rime/marisa-trie) | s-yata / The Rime Project | 0.3.1 | BSD-2-Clause, LGPL-2.1-or-later |
| [libintl-lite](https://github.com/j-jorge/libintl-lite) | j-jorge | edbb306 | BSL-1.0 |

### Other bundled assets

The launcher icon (a capsule microphone with sound-wave bars) is an original
drawing by the Local Voice IME contributors; it replaces the earlier icon, which
used the "keyboard voice" glyph from
[Material Icons](https://github.com/google/material-design-icons) (Apache-2.0).

## Components downloaded by the app on request (not bundled)

| Component | Author | License | Downloaded from |
|---|---|---|---|
| [SenseVoice Small, fine-tuned](https://github.com/Lewin671/sensevoice-finetune) (int8, 2026-10-09) | FunAudioLLM, Alibaba Group; fine-tuned by the Local Voice IME contributors | Apache-2.0 | [GitHub release `model-20261009`](https://github.com/Lewin671/sensevoice-finetune/releases/tag/model-20261009) |
| [FireRedASR2](https://github.com/FireRedTeam/FireRedASR2S) AED (int8) — optional refinement model | FireRedTeam | Apache-2.0 | [ModelScope `csukuangfj/FireRedASR2-AED-onnx`](https://www.modelscope.cn/models/csukuangfj/FireRedASR2-AED-onnx) |
| [CT-Transformer](https://www.modelscope.cn/models/iic/speech_ct_transformer_zh-cn-wenchun) punctuation (int8) — optional auto-punctuation model | iic/ModelScope (model), k2-fsa (ONNX export) | 2024-04 | Apache-2.0 | [ModelScope `ranger810/sherpa-onnx-punct-ct-transformer-zh-en-vocab272727-2024-04-12-int8`](https://www.modelscope.cn/models/ranger810/sherpa-onnx-punct-ct-transformer-zh-en-vocab272727-2024-04-12-int8) (same bytes as the [official sherpa-onnx release](https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models)) |

## License notes for SenseVoice

The SenseVoice Small markings have varied over time; for the commercial release this fork
records the following verification trail:

- **2026-12-07/08**: [ModelScope model cards](https://www.modelscope.cn/models/iic/SenseVoiceSmall)
  and Hugging Face mirrors mark the model **Apache-2.0**; the official repository's
  [LICENSE file](https://github.com/FunAudioLLM/SenseVoice/blob/main/LICENSE) is **MIT**
  ("Copyright (c) 2025 FunASR"). Both are permissive open-source licenses; commercial
  redistribution and modification are allowed, with attribution retained in this notice.
- An **earlier** model card version marked the *FunASR Model Open Source License Agreement 1.1*
  (a custom, non-open-source license). This fork does not rely on that marking; the bundled
  files are the ones from the [sherpa-onnx release archive](https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models)
  (`sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17`, same SHA-256), mirrored on
  [ModelScope](https://www.modelscope.cn/models/pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue).
