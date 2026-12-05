#!/usr/bin/env python3
"""Render the branch-build release notes, grouped by conventional commit prefix."""

import argparse
import re
import subprocess
import sys

PREFIX = re.compile(r"^(feat|fix|docs|ci)(?:\([^)]*\))?:\s*", re.IGNORECASE)
CATEGORY_ORDER = ("feat", "fix", "docs", "ci", "other")
CATEGORY_LABELS = {
    "feat": "Новые возможности",
    "fix": "Исправления",
    "docs": "Документация",
    "ci": "Сборка и CI",
    "other": "Прочее",
}


def read_commits(revision_range, fallback_limit):
    command = ["git", "log", "--no-decorate", "--format=%H%x09%s"]
    if revision_range:
        command.append(revision_range)
    else:
        command.extend(("-n", str(fallback_limit)))
    output = subprocess.check_output(command, text=True)
    commits = []
    for line in output.splitlines():
        full_hash, separator, subject = line.partition("\t")
        if separator:
            commits.append((full_hash, subject))
    return commits


def render(commits, base_url, max_commits, compare_base):
    total = len(commits)
    visible = commits[:max_commits]
    groups = {category: [] for category in CATEGORY_ORDER}

    for full_hash, subject in visible:
        match = PREFIX.match(subject)
        if match:
            category = match.group(1).lower()
            display_subject = subject[match.end():].strip() or subject
        else:
            category = "other"
            display_subject = subject
        short_hash = full_hash[:7]
        groups[category].append(
            f"- {display_subject} ([{short_hash}]({base_url}/commit/{full_hash}))"
        )

    sections = []
    for category in CATEGORY_ORDER:
        if groups[category]:
            sections.append(
                f"### {CATEGORY_LABELS[category]}\n" + "\n".join(groups[category])
            )

    if not sections:
        sections.append("- Нет изменений с предыдущего релиза.")

    overflow = total - len(visible)
    if overflow:
        if compare_base:
            sections.append(
                f"_Непоказанных коммитов: {overflow}. "
                f"[Сравнение]({base_url}/compare/{compare_base}...HEAD)._"
            )
        else:
            sections.append(f"_Непоказанных коммитов: {overflow}._")
    return "\n\n".join(sections)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", required=True, help="GitHub repository URL")
    parser.add_argument("--revision-range", help="git log revision range, e.g. v1..HEAD")
    parser.add_argument("--compare-base", help="previous release tag for the overflow link")
    parser.add_argument("--max-commits", type=int, default=60)
    parser.add_argument("--fallback-limit", type=int, default=15)
    args = parser.parse_args()
    if args.max_commits < 1 or args.fallback_limit < 1:
        parser.error("commit limits must be positive")

    try:
        commits = read_commits(args.revision_range, args.fallback_limit)
    except subprocess.CalledProcessError as exc:
        print(f"git log failed with exit code {exc.returncode}", file=sys.stderr)
        return exc.returncode or 1

    print(render(commits, args.base_url.rstrip("/"), args.max_commits, args.compare_base))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
