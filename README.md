# Webhook Reliability Lab

Tests whether a system that receives payment and messaging notifications stays correct when those notifications arrive twice, late, out of order or forged.

A seeded simulator sends signed webhooks to mock receivers and injects faults on purpose. The events are synthetic and the secrets are made up.

The demo's fault matrix, from `java src/main/java/lab/Main.java sample`:

<!-- sample:start -->
```text
Fault matrix: deliveries that got the expected class, of those sent
fault kind                                                 sent  expect  reference receiver  careless receiver (broken on purpose)
valid, first delivery                                      1897  2xx     1897 of 1897        not registered yet
duplicate id, inside the tolerance                         1484  2xx     1484 of 1484        not registered yet
twin event                                                 1498  2xx     1498 of 1498        not registered yet
real repeat event (second note)                            3002  2xx     3002 of 3002        not registered yet
out of order                                               2258  2xx     2258 of 2258        not registered yet
re-spaced body, validly signed                             2122  2xx     2122 of 2122        not registered yet
rolled secret (signed with the old and the new secret)     2108  2xx     2108 of 2108        not registered yet
unknown header entries beside a valid v1                   2110  2xx     2110 of 2110        not registered yet
stale replay, outside the tolerance                        1488  4xx     1488 of 1488        not registered yet
future timestamp                                           1521  4xx     1521 of 1521        not registered yet
tampered body                                              1488  4xx     1488 of 1488        not registered yet
wrong secret                                               1513  4xx     1513 of 1513        not registered yet
v0 entry only                                              1491  4xx     1491 of 1491        not registered yet
missing or malformed header                                1490  4xx     1490 of 1490        not registered yet
```
<!-- sample:end -->

## What this shows

- Java with no runtime dependency, and test automation with JUnit 5.
- A simulator with fault injection: a seeded sender delivers signed webhooks, then misbehaves on purpose.
- Mock receivers: a correct reference receiver, judged by the same checks that score the receivers broken on
  purpose.
- Webhooks: the signature is checked on the raw request bytes, under two timestamped signature schemes.
- Duplicate deliveries, which is what retries cause, plus twin events and out-of-order arrival.
- Idempotency: an idempotency key store with one named check per rule.

<!-- Role line: a draft for Alex to confirm before anything is pushed. -->
Commissioned and directed by Alex. Designed, written and tested by AI coding agents to his brief. Verified by the
tests and the scoreboard in this repo.

## How to run

Demo needs JDK 22 or newer. The build compiles at release level 21.

| What | Windows (PowerShell) | Other systems | Measured time |
|---|---|---|---|
| Demo | `.\demo.cmd` | `./demo.sh` | 12.8 s on the build machine |
| Full tests | `.\mvnw.cmd -B verify` | `./mvnw -B verify` | to be timed at the clean-clone run |
| Python cross-check | `python -I tools\check_vectors.py vectors\vectors.tsv` | `python3 -I tools/check_vectors.py vectors/vectors.tsv` | 0.15 s on the build machine |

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
Java lines (non-blank, non-comment, src/main plus src/test): 4829 in 94 files (cap 4850, the spec's cap is 4000)
Longest line: 120 characters at src/main/java/lab/check/RuleChecks.java:35 (limit 120)
Largest class: 178 lines in src/main/java/lab/sender/FaultSchedule.java (limit 200)
Checks in the catalogue: 21 receiver checks and 7 idempotency checks; vector rows: 34; planted items registered: 13
```
<!-- numbers:end -->

The block shows two caps. The repo does not fit under the spec's cap even after the whole cut order, so the
build enforces a higher one. That is a recorded deviation for Alex to confirm or reverse (`DECISIONS.md` Z3).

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
- R11: a validly signed event of an unknown type is acknowledged and ignored.
- R12: a missing or malformed signature header is rejected.
- R13: `created` is not an ordering key and not a de-duplication key on its own.

Invariants after every seeded run:

- I1: every order's final state equals the reference model.
- I2: fulfilments are 1 for every paid order and 0 for every unpaid one.
- I3: no rejected delivery changed the state.
- I4: every delivery got the expected response class (2xx or 4xx).
- I5: sending the whole delivery log a second time changes nothing.
- I6: every real note in the timeline is present.

Signature vectors in `vectors/vectors.tsv` cover both schemes: valid, tampered body, re-spaced body, wrong secret,
stale, future, missing header, malformed header, rolled secret, `v0` only, unknown entries, and a duplicate inside
the tolerance. A JUnit test pins the file's SHA-256.

## How the lab itself was tested

- Negative control: one correct receiver, the reference receiver, runs every check. The demo and
  `scoreboard` print their false alarms.
- Positive controls: receivers broken on purpose, one fault each. The scoreboard engine that scores them exists.
  At this commit no planted item is registered yet, so the scoreboard scores the correct receiver alone.
- There is one negative control, not two. A second correct receiver, built a different way, was the last item
  of the cut order and was removed (see `DECISIONS.md` Z2).
- The checks were frozen at the local tag `checks-frozen` before any planted receiver was written. Tags are
  local and can be moved, so they show tag order only.
- The planted receivers are to be written after the checks were frozen (tag order), by a separate agent that
  works in a copy of the repo without the checks, the tests and the vectors, and is instructed not to read them.
  A prediction file comes before round 1, and round 1 is committed unchanged.
- Round 2 was cut (see `DECISIONS.md` F2) and will not be run.
- Hand-planted faults registered so far: 0. This is not mutation testing.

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
- A second correct receiver that keeps no event id set (the no-event-id case). It was the last item of the cut
  order.
- The report page holds the console report only. The separate tables are in `RULES.md`.

## CI

A workflow file is included at `.github/workflows/ci.yml`. It has not been run.

## Licence

MIT. See `LICENSE`.
