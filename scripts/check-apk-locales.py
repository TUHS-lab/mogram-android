#!/usr/bin/env python3
"""Verify that release APKs retain Mogram's named translations."""

import argparse
from pathlib import Path
import struct
import xml.etree.ElementTree as ET
import zipfile


def mog_keys(path):
    return {
        node.attrib["name"]
        for node in ET.parse(path).getroot().findall("string")
        if node.attrib["name"].startswith("Mog")
    }


def java_hash(name):
    result = 0
    for char in name:
        result = (31 * result + ord(char)) & 0xFFFFFFFF
    return result


def read_pack(data):
    count, = struct.unpack_from("<I", data)
    position = 4
    strings = {}
    for _ in range(count):
        key, = struct.unpack_from("<I", data, position)
        position += 4
        length = data[position]
        header = 1
        if length == 254:
            length = int.from_bytes(data[position + 1:position + 4], "little")
            header = 4
        start = position + header
        strings[key] = data[start:start + length].decode("utf-8")
        position += (header + length + 3) & ~3
    return strings


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", nargs="*", type=Path)
    args = parser.parse_args()
    res = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/res"
    app_res = Path(__file__).resolve().parents[1] / "Mogram/src/main/res"
    keys = mog_keys(res / "values/strings.xml") | mog_keys(app_res / "values/strings.xml")
    ru_keys = mog_keys(res / "values-ru/strings.xml") | mog_keys(app_res / "values-ru/strings.xml")
    if not keys or keys != ru_keys:
        parser.exit(1, f"Missing localized strings: {sorted(keys ^ ru_keys)}\n")
    for apk in args.apk:
        with zipfile.ZipFile(apk) as package:
            for locale in ("en", "ru"):
                loaded = read_pack(package.read(f"assets/localization_{locale}.bin"))
                missing = [k for k in sorted(keys) if loaded.get(java_hash(k)) in (None, "", k)]
                if missing:
                    parser.exit(1, f"{apk.name} ({locale}): missing {missing}\n")
        print(f"{apk.name}: {len(keys)} translations verified in each language")
    if not args.apk:
        print(f"{len(keys)} EN and RU keys match")


if __name__ == "__main__":
    main()
