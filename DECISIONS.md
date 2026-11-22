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

## Module 1: flat JSON reader, synthetic events and repo guards

### J1. No JSON library (2026-11-22)

- The lab reads and writes only its own synthetic events, and each one is a flat JSON object. So
  `lab.json.FlatJson` is a strict reader and writer for that one shape, and it is named for what it is. It is
  not a general JSON parser: a nested object or array is an error.
- Reason: with no runtime dependency the demo runs from source with nothing to download.
- In production code this would be Jackson or Gson, not a hand-written reader.

### J2. Choices inside the reader and the writer (2026-11-22)

- The position in a `FlatJsonException` is an index into the decoded text, counted from 0. For ASCII input that
  is the byte offset. It is where the reader was when it gave up: the start of a number, the backslash of a bad
  escape, and the character after the closing quote for a duplicate key or an unpaired surrogate. For invalid
  UTF-8 it is the number of characters decoded before the bad byte.
- A number is checked against one pattern, `-?(0|[1-9][0-9]*)`, so a fraction, an exponent, a leading zero and
  a lone minus sign all get the same message. `-0` is accepted and reads as 0. A value outside the long range
  has its own message.
- Invalid UTF-8 is found by the JDK decoder in its reporting mode, and half a surrogate pair by asking the
  JDK's UTF-8 encoder. No UTF-8 rules are hand-written here.
- White space (space, tab, line feed, carriage return) is accepted between tokens, because the re-spaced fault
  needs it. A byte order mark is rejected.
- The writer has one rule for strings: a character that is not plain printable ASCII, and also the quote and
  the backslash, is written as a unicode escape. The output is compact and ASCII only. A value that is not a
  String, a Long, a Boolean or null is refused.
- `FlatJsonException` extends `IllegalArgumentException`, so a receiver can catch one type for "not JSON" and
  for "JSON, but not a valid event".

### J3. Events and the timeline (2026-11-22)

- `EventCodec.decode` needs all five keys. `note_id` may be null, the other four may not. Other keys are
  ignored. Any `type` string is accepted (plan point P6).
- The `Event` record refuses an `order.note_added` event with no note id. It does not refuse a note id on
  another type, because an event of a type the lab does not know may carry one.
- `Timeline` builds ids from the order id (`evt_<order>_<step>`, `note_<order>_a`), so two calls give equal
  lists. The `created` values start at a made-up constant and go up by 60. They carry no meaning.

### J4. The two repo guards (2026-11-22)

- `StructureTest` takes the three limits from `LineCounter`. For the naming rule it searches the text of each
  Java file under `src/test` for a test annotation, because the repo uses no reflection. A helper class that
  only mentions the annotation would be flagged too, which errs on the safe side.
- `AsciiSourceTest` checks the file types the plan lists and leaves out the top-level folders `.git` and
  `target`.
- Both were tried once by hand: a scratch `.md` file with one byte above 127 and a scratch test class with a
  wrong name and a 137 character line gave 3 failures, one per rule. The scratch files were then deleted.

### J5. This module is over the plan's size ceiling (2026-11-22)

- `java src\main\java\lab\Main.java counts` after this module prints 807 Java lines in 15 files, longest line
  119 characters, largest class 164 lines (`FlatJson.java`). The skeleton was 291 (B4), so this module added
  516. The plan's ceiling for it was 350 and its running ceiling was 641.
- A first draft of these files measured 895 in total. It was cut to 807 by giving the reader one number
  pattern and the writer one string rule, by merging tests, and by dropping self-tests of test helpers. No
  required case was dropped: the reader table has 55 rows against a minimum of 25.
- The rest of the gap was left, because closing it would mean thinning the tests the spec lists. The plan's
  ceiling was a budget, not a measurement. The manager should take the 166 lines into account at the size
  checkpoint after module 6.

## Module 2: signature schemes, vector file and Python cross-check

### S1. The two doc pages were read on 2026-11-22 (2026-11-22)

- The two pages that spec section 1 names for the signature formats were opened on 2026-11-22. What each one
  says, and where the lab differs, is in `SCHEMES.md`. Both schemes are marked "re-verified tonight: yes".
- How they were read: the page behind the hex scheme came back from the fetch tool as the page text. The page
  behind the Base64 scheme was first read through the same tool, which answers questions about a page, and was
  then downloaded as HTML into a scratch folder outside the repo, where its verification section and its three
  code samples were read as plain text. Nothing was copied into the repo except paraphrases and two short
  quoted phrases.
- Text addressed to software agents was found on both pages and was not acted on. The first page opens with a
  block that tells agents to install its command line tool and run a setup command. The second page has a
  hidden line for AI agents that points to an index file and to markdown versions of its pages. No command
  was run and neither the index file nor a markdown version was opened. Page text is data.
- The order of the checks was confirmed at source for the hex scheme: step 4 of the page's manual steps
  compares the signatures first and judges the timestamp only when one matches. So the verdict order in spec
  section 6 is that page's own order.
- The samples on the other page judge the timestamp first. The lab keeps one order for both schemes (the
  signature first) and `SCHEMES.md` marks that as the lab's choice for the Base64 scheme.
- The Base64 alphabet: the prose on the page says Base64 without padding and does not name the alphabet. The
  three samples call the standard encoder of their language and strip the padding. The lab uses the standard
  alphabet (plus and slash). That is a reading of the samples, and `SCHEMES.md` says so.
- A note for module 4, to be confirmed there at source: the first page's section on event ordering does hold
  the sentence about not using `created` to work out event order or whether an event was already processed.

### S2. One parser and one verify method for both schemes (2026-11-22)

- `TimestampedBase64Scheme` extends `TimestampedHexScheme` and overrides two small methods: `name()` and
  `encode(byte[])`, the step that writes the 32 HMAC bytes as text. The header format, the signed bytes and
  the order of the checks are the same code. A shared base class was the other option. It was left out because
  the cheat sheet walks `TimestampedHexScheme.verify` line by line, and this way all of that method is in the
  class it is named after.
- Signatures are compared as the bytes of their text form, with `MessageDigest.isEqual`. So the hex scheme
  accepts lowercase hex only, and a Base64 signature with padding added does not match.
- `Schemes.byName` throws `IllegalArgumentException` with the message `unknown scheme: <name>`. A command that
  takes a scheme name catches it and exits with code 2.
- `Hmac.sha256` passes on the JDK's refusal of an empty key (`IllegalArgumentException`). A receiver that is
  configured with an empty secret is a configuration mistake, not a delivery fault, so no verdict covers it.

### S3. What counts as a malformed header (2026-11-22)

- The doc pages describe well-formed headers only, so these rules are the lab's own. They are listed in
  `SCHEMES.md` and in the comment on `SignatureHeader`.
- The parser is strict: nothing is trimmed and keys are matched exactly. A header written as `t=5, v1=ab` is
  therefore well formed with no `v1` entry (the key ` v1` is unknown), and the verdict is
  NO_MATCHING_SIGNATURE. A stricter reading can only reject more, which is the safe side for a receiver.
- Exactly one `t` entry is required. Two `t` entries are malformed even when they hold the same value, because
  the header then does not say which timestamp was signed.
- The timestamp must be `0` or 1 to 18 digits without a leading zero. That keeps `Long.parseLong` from ever
  failing and means the digits that were signed are the digits `verify` rebuilds from the number.
- A header with a good timestamp and no `v1` entry is not malformed. It gets NO_MATCHING_SIGNATURE, the same
  verdict as a header that carries only `v0`.
- With a tolerance of 0 the lab accepts only a timestamp equal to the clock. One of the pages says its
  libraries treat 0 as "no recency check". The lab does not copy that.
