#!/usr/bin/env python3
"""
Offline trainer for AdShield Private's OnDeviceRiskModel.kt.

Zero external dependencies (pure Python 3 standard library).
Trains a logistic regression classifier over the exact lexical/structural features
used by OnDeviceRiskModel.kt and prints Kotlin constants ready to paste in.

Usage:
  python scripts/train_risk_model.py path/to/dataset.csv

CSV format (header optional, auto-skipped if first row has non-numeric label):
  domain_or_url,label
  google.com,0
  a8f9k2m1x7q4z3.top,1
  http://secure-login-verify-8821.icu/otp,1
"""

import csv
import math
import sys
from collections import Counter
from urllib.parse import urlparse

HIGH_RISK_TLDS = {
    "top", "xyz", "click", "gq", "cf", "ml", "tk", "ga", "icu", "buzz",
    "monster", "surf", "rest", "cam", "work", "fit", "link", "zip", "mov", "live",
}
TRUSTED_TLDS = {"gov", "edu", "mil"}
TRACKER_TOKENS = {
    "trk", "track", "tracker", "tracking", "telemetry", "metrics", "beacon",
    "pixel", "collect", "events", "analytics", "stats", "clicktrack", "banner",
    "pop", "popup", "popunder", "promo", "offer", "affiliate", "redirect",
    "adserve", "adserv", "syndicate", "impression", "conversion", "rtb", "ssp", "dsp",
}
PHISH_TOKENS = {
    "login", "signin", "verify", "verification", "secure", "account", "update",
    "wallet", "seed", "phrase", "kyc", "suspend", "suspended", "unlock",
    "password", "passwd", "otp", "banking", "refund", "prize", "claim",
    "urgent", "auth", "authenticate", "confirm", "billing", "invoice",
}
RARE_BIGRAMS = {
    "qx", "zx", "vj", "qj", "jq", "kq", "vq", "xz", "jz", "bx", "fq",
    "gx", "hx", "mx", "px", "vx", "wx", "qz", "zj", "xk", "jx", "kv",
    "qv", "wv", "zf", "zg", "zm", "zp", "zq", "zr", "zv", "zw", "kj",
}
VOWELS = set("aeiou")

FEATURE_NAMES = [
    "W_ENTROPY",
    "W_LENGTH_EXCESS",
    "W_DIGIT_RATIO",
    "W_DIGIT_LETTER_SWITCH",
    "W_HYPHEN_EXCESS",
    "W_SUBDOMAIN_EXCESS",
    "W_CONSONANT_RUN",
    "W_BIGRAM_RISK",
    "W_VOWEL_DEFICIT",
    "W_HIGH_RISK_TLD",
    "W_TRACKER_TOKENS",
    "W_PHISH_TOKENS",
    "W_URL_EXTRA",
    "W_TRUSTED_TLD_BONUS",
]


def shannon_entropy(s: str) -> float:
    if not s:
        return 0.0
    counts = Counter(s)
    n = float(len(s))
    return -sum((c / n) * math.log2(c / n) for c in counts.values())


def count_switches(s: str) -> int:
    switches = 0
    prev = 0
    for ch in s:
        cur = 1 if ch.isalpha() else (2 if ch.isdigit() else 0)
        if cur and prev and cur != prev:
            switches += 1
        if cur:
            prev = cur
    return switches


def longest_consonant_run(s: str) -> int:
    best = cur = 0
    for ch in s:
        if "a" <= ch <= "z" and ch not in VOWELS:
            cur += 1
            best = max(best, cur)
        elif ch.isalpha():
            cur = 0
    return best


def count_rare_bigrams(s: str) -> int:
    letters = "".join(ch for ch in s if "a" <= ch <= "z")
    return sum(1 for i in range(len(letters) - 1) if letters[i : i + 2] in RARE_BIGRAMS)


def extract_features(raw: str) -> list[float]:
    raw = raw.strip()
    is_url = "://" in raw
    url_lower = raw.lower() if is_url else ""
    if is_url:
        parsed = urlparse(raw)
        host = (parsed.hostname or "").lower().rstrip(".")
        path_query = (parsed.path or "").lower() + ("?" + parsed.query.lower() if parsed.query else "")
    else:
        host = raw.lower().rstrip(".")
        path_query = ""

    labels = [l for l in host.split(".") if l]
    if len(labels) < 2:
        return [0.0] * len(FEATURE_NAMES)

    tld = labels[-1]
    non_tld = labels[:-1]
    main_label = max(non_tld, key=len)
    joined = "".join(l.replace("-", "") for l in non_tld)

    max_entropy = max((shannon_entropy(l) for l in non_tld if len(l) >= 8), default=0.0)
    f_entropy = min(max(max_entropy - 2.9, 0.0), 2.2)
    f_len = min(max(len(main_label) - 16, 0) / 14.0, 1.5)

    alnum = max(sum(1 for c in joined if c.isalnum()), 1)
    digits = sum(1 for c in joined if c.isdigit())
    f_digit = min(digits / alnum, 0.9) if (digits >= 3 and len(joined) >= 8) else 0.0

    f_switch = float(min(max(count_switches(main_label) - 2, 0), 6))
    f_hyphen = float(min(max(host.count("-") - 1, 0), 4))
    f_sub = float(min(max(len(labels) - 3, 0), 4))
    f_cons = float(min(max(max(longest_consonant_run(l) for l in non_tld) - 4, 0), 5))
    f_bigram = float(min(sum(count_rare_bigrams(l) for l in non_tld), 3))

    letters = "".join(c for c in main_label if c.isalpha())
    if len(letters) >= 8:
        v_ratio = sum(1 for c in letters if c in VOWELS) / len(letters)
        deficit = min(max(1.0 - (v_ratio / 0.25), 0.0), 1.0)
        f_vowel = deficit if deficit > 0.3 else 0.0
    else:
        f_vowel = 0.0

    f_risk_tld = 1.0 if tld in HIGH_RISK_TLDS else 0.0
    f_trusted_tld = 1.0 if tld in TRUSTED_TLDS else 0.0

    host_tokens = {t for t in host.replace("-", ".").split(".") if t}
    f_tracker = float(min(sum(1 for t in host_tokens if t in TRACKER_TOKENS), 3))

    if path_query:
        extra = [t for p in path_query.replace("?", "/").replace("&", "/").replace("=", "/").replace("-", "/").replace("_", "/").replace(".", "/").split("/") if p for t in [p]]
        all_tokens = host_tokens | set(extra)
    else:
        all_tokens = host_tokens
    f_phish = float(min(sum(1 for t in all_tokens if t in PHISH_TOKENS), 4))

    f_url = 0.0
    if is_url:
        authority = url_lower.split("://", 1)[1].split("/", 1)[0].split("?", 1)[0]
        if "@" in authority:
            f_url += 1.5
        if len(path_query) > 180:
            f_url += 0.8
        encoded = sum(
            1
            for i in range(max(len(path_query) - 2, 0))
            if path_query[i] == "%" and all(c in "0123456789abcdef" for c in path_query[i + 1 : i + 3])
        )
        if encoded >= 6:
            f_url += 0.8
        if url_lower.startswith("http://") and f_phish >= 1:
            f_url += 0.9
        f_url = min(f_url, 3.0)

    return [
        f_entropy, f_len, f_digit, f_switch, f_hyphen, f_sub, f_cons,
        f_bigram, f_vowel, f_risk_tld, f_tracker, f_phish, f_url, f_trusted_tld,
    ]


def sigmoid(x: float) -> float:
    x = max(min(x, 20.0), -20.0)
    return 1.0 / (1.0 + math.exp(-x))


def train(rows: list[tuple[list[float], float]], lr: float = 0.08, epochs: int = 800, l2: float = 0.01):
    w = [0.0] * len(FEATURE_NAMES)
    b = -2.0
    n = float(len(rows))
    for _ in range(epochs):
        gw = [0.0] * len(w)
        gb = 0.0
        for x, y in rows:
            p = sigmoid(b + sum(wi * xi for wi, xi in zip(w, x)))
            err = p - y
            gb += err
            for j, xi in enumerate(x):
                gw[j] += err * xi
        b -= lr * (gb / n)
        for j in range(len(w)):
            w[j] -= lr * ((gw[j] / n) + l2 * w[j])
    return b, w


def main():
    if len(sys.argv) != 2:
        print("Usage: python scripts/train_risk_model.py dataset.csv", file=sys.stderr)
        sys.exit(1)

    rows = []
    with open(sys.argv[1], newline="", encoding="utf-8") as f:
        for raw_row in csv.reader(f):
            if len(raw_row) < 2:
                continue
            item, label_str = raw_row[0].strip(), raw_row[1].strip()
            if label_str not in {"0", "1"}:
                continue
            rows.append((extract_features(item), float(label_str)))

    if len(rows) < 10:
        print("Need at least 10 labeled rows (label 0 or 1).", file=sys.stderr)
        sys.exit(1)

    b, w = train(rows)
    correct = sum(
        1 for x, y in rows if (sigmoid(b + sum(wi * xi for wi, xi in zip(w, x))) >= 0.80) == (y == 1.0)
    )
    print(f"// Trained on {len(rows)} samples (threshold 0.80 accuracy: {correct / len(rows):.2%})")
    print(f"private const val BIAS = {b:.4f}")
    for name, val in zip(FEATURE_NAMES, w):
        print(f"private const val {name} = {val:.4f}")


if __name__ == "__main__":
    main()
