#!/usr/bin/env python3
"""Deterministic archives and javac input lists for the existing shell build."""

import json
from pathlib import Path
import sys
import zipfile


def entry(name, compression):
    info = zipfile.ZipInfo(name, date_time=(2009, 1, 1, 0, 0, 0))
    info.compress_type = compression
    info.create_system = 3
    info.external_attr = 0o100644 << 16
    return info


def sources(output, directories):
    paths = sorted(path for directory in directories for path in Path(directory).rglob("*.java"))
    if not paths:
        raise ValueError("no Java sources")
    Path(output).write_text("\n".join(json.dumps(str(path), ensure_ascii=False) for path in paths) + "\n")


def classes(directory, output):
    directory = Path(directory)
    paths = sorted(directory.rglob("*.class"))
    if not paths:
        raise ValueError("javac produced no classes")
    with zipfile.ZipFile(output, "x") as archive:
        for path in paths:
            archive.writestr(entry(path.relative_to(directory).as_posix(), zipfile.ZIP_DEFLATED), path.read_bytes())


def apk(resources, dex_directory, output):
    dex_files = sorted(Path(dex_directory).glob("classes*.dex"))
    if not dex_files:
        raise ValueError("D8 produced no classes.dex")
    with zipfile.ZipFile(resources) as source, zipfile.ZipFile(output, "x") as archive:
        for item in sorted(source.infolist(), key=lambda item: item.filename):
            archive.writestr(entry(item.filename, item.compress_type), source.read(item))
        for path in dex_files:
            archive.writestr(entry(path.name, zipfile.ZIP_DEFLATED), path.read_bytes())


if __name__ == "__main__":
    mode, *arguments = sys.argv[1:]
    if mode == "sources":
        sources(arguments[0], arguments[1:])
    elif mode == "classes":
        classes(*arguments)
    elif mode == "apk":
        apk(*arguments)
    else:
        raise SystemExit("expected sources, classes or apk")
