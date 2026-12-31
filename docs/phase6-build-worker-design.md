# Phase 6 — Isolated build worker: research & design

Status: the debug-only contract and hosted workflow increment are implemented.
Full worker isolation, deployment hardening and secret handling remain open.

## 1. Goal

Build authorized user projects (with the reviewed Turkish patch applied) into
verified APKs inside an isolated, ephemeral worker, and return artifact + QA
report + provenance. The original APK and source remain untouched.

Non-goals (roadmap product rules): no DRM/anti-cheat/anti-tamper/licensing or
signature bypass; no execution of unreviewed code on the owner host.

## 2. Research findings (web-verified)

- Gradle's own security guide: an unverified wrapper is equivalent to running
  an untrusted script; `build.gradle`/`settings.gradle` execute arbitrary code
  in the configuration phase — even `gradle help` can be malicious. Guard init
  scripts, `buildSrc`, `apply from:` remote, included builds; protect caches
  and daemons. Recommendation: run unreviewed projects only in a container/VM.
  Sources: docs.gradle.org (`best_practices_security`, `securing_build_tool`),
  blog.gradle.org/project-integrity.
- Isolation: rootless Docker + gVisor (`runsc`) gives syscall-level sandboxing
  for untrusted workloads; plain containers are not a sufficient boundary for
  hostile build scripts.
- Signing: keystores are high-sensitivity secrets — store in a secrets manager,
  inject only at build time, remove immediately after use, never commit or log.
  Sources: Appcircle/Bitrise CI signing guides.

## 3. Deployment options

### A. Owner-local worker CLI (recommended first increment)

A small worker process the owner runs on their own machine/VM. The Android app
produces patch + metadata packages; the worker builds locally and returns an
audit bundle. No public endpoint is needed; secrets never leave the owner's
infrastructure.

### B. GitHub Actions-based worker

Ephemeral GitHub runners with pinned JDK/SDK/Gradle execute an allowlisted
workflow. Debug builds need no secrets; release signing uses encrypted
repository secrets injected at runtime. Fits the existing CI, but untrusted
code execution still requires an isolated environment and careful permission
model (no `pull_request_target` with secrets on untrusted code).

### C. Remote service

Own hosted worker with API. Highest operational cost; also impossible to host
from the development sandbox (no public exposure). Later option only.

## 4. Security model (maps to roadmap items)

- Ephemeral, unprivileged worker; destroyed after retention period.
- No host filesystem mounts, Docker socket or production credentials.
- Network restricted to approved dependency repositories (Maven Central,
  Google Maven, Gradle plugins portal) via egress allowlist/proxy.
- CPU/RAM/disk/process/wall-time limits; no arbitrary shell command API —
  only allowlisted Gradle tasks (`lint`, `test*`, `assembleDebug`,
  `assembleRelease`).
- No host Gradle init scripts; fresh wrapper generated from trusted Gradle or
  wrapper verification before first run; `buildSrc`/remote-apply/included-builds
  reported as warnings.
- Signing: debug signing automatic; release signing only with owner-injected
  keystore via protected secret injection, scrubbed from logs.
- Verify package ID, version, SDK levels, signature and SHA-256; return
  APK + patch + QA report + logs + warnings.

## 5. Proposed implementation increments

1. Worker contract & package format (job ID, states per architecture.md §10,
   patch bundle schema) — docs + JVM tests.
2. Option A local worker skeleton: toolchain inspection, allowlisted task
   runner, resource limits, audit bundle output — JVM tests where possible.
3. Build sequence: validators → lint/tests → assembleDebug → verify → SHA-256.
4. Signing increment: debug signing, then owner-controlled release signing
   with secret injection and log scrubbing.
5. Build-history screen (Phase 1 dependency) wired to worker job history.
6. Option B/C only if the owner chooses them later.

## 6. Owner decisions (2026-12-31)

- Deployment: **option B — GitHub Actions** reusable workflow.
- First increment scope: **debug builds only**. Release signing stays a later
  increment because GitHub encrypted secrets can only be created by the owner
  and cannot be verified here; secret-free builds are also the safest start.

## 7. First increment (implemented)

- `PatchBundle` contract (`PatchBundle.kt`): fail-closed validation of the
  app-exported patch hand-off — allowlisted file names, duplicate/traversal
  rejection, size budgets, and patch-metadata locale cross-check. JVM tests
  cover the round-trip and every rejection path.
- `.github/workflows/build-worker.yml`: reusable `workflow_call` workflow with
  ephemeral ubuntu runners, pinned Temurin JDK 17 and Gradle 8.9, hardcoded
  allowlisted tasks (`lintDebug testDebugUnitTest assembleDebug`), no secrets,
  read-only token, SHA-pinned actions, checkout credentials disabled, the
  project Gradle wrapper never executed, SHA-256 provenance and 7-day artifact
  retention. Hosted runners are not a hard isolation boundary; Android SDK
  pinning, network egress controls, stronger resource limits and signing remain
  open Phase 6 work.

## 8. Usage in a project repository

1. Export the patch from the Revanss app (values-tr, locale_config, metadata,
   backup) and place the files under `revanss/` in the project repository.
2. Apply the values-tr/locale_config files into the app module resources
   (project-specific owner step; the workflow only warns about `revanss/`).
3. Call the reusable workflow from the project repository:
   `uses: revan44555/Revanss/.github/workflows/build-worker.yml@main`.
4. Download the debug APK and `revanss-apk.sha256` from the run artifacts.

Release signing remains open: it requires owner-created GitHub encrypted
secrets, runtime-only keystore injection and log scrubbing.
