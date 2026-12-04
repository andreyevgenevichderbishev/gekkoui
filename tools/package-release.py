"""Collect an unsigned release, its matching R8 mapping, sources and checksums."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET
import zipfile


ROOT = Path(__file__).resolve().parents[1]
APPLICATION_ID = "com.example.flashlight.absolute"
ROOT_FILES = (
    ".gitignore", "build.gradle.kts", "settings.gradle.kts", "gradle.properties",
    "gradlew", "gradlew.bat", "LICENSE", "README.md", "RELEASE.md", "RELEASE-NOTES.md",
    "MODEL-CATALOG.md", "ARCHITECTURE-REVIEW.md", "app/build.gradle.kts",
)
SOURCE_DIRS = ("app/src", "gradle", "artwork", "tools", "docs")
EXCLUDED_DIRS = {"build", ".gradle", ".kotlin", ".idea", "__pycache__"}
SECRET_SUFFIXES = {".jks", ".keystore", ".p12", ".pfx", ".key", ".pem"}
SECRET_NAMES = {"local.properties", "keystore.properties", "signing.properties"}
APK_TOOLING_ENTRIES = {
    "META-INF/com/android/build/gradle/app-metadata.properties",
    "META-INF/version-control-info.textproto",
}


def command(*args, check=True):
    return subprocess.run(
        [str(arg) for arg in args], check=check, capture_output=True,
        encoding="utf-8", errors="replace",
    )


def source_files():
    paths = [ROOT / name for name in ROOT_FILES]
    for directory in SOURCE_DIRS:
        for path in (ROOT / directory).rglob("*"):
            if not path.is_file() or EXCLUDED_DIRS.intersection(path.relative_to(ROOT).parts):
                continue
            if path.suffix.lower() in SECRET_SUFFIXES or path.name.lower() in SECRET_NAMES:
                raise ValueError(f"Signing material in a source directory: {path}")
            paths.append(path)
    return sorted(paths)


def verify_assets_and_mapping(archive_path, prefix, dex_pattern, mapping_id):
    with zipfile.ZipFile(archive_path) as archive:
        assets = ROOT / "app/src/main/assets"
        for asset in assets.rglob("*"):
            if asset.is_file():
                name = prefix + asset.relative_to(assets).as_posix()
                if archive.read(name) != asset.read_bytes():
                    raise ValueError(f"Built asset differs from source in {archive_path.name}: {name}")

        markers = set()
        for name in archive.namelist():
            if re.fullmatch(dex_pattern, name):
                for marker in re.findall(rb"~~R8(\{[^\x00]*?\})", archive.read(name)):
                    build = json.loads(marker)
                    if build.get("compilation-mode") == "release":
                        markers.add(build.get("pg-map-id"))
        if markers != {mapping_id}:
            raise ValueError(f"R8 mapping does not match {archive_path.name}")


def check_apk(args, java, aapt, zipalign, apksigner):
    badging = command(aapt, "dump", "badging", args.apk).stdout
    manifest = re.search(
        r"(?m)^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",
        badging,
    )
    if manifest is None or manifest[1] != APPLICATION_ID or int(manifest[2]) != args.version_code:
        raise ValueError(f"Expected APK package {APPLICATION_ID} with versionCode {args.version_code}")
    if "application-debuggable" in badging:
        raise ValueError("Expected a release APK; input is debuggable")

    version_name = manifest[3]
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]*", version_name):
        raise ValueError(f"Unsupported version name for release filenames: {version_name!r}")
    settings = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8-sig")
    source_code = re.search(r"\bversionCode\s*=\s*(\d+)", settings)
    source_name = re.search(r'\bversionName\s*=\s*"([^"]+)"', settings)
    if not source_code or not source_name or (int(source_code[1]), source_name[1]) != (args.version_code, version_name):
        raise ValueError("The APK version differs from app/build.gradle.kts")

    command(zipalign, "-c", "-P", "16", "4", args.apk)
    verification = command(java, "-jar", apksigner, "verify", args.apk, check=False)
    if verification.returncode == 0 or "Missing META-INF/MANIFEST.MF" not in verification.stderr + verification.stdout:
        raise ValueError("Expected an unsigned APK")
    return version_name


def resource_inventory(aapt2, apk):
    table = command(aapt2, "dump", "resources", apk).stdout
    # Keep the resource IDs, types and configuration qualifiers, without their names.
    return re.findall(r"(?m)^    resource (0x[0-9a-f]+ [^/\s]+)/\S+|^      (\([^)]*\))", table)


def compact_apk(source, target, scratch, aapt, aapt2, zipalign):
    unaligned = scratch / "compact-unaligned.apk"
    command(aapt2, "optimize", "--collapse-resource-names", "--deduplicate-entry-values", "-o", unaligned, source)
    with zipfile.ZipFile(unaligned) as compact:
        tooling_entries = APK_TOOLING_ENTRIES.intersection(compact.namelist())
    if tooling_entries:
        command(aapt, "remove", unaligned, *sorted(tooling_entries))
    command(zipalign, "-P", "16", "4", unaligned, target)
    command(zipalign, "-c", "-P", "16", "4", target)

    table = "resources.arsc"
    with zipfile.ZipFile(source) as original, zipfile.ZipFile(target) as compact:
        names = set(original.namelist()) - APK_TOOLING_ENTRIES
        if names != set(compact.namelist()):
            raise ValueError("Resource table optimization changed the APK file list")
        for name in names - {table}:
            if original.read(name) != compact.read(name):
                raise ValueError(f"Resource table optimization changed APK contents: {name}")
        if compact.getinfo(table).compress_type != zipfile.ZIP_STORED:
            raise ValueError("The APK resource table must be stored uncompressed")
    original_inventory = resource_inventory(aapt2, source)
    if not original_inventory or original_inventory != resource_inventory(aapt2, target):
        raise ValueError("Resource table optimization changed resource IDs or configurations")


def check_aab(args, java, version_name, mapping_id):
    manifest = ET.fromstring(command(
        java, "-jar", args.bundletool, "dump", "manifest", f"--bundle={args.aab}", "--module=base",
    ).stdout)
    android = "{http://schemas.android.com/apk/res/android}"
    expected = (APPLICATION_ID, str(args.version_code), version_name)
    actual = manifest.get("package"), manifest.get(android + "versionCode"), manifest.get(android + "versionName")
    if actual != expected:
        raise ValueError("AAB package or version differs from the APK")
    application = manifest.find("application")
    if application is None or application.get(android + "debuggable") == "true":
        raise ValueError("Expected a release AAB")
    with zipfile.ZipFile(args.aab) as bundle:
        if any(re.fullmatch(r"META-INF/(?:SIG-[^/]+|[^/]+\.(?:SF|RSA|DSA|EC))", name, re.I) for name in bundle.namelist()):
            raise ValueError("Expected an unsigned AAB")
    verify_assets_and_mapping(args.aab, "base/assets/", r"base/dex/classes\d*\.dex", mapping_id)


def package(args):
    tools = args.build_tools.resolve()
    suffix = ".exe" if os.name == "nt" else ""
    aapt = tools / f"aapt{suffix}"
    aapt2 = tools / f"aapt2{suffix}"
    zipalign = tools / f"zipalign{suffix}"
    apksigner = tools / "lib/apksigner.jar"
    java = Path(os.environ["JAVA_HOME"]) / f"bin/java{suffix}" if os.environ.get("JAVA_HOME") else shutil.which("java")
    if java is None or not all(path.is_file() for path in (aapt, aapt2, zipalign, apksigner)):
        raise ValueError("Set JAVA_HOME and pass the SDK Build Tools directory")

    version_name = check_apk(args, java, aapt, zipalign, apksigner)
    with args.mapping.open(encoding="utf-8") as mapping:
        header = "".join(mapping.readline() for _ in range(12))
    marker = re.search(r"(?m)^# pg_map_id: ([a-f0-9]+)$", header)
    if marker is None:
        raise ValueError("The mapping file has no R8 build identifier")
    verify_assets_and_mapping(args.apk, "assets/", r"classes\d*\.dex", marker[1])
    if args.aab is not None:
        check_aab(args, java, version_name, marker[1])

    destination = (args.out_dir or ROOT / "release" / f"v{version_name}-{args.version_code}").resolve()
    if destination.exists():
        raise ValueError(f"Release directory already exists: {destination}")
    destination.parent.mkdir(parents=True, exist_ok=True)
    stem = f"Gekko-UI-{version_name}-{args.version_code}"
    paths = source_files()
    with tempfile.TemporaryDirectory(prefix=".gekko-package-", dir=destination.parent) as temp:
        stage = Path(temp) / "release"
        stage.mkdir()
        compact_apk(args.apk, stage / f"{stem}-unsigned.apk", Path(temp), aapt, aapt2, zipalign)
        shutil.copyfile(args.mapping, stage / "mapping.txt")
        if args.aab is not None:
            shutil.copyfile(args.aab, stage / f"{stem}-unsigned.aab")
        source_archive = stage / f"{stem}-source.zip"
        with zipfile.ZipFile(source_archive, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
            for path in paths:
                archive.write(path, Path("GekkoUI-Absolute") / path.relative_to(ROOT))
        with zipfile.ZipFile(source_archive) as archive:
            if invalid := archive.testzip():
                raise ValueError(f"Source archive verification failed: {invalid}")
        sums = [f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.name}" for path in sorted(stage.iterdir())]
        (stage / "SHA256SUMS.txt").write_text("\n".join(sums) + "\n", encoding="utf-8")
        stage.rename(destination)
    print(f"Verified release {version_name} ({args.version_code}): {destination}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True, type=Path, help="unsigned release APK")
    parser.add_argument("--version-code", required=True, type=int)
    parser.add_argument("--mapping", required=True, type=Path, help="mapping.txt from the same R8 build")
    parser.add_argument("--build-tools", required=True, type=Path)
    parser.add_argument("--out-dir", type=Path, help="new output directory, defaults to release/v<name>-<code>")
    parser.add_argument("--aab", type=Path, help="optional unsigned release App Bundle")
    parser.add_argument("--bundletool", type=Path, help="bundletool-all.jar, required when packaging an AAB")
    args = parser.parse_args()
    if (args.aab is None) != (args.bundletool is None):
        parser.error("--aab and --bundletool must be supplied together")
    try:
        package(args)
    except subprocess.CalledProcessError as error:
        parser.exit(1, f"Release validation command failed: {error.stderr or error.stdout or error}\n")
    except (OSError, ValueError, KeyError, zipfile.BadZipFile, ET.ParseError) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
