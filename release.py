"""Packs the mod for release: release/RefitFilters.zip, with a RefitFilters/ folder at its root. The name has
no version: the version file's download link is releases/latest/download/RefitFilters.zip, so every release
uploads an asset of that name (and is not marked as a GitHub prerelease, which "latest" skips).

    python release.py [--ci]

What goes in is the mod a player installs, nothing else: mod_info.json, refitfilters.version, LICENSE,
CHANGELOGS.md, icon.ico, data/, graphics/, jars/ and src/.
Left out: .idea, .github, out/, native-smoke/, *.iml and release scripts.

Stops when a source file is newer than jars/RefitFilters.jar: rebuild the jar first.
"""
import json
import os
import subprocess
import sys
import zipfile

ROOT = os.path.dirname(os.path.abspath(__file__))
MOD_FOLDER = "RefitFilters"
FILES = ["mod_info.json", "refitfilters.version", "LICENSE", "CHANGELOGS.md", "icon.ico"]
FOLDERS = ["data", "graphics", "jars", "src"]
SKIP_DIRS = {"__pycache__", ".idea"}
SKIP_SUFFIXES = (".tmp", ".pyc", ".iml")
JAR = os.path.join(ROOT, "jars", "RefitFilters.jar")


def fail(msg):
    print("RELEASE_FAILED: " + msg, file=sys.stderr)
    sys.exit(1)


def version():
    with open(os.path.join(ROOT, "mod_info.json"), encoding="utf-8") as f:
        text = "\n".join(l for l in f.read().splitlines() if not l.lstrip().startswith("#"))
    return json.loads(text)["version"]


def walk(folder):
    for dirpath, dirnames, filenames in os.walk(os.path.join(ROOT, folder)):
        dirnames[:] = sorted(d for d in dirnames if d not in SKIP_DIRS)
        for name in sorted(filenames):
            if not name.endswith(SKIP_SUFFIXES):
                yield os.path.join(dirpath, name)


def check_jar_fresh(ci=False):
    if not os.path.isfile(JAR):
        fail("jars/RefitFilters.jar is missing: build it first")
    if ci:
        jar_commit = subprocess.check_output(
            ["git", "log", "-1", "--format=%H", "--", "jars/RefitFilters.jar"], cwd=ROOT, text=True
        ).strip()
        src_commit = subprocess.check_output(
            ["git", "log", "-1", "--format=%H", "--", "src"], cwd=ROOT, text=True
        ).strip()
        if not jar_commit:
            fail("jars/RefitFilters.jar has no git history")
        if src_commit and subprocess.call(
            ["git", "merge-base", "--is-ancestor", src_commit, jar_commit], cwd=ROOT
        ) != 0:
            fail("src/ was changed in a newer commit (%s) than jars/RefitFilters.jar (%s): rebuild the jar"
                 % (src_commit[:7], jar_commit[:7]))
        return
    built = os.path.getmtime(JAR)
    newer = [p for p in walk("src") if p.endswith((".kt", ".java")) and os.path.getmtime(p) > built]
    if newer:
        fail("%d source file(s) changed after jars/RefitFilters.jar was built, e.g. %s: rebuild it first"
             % (len(newer), os.path.relpath(newer[0], ROOT)))


def main():
    ci = "--ci" in sys.argv[1:]
    check_jar_fresh(ci=ci)
    entries = [os.path.join(ROOT, f) for f in FILES]
    for f in entries:
        if not os.path.isfile(f):
            fail("missing " + os.path.relpath(f, ROOT))
    for folder in FOLDERS:
        entries.extend(walk(folder))

    out_dir = os.path.join(ROOT, "release")
    os.makedirs(out_dir, exist_ok=True)
    out = os.path.join(out_dir, MOD_FOLDER + ".zip")
    tmp = out + ".tmp"
    with zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as z:
        for path in entries:
            name = MOD_FOLDER + "/" + os.path.relpath(path, ROOT).replace(os.sep, "/")
            z.write(path, name)
    os.replace(tmp, out)
    print("%s (%s): %d files (%d KB)" % (out, version(), len(entries), os.path.getsize(out) // 1024))


if __name__ == "__main__":
    main()
