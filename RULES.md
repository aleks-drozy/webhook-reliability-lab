# Rules

Every rule the lab checks, the public doc page it was built against, the date the page was read, and the id
of its check. There are two groups: the receiver rules R1 to R13 and the idempotency rules ID1 to ID7.

Built against the public API docs. Not affiliated with or endorsed by any provider. Each row gives a paraphrase
of what a page says, with at most one short quoted phrase. The rows describe what the docs say. They are not a
claim about how any provider's systems behave.

Every page below was read on 2026-11-22.

## Sources

| Source | URL | Date read | Note |
|---|---|---|---|
| Stripe webhooks | https://docs.stripe.com/webhooks | 2026-11-22 | Also the page behind the `timestamped-hex` scheme in `SCHEMES.md`. |
| Stripe idempotent requests | https://docs.stripe.com/api/idempotent_requests | 2026-11-22 | The statements used here are the ones the page gives for API v1. |
| Whippy webhooks | https://docs.whippy.ai/docs/introduction | 2026-11-22 | Also the page behind the `timestamped-base64` scheme in `SCHEMES.md`. |
| ElevenLabs webhooks | https://elevenlabs.io/docs/eleven-api/resources/webhooks | 2026-11-22 | |
| Intercom, designing and using your APIs with data connectors | https://www.intercom.com/help/en/articles/10576235-designing-and-using-your-apis-with-data-connectors | 2026-11-22 | Final URL. The address in the research note, https://www.intercom.com/help/en/articles/10576235-designing-and-using-your-apis-with-actions, answers with a permanent redirect (301) to this one. |
| Amazon Builders' Library, making retries safe with idempotent APIs | https://aws.amazon.com/builders-library/making-retries-safe-with-idempotent-APIs/ | 2026-11-22 | The article text was readable tonight. |

## Receiver rules

The Check column gives the id of every check that tests the rule. Each rule has a check with its own id (build
plan point P12), in `lab.check.RuleChecks` and `lab.check.StateChecks`. The seeded invariant checks I1 to I6
(`lab.check.InvariantChecks`) and the vector checks VEC-HEX and VEC-B64 (`lab.check.VectorChecks`) each test
several rules at once. Each is listed under the one rule its `rule` field names. All of them are in
`lab.check.CheckCatalogue`. `java src/main/java/lab/Main.java vectors` prints the vector rows one by one.

| Id | Rule | What the page says (paraphrase) | URL | Date read | Check |
|---|---|---|---|---|---|
| R1 | Verify the signature on the raw request bytes before parsing anything. 4xx if it fails. | Verification needs the raw body of the request, and any change to the raw body makes verification fail. | https://docs.stripe.com/webhooks | 2026-11-22 | R1, I4, VEC-HEX, VEC-B64 |
| R2 | Reject a timestamp outside the tolerance, older or newer. 4xx. | Once a signature matches, compute the difference between the current time and the received timestamp, and reject the request when it is outside the tolerance. The libraries default to 5 minutes. The lab reads "difference" as either direction, so a timestamp from the future is rejected too. | https://docs.stripe.com/webhooks | 2026-11-22 | R2 |
| R3 | Accept when any `v1` entry matches any accepted secret. Ignore `v0` and unknown entries. 2xx. | At least one `v1` entry must match. A `v0` entry is sent for sandbox events and code must ignore it. An integration must accept unknown entries. While a secret is rolled there is one signature per active secret. | https://docs.stripe.com/webhooks | 2026-11-22 | R3 |
| R4 | A delivery with an event id already seen is a duplicate: acknowledge it and change nothing. 2xx. | An endpoint might receive the same event more than once. The page suggests logging the ids of processed events and not processing a logged event again. See the provider mapping below. | https://docs.stripe.com/webhooks | 2026-11-22 | R4, I5 |
| R5 | A twin event (new id, same type, same object, same content) changes nothing, because state changes are idempotent. 2xx. | In some cases two separate Event objects are generated and sent for one change. The page says to identify those by the id of the object in `data.object` together with `event.type`. See the provider mapping below. | https://docs.stripe.com/webhooks | 2026-11-22 | R5 |
| R6 | Several real events of a repeatable type for one object (two different notes) are all applied. 2xx. | Creating and sending one message gives about four events for that message: one `message.created` and three `message.updated`. See the provider mapping below. | https://docs.whippy.ai/docs/introduction | 2026-11-22 | R6, I6 |
| R7 | The final state is the same for every arrival order. 2xx. | Events are not promised to arrive in the order they were generated, and the endpoint should not depend on receiving them in a specific order. | https://docs.stripe.com/webhooks | 2026-11-22 | R7, I1 |
| R8 | Fulfilment happens once per paid order and not at all for an unpaid one. | A lab rule that rests on two statements on the page: the same event may arrive more than once, and a forged event could trigger actions such as fulfilling orders. | https://docs.stripe.com/webhooks | 2026-11-22 | R8, I2 |
| R9 | A rejected delivery changes no state. 4xx. | Verify that an event comes from the provider before acting on it. | https://docs.stripe.com/webhooks | 2026-11-22 | R9, I3 |
| R10 | Acknowledge first, then process: `accept` records the event and returns, `drain` does the work. | Return a 2xx "before any complex logic" that could cause a timeout, and process incoming events through an asynchronous queue. | https://docs.stripe.com/webhooks | 2026-11-22 | R10 |
| R11 | A validly signed event of an unknown type is acknowledged and ignored. 2xx. | A lab rule built on the page's examples: the example handlers log an event type they do not handle and still answer 200, and the newer libraries pass on an event type they have no class for as a valid event of an unknown type. | https://docs.stripe.com/webhooks | 2026-11-22 | R11 |
| R12 | A missing or malformed signature header is rejected. 4xx. | When no signature matches, reject the request. The page describes well-formed headers only, so what counts as malformed is the lab's own rule (see `SCHEMES.md`). | https://docs.stripe.com/webhooks | 2026-11-22 | R12 |
| R13 | `created` is not an ordering key and not a de-duplication key on its own: two different events with the same `created` are both applied, and shuffling `created` values does not change the final state. 2xx. | Distinct events can share a `created` value, so `created` should not be used to work out the order of events or whether an event was already processed. Track event ids instead. See the provider mapping below. | https://docs.stripe.com/webhooks | 2026-11-22 | R13 |

## Provider mapping for R4, R5, R6 and R13

The de-duplication rules do not map one to one onto every provider's published advice. Each cell below holds
one of three marks, a paraphrase of the page, its URL and the date it was read:

- `provider advice`: the page says this, or says something that supports it.
- `lab design choice`: the page does not say this. The lab chose it, and the cell says how it differs from the
  page where the page says something else.
- `not applicable for this provider`: the rule needs something the page does not document.

The starting values came from an AI reviewer's reading in the planning notes (not in this repo), and each one
was checked against its page on 2026-11-22.
The two Stripe cells that depended on a sentence being found (R4 and R13) were found, so both are provider
advice. The ElevenLabs R13 cell, which the starting table described only as differing, is marked lab design
choice. Where a page's advice differs from the lab's rule, the cell says how without calling that advice wrong.

| Rule | Stripe | Whippy | ElevenLabs |
|---|---|---|---|
| R4, de-duplicate on event id | Mark: provider advice. The section on duplicate events suggests logging the ids of processed events and skipping events already logged, and the section on event ordering says to track event ids to spot duplicate deliveries. https://docs.stripe.com/webhooks, read 2026-11-22. | Mark: not applicable for this provider. The envelope lists `request_id` as a unique id "for this delivery attempt", so it changes with each attempt, and the page documents no other event id. https://docs.whippy.ai/docs/introduction, read 2026-11-22. | Mark: lab design choice. The page names no event id among the top-level fields (`type`, `data`, `event_timestamp`) and says to de-duplicate, if needed, with `event_timestamp` and event-specific identifiers such as `conversation_id`. The lab's R4 keys on one event id alone, which is its own choice. https://elevenlabs.io/docs/eleven-api/resources/webhooks, read 2026-11-22. |
| R5, a twin changes nothing | Mark: provider advice. Two separate Event objects can be generated and sent for one change, and the page says to identify them by the id of the object in `data.object` together with `event.type`. For a one-off type the lab does the same thing: it records one fact per type and object, so a twin changes nothing. https://docs.stripe.com/webhooks, read 2026-11-22. | Mark: lab design choice. The page documents no stable event id and gives no de-duplication advice, so idempotent effects are the tool the lab relies on here. https://docs.whippy.ai/docs/introduction, read 2026-11-22. | Mark: provider advice, in general form. A retried payload is identical to the first delivery, and the page asks for an idempotent handler, so that processing the same event again gives the same result. https://elevenlabs.io/docs/eleven-api/resources/webhooks, read 2026-11-22. |
| R6, repeats of a repeatable type are all applied | Mark: lab design choice. This does not contradict the R5 advice: the lab uses the (type, object id) key for one-off types only. Whether a given real event type can repeat for one object is a question to check per event type. https://docs.stripe.com/webhooks, read 2026-11-22. | Mark: provider advice. A statement on the page supports the rule: creating and sending one message gives about four events for it, one `message.created` and three `message.updated`, so several events of one type for one object are all real events. https://docs.whippy.ai/docs/introduction, read 2026-11-22. | Mark: lab design choice. The page says nothing about several events of one type for one object. https://elevenlabs.io/docs/eleven-api/resources/webhooks, read 2026-11-22. |
| R13, `created` is not a key | Mark: provider advice. The section on event ordering says distinct events can share a `created` timestamp and tells the reader not to use `created` to work out event order or whether an event was already processed. https://docs.stripe.com/webhooks, read 2026-11-22. | Mark: lab design choice. The page says events of one resource type are processed in the order they are created, and gives no order across resource types. Its envelope field `created_at` is the time of the delivery attempt. The lab does not order on any time field. https://docs.whippy.ai/docs/introduction, read 2026-11-22. | Mark: lab design choice. The page tells consumers to use `event_timestamp` together with event-specific identifiers to de-duplicate. The lab does not use a timestamp as a key, alone or with an identifier, because its state changes are idempotent. Using the timestamp with an identifier is the page's advice, and this cell records the difference only. https://elevenlabs.io/docs/eleven-api/resources/webhooks, read 2026-11-22. |

Where a provider's docs give no stable event id (Whippy, as documented), a receiver that keeps no event id set and
relies on idempotent effects only is the relevant one. The lab had one, the alternate receiver, and it was cut
(the last item of the cut order, `DECISIONS.md` Z2), so the no-event-id case is not covered.

A (type, object id) key is right for one-off event types, and for those it is one provider's own advice. The
fault the lab looks for under R6 is using that key on every event type, including a repeatable one such as a
second note on the same order.

## Idempotency rules

The checks run against the lab's store with `java src/main/java/lab/Main.java idempotency`, one line per rule.

| Id | Rule | What the page says (paraphrase) | URL | Date read | Check |
|---|---|---|---|---|---|
| ID1 | The first call with a key runs the operation and saves the result. | The status code and body of the first request made with a key are saved once the endpoint has begun to execute. | https://docs.stripe.com/api/idempotent_requests | 2026-11-22 | ID1 |
| ID2 | The same key with the same request replays the saved response and does not run the operation again. | A repeat of the request with the same key returns the saved response. A second page gives the reason from the caller's side: its AI agent may submit "the same refund request multiple times", so a customer's API should be idempotent. | https://docs.stripe.com/api/idempotent_requests and https://www.intercom.com/help/en/articles/10576235-designing-and-using-your-apis-with-data-connectors | 2026-11-22 | ID2 |
| ID3 | A saved 500 is replayed. | The saved response is returned "including `500` errors". | https://docs.stripe.com/api/idempotent_requests | 2026-11-22 | ID3 |
| ID4 | The same key with a different request is an error, and the operation does not run. | The idempotency layer compares the incoming parameters with those of the first request and returns an error when they differ. The Builders' Library article describes the same idea: it stores the parameters of the first request with the client request id and answers a mismatch with a validation error. The lab compares a SHA-256 fingerprint of the request bytes. | https://docs.stripe.com/api/idempotent_requests and https://aws.amazon.com/builders-library/making-retries-safe-with-idempotent-APIs/ | 2026-11-22 | ID4 |
| ID5 | A second call with the same key while the first is still running gets a conflict. The operation runs once. | A request that conflicts with another request executing at the same time is not saved, and it can be sent again. The lab's answer (a conflict outcome) and the check that the operation runs once are the lab's design. | https://docs.stripe.com/api/idempotent_requests | 2026-11-22 | ID5 |
| ID6 | A request that fails validation is not saved. A later call with the same key runs. | When incoming parameters fail validation the result is not saved, because the endpoint did not begin to execute, and the request can be sent again. | https://docs.stripe.com/api/idempotent_requests | 2026-11-22 | ID6 |
| ID7 | A key expires 24 hours after it was saved, on the injected clock. | Keys may be removed once they are "at least 24 hours old", and a key used again after it was removed starts a new request. | https://docs.stripe.com/api/idempotent_requests | 2026-11-22 | ID7 |

Expiry at exactly 24 hours is this lab's choice: the page allows removal once a key is at least 24 hours old, and the lab removes a key when `now - savedAt` reaches 86400 seconds on its injected clock.

The statements above are the ones the page gives for API v1. The page says API v2 behaves differently: a
repeated request completes failed work where it can. The lab follows the v1 statements.

Choices in the lab's store that no page states:

- A request is validated before its key is looked up, so a request that fails validation leaves no trace.
- A key whose operation is still running answers with a conflict, whatever the request bytes are.
- A replay does not move the saved time, so a key expires 24 hours after it was first saved.
- If the operation throws, nothing is saved and the key can be used again.

Not covered: more than one node, a crash in the middle of a request, key scoping per account.
