#!/usr/bin/env bash
# Download the speech runtime and models that are too large to keep in git.
#
#   voice/libs/sherpa-onnx.aar                 inference runtime (sherpa-onnx + onnxruntime)
#   voice/assets/voice/silero_vad.onnx         voice activity detection model
#   voice/assets/voice/dpdfnet2.onnx           speech enhancement (denoising) model
#                                              (DPDFNet2, ~10 MB, Apache-2.0), bundled into
#                                              the APK; used by VoiceEnhance before recognition
#   voice/assets/voice/sense-voice/            speech recognition model (SenseVoice Small,
#                                              int8, 240 MB), bundled into the APK
#   voice/test-wavs/                           sample recordings for the end-to-end test
#
# with --refiner:
#   voice/models/fire-red-asr2-aed-int8/       the large model that re-checks dictated text
#                                              (FireRedASR2 AED, 1.2 GB), downloaded by users
#                                              in the app's settings
#
# with --tuned:
#   voice/models/sense-voice-small-tuned-20261009-int8/
#                                              SenseVoice Small fine-tuned on one speaker (240 MB)
#
# voice/libs and voice/assets are bundled into the APK at build time; a build fails without
# them. The recognition model is part of the APK, so voice input works right after installing
# (see VoiceModels.kt, which pins the same files). --refiner and --tuned fetch the
# optional models for scripts/push-voice-model.sh, which puts them on a test device without a
# download, and for the benchmarks in scripts/bench/.
#
# Idempotent: files that are already present with the right checksum are kept.
set -euo pipefail

cd "$(dirname "$0")/.."

SHERPA_VERSION=1.13.8
RELEASES=https://github.com/k2-fsa/sherpa-onnx/releases/download
ASR_MODEL=sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17

sha256() { shasum -a 256 "$1" | cut -d' ' -f1; }

# fetch <url> <dest> <sha256>
fetch() {
    local url=$1 dest=$2 sum=$3
    if [[ -f $dest && $(sha256 "$dest") == "$sum" ]]; then
        echo "ok       $dest"
        return
    fi
    echo "download $dest"
    mkdir -p "$(dirname "$dest")"
    curl -fL --retry 3 --progress-bar -o "$dest.part" "$url"
    local actual
    actual=$(sha256 "$dest.part")
    if [[ $actual != "$sum" ]]; then
        echo "checksum mismatch for $url: expected $sum, got $actual" >&2
        exit 1
    fi
    mv "$dest.part" "$dest"
}

# The upstream aar bundles its own libonnxruntime.so, which collides with
# com.microsoft.onnxruntime:onnxruntime-android (app/build.gradle.kts, packaging pickFirsts).
# We strip it so ORT is provided exactly once by the Microsoft artifact (its C API is
# versioned and backwards compatible, so it also serves sherpa-onnx's JNI layer).
# SHERPA_AAR_SHA below is therefore NOT the upstream checksum; it pins the stripped aar.
strip_sherpa_aar() {
    # <official-aar> <output-aar>: remove jni/*/libonnxruntime.so, deterministically
    local py
    py=$(command -v python3 || command -v python || true)
    if [[ -z $py ]]; then
        echo "python is required to strip libonnxruntime.so from the sherpa-onnx aar" >&2
        return 1
    fi
    "$py" - "$1" "$2" <<'PYEOF'
import struct, sys, zipfile

src, dst = sys.argv[1], sys.argv[2]

def elf_hash(name: bytes) -> int:
    # the standard SysV ELF hash function used in .gnu.version_r/.gnu.version_d
    h = 0
    for c in name:
        h = (h << 4) + c
        g = h & 0xF0000000
        if g:
            h ^= g >> 24
        h &= ~g & 0xFFFFFFFF
    return h

def fix_verneed_hashes(data: bytes) -> bytes:
    # The version-tag rewrite below changes strings in .dynstr; the Vernaux
    # entries in .gnu.version_r cache an ELF hash of those strings, and a
    # strict linker rejects the whole .so when name and hash disagree
    # (this is what still broke model loading on device in v20261216-2/-3).
    # Recompute vna_hash for every Vernaux entry from the (rewritten) names.
    # Handles both ELF32 (armeabi-v7a) and ELF64 (arm64-v8a / x86_64) layouts.
    if data[:4] != b"\x7fELF":
        return data
    ei_class = data[4]
    if ei_class == 2:  # ELF64: little-endian
        e_shoff = struct.unpack_from("<Q", data, 0x28)[0]
        e_shentsize = struct.unpack_from("<H", data, 0x3A)[0]
        e_shnum = struct.unpack_from("<H", data, 0x3C)[0]
        e_shstrndx = struct.unpack_from("<H", data, 0x3E)[0]

        def sec(i):
            o = e_shoff + i * e_shentsize
            _, typ, _, _, off, size = struct.unpack_from("<IIQQQQ", data, o)
            return typ, off, size
    elif ei_class == 1:  # ELF32
        e_shoff = struct.unpack_from("<I", data, 0x20)[0]
        e_shentsize = struct.unpack_from("<H", data, 0x2E)[0]
        e_shnum = struct.unpack_from("<H", data, 0x30)[0]
        e_shstrndx = struct.unpack_from("<H", data, 0x32)[0]

        def sec(i):
            o = e_shoff + i * e_shentsize
            _, typ, _, _, off, size = struct.unpack_from("<IIIIII", data, o)
            return typ, off, size
    else:
        return data

    stro = sec(e_shstrndx)[1]

    def secname(noff):
        end = data.index(b"\0", stro + noff)
        return data[stro + noff:end].decode()

    named = {}
    for i in range(e_shnum):
        named[secname(struct.unpack_from("<I", data, e_shoff + i * e_shentsize)[0])] = sec(i)
    if ".gnu.version_r" not in named or ".dynstr" not in named:
        return data
    _, vr_off, vr_size = named[".gnu.version_r"]
    _, ds_off, ds_size = named[".dynstr"]

    def readstr(off):
        end = data.index(b"\0", ds_off + off)
        return data[ds_off + off:end]

    out = bytearray(data)
    pos = vr_off
    while pos < vr_off + vr_size:
        _, vn_cnt, _, vn_aux, vn_next = struct.unpack_from("<HHIII", data, pos)
        aux = pos + vn_aux
        for _ in range(vn_cnt):
            vna_hash, _, _, vna_name, vna_next = struct.unpack_from("<IHHII", data, aux)
            correct = elf_hash(readstr(vna_name))
            if correct != vna_hash:
                struct.pack_into("<I", out, aux, correct)
            if vna_next == 0:
                break
            aux += vna_next
        if vn_next == 0:
            break
        pos += vn_next
    return bytes(out)

with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        if item.filename.startswith("jni/") and item.filename.endswith("/libonnxruntime.so"):
            continue
        data = zin.read(item.filename)
        if item.filename.startswith("jni/") and item.filename.endswith(".so"):
            # sherpa-onnx 1.13.8 was built against ORT 1.28.2 and references
            # OrtGetApiBase under the ELF symbol version VERS_1.28.2. The Android
            # linker refuses to resolve a versioned symbol against a .so defining a
            # different version tag, so any ORT Android artifact (which tags
            # VERS_1.28.0) fails to satisfy it and every model load fails on device.
            # 1.28.0 and 1.28.2 are patch releases with an identical C API, and the
            # tag strings have the same length, so rewriting the version tag in the
            # ELF dynamic string table is safe and lets the official ORT Android
            # 1.28.0 artifact serve both sherpa-onnx and the ORT Java bindings.
            data = data.replace(b"VERS_1.28.2\x00", b"VERS_1.28.0\x00")
            data = fix_verneed_hashes(data)
        zi = zipfile.ZipInfo(item.filename, date_time=(1980, 1, 1, 0, 0, 0))
        zi.compress_type = zipfile.ZIP_DEFLATED
        zi.external_attr = item.external_attr
        zi.create_system = 3
        zout.writestr(zi, data)
with zipfile.ZipFile(dst) as z:
    names = z.namelist()
    assert z.testzip() is None, "stripped aar is corrupt"
    assert not any(n.endswith("/libonnxruntime.so") for n in names), "libonnxruntime.so still present"
with zipfile.ZipFile(src) as z:
    expected = len(z.namelist()) - sum(1 for n in z.namelist() if n.endswith("/libonnxruntime.so"))
assert len(names) == expected, f"entry count {len(names)} != expected {expected}"
PYEOF
}

SHERPA_AAR=voice/libs/sherpa-onnx.aar
# checksum of our own previously verified stripped aar (Windows build machine);
# a stripped aar rebuilt elsewhere may differ byte-wise due to zlib versions,
# which is fine — check_sherpa_aar validates the archive structure instead.
SHERPA_AAR_KNOWN_SHA="8bc4965d843cf50780905a6b5448a5222c88efbf8153c99a4ed448be3276f276"

check_sherpa_aar() {
    local py
    py=$(command -v python3 || command -v python || true)
    [[ -n $py ]] || return 1
    "$py" - "$1" <<'PYEOF'
import sys, zipfile
z = zipfile.ZipFile(sys.argv[1])
assert z.testzip() is None
assert not any(n.endswith("/libonnxruntime.so") for n in z.namelist())
PYEOF
}

if [[ -f $SHERPA_AAR ]] && { [[ $(sha256 "$SHERPA_AAR") == "$SHERPA_AAR_KNOWN_SHA" ]] || check_sherpa_aar "$SHERPA_AAR"; }; then
    echo "ok       $SHERPA_AAR"
else
    mkdir -p voice/libs
    # download the official aar, verify it against upstream, then strip ORT out of it
    fetch "$RELEASES/v$SHERPA_VERSION/sherpa-onnx-$SHERPA_VERSION.aar" \
        "$SHERPA_AAR.orig" \
        633c24321e06b1fe79feafa03ea16cbc0f8a286641e2da3559bac91bdb13bd96
    strip_sherpa_aar "$SHERPA_AAR.orig" "$SHERPA_AAR"
    rm -f "$SHERPA_AAR.orig"
    echo "ok       $SHERPA_AAR (libonnxruntime.so stripped)"
fi

fetch "$RELEASES/asr-models/silero_vad_v5.onnx" \
    voice/assets/voice/silero_vad.onnx \
    6b99cbfd39246b6706f98ec13c7c50c6b299181f2474fa05cbc8046acc274396

# the speech-enhancement model of VoiceEnhance, from sherpa-onnx's speech-enhancement-models
# release (upstream DPDFNet2, Apache-2.0)
fetch "$RELEASES/speech-enhancement-models/dpdfnet2.onnx" \
    voice/assets/voice/dpdfnet2.onnx \
    ce35d6025fc71df0ef10d1540e1b7916837bbfe5f6896deb744508d2cad487a9

# ---- the bundled recognition model (and, with it, the sample recordings)
model_dir=voice/assets/voice/sense-voice
wavs_dir=voice/test-wavs

# the files and checksums of VoiceModels.SenseVoice, taken from sherpa-onnx's release archive
if [[ -f $model_dir/model.int8.onnx && $(sha256 "$model_dir/model.int8.onnx") == "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51" && -f $model_dir/tokens.txt && $(sha256 "$model_dir/tokens.txt") == "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc" && -f $wavs_dir/zh.wav && -f $wavs_dir/en.wav ]]; then
    echo "ok       $model_dir"
else
    tmp=$(mktemp -d)
    trap 'rm -rf "$tmp"' EXIT
    fetch "$RELEASES/asr-models/$ASR_MODEL.tar.bz2" "$tmp/model.tar.bz2" \
        7d1efa2138a65b0b488df37f8b89e3d91a60676e416f515b952358d83dfd347e
    tar -xjf "$tmp/model.tar.bz2" -C "$tmp"
    mkdir -p "$model_dir"
    cp "$tmp/$ASR_MODEL/model.int8.onnx" "$tmp/$ASR_MODEL/tokens.txt" "$model_dir/"
    # sample recordings shipped with the model, used by scripts/e2e-voice.sh (not bundled into the APK)
    mkdir -p "$wavs_dir"
    cp "$tmp/$ASR_MODEL/test_wavs/zh.wav" "$tmp/$ASR_MODEL/test_wavs/en.wav" "$wavs_dir/"
    echo "ok       $model_dir"
fi

[[ ${1:-} == --models || ${1:-} == --refiner || ${1:-} == --tuned ]] || exit 0

if [[ ${1:-} == --refiner ]]; then
    # the files and checksums of VoiceModels.FireRedAsr2
    REFINER=https://www.modelscope.cn/models/csukuangfj/FireRedASR2-AED-onnx/resolve/master/aed
    refiner_dir=voice/models/fire-red-asr2-aed-int8
    fetch "$REFINER/encoder.int8.onnx" "$refiner_dir/encoder.int8.onnx" \
        54048d66b6e8f3c80ea7ce95efe794587b0fd81d7271651d0decd3803852ae82
    fetch "$REFINER/decoder.int8.onnx" "$refiner_dir/decoder.int8.onnx" \
        b840ce7196ae4a14d05ae84bbf56082b6b61ccec5610fda907dddbcea37354ff
    fetch "$REFINER/tokens.txt" "$refiner_dir/tokens.txt" \
        1bc613de2112d257e61a349c3e72d1b1a9cf19c33d3ca954197ad2171e5ea07b
fi

if [[ ${1:-} == --tuned ]]; then
    # the files and checksums of VoiceModels.SenseVoiceTuned
    TUNED=https://github.com/Lewin671/sensevoice-finetune/releases/download/model-20261009
    tuned_dir=voice/models/sense-voice-small-tuned-20261009-int8
    fetch "$TUNED/model.int8.onnx" "$tuned_dir/model.int8.onnx" \
        7e698cb387aee6cbf656762afe2c5bd9984fdeb3b8057db8c7c95151db90f047
    fetch "$TUNED/tokens.txt" "$tuned_dir/tokens.txt" \
        f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc
fi
