# Webhook Reliability Lab

Tests whether a system that receives payment and messaging notifications stays correct when those notifications arrive twice, late, out of order or forged.

**The problem.** Payment and messaging services send automatic notifications, called webhooks, to the systems
that use them. A webhook can arrive twice, late or out of order, and anyone can try to send a forged one. A
careless receiver can then fulfil an order twice, lose an update or act on a fake payment.

**What the lab does.** A simulator sends signed webhooks with those faults mixed in. They go to a correct receiver
and to receivers broken on purpose. Named checks then judge every answer and the final state. The events and
secrets are made up, and nothing leaves the machine.

**What it shows.** In the real run below, the correct receiver answered every delivery as expected. The careless
receiver beside it skips the signature check, so it accepted every forged, stale or tampered delivery.

**Run it.** Type `.\demo.cmd` on Windows or `./demo.sh` elsewhere. It needs JDK 22 or newer, and no Maven, no
network and no account.

Output of `java src/main/java/lab/Main.java sample`, the same table the demo prints. The build fails if this block
and the command differ.

<!-- sample:start -->
```text
Fault matrix: deliveries that got the expected class, of those sent
fault kind                                                 sent  expect  reference receiver  careless receiver (broken on purpose)
valid, first delivery                                      1897  2xx     1897 of 1897        1897 of 1897
duplicate id, inside the tolerance                         1484  2xx     1484 of 1484        1484 of 1484
twin event                                                 1498  2xx     1498 of 1498        1498 of 1498
real repeat event (second note)                            3002  2xx     3002 of 3002        3002 of 3002
out of order                                               2258  2xx     2258 of 2258        2258 of 2258
re-spaced body, validly signed                             2122  2xx     2122 of 2122        2122 of 2122
rolled secret (signed with the old and the new secret)     2108  2xx     2108 of 2108        2108 of 2108
unknown header entries beside a valid v1                   2110  2xx     2110 of 2110        2110 of 2110
stale replay, outside the tolerance                        2488  4xx     2488 of 2488        0 of 2488
future timestamp                                           1521  4xx     1521 of 1521        0 of 1521
tampered body                                              1488  4xx     1488 of 1488        0 of 1488
wrong secret                                               1513  4xx     1513 of 1513        0 of 1513
v0 entry only                                              1491  4xx     1491 of 1491        0 of 1491
missing or malformed header                                1490  4xx     1490 of 1490        0 of 1490
```
<!-- sample:end -->

Each row is one kind of fault. A cell "N of M" means N of the M deliveries of that kind got the answer a correct
receiver gives. A 2xx answer accepts a delivery and a 4xx answer rejects it.

## What this shows

- Java with no runtime dependency, and test automation with JUnit 5.
- A simulator with fault injection: a seeded sender delivers signed webhooks, then misbehaves on purpose.
- Mock receivers: a correct reference receiver, judged by the same checks that score the receivers broken on
  purpose.
- Webhooks: the signature is checked on the raw request bytes, under two timestamped signature schemes.
- Duplicate deliveries, which is what retries cause, plus twin events and out-of-order arrival.
- Idempotency: an idempotency key store with one named check per rule.

Role line, a draft for Alex to confirm or rewrite before anything is pushed:

Commissioned and directed by Alex. Designed, written and tested by AI coding agents to his brief. Verified by the tests and the scoreboard in this repo.

## How to run

Demo needs JDK 22 or newer. The build compiles at release level 21.

| What | Windows (PowerShell) | Other systems | Measured time |
|---|---|---|---|
| Demo | `.\demo.cmd` | `./demo.sh` | 25.0 s on the build machine, the median of three runs after a first run of 29.2 s, from a clean clone; it depends on load |
| Full tests | `.\mvnw.cmd -B verify` | `./mvnw -B verify` | 32.4 s to 38.3 s with a warm Maven cache, 57.3 s with an empty one |
| Python cross-check | `python -I tools\check_vectors.py vectors\vectors.tsv` | `python3 -I tools/check_vectors.py vectors/vectors.tsv` | 0.17 s on the build machine |

The demo time is from 2026-11-26, with other programs open, and is listed with its commands in
`evidence/timings-2026-11-26.txt`. On 2026-11-22 the demo took 14.8 s. The other times come from one clean-clone
rehearsal on the Windows build machine on 2026-11-22. Each is listed with its command in `evidence/timings.txt`.

The demo runs from source with the JDK alone: no Maven, no network. It prints the fault matrix, the invariants,
the receivers broken on purpose, the idempotency rules and a loopback HTTP run, and ends with
`report/index.html`. Options: `--seeds N` (default 1000), `--scheme timestamped-base64` and `--open`, which opens
the report in a browser.

Other commands, each run as `java src/main/java/lab/Main.java <command>`: `vectors` (every signature vector
against the reference receiver), `idempotency`, `scoreboard`, `probe` (loopback only), `counts`, `sample`,
`trace` (writes `evidence/traceability.csv`) and `report`.

The Python file is a second implementation in Python of the signature check. It recomputes every vector with its
own code. AI agents wrote both sides, so a pass shows that the two agree and nothing more.

## Numbers

Pasted from `java src/main/java/lab/Main.java counts`. `ReadmeBlocksTest` fails when this block and the command
differ.

<!-- numbers:start -->
```text
Java lines (non-blank, non-comment, src/main plus src/test): 4850 in 94 files (cap 4850; the build brief, which is not in this repo, sets 4000)
Longest line: 120 characters at src/main/java/lab/check/RuleChecks.java:35 (limit 120)
Largest class: 173 lines in src/main/java/lab/sender/FaultSchedule.java (limit 200)
Checks in the catalogue: 21 receiver checks and 7 idempotency checks; vector rows: 34; planted items registered: 13
```
<!-- numbers:end -->

The block shows two caps. The repo does not fit under the cap in the build brief, which is not in this repo,
even after the whole cut order, so the build enforces a higher one. That is a recorded deviation for Alex to
confirm or reverse (`DECISIONS.md` Z3). The repo sits exactly on the enforced cap, and the review of 2026-11-22
left several small fixes out for lack of room (`DECISIONS.md` W, listed under Limits below).

## What it checks

Receiver rules, one check each:

- R1: the signature is verified on the raw request bytes before anything is parsed.
- R2: a timestamp outside the tolerance, older or newer, is rejected.
- R3: a delivery is accepted when any `v1` entry matches an accepted secret; `v0` and unknown entries are ignored.
- R4: a delivery with an event id already seen is acknowledged and changes nothing.
- R5: a twin event (new id, same type, object and content) changes nothing.
- R6: several real events of a repeatable type for one object are all applied.
- R7: the final state is the same for every arrival order of a timeline.
- R8: fulfilment happens once per paid order and not at all for an unpaid one.
- R9: a rejected delivery changes no state.
- R10: acknowledge first, then process: `accept` records the event and `drain` does the work.
- R11: a validly signed event of an unknown type is acknowledged and ignored, when its body has the lab's five
  fields (see Limits).
- R12: a missing or malformed signature header is rejected.
- R13: `created` is not an ordering key and not a de-duplication key on its own.

Invariants after every seeded run:

- I1: every order's final state equals the reference model.
- I2: fulfilments are 1 for every paid order and 0 for every unpaid one.
- I3: no rejected delivery changed the state, judged on a drained state just before and just after each
  delivery that must be rejected.
- I4: every delivery got the expected response class (2xx or 4xx).
- I5: sending the whole delivery log a second time changes nothing.
- I6: every real note in the timeline is present.

Signature vectors in `vectors/vectors.tsv` cover both schemes: valid, tampered body, re-spaced body, wrong secret,
stale, future, missing header, malformed header, rolled secret, `v0` only, unknown entries, and a duplicate inside
the tolerance. A JUnit test pins the file's SHA-256.

## How the lab itself was tested

- Negative control: one correct receiver, the reference receiver, runs every check. Any check it fails is a false
  alarm. Rounds 1 and 2 found 0.
- There is one negative control, not two. A second correct receiver, built a different way, was the last item
  of the cut order and was removed (see `DECISIONS.md` Z2).
- Positive controls: 13 receivers broken on purpose, one fault each, listed in `planted/REGISTER.csv`. Ten
  faults come from the list in the build brief, which is not in this repo, and three are the author's own
  design. 13 hand-planted faults. This is not mutation testing.
- The checks were frozen at the local tag `checks-frozen` before any planted receiver was written. The planted
  receivers were written after the checks were frozen (tag order), by a separate agent that worked in a copy of
  the repo without the checks, the tests and the vectors, and was instructed not to read them. That copy still
  held the decision log and the build plan, which describe the checks in prose (`DECISIONS.md` T1). The build
  plan was in the repo then and is kept outside it now (`DECISIONS.md` PUB1).
- That separation had gaps. Before making the copy, the agent read the decision log and the build plan in the
  original folder and listed its git state and folders there. In the copy, `git diff --stat` showed it the
  names and line counts of the deleted check, test and vector files. After its files were copied back, it ran
  the full build in the original folder and saw every round 1 status and killing check in the failing test
  output (`DECISIONS.md` T1, T6 and W).
- The AI agent that owns the checks, which had read the checks and the planted code, committed a prediction for
  every item before round 1 (tag `planted-registered`). Round 1 was then run and committed as written
  (`evidence/round1.txt`, tag `round1`). Tags are local and can be moved, so they show tag order only.

Round 1, from `evidence/round1.txt`, scored with the 21 receiver checks:

| Planted | Fault | Round 1 | Checks that failed it |
|---|---|---|---|
| P01 | skips signature verification | CAUGHT | R1 R2 R3 R9 R12 I1 I2 I4 VEC-HEX VEC-B64 |
| P02 | verifies a re-serialised body | CAUGHT | R1 I1 I2 I4 I6 VEC-HEX VEC-B64 |
| P03 | no timestamp tolerance check | CAUGHT | R2 I1 I2 I4 VEC-HEX VEC-B64 |
| P04 | checks the first v1 entry only | CAUGHT | R3 I1 I4 I6 VEC-HEX VEC-B64 |
| P05 | trusts a v0 entry | CAUGHT | R3 I1 I2 I4 VEC-HEX VEC-B64 |
| P06 | accepts a missing header | CAUGHT | R12 I1 I2 I4 VEC-HEX VEC-B64 |
| P07 | changes state before verifying | CAUGHT | R1 R2 R3 R9 R10 R12 I1 I2 I3 VEC-HEX VEC-B64 |
| P08 | fulfils on every paid event | CAUGHT | R5 R8 I1 I2 |
| P09 | blanket type and object key | CAUGHT | R6 R7 R10 R13 I1 I6 |
| P10 | last write wins in arrival order | CAUGHT | R7 I1 I2 |
| P11 | answers a duplicate with 409 | CAUGHT | R4 R8 I4 VEC-HEX VEC-B64 |
| P12 | rejects an unknown event type | CAUGHT | R11 |
| P13 | created used as an order key | CAUGHT | R7 R13 I1 I2 I6 |

- Every item was caught, and every prediction named the same failing checks. The full round 1 output was
  already in a build log on the same machine when the predictions were written (`DECISIONS.md` T6). The AI agent
  that wrote them states it did not open that log, so the match is not evidence of forecasting.
- On round 1 alone the set was too easy for these checks, so this table is not a score to quote. The next step
  in the build brief is a harder set from the same separate author, scored as round 1b. It has not been run
  (`DECISIONS.md` V3).

Round 2, from `evidence/round2.txt`, scored the same 13 receivers with the checks as the review of 2026-11-22
left them (`DECISIONS.md` W). The review found two gaps in the round 1 checks and wrote one receiver for each.
The stale replay was a new event signed with an old timestamp, so a receiver that answers a seen event id
before it checks anything was not caught: the stale replay now re-sends an accepted delivery, unchanged, after
the clock has moved past the tolerance. I3 compared the state only across `accept`, so a receiver that rejects
a delivery but queues it all the same passed I3: I3 now drains before and after each delivery that must be
rejected. The two receivers are tests in `SeededInvariantsTest`, not registered items.

| Planted | Round 2 | Checks that failed it and did not in round 1 |
|---|---|---|
| P01 | CAUGHT | I3 |
| P03 | CAUGHT | I3 |
| P05 | CAUGHT | I3 |
| P06 | CAUGHT | I3 |
| P02, P04 and P07 to P13 | CAUGHT | none: the same checks as in round 1 |

- The predicted column in `evidence/round2.txt` is the round 1 prediction, unchanged.
- `evidence/traceability.csv`, written by `trace`, lists for each rule its checks, the planted items that the
  rule's own check failed, and in a last column the items that only the shared checks failed. The shared checks
  are the invariants and the vector checks, each filed under one rule. They fail a receiver for any fault they
  see, so that column says nothing about the rule's own teeth. No planted idempotency store was written, so ID1
  to ID7 say "teeth not measured".

## What the checks still miss

After round 1, the AI agent that owns the checks put more receivers, each broken in one way, through the 21
checks in a scratch run outside the repo (`DECISIONS.md` V4). They are not registered, the scoreboard does not
count them, and the harness is not committed, so this list cannot be rerun from a clone. These were not caught:

| Fault | Why no check fails it |
|---|---|
| Accepts a `v1` entry that is only the start of the right signature, one character included | No check sends a cut signature. |
| Checks the signature against the first `t` entry and the age against a second `t` entry | No check sends two `t` entries. |
| Strips white space around the body before verifying it | No check adds white space outside the JSON object. |
| Compares signatures with `String.equals`, not in constant time | The difference is timing, and the checks judge answers and state only. |
| Forgets event ids at every drain | Every state change here is idempotent, so a duplicate applied again changes nothing a check can see. |
| Drops a note whose note id was seen on another order | The lab's note ids differ across orders. |

In the scratch adversarial pass the reference receiver rejected the deliveries behind the first three: a cut
signature, a second `t` entry and a space after the signed body (`DECISIONS.md` V5). The first two matter most
for security: a one-character signature can be guessed, and a second `t` entry would let an old delivery past
the tolerance. Checks for them would be a later round. For the fourth, a unit test reads the source of `Hmac`
and of the hex scheme for the constant-time call, because timing cannot be judged in a unit test.

## Idempotency rules

| Rule | What it says | Doc | Check |
|---|---|---|---|
| ID1 | The first call with a key runs the operation and saves the result. | [2](#sources) | ID1 |
| ID2 | The same key with the same request replays the saved response. | [2](#sources) | ID2 |
| ID3 | A saved 500 is replayed. | [2](#sources) | ID3 |
| ID4 | The same key with a different request is an error, and the operation does not run. | [2](#sources) | ID4 |
| ID5 | A second call while the first is still running gets a conflict; the operation runs once. | [2](#sources) | ID5 |
| ID6 | A request that fails validation is not saved; a later call with the key runs. | [2](#sources) | ID6 |
| ID7 | A key expires 24 hours after it was saved, on the injected clock. Expiry at exactly 24 hours is the lab's choice. | [2](#sources) | ID7 |

For one-off event types, keying on type and object id is a provider's own advice, and the lab does the same thing.
The planted fault is using that key for every type, including ones that repeat.

Where a provider documents no stable event id, a receiver that relies on idempotent effects alone is the
relevant one. That receiver was cut, so the no-event-id case is not covered.

The full per-provider table for R4, R5, R6 and R13 is in `RULES.md`.

## Limits

- State is in memory.
- The receiver acknowledges before processing, so a crash between the two would lose the event. The fix is to
  persist the inbox first (see jobq for a persistent queue).
- Single node. The idempotency store does not cover more than one node, a crash in the middle of a request, or
  key scoping per account.
- Refunds and other backward state changes are not modelled.
- Only the schemes listed in `SCHEMES.md`.
- The events are synthetic, and the HTTP run talks to loopback only.
- No limit on body size or header length. The HTTP adapter reads the whole body into memory; a scratch run
  sent it a very large signed body, which was accepted (`DECISIONS.md` V5).
- A signature header sent twice over HTTP is joined with a comma, which gives two `t` entries, so the delivery is
  rejected with a 4xx.
- The HTTP adapter hands any method, and any path that starts with `/webhook`, to the receiver, and a receiver
  that throws in `accept` leaves the client with no status. The demo and the tests write the URL with 127.0.0.1,
  which is the loopback address unless the JDK is told to prefer IPv6.
- The probe has no time limit, and when nothing listens on the port it ends with a Java stack trace and exit
  code 1, the code of a failed case.
- `scoreboard --write` overwrites the file it is given, so a committed round file must not be named there.
- The receiver reads flat JSON objects with the lab's five fields only. A validly signed body that is not one
  gets a 4xx, even when its event type is unknown, so rule R11 holds for the lab's own event shape only.

## How this differs from jobq

jobq is a queue that gives at-least-once delivery. This lab tests the consumer of someone else's at-least-once
delivery, over HTTP, with signatures, in Java.

## Sources

Built against the public API docs. Not affiliated with or endorsed by any provider.

1. Stripe webhooks: https://docs.stripe.com/webhooks
2. Stripe idempotent requests: https://docs.stripe.com/api/idempotent_requests
3. Whippy webhooks: https://docs.whippy.ai/docs/introduction
4. ElevenLabs webhooks: https://elevenlabs.io/docs/eleven-api/resources/webhooks
5. Intercom, designing and using your APIs with data connectors:
   https://www.intercom.com/help/en/articles/10576235-designing-and-using-your-apis-with-data-connectors
6. Amazon Builders' Library, making retries safe with idempotent APIs:
   https://aws.amazon.com/builders-library/making-retries-safe-with-idempotent-APIs/

`SCHEMES.md` and `RULES.md` give the date each page was read and what was taken from it.

## Not yet covered

- Other providers' signature formats.
- Retry schedule simulation.
- A body-only scheme, left as an exercise: a skipped test holds three vectors for it.
- Probing an endpoint that is not on loopback. That is a next step: the probe refuses any other host.
- The `serve` command, which would start the reference receiver on loopback. It was cut (`DECISIONS.md` F2).
- Planted idempotency stores. None were written: they were the first item of the cut order.
- Round 1b, a harder set of planted receivers from the separate author.
- A second correct receiver that keeps no event id set (the no-event-id case). It was the last item of the cut
  order.
- The report page holds the console report only. The separate tables are in `RULES.md`.

## CI

A workflow file is included at `.github/workflows/ci.yml`. It has not been run.

A local rehearsal on the Windows build machine built a fresh clone with both wrappers, `bash ./mvnw -B verify` in
Git Bash and `.\mvnw.cmd -B verify` in PowerShell, and the PowerShell build was green five times in a row
(`evidence/timings.txt`). It does not cover the Ubuntu leg of the workflow, Temurin 25 or a GitHub runner. Each
action in the file is pinned to the commit id of a release tag that was listed at source (`DECISIONS.md` PUB6).

## Licence

MIT. See `LICENSE`.
