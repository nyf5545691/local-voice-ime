# Notices

## This is a modified version of fcitx5-android

Local Voice IME is a fork of [fcitx5-android](https://github.com/fcitx5-android/fcitx5-android),
Copyright 2021-2026 Fcitx5 for Android Contributors, licensed under the GNU Lesser General Public
License, version 2.1 or (at your option) any later version. The full license text is in
[LICENSE](LICENSE).

Local Voice IME is distributed under the same license (LGPL-2.1-or-later). It is an independent
project: it is **not affiliated with, endorsed by, or supported by** the Fcitx project. Please do
not report problems with this fork to upstream.

The complete corresponding source code of every released APK is this repository at the tag of
the release, including its git submodules. Build instructions are in [README.md](README.md).

### Changes made to upstream (since 2026-10-02, based on upstream commit `e6199a28`)

- Added on-device voice dictation: everything under
  `app/src/main/java/org/fcitx/fcitx5/android/input/voice/`, and the hooks into upstream files
  listed in [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#hooks-in-upstream-files).
- Changed the application id (`io.github.lewin671.localvoiceime`), the application name and the
  launcher icon, so that the fork cannot be mistaken for, and can be installed next to, the
  original app. As a consequence, plugins built for the original app do not load in this fork.
- Added the `RECORD_AUDIO` permission, and the `INTERNET` permission, used only to download a
  speech model on the user's request ([docs/PRIVACY.md](docs/PRIVACY.md)).
- Changed the default long-press action of the space bar to voice dictation.
- Removed upstream's Google Play and F-Droid store metadata.
- Added `scripts/`, `docs/`, `AGENTS.md`; moved the upstream README to `docs/UPSTREAM_README.md`.

The exact changes, with dates, are recorded in the git history: `git log e6199a28..HEAD`.

## Third-party components added by this fork

The runtime, the voice activity detection model and the SenseVoice Small recognition model
are downloaded by `scripts/fetch-voice-assets.sh` and bundled into the APK. The optional
models (a fine-tuned SenseVoice Small and FireRedASR2) are not distributed with the app: the
app downloads them from GitHub (fine-tuned) or ModelScope (FireRedASR2) when the user asks
for it. They are separate works under their own licenses.

| Component | Author | License |
|---|---|---|
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 1.13.8 — speech inference runtime | Xiaomi Corporation / k2-fsa contributors | [Apache-2.0](https://github.com/k2-fsa/sherpa-onnx/blob/master/LICENSE) |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) — bundled in sherpa-onnx | Microsoft Corporation | [MIT](https://github.com/microsoft/onnxruntime/blob/main/LICENSE) |
| [SenseVoice Small](https://github.com/FunAudioLLM/SenseVoice) (model name: `SenseVoiceSmall`) — speech recognition model, **bundled into the APK**; ONNX conversion from the sherpa-onnx project ([ModelScope mirror](https://www.modelscope.cn/models/pengzhendong/sherpa-onnx-sense-voice-zh-en-ja-ko-yue)) | FunAudioLLM, Alibaba Group | [Apache-2.0](https://www.modelscope.cn/models/iic/SenseVoiceSmall) (model cards) and [MIT](https://github.com/FunAudioLLM/SenseVoice/blob/main/LICENSE) (repository LICENSE); see [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) for the verification trail |
| [SenseVoice Small, fine-tuned](https://github.com/Lewin671/sensevoice-finetune) (model name: `SenseVoiceSmall`, fine-tuned 2026-10-09) — optional alternative to the model above, **downloaded by the app on request, not bundled**; fine-tuned and exported with [sensevoice-finetune](https://github.com/Lewin671/sensevoice-finetune) ([release `model-20261009`](https://github.com/Lewin671/sensevoice-finetune/releases/tag/model-20261009)) | FunAudioLLM, Alibaba Group; fine-tuned by the Local Voice IME contributors | [Apache-2.0](https://github.com/FunAudioLLM/SenseVoice/blob/main/LICENSE); fine-tuning does not change the model license |
| [FireRedASR2](https://github.com/FireRedTeam/FireRedASR2S) AED (model name: `FireRedASR2-AED`) — optional second speech recognition model, **downloaded by the app on request, not bundled**; ONNX conversion from the sherpa-onnx project ([ModelScope](https://www.modelscope.cn/models/csukuangfj/FireRedASR2-AED-onnx)) | FireRedTeam | [Apache-2.0](https://github.com/FireRedTeam/FireRedASR2S/blob/main/LICENSE) |
| [Silero VAD](https://github.com/snakers4/silero-vad) v5 — voice activity detection model | Silero Team | [MIT](https://github.com/snakers4/silero-vad/blob/master/LICENSE) |
| [rime-frost](https://github.com/gaboolic/rime-frost) 白霜拼音 — bundled Rime dictionary set (schemas, dictionaries, `zh-moqi.gram` grammar, own OpenCC config); snapshot inlined in this repository | gaboolic | [GPL-3.0](https://github.com/gaboolic/rime-frost/blob/master/LICENSE) — sources are part of this repository |

The launcher icon (a capsule microphone with sound-wave bars) is an original
drawing by the Local Voice IME contributors; it replaces the earlier icon, which
used the "keyboard voice" glyph from
[Material Icons](https://github.com/google/material-design-icons) (Apache-2.0).

Components inherited from upstream (Fcitx5, libime, fcitx5-chinese-addons, Lua, OpenCC, Boost, …)
keep their licenses; they are listed in the app under *About → Open source licenses*, together
with the components above. [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md) is the complete,
single-place list of everything bundled in or downloaded by the app, and is also viewable in
the app under *About → Open source licenses → Third-party notices*.
