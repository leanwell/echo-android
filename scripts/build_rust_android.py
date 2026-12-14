#!/usr/bin/env python3
"""Deterministic Android NDK Rust cross-compile + UniFFI Kotlin binding generator."""

from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path

ROOT_DIR = Path(__file__).resolve().parent.parent
RUST_CRATE_DIR = ROOT_DIR / "rust" / "echo-core"
JNI_LIBS_DIR = ROOT_DIR / "app" / "src" / "main" / "jniLibs"
UNIFFI_OUT_DIR = ROOT_DIR / "app" / "build" / "generated" / "uniffi" / "main" / "kotlin"

ABI_MAP = {
    "arm64-v8a": ("aarch64-linux-android", "aarch64-linux-android28"),
    "armeabi-v7a": ("armv7-linux-androideabi", "armv7a-linux-androideabi28"),
    "x86_64": ("x86_64-linux-android", "x86_64-linux-android28"),
}


def resolve_sdk_dir() -> Path:
    local_props = ROOT_DIR / "local.properties"
    if local_props.exists():
        for raw_line in local_props.read_text(encoding="utf-8").splitlines():
            line = raw_line.strip()
            if line.startswith("sdk.dir="):
                raw_val = line.split("=", 1)[1].replace("\\\\", "\\").replace("\\:", ":")
                sdk = Path(raw_val)
                if sdk.exists():
                    return sdk
    env_sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if env_sdk and Path(env_sdk).exists():
        return Path(env_sdk)
    raise RuntimeError("Android SDK path not found in local.properties or ANDROID_HOME")


def version_key(name: str) -> tuple[int, ...]:
    return tuple(int(p) for p in re.findall(r"\d+", name))


def locate_ndk_and_cmake(sdk_dir: Path) -> tuple[Path, Path | None]:
    env_ndk = os.environ.get("ANDROID_NDK_HOME") or os.environ.get("ANDROID_NDK_ROOT")
    if env_ndk and Path(env_ndk).exists():
        ndk_dir = Path(env_ndk)
    else:
        ndk_root = sdk_dir / "ndk"
        if not ndk_root.exists():
            raise RuntimeError(f"NDK directory not found at {ndk_root}")
        ndk_versions = sorted(
            [d for d in ndk_root.iterdir() if d.is_dir()],
            key=lambda d: version_key(d.name),
            reverse=True,
        )
        if not ndk_versions:
            raise RuntimeError(f"No NDK versions installed under {ndk_root}")
        ndk_dir = ndk_versions[0]

    cmake_bin: Path | None = None
    cmake_root = sdk_dir / "cmake"
    if cmake_root.exists():
        cmake_versions = sorted(
            [d for d in cmake_root.iterdir() if d.is_dir() and (d / "bin").exists()],
            key=lambda d: version_key(d.name),
            reverse=True,
        )
        if cmake_versions:
            cmake_bin = cmake_versions[0] / "bin"
    return ndk_dir, cmake_bin


def resolve_libclang_dir(llvm_prebuilt: Path, llvm_bin: Path) -> Path:
    for candidate_dir in (llvm_prebuilt / "lib64", llvm_prebuilt / "lib", llvm_bin):
        if candidate_dir.exists() and any(candidate_dir.glob("libclang.*")):
            return candidate_dir
    return llvm_bin


def verify_16k_alignment(ndk_dir: Path, so_path: Path) -> None:
    if not so_path.exists():
        return
    llvm_readobj = next(ndk_dir.glob("toolchains/llvm/prebuilt/*/bin/llvm-readobj*"), None)
    if llvm_readobj is None:
        return
    proc = subprocess.run(
        [str(llvm_readobj), "--program-headers", str(so_path)],
        capture_output=True,
        text=True,
        check=False,
    )
    if proc.returncode != 0:
        return
    load_blocks = proc.stdout.split("Type: PT_LOAD")
    if len(load_blocks) > 1:
        bad = []
        for block in load_blocks[1:]:
            m = re.search(r"Alignment:\s*(\d+)", block)
            if m and int(m.group(1)) < 16384:
                bad.append(m.group(1))
        if bad:
            raise RuntimeError(f"{so_path.name} has PT_LOAD alignment < 16384: {bad}")
        print(f"Verified 16 KB PT_LOAD alignment on {so_path}")


def run_cmd(cmd: list[str], cwd: Path, env: dict[str, str]) -> None:
    print(f"+ {' '.join(cmd)}")
    proc = subprocess.run(cmd, cwd=str(cwd), env=env, check=False)
    if proc.returncode != 0:
        raise RuntimeError(f"Command failed ({proc.returncode}): {' '.join(cmd)}")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--profile", choices=("debug", "release"), default="debug")
    parser.add_argument("--abis", default="arm64-v8a")
    args = parser.parse_args()

    abis = [a.strip() for a in args.abis.split(",") if a.strip()]
    if not abis:
        raise ValueError("No ABIs specified")

    sdk_dir = resolve_sdk_dir()
    ndk_dir, cmake_bin = locate_ndk_and_cmake(sdk_dir)

    llvm_prebuilt = next(ndk_dir.glob("toolchains/llvm/prebuilt/*"), None)
    if llvm_prebuilt is None:
        raise RuntimeError(f"NDK LLVM prebuilt toolchain missing under {ndk_dir}")

    llvm_bin = llvm_prebuilt / "bin"
    sysroot = llvm_prebuilt / "sysroot"
    clang_inc = next((llvm_prebuilt / "lib" / "clang").glob("*/include"), None)
    is_win = os.name == "nt"
    exe_ext = ".exe" if is_win else ""
    cmd_ext = ".cmd" if is_win else ""

    base_env = os.environ.copy()
    base_env["ANDROID_HOME"] = str(sdk_dir)
    base_env["ANDROID_NDK_HOME"] = str(ndk_dir)
    base_env["CMAKE_POLICY_VERSION_MINIMUM"] = "3.5"
    base_env["LIBCLANG_PATH"] = str(resolve_libclang_dir(llvm_prebuilt, llvm_bin))
    base_env["CLANG_PATH"] = str(llvm_bin / f"clang{exe_ext}")
    if cmake_bin is not None:
        base_env["PATH"] = f"{cmake_bin}{os.pathsep}{llvm_bin}{os.pathsep}{base_env.get('PATH', '')}"
    else:
        base_env["PATH"] = f"{llvm_bin}{os.pathsep}{base_env.get('PATH', '')}"

    JNI_LIBS_DIR.mkdir(parents=True, exist_ok=True)
    UNIFFI_OUT_DIR.mkdir(parents=True, exist_ok=True)

    for abi in abis:
        if abi not in ABI_MAP:
            raise ValueError(f"Unsupported ABI: {abi}")
        rust_triple, clang_triple = ABI_MAP[abi]
        triple_underscore = rust_triple.replace("-", "_")
        triple_upper = triple_underscore.upper()

        env = base_env.copy()
        clang_c = llvm_bin / f"clang{exe_ext}"
        clang_cxx = llvm_bin / f"clang++{exe_ext}"
        llvm_ar = llvm_bin / f"llvm-ar{exe_ext}"
        llvm_ranlib = llvm_bin / f"llvm-ranlib{exe_ext}"
        linker = llvm_bin / f"{clang_triple}-clang{cmd_ext}"

        env[f"CC_{rust_triple}"] = str(clang_c)
        env[f"CXX_{rust_triple}"] = str(clang_cxx)
        env[f"AR_{rust_triple}"] = str(llvm_ar)
        env[f"RANLIB_{rust_triple}"] = str(llvm_ranlib)
        env[f"CFLAGS_{rust_triple}"] = f"--target={clang_triple}"
        env[f"CXXFLAGS_{rust_triple}"] = f"--target={clang_triple}"
        env[f"CARGO_TARGET_{triple_upper}_LINKER"] = str(linker)

        bindgen_args = [f"--target={clang_triple}", f"--sysroot={sysroot.as_posix()}"]
        if clang_inc is not None:
            bindgen_args.extend(["-isystem", clang_inc.as_posix()])
        env[f"BINDGEN_EXTRA_CLANG_ARGS_{triple_underscore}"] = " ".join(bindgen_args)

        build_cmd = ["cargo", "build", "--target", rust_triple]
        if args.profile == "release":
            build_cmd.append("--release")
        run_cmd(build_cmd, RUST_CRATE_DIR, env)

        built_so = RUST_CRATE_DIR / "target" / rust_triple / args.profile / "libecho_core.so"
        if not built_so.exists():
            raise FileNotFoundError(f"Expected built shared library missing: {built_so}")

        out_dir = JNI_LIBS_DIR / abi
        out_dir.mkdir(parents=True, exist_ok=True)
        out_so = out_dir / "libecho_core.so"
        shutil.copy2(built_so, out_so)

        if abi == "arm64-v8a":
            verify_16k_alignment(ndk_dir, out_so)

    primary_abi = "arm64-v8a" if "arm64-v8a" in abis else abis[0]
    primary_so = JNI_LIBS_DIR / primary_abi / "libecho_core.so"

    if UNIFFI_OUT_DIR.exists():
        shutil.rmtree(UNIFFI_OUT_DIR)
    UNIFFI_OUT_DIR.mkdir(parents=True, exist_ok=True)

    bindgen_cmd = [
        "cargo",
        "run",
        "--bin",
        "uniffi-bindgen",
        "--",
        "generate",
        "--library",
        str(primary_so),
        "--crate",
        "echo_core",
        "--language",
        "kotlin",
        "--out-dir",
        str(UNIFFI_OUT_DIR),
    ]
    run_cmd(bindgen_cmd, RUST_CRATE_DIR, base_env)

    expected_kt = UNIFFI_OUT_DIR / "uniffi" / "echo_core" / "echo_core.kt"
    if not expected_kt.exists() or expected_kt.stat().st_size == 0:
        raise RuntimeError(f"UniFFI failed to generate non-empty Kotlin bindings at {expected_kt}")

    print(f"Generated UniFFI Kotlin bindings in {UNIFFI_OUT_DIR}")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        sys.exit(1)
