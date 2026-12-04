#!/usr/bin/env python3
"""Creates projects from the template with many different feature sets and checks each of them.

  matrix.py plan [--random N] [--seed S]            prints the feature sets that would be tried
  matrix.py run --out DIR --level static|config|build [--random N] [--seed S] [--only NAME,NAME] [--keep]

The sets: everything; nothing (`--features none`); every optional feature left out alone; every optional feature
kept alone (with what it requires); N random subsets. Levels, each including the previous:

  static  the project is created, no marker is left, nothing of a left-out feature is on disk, git is clean
  config  `./gradlew help` configures every module
  build   `./gradlew detekt detektTestNames testDebugUnitTest :app:assembleDebug` (and `:build-checks:test`
          when that module is in)

Projects are built one after another. The report is DIR/report.md; a failed project is kept with its log.
"""
import argparse
import os
import random
import shutil
import subprocess
import sys
import time

import features as catalog

TEMPLATE = catalog.ROOT


def plan(features, random_count, seed):
    optional = sorted(catalog.optional_ids(features))
    sets = [("all", None, None), ("none", "none", None)]
    for fid in optional:
        # Leaving a feature out means leaving out what needs it too: init.sh refuses the half-way set.
        dropped, grew = {fid}, True
        while grew:
            more = {other for other in optional if set(features[other].get("requires", [])) & dropped}
            grew = not more <= dropped
            dropped |= more
        sets.append((f"without-{fid}", None, ",".join(sorted(dropped))))
    for fid in optional:
        sets.append((f"only-{fid}", fid, None))
    generator = random.Random(seed)
    for index in range(random_count):
        size = generator.randint(1, max(1, len(optional) - 1))
        sets.append((f"random-{index + 1:02d}", ",".join(sorted(generator.sample(optional, size))), None))
    return sets


def run(command, cwd, log, timeout):
    with open(log, "a", encoding="utf-8") as handle:
        handle.write(f"\n$ {' '.join(command)}\n")
        handle.flush()
        try:
            return subprocess.run(command, cwd=cwd, stdout=handle, stderr=subprocess.STDOUT, timeout=timeout).returncode
        except subprocess.TimeoutExpired:
            handle.write(f"\nTIMEOUT after {timeout}s\n")
            return 124


def static_problems(project, features, chosen):
    problems = []
    for path, text in catalog.text_files(project):
        if catalog.MARKER.search(text):
            problems.append(f"marker left in {os.path.relpath(path, project)}")
    for fid in catalog.optional_ids(features):
        if fid in chosen:
            continue
        for pattern in features[fid].get("paths", []):
            # The created project has another package: the catalog's paths are the template's.
            if "com/example/template" in pattern:
                pattern = pattern.replace("com/example/template", "com/acme/shop")
            if catalog.expand(project, pattern):
                problems.append(f"{fid}: {pattern} is still there")
    status = subprocess.run(["git", "status", "--short"], cwd=project, capture_output=True, text=True).stdout.strip()
    if status:
        problems.append("git is not clean after creation")
    for name in ("com.example.template", "KMPTemplate", "KMP Template"):
        found = subprocess.run(["git", "grep", "-l", name], cwd=project, capture_output=True, text=True).stdout.split()
        if found:
            problems.append(f"'{name}' is left in {len(found)} files, first: {found[0]}")
    return problems


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("command", choices=["plan", "run"])
    parser.add_argument("--out")
    parser.add_argument("--level", choices=["static", "config", "build"], default="static")
    parser.add_argument("--random", type=int, default=20)
    parser.add_argument("--seed", type=int, default=1)
    parser.add_argument("--only", help="run only the sets with these names (comma separated, prefixes allowed)")
    parser.add_argument("--keep", action="store_true", help="keep the projects that passed too")
    arguments = parser.parse_args()

    groups, features = catalog.load_catalog()
    sets = plan(features, arguments.random, arguments.seed)
    if arguments.only:
        wanted = [name.strip() for name in arguments.only.split(",")]
        sets = [entry for entry in sets if any(entry[0] == name or entry[0].startswith(name) for name in wanted)]
    if arguments.command == "plan":
        for name, only, without in sets:
            print(name, f"--features {only}" if only else f"--without {without}" if without else "")
        print(f"{len(sets)} sets", file=sys.stderr)
        return 0
    if not arguments.out:
        parser.error("run needs --out")
    out = os.path.abspath(arguments.out)
    os.makedirs(out, exist_ok=True)
    environment_sdk = os.environ.get("ANDROID_HOME") or os.path.expanduser("~/Library/Android/sdk")
    os.environ["ANDROID_HOME"] = environment_sdk

    rows, failed = [], 0
    for index, (name, only, without) in enumerate(sets, 1):
        project, log = os.path.join(out, name), os.path.join(out, f"{name}.log")
        shutil.rmtree(project, ignore_errors=True)
        if os.path.exists(log):
            os.remove(log)
        started = time.time()
        command = [os.path.join(TEMPLATE, "scripts", "init.sh"), "--name", "Acme Shop", "--package", "com.acme.shop",
                   "--project", "AcmeShop", "--dest", project]
        command += ["--features", only] if only else ["--without", without] if without else []
        chosen, _ = catalog.select(features, only, without)
        problems = []
        if run(command, TEMPLATE, log, 600) != 0:
            problems.append("init.sh failed")
        else:
            problems += static_problems(project, features, chosen)
            if not problems and arguments.level in ("config", "build"):
                if run(["./gradlew", "help", "-q", "--console=plain"], project, log, 1800) != 0:
                    problems.append("gradlew help failed")
            if not problems and arguments.level == "build":
                tasks = ["detekt", "detektTestNames", "testDebugUnitTest", ":app:assembleDebug"]
                if os.path.isdir(os.path.join(project, "build-checks")):
                    tasks.append(":build-checks:test")
                if not os.path.isfile(os.path.join(project, "detekt-tests.yml")):
                    tasks.remove("detektTestNames")
                if run(["./gradlew", *tasks, "--console=plain"], project, log, 5400) != 0:
                    problems.append("build failed")
        seconds = int(time.time() - started)
        failed += 1 if problems else 0
        rows.append((name, len(chosen), "FAILED: " + "; ".join(problems[:3]) if problems else "ok", seconds))
        print(f"[{index}/{len(sets)}] {name}: {rows[-1][2]} ({seconds}s)", flush=True)
        if not problems and not arguments.keep:
            shutil.rmtree(project, ignore_errors=True)
            os.remove(log)
        with open(os.path.join(out, "report.md"), "w", encoding="utf-8") as handle:
            handle.write(f"# Feature matrix, level {arguments.level}\n\n{len(rows)} of {len(sets)} sets tried, "
                         f"{failed} failed.\n\n| set | optional features kept | result | seconds |\n|---|---|---|---|\n")
            handle.writelines(f"| {row[0]} | {row[1]} | {row[2]} | {row[3]} |\n" for row in rows)
    print(f"{len(rows)} sets, {failed} failed; report: {os.path.join(out, 'report.md')}")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
