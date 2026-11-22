# Signature schemes

The lab knows two signature schemes. Each was built against one public documentation page. This file gives the
exact format of each, the page it was read from, the date it was read, and the points where the lab made its
own choice because the page is silent or says something different.

Built against the public API docs. Not affiliated with or endorsed by any provider. The rows below describe what
the pages say. They are not a claim about how any provider's systems behave. Class names, scheme names and the
header name in the code are generic lab names. Provider names appear in this file so that each format can be
traced to its page.

Read date for every page below: 2026-11-22.

## What the two schemes share

| Point | Value |
|---|---|
| Header value | `t=<timestamp>,v1=<signature>` with one more `,v1=<signature>` for each further secret |
| Timestamp | Whole seconds since the Unix epoch, written as plain decimal digits |
| Signed bytes | The timestamp digits, one dot, then the raw request body exactly as it arrived |
| Algorithm | HMAC with SHA-256 |
| Key | The UTF-8 bytes of the secret string (lab choice, plan point P5) |
| Header name in the lab | `X-Lab-Signature` for both schemes (a generic lab name, plan point P2) |
| Compare | Constant time, through `java.security.MessageDigest.isEqual` |

The two schemes differ only in how the 32 bytes of the HMAC are written as text.

## Scheme `timestamped-hex`

- Built against: Stripe webhooks, section on verifying signatures manually.
- URL: https://docs.stripe.com/webhooks
- Date read: 2026-11-22
- Re-verified tonight: yes
- Header name on that page: `Stripe-Signature`. The lab does not use this name in code.

| Point | What the page says (paraphrase) | What the lab does |
|---|---|---|
| Entries | The header holds comma-separated entries: a timestamp `t` and one or more signatures. Each element is split at `=` into a prefix and a value. | The same. An entry is split at its first `=`. |
| Signed text | The timestamp as a string, the character `.`, then the unmodified request body. | The same, on raw bytes. |
| Algorithm and key | HMAC with SHA-256, keyed with the endpoint's signing secret. | The same. The key is the UTF-8 bytes of a made-up secret. |
| Encoding | The example `v1` values on the page are 64 lowercase hex characters. The page does not name the encoding in words. | Lowercase hex. An upper case spelling does not match. |
| Several `v1` | `v1` may appear more than once while a secret is being rolled, one signature per active secret, and one valid `v1` is enough. | Any `v1` entry that matches any accepted secret is enough. |
| `v0` | A `v0` entry is sent for sandbox events and is not valid for verification. Code must ignore it. | Ignored. A header with the right signature under `v0` only gets NO_MATCHING_SIGNATURE. |
| Unknown entries | The page lists optional debug entries and says an integration "must accept unknown entries" and must not depend on the entry count or order. | Any key other than `t` and `v1` is ignored, in any position. |
| Order of the checks | Step 4 on the page compares the signatures first. If one matches, the timestamp difference is then computed and the request is rejected when it is outside the tolerance. | The same order. See "Verdict order" below. |
| Tolerance | The provider's libraries default to 5 minutes. A tolerance of 0 switches the recency check off in those libraries. | The tolerance is a parameter. The example config uses 300 seconds. The lab gives 0 no special meaning: with 0 the timestamp must equal the clock. |
| Raw body | Verification needs the raw body. Any change to it makes verification fail. | `verify` takes the bytes that arrived and does not parse them. |
| Compare | A constant-time string comparison. | `MessageDigest.isEqual` on the bytes of the two texts. |

## Scheme `timestamped-base64`

- Built against: Whippy webhooks, section "Verification".
- URL: https://docs.whippy.ai/docs/introduction
- Date read: 2026-11-22
- Re-verified tonight: yes
- Header name on that page: `X-Whippy-Signature`. The lab does not use this name in code.

| Point | What the page says (paraphrase) | What the lab does |
|---|---|---|
| Header format | The value has the form `t=<unix timestamp>,v1=<signature>`. `v1` is the scheme version and the page says there are no other schemes at present. | The same form. |
| Signed text | The timestamp and the encoded body with a dot between them. | The same, on raw bytes. |
| Body | The body is JSON that is not prettified. | The lab signs and verifies whatever bytes are sent, compact or not. |
| Algorithm and key | HMAC with SHA-256. The key is the API key of the developer application the endpoint belongs to. The page's Python sample turns the key into UTF-8 bytes. | The same algorithm. The key is the UTF-8 bytes of a made-up secret, not an API key. |
| Encoding | The result is "Base64-encoded without padding". | Base64 without padding. |
| Base64 alphabet | The prose does not name the alphabet. All three code samples call the standard Base64 encoder of their language (the one that uses `+` and `/`) and then remove the `=` characters. | The standard alphabet with `+` and `/`, from `java.util.Base64.getEncoder().withoutPadding()`. This is the lab's reading of the samples. |
| Tolerance | Not stated in the prose. The three samples use 300 seconds and reject when the absolute difference is greater than that, so a timestamp from the future is rejected as well. | The tolerance is a parameter. The example config uses 300 seconds. Old and future timestamps are both rejected. |
| Order of the checks | The samples check the timestamp first and compare the signature after it. | Lab design choice: the signature is matched first, as in the other scheme, so both schemes give the same verdict for the same fault. Each vector row carries one fault, so the order does not change any row's result. |
| Compare | The samples use the constant-time compare of their language. | `MessageDigest.isEqual`. |
| Several `v1`, `v0`, unknown entries | Not mentioned. The page documents one `v1` entry and nothing about rolling a key. | Lab design choice: the header parser is shared, so this scheme also accepts several `v1` entries and ignores `v0` and unknown entries. The rolled-secret, `v0` and unknown-entry vectors for this scheme test the lab's parser. They are not taken from this page. |

## Verdict order

`verify` returns the first of these that applies:

1. `MISSING_HEADER`: no header was sent.
2. `MALFORMED_HEADER`: the header cannot be read (rules below).
3. `NO_MATCHING_SIGNATURE`: no `v1` entry equals the signature that any accepted secret gives.
4. `TIMESTAMP_TOO_OLD`: `now - t` is greater than the tolerance.
5. `TIMESTAMP_IN_FUTURE`: `t - now` is greater than the tolerance.
6. `VALID`.

The signature is matched before the timestamp is judged. For `timestamped-hex` that is the order of the page's
own steps, as read on 2026-11-22. For `timestamped-base64` it is the lab's choice (see the table above).

## Tolerance edge

A timestamp exactly at the edge is VALID: with a tolerance of 300, a delivery signed 300 seconds ago passes and
one signed 301 seconds ago is TIMESTAMP_TOO_OLD. The same holds on the future side. This is the lab's choice
(plan point P4). The first page does not say which side the edge falls on. The samples on the second page use
"greater than" on the absolute difference, which gives the same edge.

## When a header is malformed

These rules are the lab's own. The pages describe well-formed headers only.

- Entries are separated by `,`. Each entry is split at its first `=` into a key and a value. Nothing is trimmed
  and keys are matched exactly, so ` v1=...` (with a leading space) and `V1=...` are unknown entries.
- Malformed: an entry with no `=` (an empty entry from a trailing or doubled comma included); no `t` entry;
  more than one `t` entry; a `t` value that is not `0` or a run of 1 to 18 digits without a leading zero;
  a `v1` entry with an empty value; an empty header.
- Not malformed: a header with a good `t` and no `v1` entry at all. It gets NO_MATCHING_SIGNATURE, which is
  also the verdict for a header that carries only `v0`.

## The vector file

`vectors/vectors.tsv` holds the signature test vectors. It was written once by the Java signer
(`lab.sig.VectorGenerator`), committed, and pinned: a JUnit test holds its SHA-256 and also checks that the
generator still writes the same bytes. `tools/check_vectors.py` is a cross-check of the file by a second
implementation in Python. Both were written by AI agents on the same night, so a pass shows that the two
implementations agree and nothing more than that.

Conventions:

- The file is ASCII. Cells are separated by one tab and every line ends with one line feed. The first line
  holds the column names. The file is marked `-text` in `.gitattributes`, so no checkout setting changes a byte.
- Columns, in order: `id`, `scheme`, `case`, `sign_secrets`, `sign_timestamp`, `signed_body_b64`,
  `delivered_body_b64`, `header`, `accept_secrets`, `now`, `tolerance`, `expect`.
- `sign_secrets` and `accept_secrets` hold one secret, or several separated by `|`. The header carries one
  `v1` entry per signing secret, in that order. All secrets are made-up strings.
- `signed_body_b64` is the body the sender signed. `delivered_body_b64` is the body the receiver gets. Both are
  Base64 with the standard alphabet and with padding. This is the encoding of the cell and has nothing to do
  with the `timestamped-base64` signature, which has no padding.
- Every body is a synthetic `order.paid` event written for this lab. Each row has an order of its own, except
  the `duplicate` row, which repeats the first row of its scheme.
- `header` is the exact header value. A cell that holds only `-` means that no header is sent.
- `sign_timestamp`, `now` and `tolerance` are whole seconds. `expect` is one of the six verdict names.
- Every row carries one fault or none, so the verdict does not depend on which check runs first.

The twelve cases:

| Case | What the row holds | Expect |
|---|---|---|
| `valid` | A correctly signed delivery. Three rows per scheme: inside the tolerance, exactly at the old edge, exactly at the future edge. | VALID |
| `tampered-body` | The delivered body is a different event from the signed one. | NO_MATCHING_SIGNATURE |
| `respaced-body` | The body has a space after each comma and colon. It was re-spaced first and then signed, and the same bytes are delivered. | VALID |
| `wrong-secret` | Signed with a secret the receiver does not accept. The timestamp is inside the tolerance. | NO_MATCHING_SIGNATURE |
| `stale` | Correctly signed, one second older than the tolerance allows. | TIMESTAMP_TOO_OLD |
| `future` | Correctly signed, one second further in the future than the tolerance allows. | TIMESTAMP_IN_FUTURE |
| `missing-header` | No header. | MISSING_HEADER |
| `malformed-header` | Three rows per scheme: `v1=<signature>` with no `t` entry, `t=soon,v1=<signature>`, and a good header followed by `,broken`. | MALFORMED_HEADER |
| `rolled-secret` | Signed with the previous and the current secret, so the header has two `v1` entries. Two rows per scheme: the receiver accepts only the current secret, or only the previous one. | VALID |
| `v0-only` | `t=<timestamp>,v0=<signature>`: the right signature, under `v0`, and no `v1` entry. | NO_MATCHING_SIGNATURE |
| `unknown-entries` | `t=<timestamp>,note=synthetic,v0=ignored,v1=<signature>,trace=1`. | VALID |
| `duplicate` | The same body and header as the first `valid` row, delivered again 120 seconds later, inside the tolerance. | VALID |

To rebuild the file from the repo root: `java src/main/java/lab/sig/VectorGenerator.java vectors/vectors.tsv`.
To cross-check it: `python -I tools/check_vectors.py vectors/vectors.tsv`.
