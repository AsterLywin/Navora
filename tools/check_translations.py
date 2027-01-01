#!/usr/bin/env python3
"""Fail if translations/template.json, EnStrings.kt or a language
pack drift from the English strings.xml source of truth.

Checks (read-only; run tools/export_translations.py to fix):
  - template.json string/plural keys and values == English
    strings.xml across all modules (translatable only);
  - EnStrings.kt carries exactly the same keys;
  - every translations/<code>.json pack uses only known keys
    (subset is fine — missing keys fall back to English) and
    keeps the same placeholder set (%1$s, %1$d, %%) per key.

Run from the repo root:  python3 tools/check_translations.py
Exit code 0 = in sync, 1 = drift (details on stdout).
"""
import glob
import importlib.util
import json
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def load_collector():
    path = os.path.join(ROOT, "tools", "export_translations.py")
    spec = importlib.util.spec_from_file_location("export_translations", path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def placeholders(text):
    return sorted(re.findall(r"%(?:\d+\$)?[a-zA-Z%]", text))


def enstrings_keys():
    path = os.path.join(
        ROOT, "core/media/src/main/kotlin/io/github/asterlywin/"
        "navora/core/media/EnStrings.kt")
    text = open(path, encoding="utf-8").read()
    # Generated lines look like:        "key" to "value",
    return set(re.findall(r'^\s+"((?:[^"\\]|\\.)*)" to ', text, re.M))


def main() -> int:
    strings, plurals, _differing = load_collector().collect()
    problems = []

    template = json.load(open(
        os.path.join(ROOT, "translations", "template.json"),
        encoding="utf-8"))
    t_strings = template.get("strings", {})
    t_plurals = template.get("plurals", {})
    for key in sorted(set(strings) - set(t_strings)):
        problems.append(f"template.json missing string key: {key}")
    for key in sorted(set(t_strings) - set(strings)):
        problems.append(f"template.json unknown string key: {key}")
    for key in sorted(set(strings) & set(t_strings)):
        if t_strings[key] != strings[key]:
            problems.append(f"template.json stale value for: {key}")
    if set(t_plurals) != set(plurals):
        problems.append(
            f"template.json plural keys {sorted(t_plurals)} "
            f"!= English {sorted(plurals)}")

    kt_keys = enstrings_keys()
    expected = set(strings) | set(plurals)
    for key in sorted(expected - kt_keys):
        problems.append(f"EnStrings.kt missing key: {key}")
    for key in sorted(kt_keys - expected):
        problems.append(f"EnStrings.kt unknown key: {key}")

    packs = sorted(
        f for f in glob.glob(os.path.join(ROOT, "translations", "*.json"))
        if os.path.basename(f) not in ("template.json", "index.json"))
    for path in packs:
        name = os.path.basename(path)
        pack = json.load(open(path, encoding="utf-8"))
        for key, value in pack.get("strings", {}).items():
            if key not in strings:
                problems.append(f"{name} unknown string key: {key}")
            elif placeholders(value) != placeholders(strings[key]):
                problems.append(f"{name} placeholder mismatch: {key}")
        for key in pack.get("plurals", {}):
            if key not in plurals:
                problems.append(f"{name} unknown plural key: {key}")

    if problems:
        print("Translation drift found "
              "(run python3 tools/export_translations.py):")
        for problem in problems:
            print(" -", problem)
        return 1
    print(f"Translations in sync: {len(strings)} strings, "
          f"{len(plurals)} plurals, {len(packs)} packs checked.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
