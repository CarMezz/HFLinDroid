#!/usr/bin/env python3
"""
Bundle ARM64 QEMU binaries, firmware, and transitive shared libraries from
Termux APT packages into Android jniLibs/arm64-v8a and assets/qemu-share.

Why this works on Android 8-15+:
- Executables are placed in jniLibs/arm64-v8a/ as lib*.so with
  useLegacyPackaging=true and extractNativeLibs=true, so Android extracts them
  into nativeLibraryDir with an executable SELinux context.
- Every versioned .so (e.g. libglib-2.0.so.0) is renamed to a valid Android
  lib*.so name (avoiding collisions with /system/lib64/*.so).
- patchelf rewrites DT_SONAME, DT_NEEDED, and sets DT_RUNPATH='$ORIGIN' so
  Android's Bionic linker resolves every dependency from nativeLibraryDir.
"""

import argparse
import gzip
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.error
import urllib.request
from pathlib import Path

MIRRORS = [
    "https://packages.termux.dev/apt/termux-main",
    "https://packages-cf.termux.dev/apt/termux-main",
    "https://grimler.se/termux/termux-main",
    "https://mirror.fcix.net/termux/termux-main",
]

TERMUX_PREFIX_REL = "data/data/com.termux/files/usr"

SYSTEM_LIBS = {
    "libc.so",
    "libm.so",
    "libdl.so",
    "liblog.so",
    "libandroid.so",
    "libEGL.so",
    "libGLESv1_CM.so",
    "libGLESv2.so",
    "libGLESv3.so",
    "libvulkan.so",
    "libaaudio.so",
    "libOpenSLES.so",
    "libmediandk.so",
    "libz.so",
    "libstdc++.so",
    "ld-android.so",
    "libnativewindow.so",
    "libsync.so",
    "libjnigraphics.so",
    "libcamera2ndk.so",
    "libbinder_ndk.so",
    "libneuralnetworks.so",
    "libamidi.so",
    "libicu.so",
}

SKIP_PACKAGES = {
    "bash",
    "dash",
    "coreutils",
    "termux-tools",
    "termux-licenses",
    "termux-am",
    "termux-am-socket",
    "termux-exec",
    "apt",
    "dpkg",
    "command-not-found",
    "util-linux",
    "procps",
    "findutils",
    "grep",
    "sed",
    "gawk",
    "tar",
    "unzip",
    "debianutils",
    "diffutils",
    "dos2unix",
    "less",
    "nano",
    "patch",
    "ed",
    "inetutils",
    "net-tools",
    "dialog",
    "ncurses-utils",
}

BINARY_RENAMES = {
    "qemu-system-x86_64": "libqemu_x86_64.so",
    "qemu-system-aarch64": "libqemu_aarch64.so",
    "qemu-img": "libqemu_img.so",
}


def run(cmd, check=True, capture=True):
    res = subprocess.run(
        cmd,
        check=False,
        stdout=subprocess.PIPE if capture else None,
        stderr=subprocess.PIPE if capture else None,
        text=True,
    )
    if check and res.returncode != 0:
        raise RuntimeError(
            f"Command failed ({res.returncode}): {' '.join(cmd)}\n"
            f"STDOUT:\n{res.stdout}\nSTDERR:\n{res.stderr}"
        )
    return res


def download_bytes(url: str, timeout: int = 60) -> bytes:
    req = urllib.request.Request(url, headers={"User-Agent": "HFLinDroid-CI/1.0"})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.read()


def fetch_packages_index():
    last_err = None
    for mirror in MIRRORS:
        idx_url = f"{mirror}/dists/stable/main/binary-aarch64/Packages.gz"
        print(f"[index] Trying {idx_url}")
        try:
            raw = download_bytes(idx_url, timeout=45)
            text = gzip.decompress(raw).decode("utf-8", errors="replace")
            pkgs = parse_packages_index(text)
            if "qemu-system-x86-64-headless" in pkgs:
                print(f"[index] Loaded {len(pkgs)} packages from {mirror}")
                return mirror, pkgs
        except Exception as exc:
            print(f"[index] Mirror failed: {exc}", file=sys.stderr)
            last_err = exc
    raise RuntimeError(f"Failed to fetch Termux Packages.gz from all mirrors: {last_err}")


def parse_packages_index(text: str) -> dict:
    pkgs = {}
    for block in text.strip().split("\n\n"):
        entry = {}
        last_key = None
        for line in block.splitlines():
            if not line:
                continue
            if line[0] in (" ", "\t") and last_key:
                entry[last_key] += "\n" + line.strip()
            elif ":" in line:
                k, v = line.split(":", 1)
                last_key = k.strip()
                entry[last_key] = v.strip()
        name = entry.get("Package")
        if name:
            pkgs[name] = entry
    return pkgs


def parse_depends(dep_str: str) -> list:
    if not dep_str:
        return []
    result = []
    for part in dep_str.split(","):
        alts = [a.strip() for a in part.split("|") if a.strip()]
        if not alts:
            continue
        first = re.split(r"[\s(:]", alts[0], maxsplit=1)[0].strip()
        if first:
            result.append(first)
    return result


def resolve_closure(roots: list, pkgs: dict) -> list:
    seen = set()
    ordered = []
    stack = list(roots)
    while stack:
        name = stack.pop(0)
        if name in seen or name in SKIP_PACKAGES:
            continue
        if name not in pkgs:
            # Handle Provides or virtual packages gracefully
            provider = next(
                (
                    p_name
                    for p_name, meta in pkgs.items()
                    if name in [x.strip().split(" ")[0] for x in meta.get("Provides", "").split(",")]
                ),
                None,
            )
            if provider and provider not in seen and provider not in SKIP_PACKAGES:
                name = provider
            else:
                print(f"[deps] Warning: skipping unavailable package '{name}'")
                seen.add(name)
                continue
        seen.add(name)
        ordered.append(name)
        meta = pkgs[name]
        for dep in parse_depends(meta.get("Depends", "")):
            if dep not in seen:
                stack.append(dep)
    return ordered


def extract_deb(deb_path: Path, out_dir: Path):
    with tempfile.TemporaryDirectory() as td:
        td_path = Path(td)
        run(["ar", "x", str(deb_path), "--output", str(td_path)])
        data_tars = sorted(td_path.glob("data.tar*"))
        if not data_tars:
            raise RuntimeError(f"No data.tar* in {deb_path}")
        dt = data_tars[0]
        if dt.suffix == ".zst":
            run(["tar", "--zstd", "-xf", str(dt), "-C", str(out_dir)])
        elif dt.suffix == ".xz":
            run(["tar", "-xJf", str(dt), "-C", str(out_dir)])
        elif dt.suffix == ".gz":
            run(["tar", "-xzf", str(dt), "-C", str(out_dir)])
        else:
            run(["tar", "-xf", str(dt), "-C", str(out_dir)])


def read_needed(elf_path: Path) -> list:
    res = run(["readelf", "-d", str(elf_path)], check=False)
    if res.returncode != 0:
        return []
    needed = []
    for line in res.stdout.splitlines():
        if "(NEEDED)" in line:
            m = re.search(r"\[([^\]]+)\]", line)
            if m:
                needed.append(m.group(1))
    return needed


def is_elf(path: Path) -> bool:
    try:
        with path.open("rb") as f:
            return f.read(4) == b"\x7fELF"
    except OSError:
        return False


def sanitize_lib_name(orig: str, existing_names: set) -> str:
    """Convert e.g. libglib-2.0.so.0 -> libglib-2_0_0.so, avoiding system collisions."""
    if orig.endswith(".so") and orig not in SYSTEM_LIBS:
        candidate = orig
    else:
        base = orig
        if not base.startswith("lib"):
            base = "lib" + base
        # Replace .so.<ver> with _<ver>.so
        if ".so." in base:
            prefix, ver = base.split(".so.", 1)
            ver_clean = re.sub(r"[^A-Za-z0-9_]+", "_", ver).strip("_")
            prefix_clean = re.sub(r"[^A-Za-z0-9_\-]+", "_", prefix)
            candidate = f"{prefix_clean}_{ver_clean}.so"
        else:
            stem = base.replace(".so", "")
            candidate = f"{re.sub(r'[^A-Za-z0-9_\\-]+', '_', stem)}_termux.so"
    if candidate in SYSTEM_LIBS:
        candidate = candidate[:-3] + "_termux.so"
    # Guarantee uniqueness
    idx = 2
    final = candidate
    while final in existing_names:
        final = f"{candidate[:-3]}_{idx}.so"
        idx += 1
    existing_names.add(final)
    return final


def should_keep_firmware(rel_posix: str, variant: str) -> bool:
    low = rel_posix.lower()
    if low.startswith("keymaps/"):
        return True
    if any(low.endswith(ext) for ext in (".bmp", ".png", ".txt", ".md")):
        return False
    # Exclude huge non-x86/non-arm firmwares
    skip_tokens = (
        "ppc",
        "sparc",
        "s390",
        "openbios",
        "skiboot",
        "slof",
        "u-boot",
        "hppa",
        "palcode",
        "npcm",
        "opensbi",
        "riscv",
        "petaluma",
        "bamboo",
        "canyonlands",
    )
    if any(tok in low for tok in skip_tokens):
        return False
    if variant == "x86_64-only":
        if "edk2-aarch64" in low or "edk2-arm" in low:
            return False
    # Always keep BIOS/VGA/PXE/boot/OVMF/edk2 x86_64
    keep_tokens = (
        "bios",
        "vgabios",
        "efi-virtio",
        "efi-e1000",
        "efi-rtl8139",
        "pxe-",
        "kvmvapic",
        "linuxboot",
        "multiboot",
        "pvh.bin",
        "qboot",
        "edk2-x86_64",
        "edk2-i386",
        "edk2-aarch64",
        "edk2-arm",
        "ovmf",
        "sgabios",
        "firmware/",
    )
    return any(tok in low for tok in keep_tokens)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--variant", choices=["x86_64-only", "full"], default="x86_64-only")
    parser.add_argument("--jni-dir", required=True)
    parser.add_argument("--assets-dir", required=True)
    parser.add_argument("--meta-out", required=True)
    args = parser.parse_args()

    jni_dir = Path(args.jni_dir)
    assets_dir = Path(args.assets_dir)
    meta_out = Path(args.meta_out)

    if jni_dir.exists():
        shutil.rmtree(jni_dir)
    if assets_dir.exists():
        shutil.rmtree(assets_dir)
    jni_dir.mkdir(parents=True, exist_ok=True)
    assets_dir.mkdir(parents=True, exist_ok=True)
    meta_out.parent.mkdir(parents=True, exist_ok=True)

    mirror, pkgs = fetch_packages_index()

    roots = ["qemu-system-x86-64-headless", "qemu-utils", "qemu-common", "libc++"]
    if args.variant == "full":
        roots.append("qemu-system-aarch64-headless")
    # Pull edk2-ovmf if published in mirror (optional)
    for opt in ("edk2-ovmf", "qemu-firmware-edk2"):
        if opt in pkgs:
            roots.append(opt)

    to_fetch = resolve_closure(roots, pkgs)
    print(f"[deps] Resolving {len(to_fetch)} packages: {', '.join(to_fetch)}")

    with tempfile.TemporaryDirectory() as work_str:
        work = Path(work_str)
        sysroot = work / "sysroot"
        sysroot.mkdir()
        debs_dir = work / "debs"
        debs_dir.mkdir()

        for name in to_fetch:
            filename = pkgs[name].get("Filename")
            if not filename:
                continue
            url = f"{mirror}/{filename}"
            deb_path = debs_dir / Path(filename).name
            print(f"[dl] {name} -> {deb_path.name}")
            try:
                deb_path.write_bytes(download_bytes(url, timeout=120))
                extract_deb(deb_path, sysroot)
            except Exception as exc:
                print(f"[dl] Error downloading/extracting {name}: {exc}", file=sys.stderr)
                if name in roots and name not in ("edk2-ovmf", "qemu-firmware-edk2"):
                    raise

        prefix = sysroot / TERMUX_PREFIX_REL
        bin_dir = prefix / "bin"
        lib_dir = prefix / "lib"
        share_qemu = prefix / "share" / "qemu"

        # Collect binaries
        found_bins = {}
        for src_name, dst_name in BINARY_RENAMES.items():
            cand = bin_dir / src_name
            if cand.exists() and is_elf(cand.resolve() if cand.is_symlink() else cand):
                found_bins[src_name] = (cand.resolve(), dst_name)
        if "qemu-system-x86_64" not in found_bins:
            raise RuntimeError("qemu-system-x86_64 was not found in extracted Termux packages!")
        if "qemu-img" not in found_bins:
            print("[warn] qemu-img not found; qcow2 creation will be unavailable")

        # Index all available .so files in prefix/lib (resolving symlinks)
        available_libs = {}
        if lib_dir.exists():
            for entry in lib_dir.iterdir():
                if ".so" in entry.name:
                    target = entry.resolve()
                    if target.exists() and target.is_file() and is_elf(target):
                        available_libs[entry.name] = target

        # BFS over DT_NEEDED starting from target binaries
        needed_queue = []
        for src_name, (bin_path, _) in found_bins.items():
            for lib in read_needed(bin_path):
                needed_queue.append(lib)

        selected_libs = {}  # orig_soname -> resolved_source_path
        visited = set()
        while needed_queue:
            lib = needed_queue.pop(0)
            if lib in visited or lib in SYSTEM_LIBS:
                continue
            visited.add(lib)
            src = available_libs.get(lib)
            if src is None:
                print(f"[audit] Missing non-system library in prefix/lib: {lib}")
                continue
            selected_libs[lib] = src
            for sub in read_needed(src):
                if sub not in visited and sub not in SYSTEM_LIBS:
                    needed_queue.append(sub)

        # Assign safe Android lib*.so names
        used_names = set(BINARY_RENAMES.values())
        rename_map = {}  # orig_name -> android_lib_name
        # Deduplicate physical files (e.g. libfoo.so.0 and libfoo.so.0.1.2 pointing to same inode)
        real_to_android = {}
        for orig_name in sorted(selected_libs.keys()):
            src = selected_libs[orig_name]
            real_key = str(src)
            if real_key in real_to_android:
                rename_map[orig_name] = real_to_android[real_key]
            else:
                new_name = sanitize_lib_name(orig_name, used_names)
                real_to_android[real_key] = new_name
                rename_map[orig_name] = new_name

        # Copy binaries into jniLibs
        patched_targets = []
        for src_name, (bin_path, dst_name) in found_bins.items():
            dst = jni_dir / dst_name
            shutil.copy2(bin_path, dst)
            os.chmod(dst, 0o755)
            patched_targets.append(dst)

        # Copy unique libraries into jniLibs
        copied_reals = set()
        for orig_name, src in selected_libs.items():
            new_name = rename_map[orig_name]
            if new_name in copied_reals:
                continue
            copied_reals.add(new_name)
            dst = jni_dir / new_name
            shutil.copy2(src, dst)
            os.chmod(dst, 0o755)
            run(["patchelf", "--set-soname", new_name, str(dst)])
            patched_targets.append(dst)

        # Patch DT_NEEDED & DT_RUNPATH='$ORIGIN' on all binaries and libraries
        for elf in patched_targets:
            deps = read_needed(elf)
            for dep in deps:
                if dep in rename_map and rename_map[dep] != dep:
                    run(["patchelf", "--replace-needed", dep, rename_map[dep], str(elf)])
            run(["patchelf", "--set-rpath", "$ORIGIN", str(elf)])

        # Final DT_NEEDED audit
        bundled_set = {p.name for p in jni_dir.iterdir()}
        unresolved = {}
        for elf in patched_targets:
            for dep in read_needed(elf):
                if dep not in SYSTEM_LIBS and dep not in bundled_set:
                    unresolved.setdefault(elf.name, []).append(dep)
        if unresolved:
            msg = "\n".join(f"  {k}: {', '.join(v)}" for k, v in unresolved.items())
            raise RuntimeError(f"Unresolved non-system DT_NEEDED libraries:\n{msg}")

        # Copy firmware/keymaps into assets/qemu-share
        fw_count = 0
        uefi_code = ""
        uefi_vars = ""
        if share_qemu.exists():
            for src in share_qemu.rglob("*"):
                if not src.is_file():
                    continue
                rel = src.relative_to(share_qemu).as_posix()
                if not should_keep_firmware(rel, args.variant):
                    continue
                dst = assets_dir / rel
                dst.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(src, dst)
                fw_count += 1
                low = rel.lower()
                if "edk2-x86_64-code" in low or "ovmf_code" in low:
                    uefi_code = rel
                if "edk2-i386-vars" in low or "ovmf_vars" in low:
                    uefi_vars = rel

        # Also check share/edk2* / share/OVMF*
        for extra_share in (prefix / "share").glob("*"):
            if extra_share.name in ("qemu",):
                continue
            low_name = extra_share.name.lower()
            if "edk2" in low_name or "ovmf" in low_name:
                for src in extra_share.rglob("*.fd"):
                    rel = f"firmware/{src.name}"
                    dst = assets_dir / rel
                    dst.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copy2(src, dst)
                    fw_count += 1
                    sl = src.name.lower()
                    if "code" in sl and not uefi_code:
                        uefi_code = rel
                    if "vars" in sl and not uefi_vars:
                        uefi_vars = rel

        qemu_ver = pkgs.get("qemu-system-x86-64-headless", {}).get("Version", "unknown")
        meta = {
            "variant": args.variant,
            "qemuVersion": qemu_ver,
            "binaries": {k: v[1] for k, v in found_bins.items()},
            "libraryCount": len(copied_reals),
            "firmwareCount": fw_count,
            "uefiCode": uefi_code,
            "uefiVars": uefi_vars,
        }
        meta_out.write_text(json.dumps(meta, indent=2), encoding="utf-8")
        print(f"[done] Bundled QEMU {qemu_ver} ({args.variant}): "
              f"{len(found_bins)} bins, {len(copied_reals)} libs, {fw_count} firmware files")
        print(json.dumps(meta, indent=2))


if __name__ == "__main__":
    main()
