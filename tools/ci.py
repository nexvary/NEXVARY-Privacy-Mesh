#!/usr/bin/env python3
"""Local, offline checks for the Mesh repository. Fail closed without logging source lines."""
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import zipfile
import xml.etree.ElementTree as ET
from urllib.parse import urlsplit, unquote

ROOT = Path(__file__).resolve().parents[1]
WRAPPER = {
    "gradlew": "a5a5c199ba02189ae8c46a334223371a20599d9c298ef65e7540ede4a3f72d59",
    "gradlew.bat": "31ec098bd961c460b62875950c3eff5c8213bcb0bbde38d769b88512877fd21f",
    "gradle/wrapper/gradle-wrapper.jar": "621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8",
    "gradle/wrapper/gradle-wrapper.properties": "e76e8ccb3b50e48b81b6f1df09909d95dda3ce69c9e9166df2fcf4f237dd4cb5"
}
INTERMEDIATE_WRAPPER = {
    "gradlew": "a5a5c199ba02189ae8c46a334223371a20599d9c298ef65e7540ede4a3f72d59",
    "gradlew.bat": "59328c7a17f673b1a63040bfb380a0c749e5d6df3406f7f18641060314cd9aa1",
    "gradle/wrapper/gradle-wrapper.jar": "497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7",
    "gradle/wrapper/gradle-wrapper.properties": "c629b14195c2b627ef184fba4416f5dfce6f69c8b088230965bf3f77b8a1a7b4"
}
# Only for scanning prior commits. Working copies must match the current wrapper.
HISTORICAL_WRAPPER = {
    "gradlew": "aed171fb114f82e6eaea4970a245a200e0582a7dcc8ec0891ca41b6e4a62b754",
    "gradlew.bat": "fedad02c18e266ec094995a5751b7fe1eb6e74f66bf75db64fae2e50eb22c234",
    "gradle/wrapper/gradle-wrapper.jar": "55243ef57851f12b070ad14f7f5bb8302daceeebc5bce5ece5fa6edb23e1145c",
    "gradle/wrapper/gradle-wrapper.properties": "032a71c92fc7f3c1cadf8880f0554b71aa6beb411f97ac253aa93932cb3784d5"
}
FIXTURE = "app/src/test/resources/synthetic.nxb1"
SECRET = re.compile(
    rb"-----BEGIN (?:[A-Z0-9 ]+ )?PRIVATE KEY-----|"
    rb"(?:gh[pousr]_[A-Za-z0-9]{25,}|github_pat_[A-Za-z0-9_]{25,}|AKIA[A-Z0-9]{16}|AIza[0-9A-Za-z_-]{35})|"
    rb"(?i:(?:storePassword|keyPassword|api[_-]?key|secret[_-]?key|access[_-]?token|password)\s*[:=]\s*[\"'][^\r\n\"']{6,}[\"'])"
)
BANNED = re.compile(
    r"(?i)(?:^|/)(?:local\.properties|\.env(?:\..*)?|signing\.properties|keystore\.properties|"
    r"reference|\.android|\.gradle|\.idea|build|smali|.*\.(?:p12|pfx|key|keystore|jks|pem|jceks|store|der|pass|b64|apk|aab|dex|so|nxb1|log|dmp|sqlite|zip|jar|aar))(?:$|/)"
)


def check(ok, detail):
    if not ok:
        raise SystemExit(detail)


def digest(blob):
    return hashlib.sha256(blob).hexdigest()


def command(*argv):
    return subprocess.check_output(argv, cwd=ROOT)


def inspect(path, blob, *, historical=False):
    if path in WRAPPER:
        check(digest(blob) == WRAPPER[path] or (historical and digest(blob) in {HISTORICAL_WRAPPER.get(path), INTERMEDIATE_WRAPPER.get(path)}), "Wrapper mismatch: " + path)
        return
    if path == FIXTURE:
        check(digest(blob) == "8422029c09d4746d945d99c7410b5622fb1f2f9f323256e73604ca2ac27c3973",
              "Unreviewed backup fixture")
        return
    check(not BANNED.search(path), "Forbidden source path: " + path)
    check(not SECRET.search(blob), "Sensitive pattern in " + path)
    check(not blob.startswith((b"PK\x03\x04", b"dex\n", b"\x7fELF", b"\xfe\xed\xfe\xed")),
          "Unreviewed binary: " + path)


def history():
    # Check every reachable tree. Validate path names even when the blob is reused.
    seen = set()
    commits = command("git", "rev-list", "--all").splitlines()
    check(commits, "No commits to scan")
    for rev in commits:
        for row in command("git", "ls-tree", "-rz", rev).split(b"\0"):
            if not row:
                continue
            info, name = row.split(b"\t", 1)
            mode, obj, oid = info.split()
            check(obj == b"blob" and mode in {b"100644", b"100755"}, "Unexpected Git object")
            if (oid, name) not in seen:
                inspect(name.decode(), command("git", "cat-file", "blob", oid), historical=True)
                seen.add((oid, name))
    print(f"Inspected {len(commits)} commits and {len(seen)} path/blob pairs")


def manifests():
    spdx = json.loads((ROOT / "SBOM.spdx.json").read_text())
    components = json.loads((ROOT / "runtime.cdx.json").read_text())["components"]
    packages = {x["SPDXID"]: x for x in spdx["packages"]}
    check(len(packages) == len(spdx["packages"]) and spdx["spdxVersion"] == "SPDX-2.3", "SPDX inventory collision")
    check(len(components) == 10, "Review inventory size before accepting dependencies")
    register = (ROOT / "DEPENDENCY_LICENSES.md").read_text()
    check(len(packages) == 30 and len(spdx["relationships"]) == 30, "Review changed SPDX scope")
    check(len({(c["group"], c["name"]) for c in components}) == 10, "Duplicate runtime dependency")
    for c in components:
        ident = c["group"] + ":" + c["name"]
        p = packages["SPDXRef-" + c["name"]]
        check(p["name"] == ident and p["versionInfo"] == c["version"] and ident in register, "Inventory mismatch: " + ident)
        check(p["checksums"][0]["checksumValue"] == c["hashes"][0]["content"], "Digest mismatch: " + ident)
        check(c["licenses"][0]["license"]["id"] == p["licenseDeclared"] != "NOASSERTION", "Unclassified license: " + ident)
    for item in spdx["relationships"]:
        check(item["relatedSpdxElement"] in packages and
              item["spdxElementId"] in packages.keys() | {"SPDXRef-DOCUMENT"}, "Broken relationship")
    for icon in ("mesh", "mono"):
        expected = packages["SPDXRef-icon-" + icon]["checksums"][0]["checksumValue"]
        check(digest((ROOT / f"app/src/main/res/drawable/{icon}.xml").read_bytes()) == expected, "Icon changed")
    notices = (ROOT / "tools/ci-notices.sha256").read_text().splitlines()
    checked = {line.split("  ", 1)[1] for line in notices}
    check(len(checked) == 14 and checked == {n.relative_to(ROOT).as_posix() for n in (ROOT / "licenses").glob("*")},
          "Notice inventory mismatch")
    for entry in notices:
        sha, path = entry.split("  ", 1)
        check(digest((ROOT / path).read_bytes()) == sha, "Notice changed: " + path)
    return packages


def localized_strings(folder):
    items = {}
    for file in sorted(folder.glob("*.xml")):
        for element in ET.parse(file).getroot().findall("string"):
            name = element.attrib["name"]
            if element.get("translatable") == "false":
                continue
            value = "".join(element.itertext()).strip()
            check(value and name not in items, f"Empty or duplicate string {name} in {folder.name}")
            items[name] = sorted(re.findall(r"%(?:\d+\$)?[a-zA-Z]", value))
    return items


def documentation():
    resources = ROOT / "app/src/main/res"
    english = localized_strings(resources / "values")
    arabic = localized_strings(resources / "values-ar")
    check(english and english == arabic, "Translation or placeholder mismatch: " +
          ", ".join(sorted(key for key in english.keys() | arabic.keys()
                          if english.get(key) != arabic.get(key))))
    gradle = (ROOT / "app/build.gradle").read_text()
    check(re.search(r"(?m)^\s*versionCode\s+39\s*$", gradle) and
          re.search(r'(?m)^\s*versionName\s+"1\.1\.0-RC1\.4"\s*$', gradle), "Unexpected candidate")
    links = 0
    for path in ROOT.rglob("*.md"):
        if set(path.relative_to(ROOT).parts) & {".git", ".gradle", "build"}:
            continue
        for link in re.findall(r"\]\(([^\s)]+)", path.read_text(encoding="utf-8")):
            dest = urlsplit(link)
            if dest.scheme or dest.netloc or not dest.path:
                continue
            target = (path.parent / unquote(dest.path)).resolve()
            check(target.is_relative_to(ROOT) and target.exists(), "Broken local link in " + str(path.relative_to(ROOT)))
            links += 1
    print(f"Build 39, {len(english)} bilingual strings and {links} Markdown paths verified")


def source():
    documentation()
    for name in WRAPPER:
        inspect(name, (ROOT / name).read_bytes())
    inspect(FIXTURE, (ROOT / FIXTURE).read_bytes())
    manifests()
    if (ROOT / ".git").exists():
        command("git", "fsck", "--no-dangling")
        history()
        for name in command("git", "ls-files", "-z", "-c", "-o", "--exclude-standard").split(b"\0"):
            if name:
                file = ROOT / name.decode()
                check(file.is_file() and not file.is_symlink(), "Unexpected workspace entry")
                inspect(name.decode(), file.read_bytes())
    else:
        for path in ROOT.rglob("*"):
            relative = path.relative_to(ROOT)
            if not any(part in {"build", ".kotlin", ".gradle"} for part in relative.parts):
                check(not path.is_symlink(), "Unexpected symlink")
                if path.is_file():
                    inspect(str(relative), path.read_bytes())
        print("Archive only. Git history unavailable.")
    print("Wrapper, source pattern scan, SPDX, runtime licenses and notices verified")


def verify_lint(directory):
    for variant in ("debug", "internalRc", "release"):
        path = directory / f"lint-results-{variant}.xml"
        try:
            root = ET.parse(path).getroot()
        except (OSError, ET.ParseError):
            raise SystemExit(f"Missing or unreadable lint report for {variant}") from None
        check(root.tag == "issues" and not len(root),
              f"Expected a clean lint report for {variant}. Review {path}")
    print("All three Android lint reports are clean")


def verify_badging(badging):
    package = re.search(r"^package: name='([^']+)'", badging, re.M)
    base = "com.nexvary.privacymesh"
    check(package and package[1] in {base, base + ".debug", base + ".internal", base + ".capture"},
          "Unexpected Mesh package")
    targets = [line for line in badging.splitlines() if line.startswith("targetSdkVersion:")]
    check(targets == ["targetSdkVersion:'37'"], "Unexpected target SDK")
    expected = {"android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE"}
    if package[1] != base:
        expected.add("android.permission.ACCESS_LOCAL_NETWORK")
    declared = [line for line in badging.splitlines() if line.startswith("uses-permission")]
    check(len(declared) == len(expected) and set(declared) == {
        f"uses-permission: name='{name}'" for name in expected
    }, "Unexpected permission inventory for " + package[1])
    return package[1]


def apk(path):
    package = verify_badging(command("aapt2", "dump", "badging", path).decode())
    print("Verified target and permissions for " + package)
    packages = manifests()
    command("zipalign", "-c", "-P", "16", "4", path)
    with zipfile.ZipFile(path) as z:
        import tempfile
        expected = {f"lib/{abi}/libtor.so" for abi in ("arm64-v8a", "armeabi-v7a", "x86_64")}
        actual = [name for name in z.namelist() if name.endswith(".so")]
        check(len(actual) == len(expected) and set(actual) == expected, "Unexpected native contents")
        for name in sorted(actual):
            abi = name.split("/")[1]
            data = z.read(name)
            expected_hash = packages["SPDXRef-libtor-" + abi.replace("_", "-")]["checksums"][0]["checksumValue"]
            check(digest(data) == expected_hash, "Unexpected native digest: " + abi)
            if "64" in abi:
                with tempfile.TemporaryDirectory() as tmp:
                    elf = Path(tmp) / "libtor.so"
                    elf.write_bytes(data)
                    reader = "llvm-readelf" if sys.platform == "win32" else "readelf"
                    loads = [row.split() for row in command(reader, "-lW", str(elf)).decode().splitlines()
                             if row.strip().startswith("LOAD ")]
                check(loads and all(int(row[-1], 0) >= 16384 and
                      (int(row[1], 0) - int(row[2], 0)) % 16384 == 0 for row in loads),
                      "Incompatible ELF alignment: " + abi)
        for name in ("geoip", "geoip6"):
            # Resource shortening may rename files in the optimized APK.
            value = packages["SPDXRef-" + name]["checksums"][0]["checksumValue"]
            check(any(digest(z.read(n)) == value for n in z.namelist() if n.startswith("res/")),
                  "Missing or altered IPFire table: " + name)
    print("Native inventory, GeoIP tables, ZIP and 64-bit ELF alignment verified (static)")


if __name__ == "__main__":
    if sys.argv[1:] == ["source"]:
        source()
    elif sys.argv[1:] == ["lint"]:
        verify_lint(ROOT / "app/build/reports")
    elif len(sys.argv) == 3 and sys.argv[1] == "apk":
        apk(str(Path(sys.argv[2]).resolve()))
    else:
        raise SystemExit("Use tools/ci.py source, lint or apk <APK>")
