"""Build and test Stillwater with a JDK and the Python standard library."""

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent
CACHE = ROOT / ".cache"
BUILD = ROOT / "build"
RESOURCES = ROOT / "src/main/resources"


def dependency(item):
    name, spec = item
    path = CACHE / name
    if not path.exists():
        print(f"Downloading {name}", flush=True)
        with urllib.request.urlopen(spec["url"], timeout=90) as response:
            data = response.read()
        if hashlib.sha256(data).hexdigest() != spec["sha256"]:
            raise ValueError(f"Unexpected download for {name}")
        path.write_bytes(data)
    elif hashlib.sha256(path.read_bytes()).hexdigest() != spec["sha256"]:
        raise ValueError(f"Checksum mismatch. Remove {path} and retry.")
    return str(path)


def run(*cmd):
    subprocess.run(cmd, check=True, cwd=ROOT)


def compile_java(source, destination, classpath):
    destination.mkdir(parents=True, exist_ok=True)
    run("javac", "-proc:none", "-encoding", "UTF-8", "--release", "25",
        "-cp", classpath, "-d", destination, *sorted(source.rglob("*.java")))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--test", action="store_true", help="Run the offline test suite")
    args = parser.parse_args()
    CACHE.mkdir(exist_ok=True)
    lock = json.loads((ROOT / "dependencies.json").read_text())
    with ThreadPoolExecutor(max_workers=4) as pool:
        dependencies = list(pool.map(dependency, lock.items()))
    classes = BUILD / "classes"
    if classes.exists():
        shutil.rmtree(classes)
    compile_java(ROOT / "src/main/java", classes, os.pathsep.join(dependencies))
    meta = json.loads((RESOURCES / "fabric.mod.json").read_text())
    jar = BUILD / f"Stillwater-{meta['version']}.jar"
    run("jar", "--create", "--file", jar, "-C", classes, ".", "-C", RESOURCES, ".")
    print(f"Built {jar.name}", flush=True)
    if args.test:
        tests = BUILD / "tests"
        cp = os.pathsep.join([str(jar)] + dependencies)
        compile_java(ROOT / "src/test/java", tests, cp)
        cp = os.pathsep.join([cp, str(tests)])
        for test in ("CommandTest", "PatternTest", "RedrawTest", "Edge"):
            run("java", "-cp", cp, "stillwater." + test)
        for data in sorted((ROOT / "src/test/data").glob("*.animals")):
            run("java", "-cp", cp, "stillwater.Replay", data.with_suffix(""))
        run("java", "-cp", cp, "stillwater.Replay", "src/test/data/-6823499005553", "corrupt")
        run("javac", "-proc:none", "-cp", str(jar), "-d", tests, "docs/Trace.java")
        run("java", "-cp", cp, "stillwater.Trace")
        print("All tests passed.")


if __name__ == "__main__":
    main()
