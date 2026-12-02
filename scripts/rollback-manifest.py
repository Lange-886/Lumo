#!/usr/bin/env python3
"""
Deterministic rollback updater for gh-pages/update.json and gh-pages/releases.json.
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import pathlib
import sys


def main() -> int:
    parser = argparse.ArgumentParser(description="Roll back update.json to a verified historical stable release")
    parser.add_argument("--pages-dir", required=True)
    parser.add_argument("--target-tag", required=True)
    parser.add_argument("--bad-tag", required=True)
    parser.add_argument("--bad-version-code", default="")
    args = parser.parse_args()

    pages = pathlib.Path(args.pages_dir)
    hist_path = pages / "releases.json"
    if not hist_path.exists():
        print(f"Error: {hist_path} not found", file=sys.stderr)
        return 1

    hist = json.loads(hist_path.read_text(encoding="utf-8"))
    recalled = set(hist.get("recalledVersionCodes", []))
    if args.bad_version_code.strip().isdigit():
        recalled.add(int(args.bad_version_code.strip()))

    target_entry = next(
        (r for r in hist.get("releases", []) if r.get("tagName") == args.target_tag),
        None,
    )
    if target_entry is None:
        print(f"Error: Target tag '{args.target_tag}' not found in {hist_path}", file=sys.stderr)
        return 1

    sorted_recalled = sorted(recalled)
    target_entry["recalledVersionCodes"] = sorted_recalled
    hist["updatedAt"] = dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    hist["latestTag"] = args.target_tag
    hist["recalledVersionCodes"] = sorted_recalled
    hist["releases"] = [r for r in hist.get("releases", []) if r.get("tagName") != args.bad_tag]

    (pages / "update.json").write_text(
        json.dumps(target_entry, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    hist_path.write_text(
        json.dumps(hist, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(f"Rolled back update.json -> {args.target_tag}; recalledVersionCodes={sorted_recalled}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
