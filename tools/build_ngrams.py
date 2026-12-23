#!/usr/bin/env python3
"""Builds the next-word models in app/src/main/assets/ from French-English sentence pairs.

    curl -O https://d2l-data.s3-accelerate.amazonaws.com/fra-eng.zip
    python3 tools/build_ngrams.py fra-eng.zip app/src/main/assets

The sentences come from Tatoeba (tatoeba.org, CC BY 2.0) through manythings.org/anki.
The tokeniser must match Tokens in core/.../Prediction.kt.

File format, big-endian: "INK1", u16 word count, then
  words     per word, most frequent first: u8 UTF-8 length, bytes, u8 probability
  bigrams   per context word: u8 follower count, then (u16 word, u8 probability) each
  trigrams  u32 context count, then per context, sorted: u16, u16, u8 follower count, followers
Context word 0xFFFF is the start of a sentence. A probability p is stored as round(-16 * ln p),
capped at 255.
"""
import collections
import io
import math
import random
import re
import struct
import sys
import zipfile

START = "<s>"
START_ID = 0xFFFF
MAX_BIGRAMS, MAX_TRIGRAMS = 32, 12
MAX_WORDS = 30000

ELISION = r"(?:[jldcmtsn]|qu|jusqu|lorsqu|puisqu|quoiqu|quelqu)'(?=[^\W\d_])"
WORD = re.compile(rf"{ELISION}|[^\W\d_]+(?:['-][^\W\d_]+)*|[.!?…\n]|\S", re.IGNORECASE)
# Tatoeba's stock characters: thousands of sentences about them would skew every suggestion.
STOCK = re.compile(r"\b(Tom|Mary|Marie|Boston|John|Bob|Jack|Ken|Jim|Bill)\b")


def tokens(sentence):
    text = sentence.replace("’", "'").replace("\u202f", " ").replace("\xa0", " ")
    return WORD.findall(text)


def is_word(token):
    return token[0].isalpha()


def quantise(p):
    return min(255, max(0, round(-16 * math.log(p))))


def build(sentences):
    casing = collections.defaultdict(collections.Counter)
    parsed = []
    for s in sentences:
        toks = tokens(s)
        parsed.append([t.lower() for t in toks])
        first = True
        for t in toks:
            if is_word(t):
                if not first:
                    casing[t.lower()][t] += 1
                first = False
            elif t in ".!?…":
                first = True

    uni = collections.Counter(t for toks in parsed for t in toks if is_word(t))
    words = [w for w, c in uni.most_common(MAX_WORDS) if c >= 2]
    ids = {w: i for i, w in enumerate(words)}
    total = sum(uni.values())
    bi, tri = collections.defaultdict(collections.Counter), collections.defaultdict(collections.Counter)
    for toks in parsed:
        a, b = None, START
        for t in toks:
            if not is_word(t):
                # Punctuation inside a sentence breaks the context; the end of one starts another.
                a, b = None, (START if t in ".!?…" else None)
                continue
            if b is not None:
                bi[b][t] += 1
                if a is not None:
                    tri[a, b][t] += 1
            a, b = b, t

    out = io.BytesIO()
    out.write(b"INK1" + struct.pack(">H", len(words)))
    for w in words:
        shown = casing[w].most_common(1)[0][0] if casing[w] else w
        raw = shown.encode()
        out.write(struct.pack("B", len(raw)) + raw + struct.pack("B", quantise(uni[w] / total)))

    def followers(counter, limit, least):
        n = sum(counter.values())
        kept = [(ids[w], quantise(c / n)) for w, c in counter.most_common(limit) if w in ids and c >= least]
        out.write(struct.pack("B", len(kept)))
        for i, p in kept:
            out.write(struct.pack(">HB", i, p))

    followers(bi[START], MAX_BIGRAMS, 2)
    for w in words:
        followers(bi[w], MAX_BIGRAMS, 1)
    code = lambda w: START_ID if w == START else ids.get(w)
    kept = {}
    for (a, b), c in tri.items():
        if code(a) is not None and code(b) is not None and sum(c.values()) >= 3:
            kept[code(a), code(b)] = c
    out.write(struct.pack(">I", len(kept)))
    for (a, b), c in sorted(kept.items()):
        out.write(struct.pack(">HH", a, b))
        followers(c, MAX_TRIGRAMS, 1)
    return out.getvalue(), len(words), len(kept)


def main():
    source, target = sys.argv[1:3]
    held = sys.argv[3] if len(sys.argv) > 3 else None  # writes 5% of the sentences here instead of training on them
    lines = zipfile.ZipFile(source).read("fra-eng/fra.txt").decode().splitlines()
    for column, language in enumerate(("en", "fr")):
        sentences = sorted({l.split("\t")[column] for l in lines})
        sentences = [s for s in sentences if not STOCK.search(s)]
        if held:
            random.Random(1).shuffle(sentences)
            cut = len(sentences) // 20
            with open(f"{held}/{language}.txt", "w") as f:
                f.write("\n".join(sentences[:cut]))
            sentences = sentences[cut:]
        data, words, contexts = build(sentences)
        with open(f"{target}/words_{language}.bin", "wb") as f:
            f.write(data)
        print(f"{language}: {len(sentences)} sentences, {words} words, {contexts} trigram contexts, {len(data)} bytes")


main()
