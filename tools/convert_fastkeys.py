#!/usr/bin/env python3
"""Convert a FastKeys export (.fdb) and phrase files (.fkp) into Snippet Popup CSV files.

Usage:
  python3 -I convert_fastkeys.py --fdb "Team Sharing Texts.fdb" \
      --fkp "Team Sharing Texts/Phrase files/Common Abbreviations.fkp" ... --out outdir

Output columns: abbreviation (display name), expansion, group, trigger (original FastKeys abbreviation).
Credentials and government/tax IDs are skipped by default (see SENSITIVE_* below).
"""
import argparse
import csv
import os
import re
import sys

# FastKeys abbreviations whose content is a credential or personal/government ID.
SENSITIVE_ABBR = {
    "zpaye", "zcompanyhousecode", "zeori", "zgovernmentid", "ztaxpayersid", "zvat",
    "zcompanieshousepersonalcode", "zduns", "zdriver", "znational", "znhs", "zpassm", "zlibrary",
}
SENSITIVE_GROUPS = {"Coding"}  # the group holding API keys

SEP = "•"        # bullet between fields
NEWLINE = "¶"    # pilcrow = line break inside a snippet
RTF_SPLIT = "♥"  # heart: RTF version, then plain-text version
BOX = "▬"        # separator inside %INPUT_...% and %SELECT_...% fields
END_MARK = "∟"   # end of the entry block
GROUP_MARK = "→" # starts the next group
ZWJ = "‍"        # zero-width joiner


def clean_text(t: str) -> str:
    if RTF_SPLIT in t:
        t = t.split(RTF_SPLIT, 1)[1]
    t = t.replace(NEWLINE, "\n")
    for ch in "!#+^":
        t = t.replace("{" + ch + "}", ch)
    t = t.replace("{{}", "{").replace("{}}", "}")
    return t.replace(" ", " ")


def placeholders(t: str) -> str:
    """%INPUT_x...% and %SELECT_x...% become [label]; the app has no fill-in forms yet."""
    def repl(m):
        parts = m.group(2).split(BOX)
        label = (parts[1] if len(parts) > 1 and parts[1].strip() else parts[0]).strip()
        return "[" + label + "]"
    t = re.sub(r"%(INPUT|SELECT)_([^%]*)%", repl, t)
    t = re.sub(r"%A_([A-Za-z]+)%", r"[\1]", t)
    t = t.replace("%FirstName%", "[FirstName]")
    return t


def split_alternatives(text: str):
    """FastKeys lists several choices in one entry, each after a line starting with '/'."""
    chunks = re.split(r"\n/", text)
    merged = []
    for c in chunks:
        if merged and c.startswith(ZWJ):   # zero-width joiner continues an emoji
            merged[-1] += c
        else:
            merged.append(c)
    return [c for c in merged if c.strip()]


def label_for(name: str, chunk: str, n: int, total: int) -> str:
    if total == 1:
        return name
    first = chunk.strip().splitlines()[0] if chunk.strip() else str(n)
    first = first if len(first) <= 38 else first[:37] + "…"
    return f"{name}: {first}"


def convert_fdb(path):
    raw = open(path, encoding="utf-8-sig").read().splitlines()
    groups = None
    section = 0
    rows, skipped = [], {"commands": 0, "sensitive": [], "phrase_files": 0}
    seen_groups_line = False
    for line in raw:
        if line.strip() == END_MARK and rows:   # end marker after the first block of entries
            break
        if not seen_groups_line and "|" in line and SEP not in line:
            groups = line.split("|")
            seen_groups_line = True
            continue
        if not seen_groups_line:
            continue
        if line.strip() == GROUP_MARK:
            section += 1
            continue
        parts = line.split(SEP)
        if len(parts) < 13 or parts[0] not in ("0", "1"):
            continue
        abbr, text, name, typ = parts[1], parts[2], parts[11], parts[12]
        group = groups[section] if groups and section < len(groups) else ""
        if typ == "Phrase File":
            skipped["phrase_files"] += 1
            continue
        if typ != "Send":
            skipped["commands"] += 1
            continue
        if abbr in SENSITIVE_ABBR or group in SENSITIVE_GROUPS:
            skipped["sensitive"].append(name)
            continue
        text = placeholders(clean_text(text))
        name = placeholders(name.replace(" ", " "))
        chunks = [c.rstrip("\n") for c in split_alternatives(text)]
        for i, c in enumerate(chunks, 1):
            row = [label_for(name or abbr, c, i, len(chunks)), c, group, abbr]
            if row not in rows:
                rows.append(row)
    return rows, skipped


def convert_fkp(path, group):
    rows = []
    for line in open(path, encoding="utf-8-sig").read().splitlines():
        m = re.match(r"::([^:]*)::(.*)$", line)
        if not m:
            continue
        trig, body = m.group(1), m.group(2)
        if not body:
            continue
        body = re.sub(r"\{(Left|Right|Up|Down|Home|End)[^}]*\}", "", body)   # cursor moves
        body = body.replace("`n", "\n").replace("`t", "\t")
        for ch in "!#+^":
            body = body.replace("{" + ch + "}", ch)
        rows.append([trig, body, group, trig])
    return rows


def write_csv(path, rows):
    with open(path, "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f, lineterminator="\r\n")
        w.writerow(["abbreviation", "expansion", "group", "trigger"])
        w.writerows(rows)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--fdb")
    ap.add_argument("--fkp", nargs="*", default=[])
    ap.add_argument("--out", required=True)
    ap.add_argument("--strip-prefix", default="", help="remove this prefix from triggers, e.g. z")
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    if a.fdb:
        rows, sk = convert_fdb(a.fdb)
        pre = a.strip_prefix.lower()
        if pre:
            for r in rows:
                if len(r[3]) > len(pre) and r[3].lower().startswith(pre):
                    r[3] = r[3][len(pre):]
        write_csv(os.path.join(a.out, "snippets.csv"), rows)
        print(f"snippets.csv: {len(rows)} snippets")
        print(f"skipped: {sk['commands']} macros/commands, {sk['phrase_files']} phrase-file links")
        print("skipped as sensitive:", "; ".join(sk["sensitive"]))
    for p in a.fkp:
        g = os.path.splitext(os.path.basename(p))[0]
        rows = convert_fkp(p, g)
        out = os.path.join(a.out, "extra-" + g.lower().replace(" ", "-") + ".csv")
        write_csv(out, rows)
        print(f"{os.path.basename(out)}: {len(rows)} entries")


if __name__ == "__main__":
    sys.exit(main())
