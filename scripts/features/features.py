#!/usr/bin/env python3
"""The template's feature catalog: what a project made from this template can be created with or without.

  features.py list                      prints every feature, group by group
  features.py check                     verifies the catalog against the repository (run by `./gradlew check`)
  features.py readme [--write]          prints, or writes into README.md, the section generated from the catalog
  features.py apply --dest DIR [--features a,b | --without a,b]
                                        cuts a fresh copy of the template down to the chosen features

The catalog is `scripts/features/catalog/*.json`, one file per group. A feature is `base` (always present, listed
in the README only) or `optional`. What belongs to an optional feature is declared in three ways:

  paths    files and folders (a trailing `/` for a folder, `*` allowed) deleted when the feature is left out;
  markers  in any text file: the lines between `feature:<id>:begin` and `feature:<id>:end` (each alone on its line,
           inside that file's comment syntax), or one line ending with a `feature:<id>:line` comment, are deleted
           when the feature is left out; when it is kept only the markers themselves go. A block may have a
           `feature:<id>:else` line: what follows it up to the end, written as comments, is what the file gets
           INSTEAD when the feature is left out (the comment prefix and one space are taken off each line);
  toggles  an exact piece of text in a file replaced by another when the feature is left out (for files that cannot
           carry a comment, or a value that must change instead of disappear).

The reserved id `template-only` marks what belongs to the template itself and never reaches a created project.
"""
import argparse
import glob
import json
import os
import re
import shutil
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."))
CATALOG_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "catalog")
TEMPLATE_ONLY = "template-only"
SKIPPED_DIRS = {".git", ".gradle", ".kotlin", ".idea", "build", "node_modules", "DerivedData", "xcuserdata"}
# The catalog and this script describe the markers, so they are full of them without carrying any.
SELF_DIR = os.path.join("scripts", "features")
ID = r"[a-z0-9]+(?:-[a-z0-9]+)*"
MARKER = re.compile(r"feature:(" + ID + r"):(begin|else|end|line)\b")
# A begin/end marker stands alone on its line, inside whatever comment syntax the file has.
BLOCK_LINE = re.compile(
    r"^\s*(//|#|<!--|/\*|;|(?i:rem)|@(?i:rem))?\s*feature:(" + ID + r"):(begin|else|end)\s*(?:-->|\*/)?\s*$"
)
# The comment prefixes an `else` part can be written in: its lines are that prefix, a space, and the real line.
ELSE_PREFIXES = ("//", "#", "rem", "@rem", ";")
# A line marker is a trailing comment; these are the forms it is removed in when the line stays.
LINE_TAILS = [
    re.compile(r"\s*//\s*feature:" + ID + r":line\s*$"),
    re.compile(r"\s*#\s*feature:" + ID + r":line\s*$"),
    re.compile(r"\s*<!--\s*feature:" + ID + r":line\s*-->\s*$"),
    re.compile(r"\s*/\*\s*feature:" + ID + r":line\s*\*/\s*$"),
]
README_START, README_END = "<!-- features:start -->", "<!-- features:end -->"


class CatalogError(Exception):
    pass


def load_catalog():
    groups = []
    for path in sorted(glob.glob(os.path.join(CATALOG_DIR, "*.json"))):
        with open(path, encoding="utf-8") as handle:
            try:
                group = json.load(handle)
            except json.JSONDecodeError as error:
                raise CatalogError(f"{os.path.relpath(path, ROOT)}: {error}")
        group["file"] = os.path.relpath(path, ROOT)
        groups.append(group)
    groups.sort(key=lambda group: (group.get("order", 0), group["group"]))
    features = {}
    for group in groups:
        for feature in group["features"]:
            fid = feature.get("id", "")
            if not re.fullmatch(ID, fid) or fid == TEMPLATE_ONLY:
                raise CatalogError(f"{group['file']}: '{fid}' is not a usable feature id")
            if fid in features:
                raise CatalogError(f"{group['file']}: feature '{fid}' is declared twice")
            if feature.get("kind") not in ("base", "optional"):
                raise CatalogError(f"{group['file']}: feature '{fid}' needs kind base or optional")
            for key in ("title", "summary"):
                if not feature.get(key, "").strip():
                    raise CatalogError(f"{group['file']}: feature '{fid}' has no {key}")
            feature["group"] = group["group"]
            features[fid] = feature
    return groups, features


def optional_ids(features):
    return [fid for fid, feature in features.items() if feature["kind"] == "optional"]


def text_files(root):
    for directory, dirs, files in os.walk(root):
        dirs[:] = [name for name in dirs if name not in SKIPPED_DIRS]
        relative = os.path.relpath(directory, root)
        if relative == SELF_DIR or relative.startswith(SELF_DIR + os.sep):
            dirs[:] = []
            continue
        for name in files:
            path = os.path.join(directory, name)
            if os.path.islink(path):
                continue
            try:
                with open(path, encoding="utf-8", newline="") as handle:
                    yield path, handle.read()
            except (UnicodeDecodeError, OSError):
                continue


def expand(root, pattern):
    return glob.glob(os.path.join(root, pattern.rstrip("/")))


def resolve(features, wanted):
    """The wanted optional features plus everything they require; returns (set, what was added and why)."""
    chosen, added, queue = set(), [], list(wanted)
    while queue:
        fid = queue.pop()
        if fid in chosen:
            continue
        chosen.add(fid)
        for needed in features[fid].get("requires", []):
            if needed not in chosen:
                if needed not in wanted:
                    added.append((needed, fid))
                queue.append(needed)
    return chosen, added


def parse_list(text, features, what):
    names = [name.strip() for name in text.split(",") if name.strip()]
    optional = set(optional_ids(features))
    for name in names:
        if name not in features:
            raise CatalogError(f"{what}: there is no feature '{name}'. Run with --list-features to see them.")
        if name not in optional:
            raise CatalogError(f"{what}: '{name}' is part of the base and is always present.")
    return names


def select(features, only, without):
    optional = optional_ids(features)
    if only is not None and without is not None:
        raise CatalogError("give --features or --without, not both")
    if only is not None:
        wanted = [] if only.strip() == "none" else optional if only.strip() == "all" else parse_list(
            only, features, "--features")
        return resolve(features, wanted)
    if without is not None:
        dropped = set(parse_list(without, features, "--without"))
        chosen, added = resolve(features, [fid for fid in optional if fid not in dropped])
        brought_back = sorted(dropped & chosen)
        if brought_back:
            needing = sorted({user for needed, user in added if needed in brought_back})
            raise CatalogError(
                f"--without: {', '.join(brought_back)} cannot be left out while {', '.join(needing)} stays: "
                "leave those out too."
            )
        return chosen, added
    return set(optional), []


# ---- markers ---------------------------------------------------------------------------------------------------

def strip_markers(text, keep):
    """Returns the text with the regions of features outside `keep` removed and every marker gone."""
    lines = text.split("\n")
    out, stack, changed, removed_any = [], [], False, False  # stack entries: [feature id, else prefix or None]
    for line in lines:
        bare = line.rstrip("\r")
        block = BLOCK_LINE.match(bare)
        if block:
            prefix, fid, edge = block.group(1), block.group(2), block.group(3)
            changed = True
            if edge == "begin":
                stack.append([fid, None])
            elif not stack or stack[-1][0] != fid:
                raise CatalogError(f"feature:{fid}:{edge} does not belong to the block that is open")
            elif edge == "else":
                if stack[-1][1] is not None:
                    raise CatalogError(f"feature:{fid}:else is given twice")
                if prefix is None or prefix.lower() not in ELSE_PREFIXES:
                    raise CatalogError(f"feature:{fid}:else needs a line comment ({', '.join(ELSE_PREFIXES)})")
                stack[-1][1] = prefix
            else:
                stack.pop()
            continue
        # A line stays when every open block wants it: the main part of a kept feature, the else part of a dropped one.
        if any((fid in keep) == (prefix is not None) for fid, prefix in stack):
            changed = removed_any = True
            continue
        for fid, prefix in reversed(stack):
            if prefix is None:
                continue
            indent = bare[: len(bare) - len(bare.lstrip())]
            body = bare.lstrip()
            if not body.lower().startswith(prefix.lower()):
                raise CatalogError(f"a line of the else part of '{fid}' does not start with {prefix}: {bare.strip()}")
            body = body[len(prefix):]
            line = indent + (body[1:] if body.startswith(" ") else body) + ("\r" if line.endswith("\r") else "")
            bare = line.rstrip("\r")
            changed = True
            break
        found = MARKER.search(line)
        if found and found.group(2) == "line":
            changed = True
            if found.group(1) not in keep:
                removed_any = True
                continue
            carriage = "\r" if line.endswith("\r") else ""
            body = line.rstrip("\r")
            for tail in LINE_TAILS:
                body, count = tail.subn("", body)
                if count:
                    break
            else:
                raise CatalogError(f"cannot take the marker off the line: {line.strip()}")
            line = body + carriage
        out.append(line)
    if stack:
        raise CatalogError(f"feature:{stack[-1][0]}:begin is never closed")
    result = "\n".join(out)
    if removed_any:
        # What a removed block leaves behind: two blank lines in a row, or a blank line before a closing brace.
        result = re.sub(r"\n(?:[ \t]*\r?\n){2,}", "\n\n", result)
        result = re.sub(r"\n[ \t]*\r?\n([ \t]*[}\])])", r"\n\1", result)
    return result, changed


# ---- readme ----------------------------------------------------------------------------------------------------

def readme_section(groups, features, chosen=None):
    """`chosen` None: the template's own section (everything, with ids). Otherwise: a created project's section."""
    out = [README_START]
    if chosen is None:
        out += [
            "## What this template adds to a plain KMP project",
            "",
            "Everything below is already wired and working. **Base** items are the frame every project gets. An item",
            "with a `name` is optional: `scripts/init.sh` takes `--features name,name` (only these),",
            "`--without name,name` (everything but these) or neither (everything); `--list-features` prints the list.",
            "Each title links to the full description of the mechanism in `docs/`.",
            "",
        ]
    else:
        out += ["## What this project has beyond a plain KMP project", ""]
    for group in groups:
        rows = []
        for feature in group["features"]:
            if feature["kind"] == "optional" and chosen is not None and feature["id"] not in chosen:
                continue
            name = f" (`{feature['id']}`)" if feature["kind"] == "optional" and chosen is None else ""
            title = f"**{feature['title']}**"
            if group.get("doc"):  # every mechanism has a section of its own there, under an anchor named by its id
                title = f"[{title}]({group['doc']}#{feature['id']})"
            rows.append(f"- {title}{name} — {feature['summary']}")
        if rows:
            heading = [f"### {group['group']}", ""]
            if group.get("doc"):
                heading += [f"In detail: [{group['doc']}]({group['doc']}).", ""]
            out += heading + rows + [""]
    out.append(README_END)
    return "\n".join(out)


def replace_readme_section(text, section):
    start, end = text.find(README_START), text.find(README_END)
    if start == -1 or end == -1 or end < start:
        raise CatalogError(f"README.md has no {README_START} … {README_END} section")
    return text[:start] + section + text[end + len(README_END):]


# ---- check -----------------------------------------------------------------------------------------------------

def check():
    problems = []
    groups, features = load_catalog()
    optional = set(optional_ids(features))

    for fid, feature in features.items():
        for needed in feature.get("requires", []):
            if needed not in optional:
                problems.append(f"{fid}: requires '{needed}', which is not an optional feature")
        if feature["kind"] == "base" and any(feature.get(key) for key in ("requires", "paths", "toggles")):
            problems.append(f"{fid}: a base feature has no requires, paths or toggles")
    for fid in optional:  # a requirement cycle would make two features impossible to leave out
        seen, queue = set(), list(features[fid].get("requires", []))
        while queue:
            current = queue.pop()
            if current == fid:
                problems.append(f"{fid}: requires itself through other features")
                break
            if current in seen or current not in features:
                continue
            seen.add(current)
            queue += features[current].get("requires", [])

    owner = {}
    for fid in optional:
        for pattern in features[fid].get("paths", []):
            matches = expand(ROOT, pattern)
            if not matches:
                problems.append(f"{fid}: path '{pattern}' matches nothing")
            if pattern.endswith("/") and not all(os.path.isdir(match) for match in matches):
                problems.append(f"{fid}: path '{pattern}' ends with / but is not a folder")
            for match in matches:
                relative = os.path.relpath(match, ROOT)
                if relative in owner:
                    problems.append(f"{fid}: path '{relative}' also belongs to {owner[relative]}")
                owner[relative] = fid

    marked = {}
    for path, text in text_files(ROOT):
        if "feature:" not in text:
            continue
        relative = os.path.relpath(path, ROOT)
        for number, line in enumerate(text.split("\n"), 1):
            for found in MARKER.finditer(line):
                fid, edge = found.group(1), found.group(2)
                where = f"{relative}:{number}"
                if fid != TEMPLATE_ONLY and fid not in optional:
                    problems.append(f"{where}: marker names '{fid}', which is not an optional feature")
                marked.setdefault(fid, set()).add(relative)
                if edge == "line":
                    if not any(tail.search(line.rstrip("\r")) for tail in LINE_TAILS):
                        problems.append(f"{where}: a :line marker must be a comment at the end of the line")
                elif not BLOCK_LINE.match(line.rstrip("\r")):
                    problems.append(f"{where}: a :{edge} marker must be alone on its line, inside a comment")
        for keep in (optional, set()):  # with everything and with nothing: both must come apart cleanly
            try:
                strip_markers(text, keep)
            except CatalogError as error:
                problems.append(f"{relative}: {error}")
                break

    for fid in sorted(optional):
        feature = features[fid]
        for toggle in feature.get("toggles", []):
            path = os.path.join(ROOT, toggle["file"])
            if not os.path.isfile(path):
                problems.append(f"{fid}: toggle file '{toggle['file']}' does not exist")
                continue
            with open(path, encoding="utf-8", newline="") as handle:
                count = handle.read().count(toggle["find"])
            if count != 1:
                problems.append(f"{fid}: toggle text is found {count} times in {toggle['file']}, must be once")
        if not feature.get("paths") and not feature.get("toggles") and fid not in marked:
            problems.append(f"{fid}: owns nothing (no paths, no markers, no toggles), so leaving it out does nothing")

    readme_path = os.path.join(ROOT, "README.md")
    with open(readme_path, encoding="utf-8") as handle:
        readme = handle.read()
    try:
        if replace_readme_section(readme, readme_section(groups, features)) != readme:
            problems.append("README.md: the features section is out of date; run scripts/features/features.py readme --write")
    except CatalogError as error:
        problems.append(str(error))
    return problems


# ---- apply -----------------------------------------------------------------------------------------------------

def apply(dest, chosen):
    groups, features = load_catalog()
    keep = set(chosen)
    dropped = [fid for fid in optional_ids(features) if fid not in keep]

    for fid in dropped:
        for pattern in features[fid].get("paths", []):
            for match in expand(dest, pattern):
                if os.path.isdir(match) and not os.path.islink(match):
                    shutil.rmtree(match)
                else:
                    os.remove(match)
                parent = os.path.dirname(match)
                while parent != dest and os.path.isdir(parent) and not os.listdir(parent):
                    os.rmdir(parent)
                    parent = os.path.dirname(parent)

    for path, text in text_files(dest):
        if "feature:" not in text:
            continue
        try:
            updated, changed = strip_markers(text, keep)
        except CatalogError as error:
            raise CatalogError(f"{os.path.relpath(path, dest)}: {error}")
        if changed:
            with open(path, "w", encoding="utf-8", newline="") as handle:
                handle.write(updated)

    for fid in dropped:
        for toggle in features[fid].get("toggles", []):
            path = os.path.join(dest, toggle["file"])
            if not os.path.isfile(path):
                continue  # the file went with another feature that was left out
            with open(path, encoding="utf-8", newline="") as handle:
                text = handle.read()
            found = text.count(toggle["find"])
            if found == 0:
                continue  # the text sat inside a block of another feature that was left out too
            if found > 1:
                raise CatalogError(f"{fid}: toggle text is found {found} times in {toggle['file']}")
            with open(path, "w", encoding="utf-8", newline="") as handle:
                handle.write(text.replace(toggle["find"], toggle["replace"]))

    readme_path = os.path.join(dest, "README.md")
    with open(readme_path, encoding="utf-8") as handle:
        readme = handle.read()
    with open(readme_path, "w", encoding="utf-8") as handle:
        handle.write(replace_readme_section(readme, readme_section(groups, features, chosen=keep)))

    leftovers = [
        f"{os.path.relpath(path, dest)}" for path, text in text_files(dest) if MARKER.search(text)
    ]
    if leftovers:
        raise CatalogError("markers are left in: " + ", ".join(sorted(leftovers)[:10]))
    return dropped


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest="command", required=True)
    commands.add_parser("list")
    commands.add_parser("check")
    readme = commands.add_parser("readme")
    readme.add_argument("--write", action="store_true")
    applying = commands.add_parser("apply")
    applying.add_argument("--dest", required=True)
    applying.add_argument("--features")
    applying.add_argument("--without")
    resolving = commands.add_parser("resolve")  # prints the chosen set, one id per line; used by tests
    resolving.add_argument("--features")
    resolving.add_argument("--without")
    arguments = parser.parse_args()

    try:
        groups, features = load_catalog()
        if arguments.command == "list":
            for group in groups:
                print(f"{group['group']}")
                for feature in group["features"]:
                    name = feature["id"] if feature["kind"] == "optional" else "(base)"
                    needs = feature.get("requires", [])
                    tail = f"  [needs {', '.join(needs)}]" if needs else ""
                    print(f"  {name:<28} {feature['title']}{tail}")
            return 0
        if arguments.command == "check":
            problems = check()
            for problem in problems:
                print(f"features: {problem}", file=sys.stderr)
            return 1 if problems else 0
        if arguments.command == "readme":
            section = readme_section(groups, features)
            if not arguments.write:
                print(section)
                return 0
            path = os.path.join(ROOT, "README.md")
            with open(path, encoding="utf-8") as handle:
                text = handle.read()
            with open(path, "w", encoding="utf-8") as handle:
                handle.write(replace_readme_section(text, section))
            return 0
        chosen, added = select(features, arguments.features, arguments.without)
        if arguments.command == "resolve":
            print("\n".join(sorted(chosen)))
            return 0
        for needed, user in added:
            print(f"features: '{needed}' is added because '{user}' needs it")
        dropped = apply(os.path.abspath(arguments.dest), chosen)
        print(f"features: {len(chosen)} optional features kept, {len(dropped)} left out"
              + (f" ({', '.join(sorted(dropped))})" if dropped else ""))
        return 0
    except CatalogError as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
