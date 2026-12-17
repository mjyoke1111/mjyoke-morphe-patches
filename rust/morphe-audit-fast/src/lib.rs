use memchr::memmem;
use rayon::prelude::*;
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashMap, HashSet};
use std::fs;
use std::path::{Path, PathBuf};

#[derive(Debug, Clone, Deserialize)]
pub struct PatchesListFile {
    pub version: Option<String>,
    pub patches: Vec<PatchListEntry>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PatchListEntry {
    pub name: Option<String>,
    pub description: Option<String>,
    pub compatible_packages: Option<Vec<CompatiblePackageEntry>>,
    pub options: Option<Vec<PatchOptionEntry>>,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CompatiblePackageEntry {
    pub package_name: Option<String>,
    pub targets: Option<Vec<serde_json::Value>>,
}

#[derive(Debug, Clone, Deserialize)]
pub struct PatchOptionEntry {
    pub key: Option<String>,
    pub title: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct DuplicateGroup {
    pub signature: String,
    pub locations: Vec<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct ResourceConflict {
    pub name: String,
    pub resource_types: Vec<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct PatchesListAudit {
    pub version: String,
    pub total_patches: usize,
    pub unique_packages: usize,
    pub duplicate_patch_names: Vec<String>,
    pub duplicate_option_keys: Vec<String>,
    pub missing_name_count: usize,
}

#[derive(Debug, Clone, Serialize)]
pub struct SourceAudit {
    pub files_scanned: usize,
    pub total_bytes_scanned: usize,
    pub bytecode_patches: usize,
    pub resource_patches: usize,
    pub fingerprints_found: usize,
    pub duplicate_fingerprints: Vec<DuplicateGroup>,
    pub resource_id_calls: usize,
    pub unique_resource_ids: usize,
    pub resource_type_conflicts: Vec<ResourceConflict>,
}

#[derive(Debug, Clone, Serialize)]
pub struct FullAuditReport {
    pub patches_list: Option<PatchesListAudit>,
    pub sources: SourceAudit,
    pub ok: bool,
}

#[derive(Debug, Default)]
struct FileScanResult {
    bytes: usize,
    bytecode_patches: usize,
    resource_patches: usize,
    fingerprints: Vec<(u64, String)>,
    resource_refs: Vec<(String, String)>,
}

pub fn fnv1a64(bytes: &[u8]) -> u64 {
    let mut hash: u64 = 0xcbf29ce484222325;
    for &b in bytes {
        hash ^= b as u64;
        hash = hash.wrapping_mul(0x100000001b3);
    }
    hash
}

pub fn audit_patches_list_bytes(raw: &[u8]) -> Result<PatchesListAudit, String> {
    let parsed: PatchesListFile =
        serde_json::from_slice(raw).map_err(|e| format!("Invalid patches-list.json: {e}"))?;

    let mut seen_names: HashSet<String> = HashSet::with_capacity(parsed.patches.len());
    let mut duplicate_patch_names = Vec::new();
    let mut duplicate_option_keys = Vec::new();
    let mut packages: HashSet<String> = HashSet::new();
    let mut missing_name_count = 0usize;

    for entry in &parsed.patches {
        let patch_name = match entry.name.as_deref().map(str::trim) {
            Some(n) if !n.is_empty() => n,
            _ => {
                missing_name_count += 1;
                ""
            }
        };
        if !patch_name.is_empty() && !seen_names.insert(patch_name.to_string()) {
            duplicate_patch_names.push(patch_name.to_string());
        }
        if let Some(pkgs) = &entry.compatible_packages {
            for p in pkgs {
                if let Some(pkg) = p.package_name.as_deref() {
                    if !pkg.is_empty() {
                        packages.insert(pkg.to_string());
                    }
                }
            }
        }
        if let Some(opts) = &entry.options {
            let mut seen_keys: HashSet<&str> = HashSet::with_capacity(opts.len());
            for opt in opts {
                if let Some(k) = opt.key.as_deref() {
                    if !k.is_empty() && !seen_keys.insert(k) {
                        duplicate_option_keys.push(format!("{patch_name}::{k}"));
                    }
                }
            }
        }
    }

    duplicate_patch_names.sort();
    duplicate_option_keys.sort();

    Ok(PatchesListAudit {
        version: parsed.version.unwrap_or_default(),
        total_patches: parsed.patches.len(),
        unique_packages: packages.len(),
        duplicate_patch_names,
        duplicate_option_keys,
        missing_name_count,
    })
}

pub fn collect_source_files(root: &Path) -> Vec<PathBuf> {
    let mut out = Vec::with_capacity(1024);
    let mut stack = vec![root.to_path_buf()];
    while let Some(dir) = stack.pop() {
        let Ok(entries) = fs::read_dir(&dir) else {
            continue;
        };
        for entry in entries.flatten() {
            let path = entry.path();
            let Ok(ft) = entry.file_type() else {
                continue;
            };
            if ft.is_dir() {
                if let Some(name) = path.file_name().and_then(|n| n.to_str()) {
                    if matches!(
                        name,
                        ".git" | ".gradle" | "build" | "target" | "node_modules" | "test"
                    ) {
                        continue;
                    }
                }
                stack.push(path);
            } else if ft.is_file() {
                if let Some(ext) = path.extension().and_then(|e| e.to_str()) {
                    if ext == "kt" || ext == "java" {
                        out.push(path);
                    }
                }
            }
        }
    }
    out.sort();
    out
}

fn find_matching_delim(bytes: &[u8], open_idx: usize, open: u8, close: u8) -> Option<usize> {
    let mut depth = 0i32;
    let mut i = open_idx;
    let mut in_str = false;
    let mut in_char = false;
    while i < bytes.len() {
        let b = bytes[i];
        if in_str {
            if b == b'\\' {
                i += 2;
                continue;
            }
            if b == b'"' {
                in_str = false;
            }
            i += 1;
            continue;
        }
        if in_char {
            if b == b'\\' {
                i += 2;
                continue;
            }
            if b == b'\'' {
                in_char = false;
            }
            i += 1;
            continue;
        }
        if b == b'/' && i + 1 < bytes.len() && bytes[i + 1] == b'/' {
            while i < bytes.len() && bytes[i] != b'\n' {
                i += 1;
            }
            continue;
        }
        if b == b'/' && i + 1 < bytes.len() && bytes[i + 1] == b'*' {
            i += 2;
            while i + 1 < bytes.len() && !(bytes[i] == b'*' && bytes[i + 1] == b'/') {
                i += 1;
            }
            i = (i + 2).min(bytes.len());
            continue;
        }
        if b == b'"' {
            in_str = true;
        } else if b == b'\'' {
            in_char = true;
        } else if b == open {
            depth += 1;
        } else if b == close {
            depth -= 1;
            if depth == 0 {
                return Some(i);
            }
        }
        i += 1;
    }
    None
}

fn normalize_block(block: &[u8]) -> Vec<u8> {
    let mut out = Vec::with_capacity(block.len());
    let mut i = 0;
    let mut prev_space = true;
    while i < block.len() {
        let b = block[i];
        if b == b'/' && i + 1 < block.len() && block[i + 1] == b'/' {
            while i < block.len() && block[i] != b'\n' {
                i += 1;
            }
            continue;
        }
        if b == b'/' && i + 1 < block.len() && block[i + 1] == b'*' {
            i += 2;
            while i + 1 < block.len() && !(block[i] == b'*' && block[i + 1] == b'/') {
                i += 1;
            }
            i = (i + 2).min(block.len());
            continue;
        }
        if b.is_ascii_whitespace() {
            if !prev_space {
                out.push(b' ');
                prev_space = true;
            }
        } else {
            out.push(b);
            prev_space = false;
        }
        i += 1;
    }
    if out.last() == Some(&b' ') {
        out.pop();
    }
    out
}

fn scan_fingerprint_keyword(
    bytes: &[u8],
    keyword: &[u8],
    rel_path: &str,
    out: &mut Vec<(u64, String)>,
) {
    let finder = memmem::Finder::new(keyword);
    let mut pos = 0usize;
    while let Some(rel) = finder.find(&bytes[pos..]) {
        let idx = pos + rel;
        pos = idx + keyword.len();

        // Require identifier boundary before keyword
        if idx > 0 {
            let prev = bytes[idx - 1];
            if prev.is_ascii_alphanumeric() || prev == b'_' || prev == b'.' {
                continue;
            }
        }

        let mut cur = pos;
        while cur < bytes.len() && bytes[cur].is_ascii_whitespace() {
            cur += 1;
        }
        if cur >= bytes.len() {
            break;
        }

        // Handle both Morphe 2.x `Fingerprint(...)` and DSL `fingerprint { ... }` / `fingerprint(...) { ... }`
        let block_range = if bytes[cur] == b'(' {
            let Some(end_paren) = find_matching_delim(bytes, cur, b'(', b')') else {
                continue;
            };
            // Check if followed by `{ ... }` DSL body
            let mut after = end_paren + 1;
            while after < bytes.len() && bytes[after].is_ascii_whitespace() {
                after += 1;
            }
            if keyword == b"fingerprint" && after < bytes.len() && bytes[after] == b'{' {
                if let Some(end_brace) = find_matching_delim(bytes, after, b'{', b'}') {
                    Some((cur, end_brace))
                } else {
                    Some((cur, end_paren))
                }
            } else {
                Some((cur, end_paren))
            }
        } else if bytes[cur] == b'{' {
            find_matching_delim(bytes, cur, b'{', b'}').map(|end_b| (cur, end_b))
        } else {
            None
        };

        let Some((start, end)) = block_range else {
            continue;
        };
        let norm = normalize_block(&bytes[start..=end]);
        if norm.len() >= 16 {
            let line = bytes[..idx].iter().filter(|&&c| c == b'\n').count() + 1;
            let hash = fnv1a64(&norm);
            out.push((hash, format!("{rel_path}:{line}")));
        }
        pos = end + 1;
    }
}

fn extract_fingerprint_blocks(bytes: &[u8], rel_path: &str, out: &mut Vec<(u64, String)>) {
    scan_fingerprint_keyword(bytes, b"Fingerprint", rel_path, out);
    scan_fingerprint_keyword(bytes, b"fingerprint", rel_path, out);
}

fn extract_resource_refs(bytes: &[u8], out: &mut Vec<(String, String)>) {
    let finder = memmem::Finder::new(b"ResourceType.");
    let mut pos = 0usize;
    while let Some(rel) = finder.find(&bytes[pos..]) {
        let idx = pos + rel + b"ResourceType.".len();
        pos = idx;
        let mut type_end = idx;
        while type_end < bytes.len()
            && (bytes[type_end].is_ascii_alphanumeric() || bytes[type_end] == b'_')
        {
            type_end += 1;
        }
        if type_end == idx {
            continue;
        }
        let res_type = String::from_utf8_lossy(&bytes[idx..type_end]).into_owned();

        // Look for `, "literal"` within the next 64 bytes
        let limit = (type_end + 64).min(bytes.len());
        let mut cur = type_end;
        while cur < limit && bytes[cur] != b',' && bytes[cur] != b'\n' && bytes[cur] != b')' {
            cur += 1;
        }
        if cur >= limit || bytes[cur] != b',' {
            continue;
        }
        cur += 1;
        while cur < limit && bytes[cur].is_ascii_whitespace() {
            cur += 1;
        }
        if cur < limit && bytes[cur] == b'"' {
            let start_lit = cur + 1;
            let mut end_lit = start_lit;
            while end_lit < bytes.len() && bytes[end_lit] != b'"' && bytes[end_lit] != b'\n' {
                end_lit += 1;
            }
            if end_lit > start_lit && end_lit < bytes.len() && bytes[end_lit] == b'"' {
                let res_name = String::from_utf8_lossy(&bytes[start_lit..end_lit]).into_owned();
                if !res_name.is_empty() && !res_name.contains('$') {
                    out.push((res_type, res_name));
                }
            }
        }
    }
}

fn scan_file(path: &Path, root: &Path) -> FileScanResult {
    let Ok(bytes) = fs::read(path) else {
        return FileScanResult::default();
    };
    let rel = path
        .strip_prefix(root)
        .unwrap_or(path)
        .to_string_lossy()
        .replace('\\', "/");

    let bytecode_patches = memmem::find_iter(&bytes, b"bytecodePatch(").count();
    let resource_patches = memmem::find_iter(&bytes, b"resourcePatch(").count();

    let mut fingerprints = Vec::new();
    extract_fingerprint_blocks(&bytes, &rel, &mut fingerprints);

    let mut resource_refs = Vec::new();
    extract_resource_refs(&bytes, &mut resource_refs);

    FileScanResult {
        bytes: bytes.len(),
        bytecode_patches,
        resource_patches,
        fingerprints,
        resource_refs,
    }
}

pub fn audit_sources(root: &Path) -> SourceAudit {
    let mut files = Vec::new();
    for sub in ["patches", "extensions"] {
        let p = root.join(sub);
        if p.is_dir() {
            files.extend(collect_source_files(&p));
        }
    }
    if files.is_empty() {
        files = collect_source_files(root);
    }

    let per_file: Vec<FileScanResult> = files
        .par_iter()
        .map(|p| scan_file(p, root))
        .collect();

    let mut total_bytes_scanned = 0usize;
    let mut bytecode_patches = 0usize;
    let mut resource_patches = 0usize;
    let mut fp_map: HashMap<u64, Vec<String>> = HashMap::new();
    let mut res_types_by_name: BTreeMap<String, HashSet<String>> = BTreeMap::new();
    let mut resource_id_calls = 0usize;
    let mut fingerprints_found = 0usize;

    for r in per_file {
        total_bytes_scanned += r.bytes;
        bytecode_patches += r.bytecode_patches;
        resource_patches += r.resource_patches;
        fingerprints_found += r.fingerprints.len();
        for (h, loc) in r.fingerprints {
            fp_map.entry(h).or_default().push(loc);
        }
        resource_id_calls += r.resource_refs.len();
        for (rtype, rname) in r.resource_refs {
            res_types_by_name.entry(rname).or_default().insert(rtype);
        }
    }

    let mut duplicate_fingerprints: Vec<DuplicateGroup> = fp_map
        .into_iter()
        .filter(|(_, locs)| locs.len() > 1)
        .map(|(h, mut locs)| {
            locs.sort();
            DuplicateGroup {
                signature: format!("{h:016x}"),
                locations: locs,
            }
        })
        .collect();
    duplicate_fingerprints.sort_by(|a, b| a.signature.cmp(&b.signature));

    let unique_resource_ids = res_types_by_name.len();
    let resource_type_conflicts: Vec<ResourceConflict> = res_types_by_name
        .into_iter()
        .filter(|(_, types)| types.len() > 1)
        .map(|(name, types)| {
            let mut sorted: Vec<String> = types.into_iter().collect();
            sorted.sort();
            ResourceConflict {
                name,
                resource_types: sorted,
            }
        })
        .collect();

    SourceAudit {
        files_scanned: files.len(),
        total_bytes_scanned,
        bytecode_patches,
        resource_patches,
        fingerprints_found,
        duplicate_fingerprints,
        resource_id_calls,
        unique_resource_ids,
        resource_type_conflicts,
    }
}

pub fn run_full_audit(repo_root: &Path) -> Result<FullAuditReport, String> {
    if !repo_root.exists() {
        return Err(format!("Repository path does not exist: {}", repo_root.display()));
    }
    if !repo_root.is_dir() {
        return Err(format!("Repository path is not a directory: {}", repo_root.display()));
    }

    let pl_path = repo_root.join("patches-list.json");
    let patches_list = if pl_path.is_file() {
        let raw = fs::read(&pl_path).map_err(|e| format!("Failed reading patches-list.json: {e}"))?;
        Some(audit_patches_list_bytes(&raw)?)
    } else {
        None
    };

    let sources = audit_sources(repo_root);
    let ok = patches_list.as_ref().is_none_or(|p| {
        p.duplicate_patch_names.is_empty()
            && p.duplicate_option_keys.is_empty()
            && p.missing_name_count == 0
    }) && sources.duplicate_fingerprints.is_empty()
        && sources.resource_type_conflicts.is_empty();

    Ok(FullAuditReport {
        patches_list,
        sources,
        ok,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{SystemTime, UNIX_EPOCH};

    #[test]
    fn detects_duplicate_patches_and_options() {
        let sample = r#"{
            "version": "1.0.0",
            "patches": [
                {
                    "name": "Alpha Patch",
                    "compatiblePackages": [{"packageName": "com.example.app"}],
                    "options": [{"key": "optA"}, {"key": "optA"}]
                },
                {
                    "name": "Alpha Patch",
                    "compatiblePackages": [{"packageName": "com.example.app"}]
                },
                {
                    "name": "   "
                }
            ]
        }"#;
        let report = audit_patches_list_bytes(sample.as_bytes()).expect("valid json");
        assert_eq!(report.total_patches, 3);
        assert_eq!(report.unique_packages, 1);
        assert_eq!(report.duplicate_patch_names, vec!["Alpha Patch"]);
        assert_eq!(report.duplicate_option_keys, vec!["Alpha Patch::optA"]);
        assert_eq!(report.missing_name_count, 1);
    }

    #[test]
    fn rejects_invalid_patches_list_json() {
        assert!(audit_patches_list_bytes(b"{not-json").is_err());
    }

    #[test]
    fn detects_duplicate_fingerprints_and_resource_conflicts() {
        let stamp = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let dir = std::env::temp_dir().join(format!("morphe-audit-test-{stamp}"));
        let patches_dir = dir.join("patches");
        fs::create_dir_all(&patches_dir).unwrap();

        let kt1 = r#"
            internal val alphaFingerprint = fingerprint {
                returns("V")
                strings("unique_marker_alpha", "shared_token")
            }
            val p1 = bytecodePatch(name = "P1") {
                val id1 = resourceId(ResourceType.STRING, "shared_res_name")
            }
        "#;
        let kt2 = r#"
            internal val betaFingerprint = fingerprint {
                // Comment should be ignored in structural hash
                returns("V")
                strings("unique_marker_alpha", "shared_token")
            }
            internal object MorphFpA : Fingerprint(
                definingClass = "Lcom/example/Foo;",
                returnType = "V",
                filters = listOf(string("hello_world")),
            )
            internal object MorphFpB : Fingerprint(
                // Duplicate constructor fingerprint
                definingClass = "Lcom/example/Foo;",
                returnType = "V",
                filters = listOf(string("hello_world")),
            )
            val p2 = resourcePatch(name = "P2") {
                val id2 = resourceId(ResourceType.DRAWABLE, "shared_res_name")
            }
        "#;
        fs::write(patches_dir.join("Alpha.kt"), kt1).unwrap();
        fs::write(patches_dir.join("Beta.kt"), kt2).unwrap();

        let audit = audit_sources(&dir);
        assert_eq!(audit.files_scanned, 2);
        assert_eq!(audit.bytecode_patches, 1);
        assert_eq!(audit.resource_patches, 1);
        assert_eq!(audit.fingerprints_found, 4);
        assert_eq!(audit.duplicate_fingerprints.len(), 2);
        assert_eq!(audit.duplicate_fingerprints[0].locations.len(), 2);
        assert_eq!(audit.resource_id_calls, 2);
        assert_eq!(audit.resource_type_conflicts.len(), 1);
        assert_eq!(audit.resource_type_conflicts[0].name, "shared_res_name");
        assert_eq!(
            audit.resource_type_conflicts[0].resource_types,
            vec!["DRAWABLE", "STRING"]
        );

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn rejects_missing_repo_path() {
        let missing = Path::new("/tmp/nonexistent-morphe-repo-unit-test");
        assert!(run_full_audit(missing).is_err());
    }

    #[test]
    fn run_full_audit_flags_duplicate_fingerprints() {
        let stamp = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let dir = std::env::temp_dir().join(format!("morphe-audit-full-test-{stamp}"));
        let patches_dir = dir.join("patches");
        fs::create_dir_all(&patches_dir).unwrap();

        let dup_kt = r#"
            internal object FpA : Fingerprint(
                definingClass = "Lcom/example/Foo;",
                returnType = "V",
                filters = listOf(string("hello_world")),
            )
            internal object FpB : Fingerprint(
                definingClass = "Lcom/example/Foo;",
                returnType = "V",
                filters = listOf(string("hello_world")),
            )
        "#;
        fs::write(patches_dir.join("Dup.kt"), dup_kt).unwrap();

        let report = run_full_audit(&dir).expect("existing dir should audit");
        assert_eq!(report.sources.duplicate_fingerprints.len(), 1);
        assert!(!report.ok);

        let _ = fs::remove_dir_all(&dir);
    }
}
