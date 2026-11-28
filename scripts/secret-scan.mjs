#!/usr/bin/env node
/**
 * Zero-dependency secret scanner for tracked files (F-007 remediation).
 *
 * Usage:
 *   node scripts/secret-scan.mjs            # scan all git-tracked files
 *   node scripts/secret-scan.mjs --staged   # scan only staged files (pre-commit)
 *
 * Exit code 1 if anything is found. Matched values are NEVER printed: findings
 * report file, line and rule only, so the scan output is safe to share in CI
 * logs and reports.
 *
 * Two layers:
 *  1. Pattern rules for credential shapes this project uses (Razorpay, Google
 *     service accounts, private keys, Firebase/Google API keys, Cloudflare).
 *  2. A SHA-256 fingerprint denylist of credentials known to have leaked. Only
 *     the hash is stored, so the scanner itself never re-commits the secret.
 *
 * This is deliberately small and dependency-free. For deeper coverage
 * (entropy analysis, hundreds of providers) run gitleaks or enable GitHub
 * secret scanning + push protection on the repository.
 */

import { execFileSync } from "node:child_process";
import { readFileSync, statSync } from "node:fs";
import { createHash } from "node:crypto";

// SHA-256 of credential values known to have been exposed. Add new entries
// with: node -e "console.log(require('crypto').createHash('sha256').update(process.argv[1]).digest('hex'))" <value>
// (run in a shell with history disabled).
const LEAKED_FINGERPRINTS = new Set([
  // F-007: Razorpay test key secret committed in 7adbb46 (rotate in dashboard).
  "77baa71a3eeb0dbd0f46ce504f202a357f91da8de041c4194cac316e8de84199"
]);

const RULES = [
  { id: "razorpay-live-key-id", re: /\brzp_live_[A-Za-z0-9]{10,}\b/ },
  {
    id: "razorpay-secret-assignment",
    // RAZORPAY_KEY_SECRET=xxxx / key_secret: "xxxx" / RAZORPAY_WEBHOOK_SECRET || "xxxx"
    re: /(?:RAZORPAY_(?:KEY|WEBHOOK)_SECRET|key_secret|keySecret|webhook_secret|webhookSecret)["'`]?\s*(?:[:=]|\|\||\?\?)\s*["'`]?(?=[A-Za-z0-9]{20,}\b)(?=[A-Za-z0-9]*[0-9])(?=[A-Za-z0-9]*[A-Z])(?=[A-Za-z0-9]*[a-z])[A-Za-z0-9]{20,}/
  },
  { id: "private-key-block", re: /-----BEGIN (?:RSA |EC |DSA |OPENSSH |ENCRYPTED )?PRIVATE KEY-----/ },
  { id: "gcp-service-account-json", re: /"type"\s*:\s*"service_account"[\s\S]{0,400}"private_key"\s*:\s*"-----BEGIN/ },
  { id: "google-api-key", re: /\bAIza[0-9A-Za-z_-]{35}\b/ },
  { id: "cloudflare-api-token-assignment", re: /CLOUDFLARE_API_TOKEN\s*[:=]\s*["']?[A-Za-z0-9_-]{40}\b/ }
];

// Paths that intentionally contain synthetic/mock credentials or are binary
// build outputs. Keep this list short and specific.
const ALLOWLIST = [
  /^worker\/test_runner\.mjs$/,            // generates mock keys at runtime / mock values
  /^worker\/coupon_system\.test\.mjs$/,
  /^app\/src\/test\//,                     // unit tests use obvious mock values
  /(^|\/)node_modules\//,
  /\.(apk|aab|dm|bin|lock|jar|png|jpe?g|webp|gif|ttf|otf|blend1?|pdf|zip)$/i
];

// Firebase Android/Web API keys are designed to be public (restricted via
// App Check / key restrictions), so google-api-key is reported only outside
// these client config locations.
const RULE_PATH_EXEMPTIONS = {
  "google-api-key": [/google-services\.json$/, /^public\//, /^app\/src\/main\/res\//]
};

const MAX_BYTES = 5 * 1024 * 1024;
const TOKEN_RE = /[A-Za-z0-9]{16,128}/g;

function listFiles(staged) {
  const args = staged
    ? ["diff", "--cached", "--name-only", "--diff-filter=ACMR", "-z"]
    : ["ls-files", "-z"];
  return execFileSync("git", args, { encoding: "utf8", maxBuffer: 256 * 1024 * 1024 })
    .split("\0")
    .filter(Boolean);
}

function readContent(file, staged) {
  if (staged) {
    return execFileSync("git", ["show", `:${file}`], { maxBuffer: 64 * 1024 * 1024 });
  }
  const st = statSync(file, { throwIfNoEntry: false });
  if (!st || !st.isFile() || st.size > MAX_BYTES) return null;
  return readFileSync(file);
}

function sha256(s) {
  return createHash("sha256").update(s).digest("hex");
}

function main() {
  const staged = process.argv.includes("--staged");
  const files = listFiles(staged);
  const findings = [];
  let scanned = 0;

  for (const file of files) {
    if (ALLOWLIST.some((re) => re.test(file))) continue;
    let buf;
    try {
      buf = readContent(file, staged);
    } catch {
      continue;
    }
    if (!buf || buf.length > MAX_BYTES || buf.includes(0)) continue; // skip binary
    scanned++;
    const lines = buf.toString("utf8").split(/\r?\n/);
    const text = lines.join("\n");

    lines.forEach((line, i) => {
      for (const rule of RULES) {
        if (rule.id === "gcp-service-account-json") continue; // multi-line, below
        const exempt = (RULE_PATH_EXEMPTIONS[rule.id] || []).some((re) => re.test(file));
        if (!exempt && rule.re.test(line)) findings.push({ file, line: i + 1, rule: rule.id });
      }
      for (const tok of line.match(TOKEN_RE) || []) {
        if (LEAKED_FINGERPRINTS.has(sha256(tok))) {
          findings.push({ file, line: i + 1, rule: "known-leaked-credential" });
        }
      }
    });

    const sa = RULES.find((r) => r.id === "gcp-service-account-json");
    if (sa.re.test(text)) findings.push({ file, line: 0, rule: sa.id });
  }

  if (findings.length) {
    console.error(`secret-scan: ${findings.length} finding(s) in ${scanned} file(s) (values redacted):`);
    for (const f of findings) console.error(`  ${f.file}:${f.line}  [${f.rule}]`);
    process.exit(1);
  }
  console.log(`secret-scan: OK (${scanned} ${staged ? "staged" : "tracked"} text file(s) scanned, 0 findings)`);
}

main();
