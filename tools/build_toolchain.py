#!/usr/bin/env python3
"""Build the self-contained arm64 Termux rootfs consumed by the Android app."""

from __future__ import annotations

import argparse
import gzip
import hashlib
import io
import json
import os
import re
import shutil
import stat
import subprocess
import tarfile
import tempfile
import urllib.request
import zipfile
from pathlib import Path, PurePosixPath

PREFIX = "data/data/com.termux/files/usr/"
SYMLINK_SEPARATOR = "\u2190"


def sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def download(url: str, target: Path, expected_sha256: str | None = None) -> None:
    if target.is_file() and (expected_sha256 is None or sha256(target) == expected_sha256):
        return
    target.parent.mkdir(parents=True, exist_ok=True)
    partial = target.with_suffix(target.suffix + ".part")
    request = urllib.request.Request(url, headers={"User-Agent": "BlutterToolchainBuilder/1"})
    print(f"Downloading {url}")
    with urllib.request.urlopen(request, timeout=120) as response, partial.open("wb") as output:
        shutil.copyfileobj(response, output)
    if expected_sha256 and sha256(partial) != expected_sha256:
        partial.unlink(missing_ok=True)
        raise RuntimeError(f"SHA-256 mismatch for {url}")
    partial.replace(target)


def parse_packages(data: str) -> dict[str, dict[str, str]]:
    packages: dict[str, dict[str, str]] = {}
    for block in data.split("\n\n"):
        fields: dict[str, str] = {}
        current: str | None = None
        for line in block.splitlines():
            if line.startswith(" ") and current:
                fields[current] += line[1:]
                continue
            if ": " in line:
                current, value = line.split(": ", 1)
                fields[current] = value
        name = fields.get("Package")
        if name and fields.get("Filename") and fields.get("SHA256"):
            packages[name] = fields
    return packages


def dependency_names(value: str) -> list[str]:
    result: list[str] = []
    for clause in value.split(","):
        choice = clause.split("|", 1)[0].strip()
        name = re.split(r"\s|\(", choice, maxsplit=1)[0]
        if name:
            result.append(name)
    return result


def resolve_packages(index: dict[str, dict[str, str]], roots: list[str]) -> list[dict[str, str]]:
    resolved: dict[str, dict[str, str]] = {}
    pending = list(roots)
    while pending:
        name = pending.pop()
        if name in resolved:
            continue
        package = index.get(name)
        if package is None:
            raise RuntimeError(f"Package not found in Termux repository: {name}")
        resolved[name] = {
            "name": name,
            "version": package.get("Version", ""),
            "filename": package["Filename"],
            "sha256": package["SHA256"],
        }
        pending.extend(dependency_names(package.get("Depends", "")))
    return [resolved[name] for name in sorted(resolved)]


def ar_members(path: Path):
    data = path.read_bytes()
    if not data.startswith(b"!<arch>\n"):
        raise RuntimeError(f"Not a Debian ar archive: {path}")
    offset = 8
    while offset + 60 <= len(data):
        header = data[offset : offset + 60]
        name = header[:16].decode("ascii").strip().rstrip("/")
        size = int(header[48:58].decode("ascii").strip())
        start = offset + 60
        yield name, data[start : start + size]
        offset = start + size + (size % 2)


def safe_relative(name: str) -> str | None:
    normalized = name.replace("\\", "/")
    while normalized.startswith("./"):
        normalized = normalized[2:]
    if normalized.startswith("/"):
        return None
    if normalized.startswith(PREFIX):
        normalized = normalized[len(PREFIX) :]
    path = PurePosixPath(normalized)
    if not normalized or path.is_absolute() or ".." in path.parts:
        return None
    return path.as_posix()


def extract_package(deb: Path, root: Path, symlinks: list[tuple[str, str]]) -> None:
    payload = next(((name, data) for name, data in ar_members(deb) if name.startswith("data.tar")), None)
    if payload is None:
        raise RuntimeError(f"No data archive in {deb}")
    _, archive = payload
    with tarfile.open(fileobj=io.BytesIO(archive), mode="r:*") as tar:
        for member in tar.getmembers():
            relative = safe_relative(member.name)
            if relative is None:
                continue
            target = root / relative
            if member.isdir():
                target.mkdir(parents=True, exist_ok=True)
            elif member.issym() or member.islnk():
                symlinks.append((member.linkname, f"./{relative}"))
            elif member.isfile():
                source = tar.extractfile(member)
                if source is None:
                    continue
                target.parent.mkdir(parents=True, exist_ok=True)
                with source, target.open("wb") as output:
                    shutil.copyfileobj(source, output)
                os.chmod(target, member.mode & 0o777)


def package_cache_file(package_dir: Path, filename: str) -> Path:
    name = Path(filename).name
    return package_dir / re.sub(r'[<>:"/\\|?*]', "_", name)


def extract_bootstrap(archive: Path, root: Path) -> list[tuple[str, str]]:
    symlinks: list[tuple[str, str]] = []
    with zipfile.ZipFile(archive) as source:
        for info in source.infolist():
            relative = safe_relative(info.filename)
            if relative is None:
                continue
            if relative == "SYMLINKS.txt":
                text = source.read(info).decode("utf-8")
                for line in text.splitlines():
                    if SYMLINK_SEPARATOR in line:
                        link_target, link_path = line.split(SYMLINK_SEPARATOR, 1)
                        symlinks.append((link_target, link_path))
                continue
            target = root / relative
            if info.is_dir():
                target.mkdir(parents=True, exist_ok=True)
            else:
                target.parent.mkdir(parents=True, exist_ok=True)
                with source.open(info) as input_stream, target.open("wb") as output:
                    shutil.copyfileobj(input_stream, output)
                mode = (info.external_attr >> 16) & 0o777
                os.chmod(target, mode or 0o644)
    return symlinks


def write_rootfs(root: Path, symlinks: list[tuple[str, str]], output: Path, metadata: dict) -> None:
    marker = root / ".blutter-toolchain.json"
    marker.write_text(json.dumps(metadata, ensure_ascii=True, sort_keys=True), encoding="utf-8")
    links = root / "SYMLINKS.txt"
    links_by_path: dict[str, str] = {}
    for target, path in symlinks:
        links_by_path[path] = target
    unique_links = sorted(links_by_path.items())
    links.write_text("".join(f"{target}{SYMLINK_SEPARATOR}{path}\n" for path, target in unique_links), encoding="utf-8")
    output.parent.mkdir(parents=True, exist_ok=True)
    partial = output.with_suffix(output.suffix + ".part")
    with zipfile.ZipFile(partial, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
        for path in sorted(root.rglob("*")):
            if path.is_file():
                relative = path.relative_to(root).as_posix()
                info = zipfile.ZipInfo(relative, date_time=(2026, 8, 2, 0, 0, 0))
                info.create_system = 3
                info.external_attr = (stat.S_IFREG | (path.stat().st_mode & 0o777)) << 16
                info.compress_type = zipfile.ZIP_DEFLATED
                with path.open("rb") as source, archive.open(info, "w") as target:
                    shutil.copyfileobj(source, target, length=1024 * 1024)
    partial.replace(output)


def install_python_packages(
    root: Path,
    site_packages: str,
    packages: list[str],
    wheel_locks: list[dict[str, str]],
    cache: Path,
) -> None:
    if not packages:
        return
    wheels = cache / "python-wheels"
    wheels.mkdir(parents=True, exist_ok=True)
    subprocess.run(
        [
            os.sys.executable,
            "-m",
            "pip",
            "download",
            "--dest",
            str(wheels),
            "--only-binary=:all:",
            "--platform",
            "any",
            "--implementation",
            "py",
            "--abi",
            "none",
            "--no-deps",
            *packages,
        ],
        check=True,
    )
    expected = {item["name"]: item["sha256"] for item in wheel_locks}
    downloaded = {wheel.name: sha256(wheel) for wheel in wheels.glob("*.whl")}
    if downloaded != expected:
        raise RuntimeError(f"Python wheel lock mismatch: expected {expected}, found {downloaded}")
    destination = root / site_packages
    destination.mkdir(parents=True, exist_ok=True)
    for wheel in wheels.glob("*.whl"):
        with zipfile.ZipFile(wheel) as archive:
            archive.extractall(destination)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--lock", type=Path, default=Path(__file__).with_name("toolchain-lock.json"))
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--cache", type=Path, default=Path.home() / ".cache" / "blutter-toolchain")
    parser.add_argument("--refresh-lock", action="store_true")
    args = parser.parse_args()

    lock = json.loads(args.lock.read_text(encoding="utf-8"))
    bootstrap = args.cache / "bootstrap-aarch64.zip"
    download(lock["bootstrap"]["url"], bootstrap, lock["bootstrap"]["sha256"])

    resolved = lock.get("resolvedPackages", [])
    if not resolved or args.refresh_lock:
        index_file = args.cache / "Packages.gz"
        download(f"{lock['repository']}/{lock['packagesIndex']}", index_file)
        with gzip.open(index_file, "rt", encoding="utf-8") as stream:
            resolved = resolve_packages(parse_packages(stream.read()), lock["rootPackages"])
        lock["resolvedPackages"] = resolved
        args.lock.write_text(json.dumps(lock, ensure_ascii=True, indent=2) + "\n", encoding="utf-8")

    package_dir = args.cache / "packages"
    for package in resolved:
        download(
            f"{lock['repository']}/{package['filename']}",
            package_cache_file(package_dir, package["filename"]),
            package["sha256"],
        )

    with tempfile.TemporaryDirectory(prefix="blutter-rootfs-") as temp:
        root = Path(temp) / "usr"
        root.mkdir()
        symlinks = extract_bootstrap(bootstrap, root)
        for package in resolved:
            extract_package(package_cache_file(package_dir, package["filename"]), root, symlinks)
        install_python_packages(
            root,
            lock["pythonSitePackages"],
            lock.get("pythonPackages", []),
            lock.get("pythonWheels", []),
            args.cache,
        )
        write_rootfs(
            root,
            symlinks,
            args.output,
            {"schemaVersion": 1, "toolchainId": lock["toolchainId"], "packageCount": len(resolved)},
        )
    print(f"Created {args.output} ({args.output.stat().st_size / 1024 / 1024:.1f} MiB)")


if __name__ == "__main__":
    main()
