#!/usr/bin/env python3
"""Generate GitHub Release metadata from the verified distribution APK."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import zipfile

APPLICATION_ID = "com.entreunosyceros.kasicine"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--build-tools", required=True, type=Path)
    parser.add_argument("--reference-apk", required=True, type=Path,
                        help="Previously distributed APK whose signing certificate must match")
    args = parser.parse_args()

    def run(tool, *arguments):
        return subprocess.check_output([str(args.build_tools / tool), *map(str, arguments)], text=True)

    def certificate(apk):
        output = run("apksigner", "verify", "--print-certs", apk)
        fingerprints = set(re.findall(r"certificate SHA-256 digest: ([0-9a-f]{64})", output))
        if len(fingerprints) != 1:
            raise ValueError("Exactly one verified signing certificate is required")
        return fingerprints.pop()

    if certificate(args.apk) != certificate(args.reference_apk):
        raise ValueError("Signing certificate differs from previous distribution APK")
    badging = run("aapt", "dump", "badging", args.apk)
    match = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
    if not match:
        raise ValueError("Could not read package version")
    package, code, version = match.groups()
    if package != APPLICATION_ID or not re.fullmatch(r"\d+\.\d+\.\d+", version) or int(code) <= 0:
        raise ValueError("Invalid application ID or version")
    if args.apk.name != f"KasiCine-{version}-debug.apk":
        raise ValueError("APK name must match the release version")
    reference = run("aapt", "dump", "badging", args.reference_apk)
    previous_code = int(re.search(r"^package: name='[^']+' versionCode='(\d+)'", reference, re.M).group(1))
    if int(code) <= previous_code:
        raise ValueError("VersionCode must increase")
    if not all(f"'{abi}'" in badging for abi in ("arm64-v8a", "armeabi-v7a", "x86", "x86_64")):
        raise ValueError("Universal APK must contain all four ABIs")
    run("zipalign", "-c", "-P", "16", "4", args.apk)
    with zipfile.ZipFile(args.apk) as archive:
        if archive.testzip() is not None:
            raise ValueError("APK ZIP integrity failed")
    size = args.apk.stat().st_size
    if not 0 < size <= 512 * 1024 * 1024:
        raise ValueError("APK size outside updater limits")
    digest = hashlib.sha256()
    with args.apk.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    checksum = digest.hexdigest()
    metadata = {"schemaVersion": 1, "applicationId": package, "versionName": version,
                "versionCode": int(code), "apkFileName": args.apk.name, "sizeBytes": size,
                "sha256": checksum}
    metadata_path = args.apk.parent / "kasicine-update.json"
    checksum_path = args.apk.with_name(args.apk.name + ".sha256")
    checksum_path.write_text(f"{checksum}  {args.apk.name}\n", encoding="utf-8")
    metadata_path.write_text(json.dumps(metadata, indent=2) + "\n", encoding="utf-8")
    print(metadata_path)
    print(checksum_path)


if __name__ == "__main__":
    main()
