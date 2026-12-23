#!/usr/bin/env python3
"""Builds app/src/main/assets/emoji.tsv: the emoji to suggest for a French or English word.

    npm pack cldr-annotations-modern && tar xzf cldr-annotations-modern-*.tgz
    python3 tools/build_emoji.py package app/src/main/assets

Names and keywords come from Unicode CLDR (Unicode License v3). Run build_ngrams.py first: the most
common words of its models ("main", "face") are left out, as they'd bring an emoji at every sentence.
Each line is a word without accents, a tab, and its emoji, best first.
"""
import collections
import json
import re
import struct
import sys
import unicodedata

# Texting words the dictionary doesn't link to an emoji, or links to an odd one.
CHOSEN = """
merci:🙏 😊|thanks:🙏 😊|thx:🙏|mercii:🙏|please:🙏|stp:🙏|svp:🙏|bravo:👏 🎉|congrats:🎉 👏|felicitations:🎉 👏|congratulations:🎉 👏
mdr:😂 🤣|ptdr:🤣 😂|lol:😂 🤣|lmao:🤣 😂|haha:😂 😄|hahaha:😂 🤣|drole:😂|funny:😂|xd:😆
bisous:😘 💋|bisou:😘 💋|bises:😘|kiss:😘 💋|kisses:😘 💋|amour:❤️ 😍|love:❤️ 😍|aime:❤️|adore:😍 🥰|coeur:❤️ 💕|heart:❤️ 💕
anniversaire:🎂 🥳|birthday:🎂 🥳|fete:🎉 🥳|party:🎉 🥳|soiree:🎉 🥂|apero:🍻 🥂|sante:🥂 🍻|cheers:🥂 🍻|noel:🎄 🎅|christmas:🎄 🎅|cadeau:🎁|gift:🎁
ok:👌 👍|okay:👌 👍|parfait:👌 👍|perfect:👌 👍|super:🤩 👍|genial:🤩 🔥|cool:😎 👍|great:👍 🤩|top:👍 🔥|accord:👍 👌|yes:👍|nice:👍 😎
salut:👋 😊|bonjour:👋 😊|coucou:👋 😊|hello:👋 😊|hi:👋|hey:👋|bye:👋|ciao:👋|bienvenue:👋 🎉|welcome:👋 🎉
desole:😔 🙏|sorry:😔 🙏|pardon:🙏 😔|triste:😢 😔|sad:😢 😔|pleure:😭|cry:😭|dommage:😕 😢|courage:💪 🤞|chance:🍀 🤞|luck:🍀 🤞
fatigue:😴 🥱|tired:😴 🥱|dormir:😴 🛌|sleep:😴 🛌|dodo:😴|nuit:🌙 😴|night:🌙 😴|malade:🤒 🤢|sick:🤒 🤢|froid:🥶 ❄️|cold:🥶 ❄️|chaud:🥵 ☀️|hot:🥵 🔥
soleil:☀️ 😎|sun:☀️|pluie:🌧️ ☔|rain:🌧️ ☔|neige:❄️ ⛄|snow:❄️ ⛄|plage:🏖️ 🌊|beach:🏖️ 🌊|vacances:🏖️ ✈️|holidays:🏖️ ✈️|voyage:✈️ 🌍|travel:✈️ 🌍
cafe:☕|coffee:☕|biere:🍺 🍻|beer:🍺 🍻|vin:🍷|wine:🍷|pizza:🍕|manger:🍽️ 😋|faim:😋 🍽️|hungry:😋 🍽️|miam:😋|yummy:😋|resto:🍽️|restaurant:🍽️|gateau:🍰 🎂|cake:🍰 🎂
travail:💼 💻|work:💼 💻|boulot:💼|ordi:💻|train:🚆|avion:✈️|plane:✈️|voiture:🚗|car:🚗|velo:🚲|bike:🚲|maison:🏠|home:🏠|foot:⚽|football:⚽|sport:🏃 💪|musique:🎵 🎶|music:🎵 🎶|film:🎬 🍿|movie:🎬 🍿
chien:🐶 🐕|dog:🐶 🐕|chat:🐱 🐈|cat:🐱 🐈|feu:🔥|fire:🔥|idee:💡|idea:💡|argent:💰 💸|money:💰 💸|colere:😡 😤|angry:😡 😤|peur:😱 😨|scared:😱 😨|wow:😮 🤩|oups:😅 🙈|oops:😅 🙈|bebe:👶 🍼|baby:👶 🍼
"""


def fold(word):
    word = word.lower().replace("œ", "oe").replace("æ", "ae")
    return "".join(c for c in unicodedata.normalize("NFD", word) if unicodedata.category(c) != "Mn")


def common(path, count):
    data = open(path, "rb").read()
    at, words = 6, set()
    for _ in range(min(count, struct.unpack(">H", data[4:6])[0])):
        n = data[at]
        words.add(fold(data[at + 1:at + 1 + n].decode()))
        at += n + 2
    return words


package, assets = sys.argv[1:3]
skip = common(f"{assets}/words_fr.bin", 300) | common(f"{assets}/words_en.bin", 300)
found = collections.defaultdict(dict)
for language in "fr", "en":
    data = json.load(open(f"{package}/annotations/{language}/annotations.json"))["annotations"]["annotations"]
    for order, (emoji, names) in enumerate(data.items()):
        # Real emoji only: CLDR also names arrows, symbols and skin tones.
        if not (ord(emoji[0]) >= 0x1F300 and not 0x1F3FB <= ord(emoji[0]) <= 0x1F3FF) or emoji[0] in "🅰🅱🔀🔁🔂🔃🔄🔙🔚🔛🔜🔝":
            continue
        name = names.get("tts", [""])[0].replace("’", "'")
        for keyword in {name, *names.get("default", [])}:
            word = fold(keyword)
            if not re.fullmatch(r"[a-z]{3,}", word) or word in skip:
                continue
            # The emoji called exactly that, then those with the fewest other meanings.
            score = (word != fold(name), word not in fold(name).split(), len(names["default"]), order)
            found[word][emoji] = min(score, found[word].get(emoji, score))

# Emoji drawn as plain text unless a variation selector follows.
TEXT = re.compile("^[🌡🌤-🌬🌶🍽🎖🎗🎙-🎛🎞🎟🏋-🏎🏔-🏟🏳🏵🏷🐿👁📽🕉🕊🕯🕰🕳-🕹🖇🖊-🖍🖐🖥🖨🖱🖲🖼🗂-🗄🗑-🗓🗜-🗞🗡🗣🗨🗯🗳🗺🛋🛍-🛏🛠-🛥🛩🛰🛳]$")
lines = {}
for word, emoji in found.items():
    # Only emoji with the word in their name, and no gender variants: the others are far-fetched.
    good = [e for e in sorted(emoji, key=emoji.get) if not emoji[e][1] and "\u200d" not in e]
    if good:
        lines[word] = " ".join(e + "\ufe0f" if TEXT.match(e) else e for e in good[:2])
for entry in re.split(r"[|\n]", CHOSEN.strip()):
    word, emoji = entry.split(":")
    lines[word] = emoji
with open(f"{assets}/emoji.tsv", "w") as f:
    f.writelines(f"{w}\t{lines[w]}\n" for w in sorted(lines))
print(len(lines), "words")
