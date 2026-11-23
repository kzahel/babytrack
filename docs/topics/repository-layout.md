# Repository layout and scaffolding

Status: bounded M0 foundation complete; the Android developer app and M2
web preview are implemented. [003](../tactical/003-m0-foundation.md) owns the
foundation gate, [005](../tactical/005-m1-android.md) and
[006](../tactical/006-m2-web.md) own product delivery, and
[008](../tactical/008-maintenance-refactors.md) records maintenance validation.
Owns directory placement, dependency direction, and when scaffolding is
introduced. The [MVP plan](../mvp-plan.md) owns stack and milestone scope.

## Current documentation

| Path | Role | Read when |
|---|---|---|
| `README.md`, `AGENTS.md` | Brief entry point and mandatory constraints | Starting work |
| `docs/mvp-plan.md` | Scope, stack, milestones, and review gates | Planning or cross-cutting changes |
| `docs/topics/` | Decisions, alternatives, limitations, open questions | The topic index routes the task here |
| `docs/tactical/` | Ordered delivery slices and completion tracking | Executing that workstream |
| `docs/scenarios/` | Symbolic acceptance cases, indexed by concern | Specifying or testing relevant behavior |
| `docs/product-proposal.md` | Preserved business/product background | Strategy and rationale, not implementation rules |

The former root `spec/` held only symbolic cases. Those now live in
`docs/scenarios/`, reflecting their current purpose. IDs and expectations
survive the move. Do not create empty directories to make a future tree
appear implemented.

## Implementation layout

Android's app-specific `uniffi.toml` configures SDK-compatible generated
cleanup independently of the Kotlin JVM smoke bindings. Its build script and
configuration are Gradle task inputs; API 26 unit coverage and `lintDebug`
guard minimum-API compatibility.

Android packages only `arm64-v8a` and `x86_64`, matching
`scripts/build_android_core.sh`. Additional native dependency architectures
are filtered out because they lack the app's Rust core. Add an architecture
to both the core build and Android packaging before advertising support.

| Path | Responsibility | Introduced |
|---|---|---|
| `Cargo.toml`, `Cargo.lock`, `rust-toolchain.toml` | Workspace, reproducible dependency/toolchain choices | Scaffolding |
| `wire/` | Canonical CBOR and domain-separated wire primitives shared without client storage or event logic | M0 relay |
| `core/` | Model, operations, projection, storage, crypto, sync, import/export | Scaffold target; behavior in M0 |
| `core-ffi/` | UniFFI boundary over the core for Swift/Kotlin | Scaffold target; binding proof in M0 |
| `core-wasm/` | wasm-bindgen boundary over the core for browsers | Scaffold target; binding proof in M0 |
| `server/` | Encrypted relay, authorization metadata, push interfaces | Scaffold target; behavior in M0 |
| `cli/` | Developer client invoking the shared core | Scaffold target; flows in M0 |
| `docs/protocol/` | Versioned wire/API/file contracts | M-1, when concrete contracts are written |
| `tests/vectors/` | Exact shared inputs/outputs consumed by language suites | Concrete format decisions; executed in M0 |
| `tests/` | Shared integration/fault harnesses | M0, as consumers are built |
| `apps/android/` | Phone/Wear modules and vendor implementations | M1 phone, M4 watch |
| `apps/web/` | Svelte product UI | M2; M0 browser proof belongs to test infrastructure |
| `apps/ios/` | iOS/watchOS apps and extensions | M3 phone, M4 watch |

The six Rust targets implement the bounded M0 foundation. `wire/` contains
canonical CBOR, public authority verification, and domain-separated
cryptographic primitives without client storage or plaintext event semantics.
`core/` owns operations, projection, local SQLite journals, shared history,
durable outboxes, membership, crypto, enrollment, sync, and portable files.
Portable event constructors, measurement/correction rules, record read models,
and local-day totals are shared by native and browser adapters. The native
`local_api` supplies random IDs, placeholder clocks, error mapping, and the
repository facade; its existing type paths remain compatibility reexports.
Only native repository/storage coordination requires SQLite.
`core/src/sqlite_store/` separates schema/migrations, Family creation, recovery
and removal copies, the local journal, durable outbox, verified shared history,
enrollment, and prepared authority actions. Public types and connection
ownership stay in the facade. Every method retains its whole transaction;
modules do not add transaction or connection boundaries.

`core-ffi/src/` separates boundary records, local APIs, invitation reads,
shared authority/enrollment/actions/sync, and feature-gated fixtures. Its
Kotlin and Swift bindings are generated build outputs, not committed sources.
UniFFI's pinned MPL-2.0 build/runtime exceptions remain in `deny.toml`.
`core-wasm/src/` separates local projection, initial Family/enrollment,
invitation, public authority, removal probes, restore, and feature-gated
fixtures. Its root reexports the same generated JavaScript API. The IndexedDB
local/public/invitation adapters remain app-owned. Browser journal and outbox transactions call Rust validation and
projection and cover concurrent tabs, reload, rollback, and removal copying.

`server/src/store/` separates schema initialization, opaque object staging,
authority/batch transactions, authenticated reads, integrity/history helpers,
and storage regressions. The relay uses `wire/`, never the client core.
The CLI and integration harnesses exercise encrypted native/browser exchange,
later enrollment, role changes, key rotation, and removal recovery.

`apps/android/` is the source-linked phone developer app for local tracking,
encrypted sharing, correction, timers, and readable/protected file recovery.
`apps/web/` is the Svelte product preview for local tracking, native-managed
joining, shared offline edits, verified removal/private copies, and readable
file restore. Web-origin sharing, physical-phone gates, iOS, and watches
remain with their milestone owners. Tests and vector inventories describe
specific executed coverage; a build alone is not protocol evidence.

The workspace uses package names such as `babytrack-core` rather than a Rust
crate named `core`, and pins Rust 1.92.0. Path names above remain short.

### Dependency update policy

Dependabot checks Cargo, Android Gradle, GitHub Actions, and both npm
manifests (`apps/web` and `tests/browser`) weekly. Routine minor and patch
updates are grouped by ecosystem; Actions major updates stay separate for
review. Kotlin and its Compose compiler plugin share a group so a version
update does not leave their compiler versions mismatched. npm security
updates use their own group and retain the default security-update timing.
Dependency PRs must pass the existing required checks. Changes to password
derivation must also preserve the published protected-backup byte vector.

Native client and relay storage pin `rusqlite` 0.41.1 with bundled SQLite
3.54.1 (`libsqlite3-sys` 0.39.1), fixing RUSTSEC-2026-0459 without an
advisory exception. Keep all three consumers on the same version and
validate existing SQLite storage and relay regressions when upgrading.
Explicit features retain statement caching and the existing checked `u64`
SQL conversions (`fallible_uint`), without adding rusqlite's default wasm
SQLite backend. The browser continues to use IndexedDB. The cache's
`foldhash` 0.2.0 dependency has a crate-scoped Zlib license exception in
`deny.toml`; its permissive terms allow MIT distribution.

### CI triggers and Rust tool installation

The scaffold runs for pull requests, pushes to `main`, all tag pushes,
scheduled checks, and manual dispatches. Feature-branch pushes rely on their
pull request run, avoiding duplicate full suites for Dependabot branches.
The aggregate required check retains every platform and relay dependency.

Jobs that install Playwright Chromium (browser smoke, Android gallery, and
hosted web) pin Ubuntu 24.04. Playwright 1.58.2 does not support Ubuntu 26.04,
which `ubuntu-latest` now selects. Reconsider this runner pin when upgrading
Playwright to a version that supports the newer image; exercise browser
installation and flows before moving these jobs together.

The local `install-rust-tool` composite action caches only the installed
binaries of the pinned wasm-bindgen CLI and cargo-ndk. Cache keys include
OS, architecture, exact tool version, and the Rust toolchain/action files.
Misses build with `cargo install --locked`; both hits and misses check the
executable's exact version before adding its directory to `PATH`. The cache
action itself is pinned to an immutable commit.

The scaffold caches Gradle dependencies separately for the Android app and
the native Kotlin smoke, keyed by their build configuration and wrapper.
Android resolves the pinned Robolectric API 26 and 35 SDK JARs through
Gradle before starting the test JVM. Debug and release unit tests and the
screen gallery read the same staged JARs from the app build directory.
Update the SDK coordinates when changing Robolectric or the test API levels.
The Android scaffold job retains unit-test XML on failure.

### Temporary Askama compiler source

The workspace patches UniFFI's `askama_derive` to upstream Askama revision
`d47daf8767805c0c4dfb456145fc857bfd9c1d2c`, which replaces the unmaintained
`basic-toml` parser with `toml`. The patch also uses that revision's
`askama_parser` through its upstream path dependency. Askama 0.16.1 and
UniFFI 0.32.2 are still the latest published versions as of 2026-10-22;
[upstream PR 771](https://github.com/askama-rs/askama/pull/771) is merged but
unreleased. This removes
[RUSTSEC-2026-0374](https://rustsec.org/advisories/RUSTSEC-2026-0374.html)
without suppressing the advisory. `deny.toml` allows only Askama's Git
repository and requires revision pins. Remove the patch and Git-source
allowance once a compatible published Askama release includes the fix.

## Dependency boundaries

- `core-ffi`, `core-wasm`, and `cli` consume the same core. Bindings translate
  values/errors and manage lifetimes; they do not duplicate behavior.
- Platform UI consumes bindings and app-owned service interfaces. Vendor
  libraries stay inside their implementation modules.
- The core owns storage semantics; platform adapters supply capabilities.
  Validate SQLite/native and IndexedDB/browser transaction behavior before
  freezing the storage API.
- The relay must build without plaintext event semantics or client key
  recovery logic. It may use `wire/` for exact CBOR and public cryptographic
  primitives, but cannot depend on the entire client core. Relay authority
  validation remains server-owned and must be cross-checked with client
  vectors and scenario tests.
- Keep component unit tests beside their component. Shared scenarios and
  vectors use stable IDs to connect decisions to executable tests.

## Android presentation and render infrastructure

Android keeps production presentation beside the route and focused sharing
and backup controllers in
`apps/android/app/src/main/java/org/babytrack/app/`. Screens take display
state and callbacks; their fixtures live only in `src/debug/`, and the
Roborazzi/Robolectric renderer lives in `src/test/`. The shared Rust bindings
still supply the data model and actions. No fixture renderer initializes
native stores or calls a relay.

`scripts/render_android_gallery.sh` generates PNGs, metadata, and an offline
HTML gallery under the gitignored Android build directory. The Android CI
job retains that directory as a synthetic-data artifact. The builder copies
the checked-in template, CSS, and JavaScript from `scripts/android-gallery/`
alongside the images, preserving offline browsing. The Playwright runner
`tests/browser/gallery-smoke.cjs` covers catalog behavior on desktop and
mobile widths without an emulator or relay. The local commands
and file map are in the [Android README](../../apps/android/README.md), and
work status is in [007](../tactical/007-android-screen-gallery.md).

The Android command-driven UI helpers live in `scripts/android_ui.py`.
Caregiver smoke, recovery, and navigation capture entry points import that
support module; importing helpers never runs a smoke flow.
Its subprocesses are bounded; scenario wrappers emit progress and preserve
available failure artifacts without masking the original failure. Android
UI hierarchy reads retry a killed `uiautomator dump` (exit 137) at most twice,
deleting the previous XML before each attempt. Other dump errors and an
exhausted retry budget still fail the scenario; input actions are not retried.
Browser smoke scenarios live in `tests/browser/browser-smoke/`, with fixture
and relay support plus a small selectable runner. Every scenario owns a fresh browser
context and its disposable relay processes. Their usage and artifact locations
are documented in the Android and browser READMEs.
Historical browser vectors run against a loopback-only fixture relay with
time pinned to the vector's final receipt, through the `test-harness` router.
Dynamic enrollment and product UI tests retain the normal server clock;
production exposes no fixed-clock configuration. Android History helpers
exclude the full bottom navigation touch targets when locating entry actions,
including compact screens where button labels sit below their hit areas.

## Validation and alternatives

The scaffold proves a clean checkout can build the selected targets and run
documented checks. M0 separately proves real Swift/Kotlin/wasm calls,
storage, crypto, and relay behavior. Follow 002 and the root README for the
current commands and results.

Creating all platform projects and placeholders now was considered and
deferred: it would introduce manifests, toolchains, and maintenance before
their consumers exist. A permanent top-level `spec/` was also considered;
keeping prose contracts under documentation and executable fixtures under
tests gives their maturity and purpose a clearer home.

## Reconsider if

- Cross-language tools require a different shared fixture location.
- Actual build boundaries demonstrate a need to split the core.
- A directory's responsibilities become independently testable concerns;
  update this map and its consumers together instead of adding parallel maps.
