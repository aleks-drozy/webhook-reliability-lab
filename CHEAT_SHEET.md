# Cheat sheet: Webhook Reliability Lab

Plain-English notes for Alex, so that he can explain this repo honestly in an interview. An AI agent wrote this
file on 2026-11-22 from the finished code, the git log and `DECISIONS.md`, after the build, the reviews and the
clean-clone rehearsal. Every number in it comes from a command run in this repo, and section 7 lists each number
with its command. Section 3 explains every technical word used here.

Contents:

1. What it does
2. How it works, step by step
3. Glossary
4. The core walk: the code to know line by line
5. Three stories
6. Two more stories from the build log
7. Numbers you can quote, and the command behind each
8. Likely interview questions
9. Questions that will hurt, with straight answers
10. What it does not do
11. Role statement you can say today
12. Say this only after you have done it
13. Three hand-coding drills

---

## 1. What it does

In one sentence: it tests whether a program that receives webhooks stays correct when the same webhook arrives
twice, late, out of order or forged, and it checks that its own tests catch receivers that were broken on purpose.

In five sentences:

1. Payment and messaging services tell other systems about events, such as "this order was paid", by sending them
   small signed messages over the web called webhooks.
2. They can send the same message more than once and in any order, and a stranger can try to send a fake one, so
   the receiving code has to check the signature and must not act twice on one event.
3. This lab has a simulator that sends made-up, signed webhooks with those faults mixed in, a correct receiver
   called the reference receiver, and 21 checks that judge every answer it gives and the state it ends in.
4. To show that the checks can fail something, 13 receivers were broken on purpose, one fault each, and a
   scoreboard records which checks caught each one.
5. A separate part tests an idempotency key store: a small memory that makes sure one request is carried out once,
   even when the caller sends it again.

---

## 2. How it works, step by step

Read this with the demo output open (`.\demo.cmd`). The file names are where each step lives.

1. **Make up some orders.** Each order has a timeline of six events: created, paid, note A, note B, shipped,
   delivered. An unpaid order has only created, note A and note B. (`src/main/java/lab/event/Timeline.java`)
2. **Write each event as a small piece of JSON text**, the body, for example
   `{"id":"evt_ord_0_paid","type":"order.paid","object_id":"ord_0","note_id":null,"created":...}`.
   (`EventCodec.java`)
3. **Sign it.** Take the current time in seconds, put a dot after it, add the body bytes, and run that through
   HMAC-SHA256 with a secret. The result goes in a header of the form `t=1800000000,v1=<64 hex characters>`.
   (`src/main/java/lab/sig/TimestampedHexScheme.java`)
4. **Build a delivery schedule from a seed number.** Every event is delivered once, in a shuffled order, and then
   faults are mixed in: an exact duplicate, a twin event, a body with extra spaces, a header signed with two
   secrets, extra unknown header entries, an old replay, a timestamp from the future, a changed body, a wrong
   secret, a `v0`-only header, and a missing or broken header. The same seed always gives the same bytes.
   (`src/main/java/lab/sender/FaultSchedule.java`, `FaultKind.java`)
5. **Set a fake clock** to each delivery's send time before handing it over, so nothing ever waits or sleeps.
   (`src/main/java/lab/check/LabRun.java`)
6. **The receiver answers** (`accept`). It checks the signature on the exact bytes that arrived, then reads the
   JSON, then asks "have I seen this event id before?". A new event is remembered and put in a queue, and the
   answer is 200. Anything wrong gets a 400 and changes nothing. (`src/main/java/lab/receiver/ReferenceReceiver.java`)
7. **The receiver does the work later** (`drain`). It applies the queued events to its order book. The book is
   made of sets, so applying the same fact twice changes nothing, and an order is fulfilled only on its first
   payment. (`OrderBook.java`)
8. **The checks judge.** They look at two things only: was the answer 2xx or 4xx, and is the final state right?
   The right state comes from a reference model built from the timeline. There are 13 rule checks (R1 to R13),
   6 invariant checks over seeded runs (I1 to I6) and 2 checks that send every signature test vector (VEC-HEX
   and VEC-B64): 21 in all. (`src/main/java/lab/check/`)
9. **The scoreboard runs the same 21 checks against every receiver.** The reference receiver must pass them all:
   a check it fails is a false alarm. Each of the 13 receivers broken on purpose should fail at least one: then
   it is CAUGHT. (`src/main/java/lab/planted/Scoreboard.java`)
10. **The idempotency store is tested on its own** with seven checks, ID1 to ID7. (`src/main/java/lab/idem/`,
    `src/main/java/lab/check/IdemChecks.java`)
11. **A real web run on this computer only.** The reference receiver and two broken ones sit behind a tiny web
    server on the loopback address, and a probe sends them seven signed cases over real sockets.
    (`src/main/java/lab/http/`)
12. **A report** is printed and also written to `report/index.html`.
13. **A second implementation in Python** (`tools/check_vectors.py`) recomputes all 34 signature test vectors with
    its own code, so the Java signer and the Java checker cannot agree with each other by mistake.

---

## 3. Glossary

Grouped by topic. Each word is explained in plain terms first and then, where it helps, how this repo uses it.

### The web and webhooks

- **Webhook**: a message one system sends to another over the web when something happens, so the second system
  does not have to keep asking. Example: a payment service tells a shop "order 7 was paid".
- **Provider**: the service that sends the webhooks (a payment or messaging company). This lab only reads their
  public docs and talks to none of them.
- **Receiver** (also called an endpoint or a consumer): the code that takes webhooks in. This lab tests receivers.
- **HTTP**: the rules browsers and servers use to talk. A request has a method (such as POST), a path (such as
  `/webhook`), headers and a body.
- **Header**: a named line of extra information sent with an HTTP request, such as `X-Lab-Signature: t=...,v1=...`.
- **Body** (or payload): the main content of the request, here a small JSON text.
- **Status code**: the number a server answers with. **2xx** (200, 204 and so on) means "got it, accepted".
  **4xx** (400, 409 and so on) means "rejected, the request was wrong". The lab judges by the class only, 2xx or
  4xx, so two correct receivers may pick different numbers.
- **Acknowledge**: answer 2xx. The sender then stops sending that delivery again.
- **Delivery**: one attempt to send one webhook. One event can have several deliveries.
- **Retry**: the provider sending a delivery again because it did not get a 2xx in time. Duplicate deliveries are
  what retries cause. This lab does not simulate retry schedules.
- **Loopback**: the address a computer uses to talk to itself (`127.0.0.1`). Traffic sent there does not leave the
  machine.
- **Port**: a numbered door on a computer for network traffic. **Port 0** means "give me any free one", so tests do
  not fight over a fixed number.
- **Socket**: one open network connection between two programs.
- **Probe**: here, the small client in `Probe.java` that sends seven fixed cases to a receiver over HTTP and checks
  the answers. It refuses any host that is not loopback.

### Data

- **JSON**: a common text format for data, like `{"id":"evt_1","created":5}`.
- **Flat JSON object**: one `{...}` whose values are plain (text, whole numbers, true, false, null) with no object
  or list inside it. The lab's reader accepts only this.
- **Parse**: read text and turn it into data the program can use. **Serialise** (or write): the reverse.
- **Re-serialise**: parse a body and write it out again. The meaning stays, but the bytes can change (spaces, key
  order), which breaks a signature check done on the rewritten bytes.
- **Bytes / raw bytes**: the exact sequence of byte values that arrived, before any reading or tidying.
- **UTF-8**: the usual way to store text as bytes. **ASCII**: the first 128 characters (plain English letters,
  digits, punctuation). This repo keeps its source, docs and console output in ASCII.
- **Byte order mark (BOM)**: an invisible marker some editors put at the start of a text file. The JSON reader
  rejects it.
- **Hex** and **Base64**: two ways to write raw bytes as text. Hex uses 0-9 and a-f; Base64 is shorter and uses
  letters, digits, `+` and `/`.

### Signatures

- **Secret**: a password-like string shared by the provider and the receiver and not sent with the message. The
  ones in this repo are made up, such as `demo-secret-not-real-0001`.
- **Hash** (here **SHA-256**): a function that turns any bytes into a fixed 32-byte fingerprint. Change one byte of
  the input and the fingerprint changes completely.
- **HMAC** (here **HMAC-SHA256**): a hash mixed with a secret. Only someone who knows the secret can produce the
  right value for a message, so it works as a signature.
- **Signature**: the HMAC value sent in the header so the receiver can check the message came from someone with the
  secret and was not changed.
- **Signed payload**: the exact bytes that were signed, here `<timestamp>.<body>`.
- **Signature scheme**: one exact recipe for header and signature. The lab has two: `timestamped-hex` and
  `timestamped-base64`. They differ only in how the 32 bytes are written as text.
- **`t`, `v1` and `v0` entries**: parts of the header. `t=` is the timestamp. Each `v1=` is a signature. `v0=` is a
  kind of entry the receiver must ignore, and any other unknown entry is ignored too.
- **Timestamp**: a time written as a number of seconds since 1 January 1970 (**epoch seconds**).
- **Tolerance**: how far the timestamp may be from the receiver's clock, older or newer. Here 300 seconds
  (`config.example.properties`).
- **Replay**: an old, genuine delivery sent again. **Stale replay**: one sent after the tolerance has passed; it must
  be rejected. **Duplicate inside the tolerance**: one sent again soon; it must be acknowledged and change nothing.
- **Tampered body**: the body was changed after it was signed.
- **Rolled secret**: during a change of secret the sender signs with the old and the new secret, so the header has
  two `v1` entries. The receiver accepts if any one matches.
- **Constant-time comparison**: comparing two values in a way that takes the same time however many leading bytes
  match, so an attacker cannot guess a signature byte by byte from the timing. Java's `MessageDigest.isEqual`
  does this.
- **Test vector**: a fixed input with its known right answer, used to test code. The lab has 34 in
  `vectors/vectors.tsv`.
- **Cross-check**: a second program, here in Python, that works out the same answers its own way.

### Duplicates and order

- **Event id**: the unique name of one event, such as `evt_ord_0_paid`.
- **Duplicate**: the same delivery again, same event id.
- **Twin event**: a new event id for the same real change (same type, same order, same content). The lab's twins
  model one provider's documented case of two event objects for one change.
- **Real repeat**: a second, different event of a type that can truly happen many times, here a second note on the
  same order.
- **One-off type** and **repeatable type**: `order.created`, `order.paid`, `order.shipped` and `order.delivered`
  can each happen once per order. `order.note_added` can happen many times.
- **De-duplication**: spotting a message you have already handled so you do not act on it twice.
- **Idempotent**: doing it twice has the same effect as doing it once. Adding "PAID" to a set is idempotent; adding
  1 to a counter is not.
- **Idempotency key**: a name the caller attaches to a request so the server can recognise a repeat and send back
  the saved answer instead of running the work again.
- **Fingerprint**: here the SHA-256 of a request's bytes, used to spot "same key, different request".
- **In-progress marker**: an entry the store writes while the work for a key is still running, so a second call
  with the same key gets "conflict" at once.
- **Expiry**: a saved key is forgotten after 24 hours on the lab's fake clock.
- **Out of order** / **arrival order**: events arriving in a different order from the one they happened in.
- **Permutation**: one possible ordering. Six events have 720 orderings.
- **`created`**: the time field inside an event. The lab carries it but does not use it to sort or de-duplicate.

### The lab's own words

- **Reference receiver**: the correct receiver everything is compared with.
- **Order book**: the receiver's state: for each order a set of facts (CREATED, PAID, SHIPPED, DELIVERED), a set of
  note ids and a count of fulfilments.
- **Fulfilment**: the one action that must not happen twice, such as shipping the goods. Here it happens on the
  first PAID only.
- **Inbox** (or queue): the list of accepted events waiting to be applied.
- **Accept, then drain**: `accept` answers quickly and queues the event; `drain` does the work later. This is the
  "acknowledge first, then process" rule (R10).
- **Digest**: the SHA-256 of the order book's lines, used to compare two states quickly.
- **Reference model**: the state the order book should end in, worked out from the timeline alone.
- **Seed**: the starting number for a random number generator. Same seed, same "random" choices, same run. A
  **seeded run** is one lab run built from one seed.
- **Deterministic**: gives the same result every time for the same input.
- **Invariant**: something that must be true after every run, such as "every paid order was fulfilled exactly
  once" (I2).
- **Injected clock**: the code asks a supplied function for the time instead of reading the real clock, so a test
  can set the time. Here it is a `LongSupplier`.
- **Planted receiver** (receiver broken on purpose): a copy of the reference receiver with exactly one fault, used
  to see whether the checks notice. They are P01 to P13.
- **Careless receiver**: the planted receiver shown in the demo's fault matrix, P01, which skips the signature check.

### Testing words

- **Check**: one named test of a rule, written as plain Java so the demo and the JUnit tests share it.
- **PASS, FAIL, ERROR**: a check's result. ERROR means the code under test threw an exception, so the check could
  not judge.
- **Negative control**: something that should pass. The reference receiver is the negative control: any check it
  fails is a **false alarm**.
- **Positive control**: something that should fail. The planted receivers are the positive controls.
- **CAUGHT, SURVIVED, DID_NOT_RUN, EQUIVALENT**: scoreboard results. CAUGHT means at least one check failed it.
  SURVIVED means none did. DID_NOT_RUN means none failed but one hit an ERROR. EQUIVALENT is set by hand for a
  change that behaves the same as correct code (none so far).
- **Killing checks**: the checks that failed a planted receiver.
- **Prediction**: a file (`planted/PREDICTIONS.csv`) saying which checks should catch each planted receiver,
  committed before the first scored run.
- **Round 1, round 2**: scored runs kept as files (`evidence/round1.txt`, `evidence/round2.txt`). Round 1 is kept
  unchanged beside round 2.
- **Freeze**: a point after which the checks are not changed until round 1 is recorded.
- **Git tag**: a name stuck on one commit, such as `checks-frozen`. Tags in this repo are local and can be moved,
  so they show the order things happened in, and nothing more.
- **Mutation testing**: a tool makes hundreds of small automatic changes to code and counts how many the tests
  notice. This repo does not do that. Its 13 faults were written by hand.
- **Traceability table**: a list from each rule to its doc page, its checks and the planted receivers those checks
  caught (`evidence/traceability.csv`).
- **Teeth not measured**: a rule whose check no planted item has been tested against yet (ID1 to ID7 here).
- **Adversarial review**: a reviewer whose job is to try to break the code.

### Java and the build

- **JDK**: the Java Development Kit, the tools that compile and run Java. This machine has JDK 26.0.1.
- **Release level 21**: the build compiles the code as Java 21, so it uses nothing newer than Java 21.
- **Source launcher**: `java SomeFile.java` compiles and runs source code in one step. Running a program spread over
  many source files this way arrived in JDK 22, which is why the demo needs JDK 22 or newer.
- **Maven**: the build tool that downloads libraries and runs the tests. **Maven Wrapper** (`mvnw`, `mvnw.cmd`):
  small scripts that fetch the exact Maven version, so it does not have to be installed.
- **JUnit 5**: the Java testing library. **Surefire**: the part of Maven that runs JUnit tests and prints
  "Tests run: ...".
- **Disabled test**: a test marked `@Disabled`, so it is skipped. The one here is drill 1.
- **CI** (continuous integration) and **GitHub Actions workflow**: a file that tells GitHub to build and test the
  code on every push. The file is in `.github/workflows/ci.yml`. It has not been run.
- **Class**, **interface**, **record**, **enum**: a class is a blueprint for objects; an interface is a list of
  methods a class promises to have; a record is a short class that only holds values; an enum is a fixed list of
  named values.
- **Anonymous subclass**: a one-off class written inline with `new SomeClass(...) { ... }` that changes one method.
  Each planted receiver is one.
- **Lambda**: a short inline function, such as `x -> x + 1`. **Method reference**: a name of an existing method used
  as a function, such as `clock::get`.
- **`Function`, `Supplier`, `Predicate`, `LongSupplier`**: standard Java interfaces for "takes one thing, gives
  one thing", "gives a thing", "answers true or false" and "gives a long number". Section 4.6 shows each.
- **Thread**: one line of execution inside a program. Two threads run at the same time.
- **Lock** / **`synchronized`**: a way to let only one thread at a time into a block of code.
- **Latch** (`CountDownLatch`): a gate one thread waits at until another thread opens it.
- **Sleep**: pausing for a fixed time. Tests that sleep are slow and flaky, so this repo has none.
- **Line cap**: the maximum number of Java lines the repo may hold, checked by `StructureTest`.
- **Exception**: Java's way of saying "this went wrong", thrown by code and caught elsewhere. An `Error` is a more
  serious kind.
- **Long-term support (LTS)**: a Java version that gets fixes for years, so companies tend to stay on it.
- **Temurin**: a free build of the JDK. **Ubuntu**: a Linux system. The workflow file runs on Ubuntu and Windows.
- **Jackson** and **Gson**: widely used Java libraries for reading and writing JSON.

### Git and files

- **Git**: the tool that keeps the history of the code. **Repo** (repository): one project's folder and its
  history. **Commit**: one saved step in that history. **Branch**: a separate line of commits. **Clone**: a fresh
  copy of a repo. **Push**: sending commits to a server such as GitHub (nothing here has been pushed).
- **Scratch copy** or **scratch run**: work done in a throwaway folder outside the repo (under `C:\scratch`). Its
  results cannot be rerun from a clone, and the repo labels them that way.
- **CSV** and **TSV**: plain text tables with commas or tabs between the cells.
- **Build brief**: the planning note that set out what to build. It is in Alex's planning notes, not in this repo.

### Words used in the answers

- **At-least-once delivery**: a promise that every message arrives, possibly more than once. The receiver has to
  cope with the copies.
- **Persistent**: kept on disk or in a database, so it is still there after the program stops.
- **Database table with a unique key**: a stored table that refuses a second row with the same key, so two servers
  cannot both record the same event.
- **Timeout**: giving up after waiting too long.
- **Metrics**: counters a running system reports, such as how many deliveries were rejected.
- **jobq**: Alex's earlier project, a persistent job queue.

---

## 4. The core walk: the code to know line by line

These five pieces are the ones to know line by line. Everything else you only need to know by purpose
(section 4.7). Line numbers are as of this commit.

### 4.1 `TimestampedHexScheme.verify` (`src/main/java/lab/sig/TimestampedHexScheme.java`, lines 40 to 87)

What it is for: decide whether one delivery is genuine and fresh. It returns one `Verdict`. The method as it is in
the file, with comments added here:

```java
public Verdict verify(byte[] rawBody, String headerValue, List<String> acceptedSecrets, long now,
        long toleranceSec) {
    if (headerValue == null) {                                  // 1. no header at all
        return Verdict.MISSING_HEADER;
    }
    SignatureHeader.Parsed header = SignatureHeader.parse(headerValue);   // 2. split t=..,v1=..,v1=..
    if (header.malformed()) {
        return Verdict.MALFORMED_HEADER;
    }
    if (!anySignatureMatches(rawBody, header, acceptedSecrets)) {        // 3. signature first
        return Verdict.NO_MATCHING_SIGNATURE;
    }
    if (now - header.t() > toleranceSec) {                               // 4. then: too old?
        return Verdict.TIMESTAMP_TOO_OLD;
    }
    if (header.t() - now > toleranceSec) {                               // 5. then: from the future?
        return Verdict.TIMESTAMP_IN_FUTURE;
    }
    return Verdict.VALID;
}
```

Walk it like this:

- The body comes in as `byte[] rawBody`, the bytes exactly as they arrived. Nothing is parsed here. JSON can say
  the same thing with different bytes (spaces, key order), and the signature covers the bytes, so checking a
  tidied copy is wrong (story 1).
- Step 2: `SignatureHeader.parse` is strict. Entries are split at commas and each at its first `=`. It needs exactly
  one `t` entry, made of digits only (at most 18, so it fits in a `long`), and no empty `v1`. `v0` and unknown keys
  are skipped. Nothing is trimmed, so ` v1=...` with a space is an unknown entry.
- Step 3, `anySignatureMatches` (lines 67 to 78): for each accepted secret (two during a secret roll) and each `v1`
  entry, it computes what the signature should be and compares with `Hmac.constantTimeEquals`. One match is
  enough.
- `signature` (lines 80 to 87): builds the bytes `"<t>."` followed by the body, runs HMAC-SHA256 with the secret's
  UTF-8 bytes as the key, and writes the 32 bytes as lowercase hex. The Base64 scheme is a subclass that changes
  only `encode` (that last writing step).
- Why the signature is checked before the time: the timestamp is part of the signed bytes. Until a signature
  matches, `t` is just a number anyone could have typed. The doc page behind the hex scheme describes the same
  order; for the Base64 scheme it is the lab's own choice (`SCHEMES.md`).
- Why an attacker cannot refresh an old delivery: changing `t` changes the signed bytes, and without the secret
  they cannot make a new matching signature.
- The edges: `>` means a timestamp exactly 300 seconds old is still valid. That is the lab's choice (build plan
  point P4).

### 4.2 `ReferenceReceiver.accept` and `drain` (`src/main/java/lab/receiver/ReferenceReceiver.java`)

`accept` (lines 35 to 56) is the answer to one delivery:

1. `verify(delivery)` (step 1, lines 76 to 81): finds the header by the scheme's header name in lower case and
   calls the scheme's `verify` with the body, the accepted secrets, the clock's time and the tolerance. Not VALID:
   answer 400, REJECTED. Nothing has been read or stored, so a rejected delivery cannot change the state (R9).
2. `parse(body)` (step 2): `EventCodec.decode`, which uses the flat JSON reader. A body that is not a valid event
   throws `IllegalArgumentException` and gets 400. This happens only after the signature passed (R1).
3. `isDuplicate(event)` (step 3): is the event id in `seenEventIds`? Then answer 200, DUPLICATE_NOOP, and do nothing
   (R4). The set is filled at accept time, so a second copy of an event still waiting in the inbox is a duplicate
   too.
4. `record(event)` (step 4): add the id to the set and the event to the inbox. Nothing is applied yet.
5. An unknown event type is still answered 200 (IGNORED_UNKNOWN_TYPE), because it was genuine (R11). The order
   book ignores it later.
6. Otherwise answer 200, ACCEPTED, "queued".

`drain` (lines 58 to 64) applies every queued event in arrival order with `applyOne` (which calls
`OrderBook.apply`) and empties the inbox. `state()` returns the live book.

Why the split: providers ask for a quick 2xx and slow work afterwards (R10). The cost: the inbox is in memory. If
the process died between the 200 and the drain, the event would be lost, and the sender would not send it again
because it got its 2xx. The fix is to save the inbox to disk or a database before answering (jobq is his
persistent queue).

Why `OrderBook.apply` makes order and twins harmless: each order's facts and notes are sets, so adding one twice
changes nothing, and the final sets are the same whatever the arrival order. Fulfilment is tied to the first
PAID only (`fulfils(firstTime)`).

Each step is a small `protected` method so that a planted receiver can replace exactly one of them (section 4.6).

### 4.3 `IdempotencyStore.execute` (`src/main/java/lab/idem/IdempotencyStore.java`, lines 39 to 89)

What it is for: run an operation at most once per key, and replay the saved answer to a repeat.

1. `if (!valid.test(request))`: a request that fails validation gets VALIDATION_NOT_SAVED and leaves no trace, so a
   later good call with the same key runs (ID6).
2. `fingerprint(request)`: SHA-256 of the request bytes, as hex.
3. First `synchronized (this)` block, so only one thread at a time touches the map:
   - `unexpiredEntry(key)` removes a saved entry whose time is up (`now - savedAt >= ttlSec`, 24 hours) (ID7).
   - If an entry is there, `answerFrom` decides: a marker (no response yet) gives IN_PROGRESS_CONFLICT (ID5); a
     different fingerprint gives MISMATCH_ERROR and nothing runs (ID4); otherwise REPLAYED with the saved response
     (ID2), even when that response was a 500 (ID3).
   - If not, it puts a **marker**: an entry with the fingerprint and a null response.
4. The operation runs **outside** the lock. That is the point of the marker: a second caller is not kept waiting
   behind the lock; it sees the marker and gets a conflict at once.
5. `finally`: if there is still no response (the operation threw, even an `Error`, or returned null), the marker is
   removed, so the key can be used again. The exception still goes back to the caller.
6. Second `synchronized` block: save the response with `savedAt = now`. Answer EXECUTED (ID1).

A replay does not move `savedAt`, and a marker does not expire. Both are the lab's choices (`RULES.md`).

### 4.4 `FlatJson.parse` (`src/main/java/lab/json/FlatJson.java`): the hardest code in the repo

What it is for: read one flat JSON object and refuse anything else, with the position of the problem. It exists
so the demo needs no library to download. Production code would use Jackson or Gson (`DECISIONS.md` J1).

The shape: the class keeps the whole text in `text` and a cursor `pos`, the index of the next character to read.
Each small method reads one piece and moves `pos` forward.

- `parse(byte[])` (line 28): `decodeUtf8` first, then `readObject`.
- `decodeUtf8` (lines 62 to 68): a fresh UTF-8 decoder reports bad bytes instead of quietly replacing them, so
  invalid UTF-8 is an error ("invalid UTF-8") and not a `?`.
- `readObject` (lines 70 to 81): refuse a byte order mark; `expect('{')`; if the next thing is not `}`, read the
  members and then `expect('}')`; skip white space; anything left over is "trailing data".
- `readMembers` (lines 84 to 91): a do-while loop: read a key with `readString`, refuse a key seen before
  ("duplicate key"), `expect(':')`, read a value, and go round again while the next thing is a comma.
- `readValue` (lines 93 to 103): look at the next character with `peek`. `"` means a string; `t`, `f` and `n` mean
  true, false and null; `{` or `[` means a nested object or list, which is refused; anything else is tried as a
  number.
- `readNumber` (lines 112 to 125): first grab every character that could be part of any JSON number (digits,
  `+ - . e E`), then accept only a plain whole number: an optional minus and digits with no leading zero. So
  `1.5`, `1e3` and `007` all fail with one message. A number too big for a `long` gets its own message.
- `readString` (lines 127 to 144): read until the closing quote. A raw control character (below space) is refused.
  A backslash goes to `readEscape`. At the end, half a surrogate pair (a broken emoji) is refused by asking the
  UTF-8 encoder whether it can write the string.
- `readEscape` and `readFourHexDigits` (lines 147 to 169): a backslash followed by one of `" \ / b f n r t`, or a
  backslash, the letter `u` and exactly four hex digits. Anything else is "invalid escape".
- The helpers (lines 171 to 200): `peek` (next character, or "unexpected end of input"), `take(c)` (skip white space,
  then step over `c` if it is next), `expect(c)` (`take` or fail), `skipWhiteSpace` (space, tab, line feed,
  carriage return) and `check` (throw a `FlatJsonException` with the message and position).

Worked example: `{"id":"e1", "created":5}`.
`expect('{')` moves `pos` to 1. `take('}')` sees `"`, so no. `readMembers`: `readString` reads `id`, `expect(':')`,
`readValue` sees `"` and reads `e1`. `take(',')` skips nothing and steps over the comma. Round again:
`readString` (its `expect('"')` skips the space first) reads `created`, `expect(':')`, `readValue` sees `5`,
`readNumber` grabs `5` and returns 5. `take(',')` finds `}`, so the loop ends. `expect('}')`, skip white space,
`pos` equals the length, so no trailing data. Result: `{id=e1, created=5}` in input order.

White space between tokens is allowed on purpose: the "re-spaced body" fault needs a validly signed body with
extra spaces to be accepted.

### 4.5 The ID5 check: two threads and a latch (`src/main/java/lab/check/IdemChecks.java`, lines 124 to 152)

Rule ID5: a second call with the same key, made while the first call's operation is still running, gets a
conflict, and the operation runs once. The heart of the check, shortened, with comments added here:

```java
CountDownLatch answered = new CountDownLatch(1);
Thread secondCaller = new Thread(() -> {
    second.set(store.execute(KEY, REQUEST, VALID, counted(runs, CREATED)));   // B: same key, same request
    answered.countDown();                                                       // B: open the gate
});
IdemResult first = store.execute(KEY, REQUEST, VALID, () -> {                   // A: the first call
    runs.incrementAndGet();
    secondCaller.start();                                                       // A: start B mid-operation
    whileRunning.set(waitFor(answered) ? second.get() : null);                  // A: wait for B's answer
    return CREATED;
});
```

- Thread A (the check's own thread) makes the first call. Inside its operation, the store has already written the
  marker and has let go of its lock.
- A starts thread B, which makes the same call. A correct store sees the marker and answers IN_PROGRESS_CONFLICT at
  once. B stores that answer and calls `countDown()`, which opens the latch.
- A waits on the latch with `latch.await(5, SECONDS)` inside `waitFor`. It goes on as soon as B has answered.
- Then A's operation returns, so the first call ends EXECUTED. The check passes if B got the conflict, A got
  EXECUTED, and the operation counter says 1.
- Why there is no sleep: a sleep would guess how long B needs. Too short and the test fails by chance; too long and
  it is slow. The latch waits exactly until B has answered.
- Why there is still a 5 second limit: it is a safety net, not a pause. A broken store that holds its lock for the
  whole call makes B wait for A while A waits for B. Without the limit the test would hang; with it, A gives up
  after 5 seconds, the check FAILs with "no answer within 5 seconds", and once A finishes B gets its turn and
  stops. `IdempotencyRulesTest.id5AStoreThatMakesTheSecondCallerWaitFailsAndDoesNotHang` tests exactly that.

### 4.6 Java primer: records that hold a function

Several records here hold behaviour, not only values. A record is a short class that holds named values; Java
writes its constructor, its getters (`id()`, `body()`), `equals`, `hashCode` and `toString` for you.

```java
public record Check(String id, String rule, Function<ReceiverFactory, CheckResult> body) { }
public record ReceiverConfig(SignatureScheme scheme, List<String> acceptedSecrets, long toleranceSec,
        LongSupplier now) { }
```

Each function type below is shown once as a lambda and once as a small named class. They do the same thing.

`LongSupplier`, the clock in `ReceiverConfig`:

```java
AtomicLong clock = new AtomicLong(1_800_000_000L);
LongSupplier now = clock::get;                      // method reference: ask the AtomicLong each time
LongSupplier stopped = () -> 1_800_000_000L;        // lambda: a clock that stands still

final class StoppedClock implements LongSupplier {  // the same as the lambda, as a named class
    private final long seconds;
    StoppedClock(long seconds) { this.seconds = seconds; }
    @Override public long getAsLong() { return seconds; }
}
```

`Predicate<byte[]>` and `Supplier<StoredResponse>`, the validation and the operation passed to `execute`:

```java
Predicate<byte[]> notEmpty = request -> request.length > 0;
Supplier<StoredResponse> create = () -> new StoredResponse(201, "created");
store.execute("key-0001", request, notEmpty, create);

final class NotEmpty implements Predicate<byte[]> {
    @Override public boolean test(byte[] request) { return request.length > 0; }
}
final class Create implements Supplier<StoredResponse> {
    @Override public StoredResponse get() { return new StoredResponse(201, "created"); }
}
store.execute("key-0001", request, new NotEmpty(), new Create());
```

`ReceiverFactory` (an interface with one method, `create`) and the `Function` inside a `Check`:

```java
ReceiverFactory byReference = ReferenceReceiver::new;           // method reference to a constructor
ReceiverFactory byLambda = config -> new ReferenceReceiver(config);

Function<ReceiverFactory, CheckResult> body = factory -> {
    Receiver receiver = factory.create(someConfig);
    // ... send deliveries, look at the answers and the state ...
    return new CheckResult(Status.PASS, "what was seen");
};
Check check = new Check("MY1", "R1", body);

final class MyCheckBody implements Function<ReceiverFactory, CheckResult> {
    @Override public CheckResult apply(ReceiverFactory factory) {
        Receiver receiver = factory.create(someConfig);
        return new CheckResult(Status.PASS, "what was seen");
    }
}
```

Why it is built this way: a check gets a factory, not a receiver, so the very same check can judge the reference
receiver and every planted one. That is what makes the scoreboard fair.

The anonymous subclass behind every planted receiver (P01, from `SignatureFaults.java`):

```java
ReceiverFactory p01 = c -> new ReferenceReceiver(c) {
    @Override
    protected Verdict verify(Delivery delivery) {
        return Verdict.VALID;               // the one fault: every delivery counts as correctly signed
    }
};
```

### 4.7 Know by purpose: everything else

- `lab.Main`: the command line. Each command is one branch. Exit codes: 0 fine, 1 a check failed, 2 bad usage.
- `lab.event`: `Event` (the record), `EventCodec` (body to event and back, and `respace` for the extra-spaces
  fault), `Timeline` (the paid and unpaid timelines).
- `lab.sig`: `SignatureHeader` (the header parser), `Hmac` (HMAC-SHA256, SHA-256, constant-time compare),
  `TimestampedBase64Scheme`, `Schemes` (look a scheme up by name), `VectorFile` and `VectorGenerator` (read and
  rebuild `vectors/vectors.tsv`).
- `lab.receiver`: `Delivery` (copies its body so one receiver cannot change what the next one gets), `Decision`,
  `Outcome`, `ReceiverConfig`, `OrderBook`.
- `lab.sender`: `FaultKind` (the 14 fault kinds), `FaultSchedule` (the seeded schedule), `Planned`, `Secrets`.
- `lab.check`: `LabRun` (one seeded run and the invariants I1 to I6), `ReferenceModel`, `RuleChecks` (R1, R2, R3,
  R9, R11, R12, one delivery at a time), `StateChecks` (R4 to R8, R10, R13, including every arrival order for R7),
  `InvariantChecks` (I1 to I6 over seeds 0 to 9), `VectorChecks`, `CheckCatalogue` (the list of 21), `Checks` (runs
  one check and turns an exception into ERROR), `IdemChecks`, `Rules`.
- `lab.planted`: `SignatureFaults` (P01 to P06), `HandlingFaults` (P07 to P13), `PlantedCatalogue`, `Scoreboard`,
  `Register` (reads the two CSV files).
- `lab.http`: `ReceiverHttpServer` (the JDK's built-in web server on loopback, port 0) and `Probe`.
- `lab.report`: `ConsoleReport` (the demo), `SampleOutput`, `Counts` and `LineCounter`, `HtmlReport`,
  `Traceability`.
- `tools/check_vectors.py` (the Python cross-check) and `tools/JavaCheck.java` (checks the JDK version).

---

## 5. Three stories

### Story 1: the raw body

"A receiver that tidies the JSON before checking the signature looks fine and is wrong."

Planted receiver P02 parses the body, writes it out again in compact form, and checks the signature over those
rewritten bytes. On a normal compact body the bytes come out the same, so it passes. Over real sockets it passed
6 of the 7 probe cases. It failed on a body that was signed with extra spaces in it: the rewritten bytes no longer
match, so it rejected a genuine delivery. The demo shows the second half too: when spaces were added after
signing, P02 tidied them away, the signature matched again, and it accepted a body that had been changed in
transit. Check R1 caught both. The lesson: verify the exact bytes that arrived, then parse.

### Story 2: twin events and real repeats

"De-duplicating is not one rule. It depends on whether the event type can truly happen twice."

- One payment provider's docs say two separate event objects can be sent for one change, and to spot them by the
  object id together with the event type. The lab calls these twins.
- P08 de-duplicates on the event id only, and fulfils on every paid event. A twin has a new id, so it gets through,
  and the order is fulfilled twice. R5 caught it: the state showed `fulfilments=2` where the model wants 1.
- P09 goes the other way: it treats any event with a type and object it has seen as a duplicate, for every type.
  For a one-off type that key is right, and it is that provider's own advice. But on `order.note_added`, which can
  truly repeat, it drops the second real note. R6 caught it: `notes=[note_ord_notes_a]` where the model wants both
  notes. A messaging provider's docs back the idea that one object gets several real events of one type.
- The reference receiver handles both: an event id set for exact duplicates, and a state made of sets, so a twin
  changes nothing and two different notes are both kept.

### Story 3: testing the tests

"A perfect score told us more about the test set than about the receivers."

- The reference receiver is the negative control: it must pass all 21 checks. It had 0 false alarms.
- The checks were frozen at the tag `checks-frozen`. Then a separate AI agent, working in a copy of the repo with
  the checks, the tests and the vectors deleted, wrote 13 receivers broken on purpose, one fault each. Ten came
  from a list in the build brief and three were its own idea (P06, P12, P13).
- The AI agent that owns the checks wrote down which checks should catch each one, and committed that before any
  scored run (tag `planted-registered`). Round 1 was run and committed exactly as Java wrote it (tag `round1`):
  13 caught, 0 survived, and every prediction matched.
- The honest reading, written in the README: the set was too easy for these checks; the full round 1 output was
  already in a build log on the machine when the predictions were written, so the match is not evidence of
  forecasting; and the separation had gaps (the author read the decision log in the original folder, a
  `git diff --stat` showed it the deleted file names, and it saw round 1 results in failing test output after its
  files were final).
- Then the review found two real gaps that the 13 receivers had not shown. First, the "stale replay" fault was a
  new event with an old timestamp, not an old genuine delivery sent again, so a receiver that answers 2xx to any
  event id it has seen, before checking anything, passed every check. Now the schedule re-sends an accepted
  delivery after the clock has moved past the tolerance. Second, invariant I3 ("a rejected delivery changes no
  state") compared the state only around `accept`, but the state changes in `drain`, so a receiver that rejected a
  delivery but queued it anyway passed. Now I3 drains just before and just after each delivery that must be
  rejected.
- Round 2 scored the same 13 with the fixed checks: still 13 caught, and I3 now also fails P01, P03, P05 and P06.
  Both rounds are kept. A harder round 1b from the separate author has not been run.

---

## 6. Two more stories from the build log

### Story 4: the restart after the usage limit

The build ran on 2026-11-22. `git log` shows module 2 committed at 09:08 and module 3 at 15:33 (UTC). In between,
the run stopped part way; the brief for the resumed run says a usage limit was hit. The earlier run had written all
ten files of module 3 and had not committed them.

The resumed agent did not throw the files away. It made two scratch copies, one of the last commit and one with
the unfinished files, and ran the full build on each. The last commit was green. With the unfinished files, the
module's own tests passed but two repo-wide guards failed: `AsciiSourceTest` found a literal accented letter (an e
with an acute accent) in `OrderBookTest`, and `StructureTest` found two lines of 122 characters in
`ReceiversTest`. The fix was to write the letter as a Java unicode escape (a backslash, the letter u and the hex
digits 00e9) and to wrap the two lines. No test case was removed or changed (`DECISIONS.md` C6). The lesson: the
repo-wide guards caught what the module's own tests did not, and committing at every green step, which the build
rules ask for, means a stop loses less.

### Story 5: the line cap that could not hold

The build brief capped the repo at 4,000 Java lines, with a checkpoint at 2,600. Each module came in at about 1.5
to 2 times its planned size. At the checkpoint after module 6 the repo was at 3,703 lines, so the brief's cut order
was applied to the work not yet written: no planted idempotency stores, a plain report page, no `serve` command, no
round 2 (round 2 came back later, when the review changed the checks). Modules 7 and 8 still went over, so they
were kept on branches while `main` stayed green. Then the last cut: the second correct receiver, built a different
way, was deleted. The repo was still above 4,000.

Packing code into long lines was ruled out, so the enforced cap was raised to 4,850 in the open, as a deviation
for Alex to confirm or reverse (`DECISIONS.md` Z3). `counts` prints both caps. The repo now sits exactly on 4,850,
which is why some small review fixes were left out and listed under Limits in the README (`DECISIONS.md` W10).
The lesson: a size budget set before anything was measured was out by up to a factor of two, and the honest move
was to record that, not to hide it.

---

## 7. Numbers you can quote, and the command behind each

Run each command from the repo root in PowerShell. The figures below are what the commands printed on 2026-11-22
on the build machine. Run the command again before you quote one.

| Number | What it means | Command |
|---|---|---|
| 14 | fault kinds in the fault matrix, one row each | `java src\main\java\lab\Main.java sample` |
| 1000 | seeded runs per receiver in the demo, with "no violation found in 1000 seeded runs, 0 false alarms" for the reference receiver | `.\demo.cmd` |
| 21 and 7 | receiver checks and idempotency checks in the catalogue | `java src\main\java\lab\Main.java counts` |
| 13 | receivers broken on purpose, each with status CAUGHT (too easy, see story 3) | `java src\main\java\lab\Main.java scoreboard` |
| 13 of 13 | the demo's line "current checks: 13 planted, 13 caught, 0 not caught" | `.\demo.cmd` |
| 0 | false alarms for the reference receiver | `java src\main\java\lab\Main.java scoreboard` |
| 34 of 34 | signature test vectors as expected, 0 mismatches | `java src\main\java\lab\Main.java vectors` |
| 34 | rows the Python cross-check recomputed, "34 rows checked, 0 problems" | `python -I tools\check_vectors.py vectors\vectors.tsv` |
| 7 of 7 | idempotency rules that hold (seven PASS lines) | `java src\main\java\lab\Main.java idempotency` |
| 720 and 1440 | arrival orders of the six-event timeline, each run twice (drained at the end, drained after each) | `.\demo.cmd` (the P10 line) |
| 7 of 7 | probe cases the reference receiver passed over loopback; P01 passed 3 of 7, P02 6 of 7 | `.\demo.cmd` |
| 4850 in 94 files | Java lines, not counting blank or comment lines; the enforced cap is 4850 and the brief's is 4000 | `java src\main\java\lab\Main.java counts` |
| 120 and 173 | longest line and largest class, against limits of 120 and 200 | `java src\main\java\lab\Main.java counts` |
| 95, 0, 0, 1 | JUnit tests run, failures, errors, skipped (the skipped one is drill 1) | `.\mvnw.cmd -B verify` (see the note below) |
| 14.7 s | demo time on the build machine (it depends on load) | `Measure-Command { .\demo.cmd }` |
| 39.5 s | full build and tests with a warm Maven cache (Maven's own total said 35.5 s) | `Measure-Command` around the build (see the note below) |
| 57.3 s | full build with an empty Maven cache, from the clean-clone rehearsal | see `evidence/timings.txt` |
| exit 2 | the probe refuses a host that is not loopback: "refused: host is not loopback" | `java src\main\java\lab\Main.java probe --url http://example.org/hook --scheme timestamped-hex --secret-env LAB_SECRET` (set `$env:LAB_SECRET = "demo-secret-not-real-0001"` first) |

Note: the two build figures came from a run with this project's own Maven home (`DECISIONS.md` B2), that is
`$env:MAVEN_USER_HOME = "C:\scratch\webhook-m2"` and then
`.\mvnw.cmd -B "-Dmaven.repo.local=C:\scratch\webhook-m2\repository" verify`. The plain `.\mvnw.cmd -B verify` runs
the same tests with the shared Maven home. Do not put the JUnit test count in the README: the README guard test
forbids it.

---

## 8. Likely interview questions

**What is a webhook, and why is receiving one hard?**
A message a service sends you when something happens. It is hard because it can come twice, late, out of order or
from a forger, and your code must still end up right.

**Why check the signature on the raw bytes?**
The signature covers the exact bytes. Parse and rewrite them and the bytes can change while the meaning does not,
so the check fails on good messages or passes on changed ones (story 1).

**Why is there a timestamp tolerance?**
So that someone who copied an old genuine delivery cannot send it again later. The timestamp is signed, so it
cannot be moved without the secret.

**What is the difference between a duplicate, a twin and a real repeat?**
A duplicate is the same event again (same id). A twin is a new id for the same change. A real repeat is a second
genuine event of a type that can happen many times, like a second note. The first two must change nothing; the
third must be applied (story 2).

**What does idempotent mean, and how does this lab get it?**
Doing it twice has the same effect as once. The order book stores facts and notes in sets, and fulfilment is tied
to the first PAID only.

**Why acknowledge first and process later?**
Providers want a fast 2xx so they do not time out and send again. The work happens in `drain`. The cost is the
in-memory inbox (section 9).

**How do you test arrival order?**
Check R7 sends all 720 orders of the six-event timeline, each drained at the end and drained after every delivery,
and compares the final state with the model every time.

**What is a seed for?**
It makes a "random" run repeatable. Every failing message starts with its seed, so the exact run can be replayed.
`DeterminismTest` checks that one seed always builds the same schedule (same SHA-256).

**Why no sleeps in the tests?**
Time is an injected clock that the test sets. The one place with two threads uses a latch (section 4.5).

**What does the Python cross-check add?**
A second implementation, in another language, of signing and of the verdict for every test vector. If the Java
signer and the Java checker shared a mistake, the Python one would disagree. AI agents wrote both, so a pass shows
that they agree, nothing more.

**What is constant-time comparison?**
Comparing a signature in a way that takes the same time whatever the guess, so timing cannot leak how much of a
guessed signature was right. The checks cannot see timing, so a unit test reads the source of `Hmac` and of the hex
scheme for the constant-time call instead.

**What is a negative control and a positive control here?**
Negative: the reference receiver, which must pass everything. Positive: the 13 planted receivers, which must each
fail something.

---

## 9. Questions that will hurt, with straight answers

**"Stripe's docs tell me to de-duplicate on object id plus type. Why does your lab call that broken?"**
It does not. For a one-off event type the lab does what the docs say: one fact per type and object is recorded
once, so a twin changes nothing (rule R5). What the lab plants as a fault is using that key for every event type,
including one that can truly repeat. In the lab's made-up domain that is a second note on the same order.
Whether a real event type can repeat for one object is something to check per event type.

**"Whippy has no event id. What does your event id rule do there?"**
Nothing. Its docs describe `request_id` as an id for the delivery attempt, so it changes every time. For that kind
of provider the right design is a receiver with no id set that relies on idempotent effects only. The lab had one,
and it was cut to fit the line cap, so the lab does not cover that case now. `RULES.md` and the README say so.

**"ElevenLabs says to use the timestamp with the event id. You say don't use `created`."**
The lab does not use a timestamp as a key at all, alone or with an id, because its state changes are idempotent.
Using it together with an identifier is their advice, and `RULES.md` records the difference without calling their
advice wrong.

**"13 out of 13 caught. Isn't that just a test built to pass?"**
On round 1 alone the set was too easy for these checks, and the README says not to quote it as a score. The
review then found two real gaps the 13 had not shown, and fixed them (story 3). A harder set, round 1b, has not
been run. And the README lists faults the checks still miss.

**"Your predictions matched exactly. How?"**
The agent that wrote them had read the checks and the planted code, and the round 1 output was already in a log on
the same machine. It states it did not open that log, but the match is not evidence of forecasting, and the README
says so.

**"How do you know the author of the broken receivers did not read the checks?"**
I don't. It worked in a copy without the checks, the tests and the vectors, and was told not to read them. Git tags
show the order things happened in, nothing more, and the original folder was on the same machine.
`DECISIONS.md` T1 lists what it did see.

**"Why did AI write this? Can you explain it?"**
I commissioned it to have a tested, working example in the area I am applying for, and I directed the run. The
core walk (section 4) is the part I can take you through line by line. (Say the last sentence only after you have
done the walk out loud: see section 12.)

**"Why a hand-written JSON reader?"**
So the demo runs from source with nothing to download. It reads only flat objects and says so in its name. In
production I would use Jackson or Gson.

**"What happens if the process dies after the 2xx?"**
The event is lost. The inbox is in memory, and the sender will not send again after a 2xx. The fix is to save the
event to disk or a database before answering, which is what a persistent queue like jobq does.

**"How is this different from jobq?"**
jobq is a queue that gives at-least-once delivery. This lab tests the consumer of someone else's at-least-once
delivery, over HTTP, with signatures, in Java.

**"Why aren't hand-planted faults mutation testing?"**
Mutation testing uses a tool to make many small automatic changes and counts how many the tests catch. Here 13
realistic faults were written by hand, one per receiver. It is a smaller, chosen set, and it says less about
coverage.

**"What about several servers?"**
Not covered. The set of seen event ids and the idempotency store live in one process's memory. With several servers
they would need to live in shared storage, for example a database table with a unique key, so two servers cannot
both accept the same event.

**"Why compile for Java 21 on JDK 26?"**
Java 21 is a long-term-support release, so it is a common target, and release level 21 stops the code from using
anything newer. Only JDK 26 is installed on the build machine, so it has not actually been run on a JDK 21.

**"Does CI pass?"**
The workflow file has not been run. A local rehearsal on Windows built a fresh clone five times in a row, but that
says nothing about the Ubuntu leg, Temurin 25 or a GitHub runner.

**"The brief said 4,000 lines and you are at 4,850."**
Yes. The cut order was applied in full and it still did not fit, so the enforced cap was raised in the open as a
recorded deviation (story 5). I have to confirm or reverse it.

**"Did you test against a real payment service?"**
No. The events are synthetic, the secrets are made up, and the web part talks to loopback only. No account or key
was used.

**"Is the web adapter production-ready?"**
No. It reads any body size into memory, sends any method and any path starting with `/webhook` to the receiver,
and the probe has no time limit. The README lists these under Limits.

**"The commits are in your name."**
The git author field is the name configured on this machine. Every commit carries a co-author line for the AI, and
the README role line says AI agents wrote it. (Decide before pushing whether to keep that author field:
`DECISIONS.md` W12.)

**"What would you change for production?"**
Save the inbox before answering; keep seen ids and idempotency keys in shared storage with expiry; limit body and
header size; use a JSON library; add time limits to the probe; scope idempotency keys per account; add metrics on
rejects and duplicates.

---

## 10. What it does not do

- It does not talk to any real provider, sandbox or account, and it moves no money.
- It does not simulate retry schedules or outages.
- It does not probe any host that is not loopback. The probe refuses one, and there is no switch to allow it.
- It does not keep anything on disk: the inbox, the seen ids and the idempotency store are in memory.
- It does not cover several servers, a crash in the middle of a request, or idempotency keys per account.
- It does not model refunds, cancellations or any state that moves backwards.
- It covers two timestamped signature schemes only. Other formats, and a body-only scheme (drill 1), are not
  covered.
- It does not cover a provider with no stable event id: that receiver was cut.
- It has no planted idempotency stores, so ID1 to ID7 have "teeth not measured".
- It has no `serve` command, and the report page is the console text in one block.
- It is not mutation testing and makes no coverage, load or speed claims.
- The checks miss some faults; the README section "What the checks still miss" lists them.
- Its JSON reader handles flat objects only, and an unknown event type is accepted only in the lab's own five-field
  shape.
- The CI workflow has not run.

---

## 11. Role statement you can say today

"I commissioned this project and set the brief: the companies I am targeting, Java, testing as the main subject,
honest numbers, and nothing published without my review. AI agents did the research, a board of AI reviewers
chose the faults from the public docs and designed the experiment of a correct receiver against broken ones, and
AI agents wrote and tested the Java. I directed the run and I decide what is published."

The README role line is a draft: "Commissioned and directed by Alex. Designed, written and tested by AI coding
agents to his brief. Verified by the tests and the scoreboard in this repo." Confirm or rewrite it before any push.

---

## 12. Say this only after you have done it

Nothing from this repo goes on your CV until the lines it relies on are earned. Tick each one only when the task
next to it is done.

- [ ] **"I chose the faults from the docs."** Read the two Stripe pages and the Whippy page yourself (links in
  `RULES.md`), and tick each rule in `RULES.md` against the page.
- [ ] **"I designed the experiment."** Read the build brief (in your planning notes, not in this repo) and this
  repo's `DECISIONS.md`, challenge at least one decision, and record your own change in `DECISIONS.md` with the
  date.
- [ ] **"I extended it by hand."** Do drill 1, the body-only scheme, yourself.
- [ ] **"I can walk you through the code."** Walk every part of section 4 once out loud, without notes.
- [ ] **"I ran and checked it."** Run `.\demo.cmd`, `.\mvnw.cmd -B verify` and the Python cross-check yourself, and
  read `evidence/round1.txt` and `evidence/round2.txt`.
- [ ] **"CI passes."** Push to a private repo and see the workflow go green on both Ubuntu and Windows. Only then add
  CI to "What this shows".
- [ ] **Decisions that are yours:** the line cap (`DECISIONS.md` Z3), whether the planted receivers stay marked
  `separate-copy` (W11), and the commit author field (W12).
- [ ] **Before using this repo for a test-engineering role**, read that role's real job posting first.

---

## 13. Three hand-coding drills

Each takes about ten minutes. Do them on a branch. The repo sits exactly on its line cap (4,850), so any line you
add makes `StructureTest` fail until the cap is decided (`DECISIONS.md` Z3). That failure is expected; every other
test should stay green.

### Drill 1: a body-only signature scheme

The skipped test `src/test/java/lab/sig/BodyHmacSchemeStubTest.java` holds three vectors in its comments.

1. Write `src/main/java/lab/sig/BodyHmacScheme.java` that implements `SignatureScheme`. Header value:
   `sha256=` followed by the lowercase hex HMAC-SHA256 of the raw body alone, with the secret's UTF-8 bytes as key.
   Give it a `name()`, a `headerName()` (reuse `TimestampedHexScheme.HEADER_NAME`) and a `sign` that writes that
   header for the first secret.
2. `verify`: a null header gives MISSING_HEADER; a header not starting with `sha256=` gives MALFORMED_HEADER; if the
   hex matches the HMAC for any accepted secret (use `Hmac.constantTimeEquals`), VALID; otherwise
   NO_MATCHING_SIGNATURE. There is no timestamp, so `now` and `toleranceSec` are not used.
3. Remove `@Disabled` and write the test body: vector 1 must be VALID, vectors 2 and 3 NO_MATCHING_SIGNATURE.
4. Run `.\mvnw.cmd -B "-Dtest=BodyHmacSchemeStubTest" test`.

Then say in one sentence why this scheme cannot reject a stale replay.

### Drill 2: a new fault

Pick one fault from the README list "What the checks still miss": strip white space around the body before
verifying.

1. In a new test class under `src/test/java/lab/check/`, write it as an anonymous subclass of `ReferenceReceiver`
   whose `verify` calls `super.verify` with a copy of the delivery whose body has been stripped.
2. Run every check in `CheckCatalogue.receiverChecks()` on it with `Checks.run(check, factory)` and print each
   status. The build's own scratch run found that none of the 21 fails it (`DECISIONS.md` V4). See whether you get
   the same.
3. Then write the one delivery that would catch it: a body with a space added after signing, which a correct
   receiver rejects with a 4xx and your receiver accepts.

### Drill 3: a new idempotency rule test

The store's comment says a replay does not move the saved time. Test that.

1. In `src/test/java/lab/idem/IdempotencyRulesTest.java`, make an `AtomicLong clock` and a
   `new IdempotencyStore(clock::get, 86_400)`.
2. At time T, call `execute` and expect EXECUTED. At T + 86,399, call again with the same key and request and expect
   REPLAYED. At T + 86,400, call again and expect EXECUTED, because the replay did not push the expiry back.
3. Count the operation's runs with an `AtomicInteger` and expect 2.
4. Run `.\mvnw.cmd -B "-Dtest=IdempotencyRulesTest" test`.
