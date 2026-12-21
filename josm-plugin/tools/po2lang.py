#!/usr/bin/env python3
"""Translations for the strava-heatmap JOSM plugin.

    po2lang.py build <po-dir> <out-dir> <description>
        Writes <out-dir>/data/en.lang and <out-dir>/data/<lang>.lang, the format JOSM reads
        from a plugin jar (I18n.addTexts), and <out-dir>/MANIFEST.MF with the translated
        <lang>_Plugin-Description attributes.
    po2lang.py check <po-dir> <src-dir> <description>
        Fails if a tr()/trc() string of the sources, or the description, is missing in a .po
        file, or if a translation breaks its {0} placeholders or contains a straight quote
        (JOSM passes every string through MessageFormat, which treats ' as a quote: use ’).

Only the standard library is used.
"""
import ast
import re
import struct
import sys
from pathlib import Path


def parse_po(path):
    """Returns {key: translation}; key is msgid, or "_:ctx\\nmsgid" with a msgctxt (JOSM's format)."""
    entries, cur, field, fuzzy = {}, {}, None, False

    def flush():
        nonlocal cur, fuzzy
        if "msgid" in cur and cur["msgid"] and cur.get("msgstr") and not fuzzy:
            key = cur["msgid"]
            if "msgctxt" in cur:
                key = f"_:{cur['msgctxt']}\n{key}"
            entries[key] = cur["msgstr"]
        cur, fuzzy = {}, False

    for lineno, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        line = line.strip()
        if not line:
            flush()
        elif line.startswith("#,") and "fuzzy" in line:
            fuzzy = True
        elif line.startswith("#"):
            continue
        else:
            m = re.match(r'(msgctxt|msgid|msgstr)\s+(".*")$', line)
            if m:
                if m.group(1) in cur or (m.group(1) != "msgstr" and "msgstr" in cur):
                    flush()
                field = m.group(1)
                cur[field] = ast.literal_eval(m.group(2))
            elif line.startswith('"') and field:
                cur[field] += ast.literal_eval(line)
            else:
                sys.exit(f"{path}:{lineno}: cannot parse: {line}")
    flush()
    return entries


def load_all(po_dir):
    files = sorted(Path(po_dir).glob("*.po"))
    if not files:
        sys.exit(f"no .po files in {po_dir}")
    return {f.stem: parse_po(f) for f in files}


def short(s):
    return struct.pack(">H", s)


def build(po_dir, out_dir, description):
    langs = load_all(po_dir)
    keys = sorted({k for entries in langs.values() for k in entries if k != description})
    data = Path(out_dir, "data")
    data.mkdir(parents=True, exist_ok=True)
    with open(data / "en.lang", "wb") as en:
        for k in keys:
            b = k.encode("utf-8")
            en.write(short(len(b)) + b)
        en.write(short(0xFFFF))  # end of the single strings; this plugin has no plurals
    for lang, entries in langs.items():
        with open(data / f"{lang}.lang", "wb") as out:
            for k in keys:
                t = entries.get(k)
                if t is None:
                    out.write(short(0))  # missing
                elif t == k:
                    out.write(short(0xFFFE))  # same as the original
                else:
                    b = t.encode("utf-8")
                    out.write(short(len(b)) + b)
            out.write(short(0xFFFF))
    with open(Path(out_dir, "MANIFEST.MF"), "w", encoding="utf-8", newline="\n") as mf:
        mf.write("Manifest-Version: 1.0\n")
        for lang, entries in langs.items():
            if description in entries:
                mf.write(manifest_line(f"{lang}_Plugin-Description", entries[description]))
    print(f"po2lang: {len(keys)} strings, languages: {' '.join(langs)}")


def manifest_line(name, value):
    """A manifest attribute, wrapped at 72 bytes with continuation lines."""
    text, lines, line = f"{name}: {value}", [], ""
    for ch in text:
        limit = 72 if not lines else 71  # continuation lines start with a space
        if len((line + ch).encode("utf-8")) > limit:
            lines.append(line)
            line = ""
        line += ch
    lines.append(line)
    return "\n ".join(lines) + "\n"


def java_string(literal):
    return ast.literal_eval(literal)  # Java and Python agree on the escapes used here


STRING = r'"(?:[^"\\]|\\.)*"'
TR = re.compile(r'\btr\(\s*(' + STRING + r')')
TRC = re.compile(r'\btrc\(\s*(' + STRING + r')\s*,\s*(' + STRING + r')')
PLACEHOLDER = re.compile(r"\{\d+\}")


def check(po_dir, src_dir, description):
    wanted = {description}
    for f in Path(src_dir).rglob("*.java"):
        src = f.read_text(encoding="utf-8")
        wanted |= {java_string(m.group(1)) for m in TR.finditer(src)}
        wanted |= {f"_:{java_string(m.group(1))}\n{java_string(m.group(2))}" for m in TRC.finditer(src)}
    # strings JOSM itself translates, used through tr()
    wanted -= {"Imagery"}
    problems = []
    for lang, entries in load_all(po_dir).items():
        for k in sorted(wanted - entries.keys()):
            problems.append(f"{lang}: missing {k!r}")
        for k in sorted(entries.keys() - wanted):
            problems.append(f"{lang}: unused {k!r}")
        for k, t in entries.items():
            if sorted(PLACEHOLDER.findall(k)) != sorted(PLACEHOLDER.findall(t)):
                problems.append(f"{lang}: placeholders differ in {t!r}")
            if "'" in t:
                problems.append(f"{lang}: straight quote in {t!r}, use ’")
    for p in problems:
        print(p)
    if problems:
        sys.exit(f"po2lang check: {len(problems)} problem(s)")
    print(f"po2lang check: {len(wanted)} strings translated in every language")


if __name__ == "__main__":
    if len(sys.argv) != 5 or sys.argv[1] not in ("build", "check"):
        sys.exit(__doc__)
    (build if sys.argv[1] == "build" else check)(*sys.argv[2:])
