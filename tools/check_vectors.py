"""Cross-check of vectors/vectors.tsv by a second implementation in Python.

Usage, from the repo root:  python -I tools/check_vectors.py vectors/vectors.tsv

The vector file was written by the Java signer and is checked by the Java verifier. This script is there so
that the two cannot agree with each other by mistake. With its own code, and the standard library only, it:

  1. recomputes every signature from sign_secrets, sign_timestamp and signed_body_b64,
  2. rebuilds the header that the row's case calls for and compares it with the header cell,
  3. checks that the row carries the one fault its case names and no other,
  4. works out the verdict for the delivered body, in the fixed order (missing header, malformed header,
     no matching signature, then the timestamp), and compares it with the expect cell.

Exit code 0 when every row agrees, 1 on any mismatch, 2 on bad usage.

This is a cross-check by a second implementation. The Java code and this file were written by AI agents on the
same night, so a pass shows that two implementations agree and nothing more than that.
"""

import base64
import hashlib
import hmac
import sys

COLUMNS = ["id", "scheme", "case", "sign_secrets", "sign_timestamp", "signed_body_b64",
           "delivered_body_b64", "header", "accept_secrets", "now", "tolerance", "expect"]
SCHEMES = ("timestamped-hex", "timestamped-base64")
NO_HEADER = "-"
MIN_ROWS = 30

# A row has one fault, so its case fixes its verdict.
CASES = {
    "valid": "VALID",
    "tampered-body": "NO_MATCHING_SIGNATURE",
    "respaced-body": "VALID",
    "wrong-secret": "NO_MATCHING_SIGNATURE",
    "stale": "TIMESTAMP_TOO_OLD",
    "future": "TIMESTAMP_IN_FUTURE",
    "missing-header": "MISSING_HEADER",
    "malformed-header": "MALFORMED_HEADER",
    "rolled-secret": "VALID",
    "v0-only": "NO_MATCHING_SIGNATURE",
    "unknown-entries": "VALID",
    "duplicate": "VALID",
}


def signature(scheme, secret, timestamp, body):
    """HMAC-SHA256 over "<timestamp>.<body>", keyed with the UTF-8 bytes of the secret."""
    signed = str(timestamp).encode("ascii") + b"." + body
    code = hmac.new(secret.encode("utf-8"), signed, hashlib.sha256).digest()
    if scheme == "timestamped-hex":
        return code.hex()
    # Standard alphabet (plus and slash), with the padding characters removed.
    return base64.b64encode(code).decode("ascii").rstrip("=")


def is_timestamp(text):
    """Digits only, no sign, no leading zero, at most 18 digits."""
    only_digits = text != "" and all(c in "0123456789" for c in text)
    return only_digits and len(text) <= 18 and (text == "0" or text[0] != "0")


def plain_integer(text):
    """The value of a number cell: an optional minus sign, then digits with no leading zero, and nothing else.

    int() alone would also take spaces, underscores and a plus sign, which the Java reader does not."""
    digits = text[1:] if text.startswith("-") else text
    if digits == "" or not all(c in "0123456789" for c in digits) or (len(digits) > 1 and digits[0] == "0"):
        raise ValueError("not a plain integer: %r" % text)
    return int(text)


def parse_header(header):
    """Returns (timestamp, list of v1 values), or None when the header is malformed."""
    timestamp = None
    v1 = []
    for entry in header.split(","):
        key, equals, value = entry.partition("=")
        if equals == "":
            return None
        if key == "t":
            if timestamp is not None:
                return None
            timestamp = value
        elif key == "v1":
            if value == "":
                return None
            v1.append(value)
    if timestamp is None or not is_timestamp(timestamp):
        return None
    return int(timestamp), v1


def verdict(scheme, body, header, secrets, now, tolerance):
    """The first verdict that applies. A timestamp exactly at the tolerance edge is valid."""
    if header == NO_HEADER:
        return "MISSING_HEADER"
    parsed = parse_header(header)
    if parsed is None:
        return "MALFORMED_HEADER"
    timestamp, candidates = parsed
    matched = False
    for secret in secrets:
        expected = signature(scheme, secret, timestamp, body).encode("ascii")
        for candidate in candidates:
            if hmac.compare_digest(expected, candidate.encode("utf-8")):
                matched = True
    if not matched:
        return "NO_MATCHING_SIGNATURE"
    if now - timestamp > tolerance:
        return "TIMESTAMP_TOO_OLD"
    if timestamp - now > tolerance:
        return "TIMESTAMP_IN_FUTURE"
    return "VALID"


def allowed_headers(case, timestamp, signatures):
    """The header texts a row of this case may carry, built from the recomputed signatures."""
    stamp = "t=%d" % timestamp
    plain = stamp + "".join(",v1=" + s for s in signatures)
    first = signatures[0]
    if case == "missing-header":
        return [NO_HEADER]
    if case == "malformed-header":
        # No t entry, a timestamp that is not a number, an entry with no equals sign.
        return ["v1=" + first, "t=soon,v1=" + first, plain + ",broken"]
    if case == "v0-only":
        return [stamp + ",v0=" + first]
    if case == "unknown-entries":
        return [stamp + ",note=synthetic,v0=ignored,v1=" + first + ",trace=1"]
    return [plain]


def check_row(row):
    """Returns the list of problems found in one row, as short texts."""
    scheme = row["scheme"]
    case = row["case"]
    if scheme not in SCHEMES:
        return ["unknown scheme " + scheme]
    if case not in CASES:
        return ["unknown case " + case]
    sign_secrets = row["sign_secrets"].split("|")
    accept_secrets = row["accept_secrets"].split("|")
    timestamp = plain_integer(row["sign_timestamp"])
    now = plain_integer(row["now"])
    tolerance = plain_integer(row["tolerance"])
    signed = base64.b64decode(row["signed_body_b64"], validate=True)
    delivered = base64.b64decode(row["delivered_body_b64"], validate=True)
    signatures = [signature(scheme, secret, timestamp, signed) for secret in sign_secrets]

    problems = []
    if row["header"] not in allowed_headers(case, timestamp, signatures):
        problems.append("the header is not the one this case calls for with the recomputed signature")
    if row["expect"] != CASES[case]:
        problems.append("case %s must expect %s, the file says %s" % (case, CASES[case], row["expect"]))
    actual = verdict(scheme, delivered, row["header"], accept_secrets, now, tolerance)
    if actual != row["expect"]:
        problems.append("verdict worked out here is %s, the file expects %s" % (actual, row["expect"]))

    # One fault per row: each of these may be true only in the case that is named for it.
    if (signed != delivered) != (case == "tampered-body"):
        problems.append("only a tampered-body row delivers bytes other than the signed ones")
    if (len(sign_secrets) == 2) != (case == "rolled-secret"):
        problems.append("only a rolled-secret row is signed with two secrets")
    receiver_knows_a_signing_secret = any(secret in accept_secrets for secret in sign_secrets)
    if receiver_knows_a_signing_secret == (case == "wrong-secret"):
        problems.append("only a wrong-secret row is signed with a secret the receiver does not accept")
    inside_tolerance = abs(now - timestamp) <= tolerance
    if inside_tolerance == (case in ("stale", "future")):
        problems.append("only a stale or future row has a timestamp outside the tolerance")
    return problems


def check(text):
    """Checks the whole file. Returns (number of rows, list of problems)."""
    problems = []
    if "\r" in text:
        problems.append("the file holds a carriage return: every line must end with one line feed")
    lines = text.split("\n")
    if lines[0].split("\t") != COLUMNS:
        return 0, problems + ["line 1: the column names are not the expected ones"]
    if lines[-1] != "":
        problems.append("the last line does not end with a line feed")
    else:
        lines = lines[:-1]

    ids = set()
    seen = set()
    for number, line in enumerate(lines[1:], start=2):
        cells = line.split("\t")
        if len(cells) != len(COLUMNS):
            problems.append("line %d: expected %d cells, found %d" % (number, len(COLUMNS), len(cells)))
            continue
        row = dict(zip(COLUMNS, cells))
        if row["id"] in ids:
            problems.append("line %d: id %s is used twice" % (number, row["id"]))
        ids.add(row["id"])
        seen.add((row["scheme"], row["case"]))
        try:
            found = check_row(row)
        except ValueError as error:
            found = ["a cell cannot be read: %s" % error]
        for problem in found:
            problems.append("line %d (%s, %s): %s" % (number, row["id"], row["case"], problem))

    rows = len(lines) - 1
    if rows < MIN_ROWS:
        problems.append("%d rows, at least %d are required" % (rows, MIN_ROWS))
    for scheme in SCHEMES:
        for case in CASES:
            if (scheme, case) not in seen:
                problems.append("no row for case %s with scheme %s" % (case, scheme))
    return rows, problems


def main(argv):
    if len(argv) != 2:
        print("usage: python -I tools/check_vectors.py vectors/vectors.tsv")
        return 2
    try:
        with open(argv[1], "rb") as handle:
            data = handle.read()
    except OSError:
        print("cannot read the vector file: run this from the repo root")
        return 2
    try:
        text = data.decode("ascii")
    except UnicodeDecodeError:
        print("MISMATCH the file holds a byte that is not ASCII")
        return 1
    rows, problems = check(text)
    for problem in problems:
        print("MISMATCH " + problem)
    print("%d rows checked, %d problems" % (rows, len(problems)))
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
