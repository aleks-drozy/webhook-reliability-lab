# Decisions: webhook-reliability-lab

Non-obvious calls made while building this repo, with the date. Written by the AI agents that built it.
Sections are added as the build goes on. Every figure here comes from a command run in this repo.

## Build and toolchain log

### B1. Skeleton copied from project 1 at its tag `skeleton-green` (2026-11-22)

- Source: the local repo `eu261-rules-engine`, tag `skeleton-green`, commit `93a26340f9b754766b6d1d96f3e3365a6aef944b`.
  The files were read with `git archive skeleton-green`. Nothing in that repo was changed.
- Copied unchanged: `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`, `.gitignore`, `LICENSE`.
  For each of these, `git ls-files -s` here shows the same blob id as `git ls-tree skeleton-green` there.
- Copied and adapted:
  - `pom.xml`: artifactId `webhook-reliability-lab`, name `Webhook Reliability Lab`. Versions are as copied.
  - `demo.cmd`, `demo.sh`: the main class path is `src/main/java/lab/Main.java`.
  - `tools/JavaCheck.java`: the printed message names `lab.Main`.
  - `.gitattributes`: two lines added, `vectors/** -text` and `fixtures/** -text`, so no checkout setting can
    change a signed byte.
  - `.github/workflows/ci.yml`: a Python 3.12 setup step and one step that runs
    `python tools/check_vectors.py vectors/vectors.tsv`. See B3.
  - The counts tool: `lab.report.LineCounter`, `lab.report.Counts`, their tests, and a `lab.Main` with the
    commands `demo` and `counts`. Only the package name and the one demo line were changed.
- `.gitignore` ignores `tools/lib/` and not the whole of `tools/`, so `tools/check_vectors.py` will be committed
  when it is written. The ignore lines are anchored to the repo root (`/report/`), so the Java package
  `lab.report` is not ignored. `git check-ignore src/main/java/lab/report/Counts.java` prints nothing.
- The rung of the fallback ladder is the one project 1 settled on: JUnit Jupiter 5.14.4 with Surefire 3.6.1.
- The wrapper files and the Maven hash were checked at source by project 1 (its decision B2). They were not
  checked again here. The wrapper script checks the Maven download against `distributionSha256Sum` on first use.

### B2. This build uses its own Maven home tonight (2026-11-22)

- Another project is building on this machine at the same time, and two Maven builds must not share one local
  repository while either is downloading. So every Maven call for this repo tonight sets `MAVEN_USER_HOME` and
  passes the local repository in quotes.
- Windows PowerShell, from the repo root:
  `$env:MAVEN_USER_HOME = "C:\scratch\webhook-m2"` and then
  `.\mvnw.cmd -B "-Dmaven.repo.local=C:\scratch\webhook-m2\repository" verify`
- Git Bash, from the repo root:
  `export MAVEN_USER_HOME="C:/scratch/webhook-m2"` and then
  `bash ./mvnw -B "-Dmaven.repo.local=C:/scratch/webhook-m2/repository" verify`
- The quotes matter in Windows PowerShell 5.1. Unquoted, the argument is split at the first dot.
- Both forms were run on the skeleton and both ended in `BUILD SUCCESS` with 0 failures, 0 errors and
  0 skipped. `.\mvnw.cmd -v` printed Apache Maven 3.9.16, Java 26.0.1 (Oracle), with the Maven home under
  `C:\scratch\webhook-m2\wrapper`.
- The plain command `.\mvnw.cmd -B verify` (acceptance criterion 1) uses the shared Maven home. It is left for
  the clean-clone rehearsal, when no other build is running.
- The pom compiles at release level 21. No JDK 21 run was made. Only JDK 26.0.1 is installed here.

### B3. Workflow file: the Python steps (2026-11-22)

- `actions/setup-python@v6` is pinned to a major version tag, like the other actions. This tag was not listed
  at source tonight by this build, because the network rule for tonight allows Maven Central and the doc pages
  the spec names, and nothing else. The other three action tags were listed at source by project 1 (its B4).
  Whoever first runs the workflow confirms the tag.
- The cross-check step calls `python`, not `python3`, as the spec says: under bash on the Windows runner
  `python3` may not resolve.
- The step points at `tools/check_vectors.py` and `vectors/vectors.tsv`. Both arrive with build module 2
  (see `docs/BUILD_PLAN.md`). Until then the workflow would fail at that step.
- The workflow has not been run. Nothing in this repo may say that it has.

### B4. Figures at the skeleton (2026-11-22)

- `java src\main\java\lab\Main.java counts` at the commit tagged `skeleton-green` printed: 291 Java lines in
  6 files, longest line 119 characters, largest class 102 lines.
- `java tools\JavaCheck.java` exits 0 on this machine (JDK 26.0.1). `.\demo.cmd` and `./demo.sh` print one line
  and exit 0.
- These figures go out of date with the next commit. Run the command for current ones.

## Build plan

### M1. The spec is split into eight build modules (2026-11-22)

- The module list, the size budget and the handoffs to the other teams are in `docs/BUILD_PLAN.md`.
- That file also fixes nineteen points the spec leaves open (its table P1 to P19), so that two modules cannot
  build one thing two ways. Examples: the signature header name is a generic lab name and the names the
  providers use stay in `SCHEMES.md`; a timestamp exactly at the tolerance edge is accepted; an unpaid order
  has no shipped or delivered event; the catalogue's ID5 check uses a nested call and needs no thread.
  Each point is the manager agent's call for tonight. None is a statement from a provider's docs.
- The planted receivers and stores, the reviews, the CI rehearsal and the cheat sheet are not in the module
  list. Other teams do them. Module 7 builds the scoreboard engine with an empty planted catalogue.
- The size ceilings in the plan are a budget, not measurements. The only measured figure there is the
  skeleton's line count from B4.
