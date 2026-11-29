#!/usr/bin/env python3
"""Convert a FastKeys export (.fdb) and phrase files (.fkp) into Snippet Popup CSV files.

Usage:
  python3 -I convert_fastkeys.py --fdb "Team Sharing Texts.fdb" \
      --fkp "Team Sharing Texts/Phrase files/Common Abbreviations.fkp" ... --out outdir

Output columns: abbreviation (display name), expansion, group, trigger, auto, sensitive.
Triggers starting coding-api or personal- (and the legacy z-prefixed ID triggers below) are flagged
sensitive: the app hides them behind the PIN lock. Triggers in AUTO_TRIGGERS expand on space.
"""
import argparse
import csv
import os
import re
import sys

# Triggers whose content is a credential or personal/government ID: locked behind the app's PIN.
SENSITIVE_PREFIXES = ("coding-api", "personal-")
SENSITIVE_ABBR = {   # legacy z-prefixed triggers from older settings files
    "zpaye", "zcompanyhousecode", "zeori", "zgovernmentid", "ztaxpayersid", "zvat",
    "zcompanieshousepersonalcode", "zduns", "zdriver", "znational", "znhs", "zpassm", "zlibrary",
}
SENSITIVE_GROUPS = {"Coding"}  # legacy group holding API keys
# Snippets that expand as soon as the trigger is typed and followed by a space.
AUTO_TRIGGERS = {"sigper", "bwm", ":'", ":(", ":)", "runnypoo"}


def is_sensitive(trigger, group=""):
    t = trigger.lower()
    return t.startswith(SENSITIVE_PREFIXES) or t in SENSITIVE_ABBR or group in SENSITIVE_GROUPS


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
    """Read the Snippets block (third block) of a FastKeys settings file."""
    lines = open(path, encoding="utf-8-sig").read().splitlines()
    blocks, cur = [], []
    for ln in lines:
        cur.append(ln)
        if ln.strip() == END_MARK:
            blocks.append(cur)
            cur = []
    if len(blocks) < 3:
        raise SystemExit("Not a FastKeys settings file: expected 5 blocks, found %d" % len(blocks))
    blk = blocks[2]
    groups = blk[0].split("|")
    rows, skipped = [], {"commands": 0, "phrase_files": 0, "locked": []}
    section = 0
    for line in blk[2:]:
        if line.strip() == END_MARK:
            break
        if line.strip() == "→":
            section += 1
            continue
        parts = line.split(SEP)
        if len(parts) < 13 or parts[0] not in ("0", "1"):
            continue
        abbr, text, name, typ = parts[1], parts[2], parts[11], parts[12]
        group = groups[section] if section < len(groups) else ""
        if typ == "Phrase File":
            skipped["phrase_files"] += 1
            continue
        if typ != "Send" or not abbr:
            skipped["commands"] += 1
            continue
        locked = is_sensitive(abbr, group)
        if locked:
            skipped["locked"].append(name)
        text = placeholders(clean_text(text))
        name = placeholders(name.replace("\u00a0", " "))
        chunks = [c.rstrip("\n") for c in split_alternatives(text)]
        for i, c in enumerate(chunks, 1):
            row = [label_for(name or abbr, c, i, len(chunks)), c, group, abbr,
                   "1" if abbr in AUTO_TRIGGERS else "", "1" if locked else ""]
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
        w.writerow(["abbreviation", "expansion", "group", "trigger", "auto", "sensitive"][:len(rows[0]) if rows else 4])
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
        print("locked behind PIN:", "; ".join(sk["locked"]))
    for p in a.fkp:
        g = os.path.splitext(os.path.basename(p))[0]
        rows = convert_fkp(p, g)
        out = os.path.join(a.out, "extra-" + g.lower().replace(" ", "-") + ".csv")
        write_csv(out, rows)
        print(f"{os.path.basename(out)}: {len(rows)} entries")


if __name__ == "__main__":
    sys.exit(main())
