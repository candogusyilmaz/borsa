from datetime import date
from decimal import Decimal

import pytest
from conftest import HALF_DAY, LEGACY_DAY, NORMAL_DAY, csv_document, zip_csv, zip_member

import bist
from bist import SourceError, parse_bulletin


@pytest.mark.parametrize(
    ("day", "old"), [(NORMAL_DAY, False), (HALF_DAY, False), (LEGACY_DAY, True)]
)
def test_session_profiles_and_daily_close(day, old):
    rows = csv_document(
        day,
        old=old,
        entries=[
            {"CLOSING PRICE": "319.012345678901234567"},
            {"INSTRUMENT SERIES CODE": "SAMPLEF.F", "CLOSING SESSION PRICE": "88.00"},
            {"INSTRUMENT SERIES CODE": "HALTED.E", "SUSPENDED": "1", "TOTAL TRADED VOLUME": "0"},
            {"INSTRUMENT SERIES CODE": "IDLE.E", "TOTAL TRADED VOLUME": "0"},
            {"INSTRUMENT SERIES CODE": "MISSING.E", "CLOSING PRICE": ""},
            {"INSTRUMENT SERIES CODE": "ZERO.E", "CLOSING PRICE": "0.00"},
            {"INSTRUMENT SERIES CODE": "RIGHT.R", "INSTRUMENT TYPE": "RIGHT"},
            {"INSTRUMENT SERIES CODE": "IGNORED.E", "MARKET": "OTHER"},
        ],
    )
    observations = parse_bulletin(zip_csv(day, rows), day)
    assert [(item.source_code, item.status) for item in observations] == [
        ("SAMPLE.E", "OFFICIAL_CLOSE"),
        ("SAMPLEF.F", "OFFICIAL_CLOSE"),
        ("HALTED.E", "SUSPENDED"),
        ("IDLE.E", "NO_TRADE"),
        ("MISSING.E", "MISSING_CLOSE"),
        ("ZERO.E", "MISSING_CLOSE"),
    ]
    assert observations[0].raw_close == Decimal("319.012345678901234567")
    assert str(observations[1].raw_close) == "319.2500"
    assert all("raw_close" not in item.model_dump() for item in observations[2:])


@pytest.mark.parametrize(
    ("day", "series"),
    [(date(2025, 11, 21), "IPEKE.E"), (date(2025, 11, 24), "TRENJ.E")],
)
def test_rename_keeps_full_source_series(day, series):
    rows = csv_document(
        day, entries=[{"INSTRUMENT SERIES CODE": series, "PREVIOUS LAST PRICE": ""}]
    )
    assert parse_bulletin(zip_csv(day, rows), day)[0].source_code == series


def test_identical_duplicate_is_collapsed():
    rows = csv_document(NORMAL_DAY, entries=[{}, {}])
    assert len(parse_bulletin(zip_csv(NORMAL_DAY, rows), NORMAL_DAY)) == 1


def test_close_keeps_precision_beyond_the_decimal_context():
    price = "99999999999999999999.123456789012345678"
    rows = csv_document(NORMAL_DAY, entries=[{"CLOSING PRICE": price}])
    observation = parse_bulletin(zip_csv(NORMAL_DAY, rows), NORMAL_DAY)[0]
    assert observation.model_dump(mode="json")["raw_close"] == price


@pytest.mark.parametrize(
    ("entries", "error"),
    [
        ([{"TRADE DATE": "2026-12-02"}], "incorrect_bulletin_date"),
        ([{"TRADE DATE": "2026-12-02", "MARKET": "OTHER"}], "incorrect_bulletin_date"),
        ([{}, {"CLOSING PRICE": "319.26"}], "conflicting_duplicate"),
        ([{"CLOSING PRICE": "12,50"}], "invalid_numeric_value"),
        ([{"CLOSING PRICE": "1.0000000000000000001"}], "invalid_numeric_value"),
        ([{"CLOSING PRICE": "100000000000000000000"}], "invalid_numeric_value"),
        ([{"TOTAL TRADED VOLUME": "-1"}], "invalid_numeric_value"),
        ([{"TOTAL TRADED VOLUME": ""}], "invalid_numeric_value"),
        ([{"SUSPENDED": "unexpected"}], "unexpected_csv_structure"),
        ([{"INSTRUMENT CLASS": ""}], "unexpected_csv_structure"),
        ([{"INSTRUMENT SERIES CODE": ""}], "unexpected_csv_structure"),
        ([{"MARKET": "OTHER"}], "partial_response"),
        ([], "partial_response"),
    ],
)
def test_invalid_rows(entries, error):
    rows = csv_document(NORMAL_DAY, entries=entries)
    with pytest.raises(SourceError) as caught:
        parse_bulletin(zip_csv(NORMAL_DAY, rows), NORMAL_DAY)
    assert caught.value.code == error


@pytest.mark.parametrize("label", ["MISSING", "DUPLICATE", "TURKISH_MISMATCH"])
def test_invalid_bilingual_headers(label):
    rows = csv_document(NORMAL_DAY)
    index = rows[1].index("CLOSING PRICE")
    if label == "TURKISH_MISMATCH":
        rows[0][index] = "KAPANIS SEANSI FIYATI"
    elif label == "DUPLICATE":
        rows[1][-1] = "CLOSING PRICE"
    else:
        rows[1][index] = "OFFICIAL PRICE"
    with pytest.raises(SourceError, match="unexpected_csv_structure"):
        parse_bulletin(zip_csv(NORMAL_DAY, rows), NORMAL_DAY)


def test_structurally_truncated_csv():
    rows = csv_document(NORMAL_DAY)
    rows.append(rows[-1][:6])
    with pytest.raises(SourceError, match="partial_response"):
        parse_bulletin(zip_csv(NORMAL_DAY, rows), NORMAL_DAY)


@pytest.mark.parametrize(
    ("body", "error"),
    [
        (b"<html>error</html>", "invalid_zip"),
        (zip_member(NORMAL_DAY, "", name="../thb202612011.csv"), "invalid_zip"),
        (zip_member(NORMAL_DAY, "", extra=True), "invalid_zip"),
        (zip_member(NORMAL_DAY, "", name="thb202612021.csv"), "incorrect_bulletin_date"),
        (zip_member(NORMAL_DAY, b"\xff"), "unexpected_csv_structure"),
        (zip_member(NORMAL_DAY, ""), "unexpected_csv_structure"),
    ],
)
def test_invalid_archives(body, error):
    with pytest.raises(SourceError, match=error):
        parse_bulletin(body, NORMAL_DAY)


def test_truncated_zip(bulletin):
    with pytest.raises(SourceError, match="invalid_zip"):
        parse_bulletin(bulletin[:-12], NORMAL_DAY)


def test_invalid_utf8_in_zip_member_name():
    archive = zip_member(NORMAL_DAY, "", name="é.csv").replace(b"\xc3\xa9.csv", b"\xff\xff.csv")
    with pytest.raises(SourceError, match="invalid_zip"):
        parse_bulletin(archive, NORMAL_DAY)


@pytest.mark.parametrize("limit", ["MAX_ZIP", "MAX_CSV"])
def test_archive_size_limits(bulletin, monkeypatch, limit):
    monkeypatch.setattr(bist, limit, len(bulletin) - 1)
    with pytest.raises(SourceError, match="response_too_large"):
        parse_bulletin(bulletin, NORMAL_DAY)
