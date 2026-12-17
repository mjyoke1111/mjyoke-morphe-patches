import { spawnSync } from "node:child_process";
import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";

const REPO_ROOT = resolve(".");
const BIN = resolve(process.env.RUST_AUDIT_BIN ?? "rust/morphe-audit-fast/target/release/morphe-audit-fast");
const OUT_DIR = resolve(process.env.OUT_DIR ?? "e2e-cloud/out/rust-cli");
mkdirSync(OUT_DIR, { recursive: true });

function runBin(args) {
  const proc = spawnSync(BIN, args, {
    cwd: REPO_ROOT,
    encoding: "utf8",
    timeout: 60_000,
  });
  return {
    args,
    status: proc.status,
    stdout: proc.stdout || "",
    stderr: proc.stderr || "",
    error: proc.error ? String(proc.error) : null,
  };
}

const checks = [];
const findings = [];
const transcripts = [];

if (!existsSync(BIN)) {
  checks.push({ name: "rust_audit_binary_present", ok: false, detail: `Missing binary at ${BIN}` });
  findings.push({
    severity: "high",
    category: "cli-build",
    title: "morphe-audit-fast release binary missing",
    details: BIN,
  });
} else {
  // 1. No arguments -> usage exit 2
  const r1 = runBin([]);
  transcripts.push(r1);
  const ok1 = r1.status === 2 && r1.stderr.includes("Usage:");
  checks.push({ name: "no_args_usage", ok: ok1, detail: `exit=${r1.status}` });

  // 2. Unknown mode -> exit 2
  const r2 = runBin(["bogus"]);
  transcripts.push(r2);
  const ok2 = r2.status === 2 && r2.stderr.includes("Unknown mode");
  checks.push({ name: "unknown_mode_recovery", ok: ok2, detail: `exit=${r2.status}` });

  // 3. Unknown argument -> exit 2
  const r3 = runBin(["audit", "--bogus"]);
  transcripts.push(r3);
  const ok3 = r3.status === 2 && r3.stderr.includes("Unknown argument");
  checks.push({ name: "unknown_arg_recovery", ok: ok3, detail: `exit=${r3.status}` });

  // 4. Missing repo path -> non-zero with error message
  const r4 = runBin(["audit", "--repo", "/tmp/nonexistent-morphe-repo-qa"]);
  transcripts.push(r4);
  const ok4 = r4.status !== 0 && (r4.stderr + r4.stdout).trim().length > 0;
  checks.push({ name: "missing_repo_recovery", ok: ok4, detail: `exit=${r4.status}` });

  // 5. Human summary audit on repo
  const r5 = runBin(["audit", "--repo", "."]);
  transcripts.push(r5);
  const ok5 = r5.status === 0 && r5.stdout.includes("morphe-audit-fast: ok=true") && r5.stdout.includes("patches=101");
  checks.push({ name: "audit_human_summary", ok: ok5, detail: r5.stdout.trim().replace(/\n/g, " | ").slice(0, 140) });

  // 6. JSON contract audit on repo
  const r6 = runBin(["audit", "--repo", ".", "--json"]);
  transcripts.push({ ...r6, stdout: r6.stdout.slice(0, 1200) });
  let auditJson = null;
  try {
    auditJson = JSON.parse(r6.stdout);
  } catch {
    auditJson = null;
  }
  const ok6 =
    r6.status === 0 &&
    Boolean(auditJson) &&
    auditJson.ok === true &&
    auditJson.patches_list?.total_patches === 101 &&
    (auditJson.sources?.duplicate_fingerprints?.length ?? -1) === 0 &&
    (auditJson.patches_list?.duplicate_patch_names?.length ?? -1) === 0 &&
    auditJson.patches_list?.missing_name_count === 0;
  checks.push({
    name: "audit_json_contract",
    ok: ok6,
    detail: auditJson
      ? `ok=${auditJson.ok} patches=${auditJson.patches_list?.total_patches} dupFp=${auditJson.sources?.duplicate_fingerprints?.length} dupNames=${auditJson.patches_list?.duplicate_patch_names?.length}`
      : `invalid JSON (exit=${r6.status})`,
  });

  // 7. Benchmark JSON smoke run
  const r7 = runBin(["bench", "--repo", ".", "--iters", "3"]);
  transcripts.push(r7);
  let benchJson = null;
  try {
    benchJson = JSON.parse(r7.stdout);
  } catch {
    benchJson = null;
  }
  const ok7 =
    r7.status === 0 &&
    Boolean(benchJson) &&
    benchJson.iters === 3 &&
    benchJson.total_patches === 101 &&
    Number(benchJson.avg_ms) > 0;
  checks.push({
    name: "bench_json_smoke",
    ok: ok7,
    detail: benchJson ? `iters=${benchJson.iters} total_patches=${benchJson.total_patches} avg_ms=${Number(benchJson.avg_ms).toFixed(2)}` : `invalid JSON (exit=${r7.status})`,
  });

  for (const c of checks) {
    if (!c.ok) {
      findings.push({
        severity: "high",
        category: "rust-cli",
        title: `Rust morphe-audit-fast CLI check failed: ${c.name}`,
        details: c.detail,
      });
    }
  }
}

const passedChecks = checks.filter((c) => c.ok).length;
const failedChecks = checks.length - passedChecks;

const report = {
  generatedAt: new Date().toISOString(),
  binaryPath: BIN,
  totalChecks: checks.length,
  passedChecks,
  failedChecks,
  checks,
  findings,
};

writeFileSync(join(OUT_DIR, "rust-cli-report.json"), JSON.stringify(report, null, 2));
writeFileSync(join(OUT_DIR, "rust-cli-transcripts.json"), JSON.stringify(transcripts, null, 2));

const md = [
  "### Rust `morphe-audit-fast` CLI Journey",
  "",
  `Checks passed: ${passedChecks}/${checks.length}`,
  "",
  "| Check | Result | Detail |",
  "|---|---|---|",
  ...checks.map((c) => `| \`${c.name}\` | ${c.ok ? "PASS" : "FAIL"} | ${c.detail.replace(/\|/g, "/").slice(0, 140)} |`),
].join("\n");

writeFileSync(join(OUT_DIR, "rust-cli-report.md"), md);
console.log(md);

if (failedChecks > 0) process.exitCode = 1;
