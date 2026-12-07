import csv
import io
from datetime import date
from zipfile import ZIP_DEFLATED, ZipFile

import pytest

from bist import bulletin_name

NORMAL_DAY = date(2026, 12, 1)
LEGACY_DAY = date(2015, 11, 30)
HALF_DAY = date(2026, 3, 19)


def zip_member(day, content, *, name=None, extra=False):
    output = io.BytesIO()
    with ZipFile(output, "w", compression=ZIP_DEFLATED) as archive:
        archive.writestr(name or f"{bulletin_name(day)}.csv", content)
        if extra:
            archive.writestr("extra.csv", "")
    return output.getvalue()


def csv_document(day, *, entries=None, old=False):
    # Synthetic data uses the required bilingual labels and varies column order and width.
    columns = [
        ("TARIH", "TRADE DATE"),
        ("ISLEM  KODU" if old else "ISLEM KODU", "INSTRUMENT SERIES CODE"),
        ("YAPISAL BAZDA PIYASA ALT BOLUMU", "MARKET"),
        ("ENSTRUMAN GRUBU", "INSTRUMENT GROUP"),
        ("ENSTRUMAN TIPI", "INSTRUMENT TYPE"),
        ("ENSTRUMAN SINIFI", "INSTRUMENT CLASS"),
        ("GECICI DURDURMA", "SUSPENDED"),
        ("KAPANIS SEANSI FIYATI", "CLOSING SESSION PRICE"),
        ("KAPANIS FIYATI", "CLOSING PRICE"),
        ("TOPLAM ISLEM ADEDI", "TOTAL TRADED VOLUME"),
        ("ONCEKI SON FIYAT", "PREVIOUS LAST PRICE"),
    ]
    ordered = list(range(len(columns))) if old else [0, 1, 2, 3, 4, 5, 9, 6, 8, 7, 10]
    width = 56 if old else 57
    extras = [f"SYNTHETIC COLUMN {i}" for i in range(width - len(columns))]
    english = [columns[i][1] for i in ordered] + extras
    turkish = [columns[i][0] for i in ordered] + extras
    day_text = day.strftime("%d.%m.%Y") if old else day.isoformat()
    if entries is None:
        entries = [{}]
    result = [turkish, english]
    for overrides in entries:
        code = overrides.get("INSTRUMENT SERIES CODE", "SAMPLE.E")
        group, instrument = ("ETF", "MSPOTETF") if code.endswith(".F") else ("EQT", "MSPOTEQT")
        defaults = [
            day_text,
            code,
            "MSPOT",
            group,
            instrument,
            instrument + code[:-2],
            "0",
            "",
            "319.2500",
            "125",
            "312.0",
        ]
        result.append(
            [overrides.get(columns[i][1], defaults[i]) for i in ordered] + [""] * len(extras)
        )
    return result


def zip_csv(day, rows, **zip_options):
    csv_text = io.StringIO(newline="")
    csv.writer(csv_text, delimiter=";").writerows(rows)
    return zip_member(day, csv_text.getvalue().encode("utf-8-sig"), **zip_options)


@pytest.fixture
def bulletin():
    return zip_csv(NORMAL_DAY, csv_document(NORMAL_DAY))
