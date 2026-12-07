"""Optional local comparison against the Phase 4E.1 sessions and close bundles."""

import csv
import json
import os
from collections import Counter
from datetime import date
from decimal import Decimal
from hashlib import sha256
from pathlib import Path

import pytest

from bist import parse_bulletin, read_fixture
from models import OfficialClose


def read_records(path):
    with path.open(encoding="utf-8-sig", newline="") as stream:
        return list(csv.DictReader(stream))


@pytest.mark.parametrize(
    ("baseline", "sessions", "expected_pairs"), [("retained", 28, 15328), ("live", 2, 1296)]
)
def test_retained_close_regression(baseline, sessions, expected_pairs):
    directory = os.environ.get("MARKET_COLLECTOR_TEST_ARCHIVE")
    if directory is None:
        pytest.skip("Set MARKET_COLLECTOR_TEST_ARCHIVE to local market-data-local")
    root = Path(directory)
    evidence = root / "phase4e1-research" / f"{baseline}-comparison.json"
    original = json.loads(evidence.read_text(encoding="utf-8-sig"))["days"]
    aliases = read_records(root / "bist-catalog" / "provider-symbols.csv")
    totals = Counter()
    for day_text, previous in original.items():
        if "against_retained_bundle" not in previous:
            continue
        day = date.fromisoformat(day_text)
        raw = read_fixture(root / "bist-raw", day)
        assert sha256(raw).hexdigest() == previous["acquisition"]["sha256"], day_text
        observations = parse_bulletin(raw, day)
        statuses = Counter(item.status for item in observations)
        prototype_statuses = Counter()
        for label, count in previous["counts"].items():
            prototype_statuses[label.split(":")[1]] += count
        assert statuses == prototype_statuses, day_text

        known_codes = {
            alias["provider_symbol"]
            for alias in aliases
            if alias["provider"] == "BIST_THB"
            and alias["provider_venue"] == "XIST"
            and alias["valid_from"] <= day_text
            and (not alias["valid_to"] or day_text < alias["valid_to"])
        }
        actual = {
            item.source_code: item.raw_close
            for item in observations
            if isinstance(item, OfficialClose) and item.source_code in known_codes
        }
        bundle = root / "bist-bundles" / day_text[:7] / day_text / "observations.csv"
        expected = {
            row["provider_symbol"]: Decimal(row["close_price"]) for row in read_records(bundle)
        }
        shared = actual.keys() & expected.keys()
        mismatches = [code for code in sorted(shared) if actual[code] != expected[code]]
        missing = expected.keys() - actual.keys()
        extra = actual.keys() - expected.keys()
        assert not (mismatches or missing or extra), (day_text, mismatches, missing, extra)
        totals.update(
            sessions=1,
            parsed=len(observations),
            comparable=len(shared),
            exact=len(shared) - len(mismatches),
            mismatch=len(mismatches),
            missing=len(missing),
            extra=len(extra),
        )
        totals.update(statuses)
    assert totals["sessions"] == sessions
    assert totals["exact"] == expected_pairs
    print(f"{baseline}: {json.dumps(dict(totals), sort_keys=True)}")
