#!/usr/bin/env python3
"""Reproducible BEFORE (Python baseline) vs AFTER (Rust morphe-audit-fast) benchmark."""
import json
import os
import re
import subprocess
import sys
import time
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
RUST_BIN = REPO / "rust/morphe-audit-fast/target/release/morphe-audit-fast"

SKIP_DIRS = {".git", ".gradle", "build", "target", "node_modules", "test"}
RES_RE = re.compile(r'ResourceType\.([A-Za-z0-9_]+)\s*,\s*"([^"\n$]+)"')
FP_KW_RE = re.compile(r'(?<![A-Za-z0-9_.])(Fingerprint|fingerprint)\s*([({])')
COMMENT_RE = re.compile(r'//[^\n]*|/\*.*?\*/', re.S)


def fnv1a64(data: bytes) -> int:
    h = 0xCBF29CE484222325
    for b in data:
        h ^= b
        h = (h * 0x100000001B3) & 0xFFFFFFFFFFFFFFFF
    return h


def find_matching_delim(text: str, open_idx: int, open_ch: str, close_ch: str) -> int:
    depth = 0
    i = open_idx
    n = len(text)
    in_str = False
    in_char = False
    while i < n:
        ch = text[i]
        if in_str:
            if ch == "\\":
                i += 2
                continue
            if ch == '"':
                in_str = False
            i += 1
            continue
        if in_char:
            if ch == "\\":
                i += 2
                continue
            if ch == "'":
                in_char = False
            i += 1
            continue
        if ch == "/" and i + 1 < n and text[i + 1] == "/":
            nl = text.find("\n", i)
            i = n if nl == -1 else nl + 1
            continue
        if ch == "/" and i + 1 < n and text[i + 1] == "*":
            end_c = text.find("*/", i + 2)
            i = n if end_c == -1 else end_c + 2
            continue
        if ch == '"':
            in_str = True
        elif ch == "'":
            in_char = True
        elif ch == open_ch:
            depth += 1
        elif ch == close_ch:
            depth -= 1
            if depth == 0:
                return i
        i += 1
    return -1


def python_full_audit(repo: Path):
    pl = json.loads((repo / "patches-list.json").read_bytes())
    seen = set()
    for entry in pl.get("patches", []):
        seen.add((entry.get("name") or "").strip())

    files = []
    for sub in ("patches", "extensions"):
        base = repo / sub
        if not base.is_dir():
            continue
        for root, dirs, fnames in os.walk(base):
            dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
            for fn in fnames:
                if fn.endswith((".kt", ".java")):
                    files.append(Path(root) / fn)

    fp_hashes = {}
    res_calls = 0
    total_bytes = 0
    fp_count = 0
    for f in files:
        raw = f.read_bytes()
        total_bytes += len(raw)
        text = raw.decode("utf-8", errors="replace")
        res_calls += len(RES_RE.findall(text))
        pos = 0
        while True:
            m = FP_KW_RE.search(text, pos)
            if not m:
                break
            kw, delim = m.group(1), m.group(2)
            open_idx = m.end() - 1
            close_ch = ")" if delim == "(" else "}"
            end_idx = find_matching_delim(text, open_idx, delim, close_ch)
            if end_idx == -1:
                pos = m.end()
                continue
            if kw == "fingerprint" and delim == "(":
                j = end_idx + 1
                while j < len(text) and text[j].isspace():
                    j += 1
                if j < len(text) and text[j] == "{":
                    eb = find_matching_delim(text, j, "{", "}")
                    if eb != -1:
                        end_idx = eb
            block = COMMENT_RE.sub("", text[open_idx : end_idx + 1])
            norm = " ".join(block.split()).encode("utf-8")
            if len(norm) >= 16:
                h = fnv1a64(norm)
                fp_hashes.setdefault(h, []).append(str(f))
                fp_count += 1
            pos = end_idx + 1

    dups = sum(1 for locs in fp_hashes.values() if len(locs) > 1)
    return {
        "files_scanned": len(files),
        "total_bytes_scanned": total_bytes,
        "fingerprints_found": fp_count,
        "duplicate_fingerprints": dups,
        "resource_id_calls": res_calls,
        "total_patches": len(pl.get("patches", [])),
    }


def main():
    iters = int(sys.argv[1]) if len(sys.argv) > 1 else 20
    py_res = python_full_audit(REPO)
    t0 = time.perf_counter()
    for _ in range(iters):
        python_full_audit(REPO)
    py_total_ms = (time.perf_counter() - t0) * 1000.0
    py_avg_ms = py_total_ms / iters

    r = subprocess.run(
        [str(RUST_BIN), "bench", "--repo", str(REPO), "--iters", str(iters)],
        check=True,
        capture_output=True,
        text=True,
    )
    rust_res = json.loads(r.stdout)
    rs_avg_ms = rust_res["avg_ms"]
    speedup = py_avg_ms / max(rs_avg_ms, 1e-6)

    print(f"PARITY files={py_res['files_scanned']}/{rust_res['files_scanned']} "
          f"bytes={py_res['total_bytes_scanned']}/{rust_res['total_bytes_scanned']} "
          f"patches={py_res['total_patches']}/{rust_res['total_patches']} "
          f"fingerprints={py_res['fingerprints_found']}/{rust_res['fingerprints_found']} "
          f"dup_fps={py_res['duplicate_fingerprints']}/{rust_res['duplicate_fingerprints']} "
          f"resource_refs={py_res['resource_id_calls']}/{rust_res['resource_id_calls']}")
    print(f"BENCH_MORPHE_AUDIT_FAST iters={iters} python_avg_ms={py_avg_ms:.2f} "
          f"rust_avg_ms={rs_avg_ms:.2f} speedup={speedup:.2f}x")


if __name__ == "__main__":
    main()
