"""The product is NextPOS and our people are the NextPOS Admin Team (NXTPOSV2-350, owner 2026-12-16).

The former company name must not come back. This fails when a change adds it, in any spelling and
any case, anywhere it doesn't have a reason to be: a changed file's added lines, a file's new name,
the commit messages, or the pull request's title and description. The only places it may stay are
in nextpos/brand-allowlist.txt, which only the owner changes (guard area "loop").

  python tools/check_brand.py --base origin/main      check what this branch adds (CI)
  python tools/check_brand.py --count                 how many lines in the repo still hold it,
                                                      by top folder, outside the allowlist

CI passes the pull request's title and description in PR_TITLE and PR_BODY.
"""
import argparse
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ALLOWLIST = os.path.join(ROOT, "nextpos", "brand-allowlist.txt")
# Any spelling: with or without a space, dash, underscore or dot between the two words, any case.
NAME = re.compile(r"(?<![a-z])open[\s_.\-]*nodes?(?![a-z])", re.IGNORECASE)
# Files that must hold the spellings to do their job.
EXEMPT = {"nextpos/brand-allowlist.txt", "nextpos/check_brand.py"}


def allowed_texts(path=ALLOWLIST):
    """Each allowlist line is '<exact text> | <reason>'; a hit inside that text is allowed."""
    texts = []
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            text, sep, reason = line.partition(" | ")
            if not sep or not reason.strip():
                raise SystemExit(f"FAIL: allowlist line without a reason: {line}")
            texts.append(text.strip())
    return texts


def hits(line, allowed):
    """The spellings in a line that no allowlist text covers."""
    found = []
    for m in NAME.finditer(line):
        covered = False
        for text in allowed:
            start = line.find(text)
            while start != -1:
                if start <= m.start() and m.end() <= start + len(text):
                    covered = True
                    break
                start = line.find(text, start + 1)
            if covered:
                break
        if not covered:
            found.append(m.group(0))
    return found


def git(*args):
    return subprocess.run(["git", *args], cwd=ROOT, capture_output=True, text=True, encoding="utf-8",
                          errors="replace", check=True).stdout


def added_lines(base):
    """(file, line) for every line this branch adds, and each new or renamed file's name."""
    out = []
    current = None
    for line in git("diff", "--unified=0", "--no-color", "--find-renames", f"{base}...HEAD").splitlines():
        if line.startswith("+++ "):
            current = line[6:] if line.startswith("+++ b/") else None
            if current:
                out.append((current, current))
        elif line.startswith("+") and current:
            out.append((current, line[1:]))
    return out


def check(base, pr_title="", pr_body=""):
    allowed = allowed_texts()
    problems = []
    for path, line in added_lines(base):
        if path in EXEMPT:
            continue
        for h in hits(line, allowed):
            problems.append(f"{path}: adds \"{h}\": {line.strip()[:120]}")
    for sha_line in git("log", "--format=%H %s%n%b%x00", f"{base}..HEAD").split("\x00"):
        for line in sha_line.splitlines():
            for h in hits(line, allowed):
                problems.append(f"a commit message holds \"{h}\": {line.strip()[:120]}")
    for label, text in (("the pull request's title", pr_title), ("the pull request's description", pr_body)):
        for line in (text or "").splitlines():
            for h in hits(line, allowed):
                problems.append(f"{label} holds \"{h}\": {line.strip()[:120]}")
    return problems


def count():
    allowed = allowed_texts()
    by_folder = {}
    for path in git("ls-files").splitlines():
        if path in EXEMPT:
            continue
        full = os.path.join(ROOT, path)
        n = len(hits(path, allowed))
        try:
            with open(full, encoding="utf-8") as f:
                for line in f:
                    n += len(hits(line, allowed))
        except (UnicodeDecodeError, FileNotFoundError, IsADirectoryError, PermissionError):
            pass
        if n:
            top = path.split("/", 1)[0] if "/" in path else "(top)"
            by_folder[top] = by_folder.get(top, 0) + n
    return by_folder


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--base", help="the branch this is checked against, such as origin/main")
    parser.add_argument("--count", action="store_true", help="count what's left in the repo")
    args = parser.parse_args(argv)
    if args.count or not args.base:
        folders = count()
        total = sum(folders.values())
        print(f"Former company name, outside the allowlist: {total}")
        for top, n in sorted(folders.items(), key=lambda kv: -kv[1]):
            print(f"  {top}: {n}")
        if not args.base:
            return 0
    problems = check(args.base, os.environ.get("PR_TITLE", ""), os.environ.get("PR_BODY", ""))
    if problems:
        print("FAIL: this change adds the former company name. Say \"NextPOS\" for the product and "
              "\"NextPOS Admin Team\" for our people (NXTPOSV2-350). Only the owner adds to "
              "nextpos/brand-allowlist.txt.")
        for p in problems:
            print("  " + p)
        return 1
    print("PASS: nothing added holds the former company name.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
