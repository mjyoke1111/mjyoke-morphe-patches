use morphe_audit_fast::run_full_audit;
use std::env;
use std::path::PathBuf;
use std::process;
use std::time::Instant;

fn main() {
    let args: Vec<String> = env::args().collect();
    if args.len() < 2 {
        eprintln!("Usage: morphe-audit-fast <audit|bench> --repo <path> [--json] [--iters <N>]");
        process::exit(2);
    }

    let mode = args[1].as_str();
    let mut repo = PathBuf::from(".");
    let mut as_json = false;
    let mut iters: usize = 20;

    let mut i = 2;
    while i < args.len() {
        match args[i].as_str() {
            "--repo" if i + 1 < args.len() => {
                repo = PathBuf::from(&args[i + 1]);
                i += 2;
            }
            "--json" => {
                as_json = true;
                i += 1;
            }
            "--iters" if i + 1 < args.len() => {
                iters = args[i + 1].parse().unwrap_or(20);
                i += 2;
            }
            other => {
                eprintln!("Unknown argument: {other}");
                process::exit(2);
            }
        }
    }

    match mode {
        "audit" => match run_full_audit(&repo) {
            Ok(report) => {
                if as_json {
                    println!("{}", serde_json::to_string_pretty(&report).unwrap());
                } else {
                    println!(
                        "morphe-audit-fast: ok={} files={} bytes={} bytecodePatches={} resourcePatches={} fingerprints={} dupFingerprints={} resourceRefs={} uniqueResources={}",
                        report.ok,
                        report.sources.files_scanned,
                        report.sources.total_bytes_scanned,
                        report.sources.bytecode_patches,
                        report.sources.resource_patches,
                        report.sources.fingerprints_found,
                        report.sources.duplicate_fingerprints.len(),
                        report.sources.resource_id_calls,
                        report.sources.unique_resource_ids,
                    );
                    if let Some(pl) = &report.patches_list {
                        println!(
                            "patches-list.json: version={} patches={} packages={} dupNames={} dupOpts={} missingNames={}",
                            pl.version,
                            pl.total_patches,
                            pl.unique_packages,
                            pl.duplicate_patch_names.len(),
                            pl.duplicate_option_keys.len(),
                            pl.missing_name_count,
                        );
                    }
                }
                if !report.ok {
                    process::exit(1);
                }
            }
            Err(err) => {
                eprintln!("Audit error: {err}");
                process::exit(1);
            }
        },
        "bench" => {
            // Warmup
            let report = run_full_audit(&repo).unwrap_or_else(|e| {
                eprintln!("Audit error: {e}");
                process::exit(1);
            });
            let start = Instant::now();
            for _ in 0..iters {
                let r = run_full_audit(&repo).unwrap();
                std::hint::black_box(r.sources.fingerprints_found);
            }
            let elapsed_ms = start.elapsed().as_secs_f64() * 1000.0;
            println!(
                "{}",
                serde_json::json!({
                    "iters": iters,
                    "total_ms": elapsed_ms,
                    "avg_ms": elapsed_ms / (iters as f64),
                    "files_scanned": report.sources.files_scanned,
                    "total_bytes_scanned": report.sources.total_bytes_scanned,
                    "fingerprints_found": report.sources.fingerprints_found,
                    "duplicate_fingerprints": report.sources.duplicate_fingerprints.len(),
                    "resource_id_calls": report.sources.resource_id_calls,
                    "total_patches": report.patches_list.as_ref().map(|p| p.total_patches).unwrap_or(0),
                })
            );
        }
        _ => {
            eprintln!("Unknown mode: {mode}");
            process::exit(2);
        }
    }
}
