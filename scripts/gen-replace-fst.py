# -*- coding: utf-8 -*-
"""
Generate sherpa-onnx HomophoneReplacer files for 逸夫AI输入法 (local-voice-ime).

Outputs (into voice/assets/voice/hr/):
  - lexicon.txt   official general char/word -> pinyin lexicon (downloaded,
                  see https://github.com/k2-fsa/sherpa-onnx/releases/tag/hr-files)
  - replace.fst   compiled from the curated TARGETS list below

Rule semantics: pronunciation -> word FORCING. Any recognized text whose
pronunciation equals PRON is rewritten to WORD. This catches every homophone
spelling (玄界/悬界/旋戒 -> 玄戒芯片), not just pre-listed wrong strings.

Safety policy: only words whose same-pronunciation alternatives are never
legitimate standalone words. Pairs where BOTH forms are legitimate
(报道/报到, 时间/时艰, 视频/食品, 会议/会意, 手机/手记, 优惠/幽会, 多少/都少,
部署/部属, 继而/既而, 诬蔑/污蔑) stay in Kotlin TextCorrector as
context-anchored rules and MUST NOT be added here.

FST construction (must mirror kaldifst TextNormalizer + sherpa-onnx
homophone-replacer runtime):
  - input labels  = raw bytes of the pronunciation string (ASCII byte values)
  - output labels = raw bytes of the corrected Chinese word (UTF-8, >=128)
    or the same pron byte for passthrough
  - runtime feeds word-group pronunciations concatenated (no separators),
    so rules may span word segmentation boundaries
  - state 0: verbatim arcs (weight 1.0) for every possible pron byte
  - rule tries: weight 0.4 arcs + eps-input emission arcs (0.4 each), so
    ShortestPath always prefers a matching rule (0.4*(n+1) < n for n>=1)
  - lexicon multi-reading chars: runtime keeps only the FIRST reading seen
    in lexicon.txt (InitLexicon skips duplicates), so rule inputs are
    generated for all reading combinations (capped) to cover every case.

Usage: python scripts/gen-replace-fst.py
"""
import itertools
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
HR_DIR = os.path.join(ROOT, "voice", "assets", "voice", "hr")
LEXICON = os.path.join(HR_DIR, "lexicon.txt")
OUT_FST = os.path.join(HR_DIR, "replace.fst")

# ---------------------------------------------------------------------------
# Curated safe targets: pron-forcing is only allowed when every homophone
# spelling is "garbage" or a negligible variant. Keep conservative.
# ---------------------------------------------------------------------------
TARGETS = [
    # 帐/账 family — 帐X is a legacy variant, 账X is the standard form
    "账号", "账户", "账单", "账目", "账面", "账本",
    "记账", "转账", "付账", "算账", "查账", "还账", "欠账",
    # 在/再 family — 在X as a word prefix is garbage
    "再次", "再也", "再来",
    # 既/即
    "既然",
    # four-char idioms, wrong spellings are never words
    "迫不及待", "一如既往", "甘拜下风", "世外桃源", "不胫而走",
    # misc never-legitimate homophones
    "备受", "装潢", "重叠", "度假", "度假村", "好像", "像样",
    "毕竟", "彻底", "按捺", "抱怨", "花销", "明信片",
    "束缚", "作祟", "通缉", "通牒", "竞争",
    "急躁", "暴躁", "浮躁", "干燥",
    # high-frequency dictation words, homophones are garbage strings
    "已经", "以后", "以前", "一直", "秘密",
    "然后", "于是", "因此", "虽然", "如果", "只要", "这样", "那么",
    "什么", "怎么", "因为", "所以", "但是", "可以", "应该",
    "现在", "公司", "工作", "问题", "安排", "安装", "价格", "便宜",
    "服务", "手续", "订单", "付款", "快递", "邮件", "地址",
    "朋友", "孩子", "爸爸", "妈妈", "爷爷", "奶奶", "谢谢", "辛苦",
    "名字", "明天", "昨天", "早上", "晚上", "中午", "上午", "下午", "几点",
    "电话", "微信", "电脑", "图片", "照片", "语音", "密码", "短信", "消息",
    "银行", "验证码",
]

MAX_VARIANTS = 4  # reading-combination cap per target


def load_lexicon(path):
    """Mirror sherpa-onnx InitLexicon: first occurrence wins; tone digits
    normalized exactly like the C++ code (append '1' when missing)."""
    word_first = {}      # word -> pron string (first occurrence, runtime view)
    word_readings = {}   # word -> [pron strings in file order] (for variants)
    with open(path, encoding="utf-8") as f:
        for line in f:
            parts = line.split()
            if len(parts) < 2:
                continue
            word = parts[0]
            pron = "".join(
                p if p[-1] in "1234" else p + "1" for p in parts[1:]
            )
            word_readings.setdefault(word, []).append(pron)
            if word not in word_first:
                word_first[word] = pron
    return word_first, word_readings


def pron_variants(word, word_first, word_readings):
    """Pronunciation candidates for a target word, matching the runtime
    word2pron_ lookup order (word entry first, else char-by-char)."""
    if word in word_first:
        return [word_first[word]]
    per_char = []
    for ch in word:
        readings = word_readings.get(ch)
        if not readings:
            # char unknown to the lexicon — runtime would leave it raw and
            # no pron rule can ever match; skip the whole word
            return []
        per_char.append(readings)
    combos = ["".join(p) for p in itertools.product(*per_char)]
    if len(combos) <= MAX_VARIANTS:
        return combos
    # keep the first-reading combo plus a few alternatives
    first = "".join(r[0] for r in per_char)
    others = [c for c in combos if c != first][: MAX_VARIANTS - 1]
    return [first] + others


def build_fst_text(rules):
    """rules: list of (pron_string, word). Returns AT&T text for compile()."""
    pron_bytes = set()
    for pron, _ in rules:
        pron_bytes.update(pron.encode("utf-8"))
    # unknown lexicon chars are passed through raw (bytes >= 128)
    pron_bytes.update(range(128, 256))

    lines = ["0"]  # state 0 is both start and final
    for b in sorted(pron_bytes):
        lines.append(f"0 0 {b} {b} 1.0")

    trie = {}       # (state, byte) -> state
    next_state = 1
    for pron, word in rules:
        cur = 0
        for b in pron.encode("utf-8"):
            key = (cur, b)
            if key not in trie:
                trie[key] = next_state
                next_state += 1
            nxt = trie[key]
            lines.append(f"{cur} {nxt} {b} 0 0.4")
            cur = nxt
        # emit the corrected word bytes via eps-input arcs, then return to 0
        word_bytes = word.encode("utf-8")
        for i, wb in enumerate(word_bytes):
            if i < len(word_bytes) - 1:
                lines.append(f"{cur} {next_state} 0 {wb} 0.4")
                cur = next_state
                next_state += 1
            else:
                lines.append(f"{cur} 0 0 {wb} 0.4")
    return "\n".join(lines) + "\n"


def main():
    if not os.path.exists(LEXICON):
        print(f"ERROR: {LEXICON} missing — download the official lexicon from "
              "https://github.com/k2-fsa/sherpa-onnx/releases/download/hr-files/lexicon.txt")
        sys.exit(1)
    word_first, word_readings = load_lexicon(LEXICON)
    print(f"lexicon: {len(word_first)} entries")

    rules = []
    seen_pron = {}
    skipped = []
    for word in TARGETS:
        variants = pron_variants(word, word_first, word_readings)
        if not variants:
            skipped.append((word, "char missing in lexicon"))
            continue
        for pron in variants:
            if pron in seen_pron and seen_pron[pron] != word:
                skipped.append((word, f"pron conflict {pron} -> {seen_pron[pron]}"))
                continue
            seen_pron[pron] = word
            rules.append((pron, word))
    for w, why in skipped:
        print(f"  skipped {w}: {why}")
    print(f"rules: {len(rules)}")

    text = build_fst_text(rules)
    import kaldifst
    fst = kaldifst.compile(text)
    # compose requires the rule fst sorted by input label
    kaldifst.arcsort(fst, "ilabel")
    fst.write(OUT_FST)
    print(f"written {OUT_FST} ({os.path.getsize(OUT_FST)} bytes)")

    # --- local verification with kaldifst TextNormalizer (1-arg form takes
    # the pron string as raw bytes, mirroring the runtime pron pipeline) ---
    tn = kaldifst.TextNormalizer(OUT_FST)
    ok, bad = 0, []
    for pron, word in rules:
        got = tn.normalize(pron)
        if got == word:
            ok += 1
        else:
            bad.append((pron, word, got))
    print(f"verify: {ok}/{len(rules)} rules rewrite correctly")
    for pron, word, got in bad[:10]:
        print(f"  FAIL {pron}: want {word!r} got {got!r}")
    # identity checks
    for t in ["xia4mian4shi4", "hao3de2", "bu4cuo4"]:
        got = tn.normalize(t)
        print(f"  identity {t!r} -> {got!r}", "OK" if got == t else "FAIL")


if __name__ == "__main__":
    main()
