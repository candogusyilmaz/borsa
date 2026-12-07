"""Acquire and parse one date-addressed BIST THB equity-market bulletin."""

import asyncio
import csv
import io
import re
from datetime import UTC, date, datetime
from decimal import Decimal
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZIP_STORED, BadZipFile, ZipFile
from zlib import error as CompressionError

import httpx

from models import ErrorCode, Observation, OfficialClose, UnpricedObservation

BIST_ROOT = "https://www.borsaistanbul.com/data/thb"
FIRST_BISTECH_DAY = date(2015, 11, 30)
MAX_ZIP = 2 * 1024 * 1024
MAX_CSV = 16 * 1024 * 1024
CONNECT_TIMEOUT = 3.0
READ_TIMEOUT = 4.0
ACQUISITION_TIMEOUT = 8.0

# These named columns occur in both retained and recent profiles.
HEADERS = {
    "TRADE DATE": "TARIH",
    "INSTRUMENT SERIES CODE": "ISLEM KODU",
    "MARKET": "YAPISAL BAZDA PIYASA ALT BOLUMU",
    "INSTRUMENT GROUP": "ENSTRUMAN GRUBU",
    "INSTRUMENT TYPE": "ENSTRUMAN TIPI",
    "INSTRUMENT CLASS": "ENSTRUMAN SINIFI",
    "SUSPENDED": "GECICI DURDURMA",
    "CLOSING PRICE": "KAPANIS FIYATI",
    "TOTAL TRADED VOLUME": "TOPLAM ISLEM ADEDI",
}
SERIES = {".E": ("EQT", "MSPOTEQT"), ".F": ("ETF", "MSPOTETF")}
PRICE_PATTERN = r"(?:[0-9]+(?:\.[0-9]{1,18})?|\.[0-9]{1,18})"


class SourceError(Exception):
    def __init__(
        self, code: ErrorCode, *, upstream_status: int | None = None, retry_after: str | None = None
    ):
        super().__init__(code)
        self.code = code
        self.upstream_status = upstream_status
        self.retry_after = retry_after


def bulletin_name(day: date) -> str:
    return f"thb{day:%Y%m%d}1"


def source_url(day: date) -> str:
    return f"{BIST_ROOT}/{day:%Y/%m}/{bulletin_name(day)}.zip"


async def fetch_bulletin(
    day: date, *, transport: httpx.AsyncBaseTransport | None = None
) -> tuple[bytes, datetime]:
    status = None
    try:
        async with (
            asyncio.timeout(ACQUISITION_TIMEOUT),
            httpx.AsyncClient(
                transport=transport,
                timeout=httpx.Timeout(READ_TIMEOUT, connect=CONNECT_TIMEOUT),
                follow_redirects=False,
                trust_env=False,
            ) as client,
            client.stream(
                "GET", source_url(day), headers={"Accept-Encoding": "identity"}
            ) as response,
        ):
            status = response.status_code
            if status != 200:
                code = {
                    404: ErrorCode.SOURCE_FILE_UNAVAILABLE,
                    429: ErrorCode.SOURCE_RATE_LIMITED,
                    206: ErrorCode.PARTIAL_RESPONSE,
                }.get(status, ErrorCode.UPSTREAM_HTTP)
                raise SourceError(
                    code, upstream_status=status, retry_after=response.headers.get("Retry-After")
                )
            if "Content-Range" in response.headers:
                raise SourceError(ErrorCode.PARTIAL_RESPONSE, upstream_status=status)
            if response.headers.get("Content-Encoding", "identity").lower() != "identity":
                raise SourceError(ErrorCode.UPSTREAM_HTTP, upstream_status=status)
            declared = response.headers.get("Content-Length")
            if declared is not None:
                if not re.fullmatch(r"[0-9]+", declared):
                    raise SourceError(ErrorCode.PARTIAL_RESPONSE, upstream_status=status)
                declared = declared.lstrip("0") or "0"
                if len(declared) > len(str(MAX_ZIP)) or int(declared) > MAX_ZIP:
                    raise SourceError(ErrorCode.RESPONSE_TOO_LARGE, upstream_status=status)
            body = bytearray()
            async for chunk in response.aiter_raw():
                if len(body) + len(chunk) > MAX_ZIP:
                    raise SourceError(ErrorCode.RESPONSE_TOO_LARGE, upstream_status=status)
                body.extend(chunk)
            if declared is not None and len(body) != int(declared):
                raise SourceError(ErrorCode.PARTIAL_RESPONSE, upstream_status=status)
            return bytes(body), datetime.now(UTC)
    except (TimeoutError, httpx.TimeoutException) as exc:
        raise SourceError(ErrorCode.SOURCE_TIMEOUT, upstream_status=status) from exc
    except (httpx.RemoteProtocolError, httpx.ReadError) as exc:
        code = ErrorCode.PARTIAL_RESPONSE if status == 200 else ErrorCode.SOURCE_TRANSPORT
        raise SourceError(code, upstream_status=status) from exc
    except httpx.RequestError as exc:
        raise SourceError(ErrorCode.SOURCE_TRANSPORT, upstream_status=status) from exc


def read_fixture(directory: Path, day: date) -> bytes:
    try:
        with (directory / (bulletin_name(day) + ".zip")).open("rb") as stream:
            return stream.read(MAX_ZIP + 1)
    except FileNotFoundError as exc:
        raise SourceError(ErrorCode.FIXTURE_UNAVAILABLE) from exc
    except OSError as exc:
        raise SourceError(ErrorCode.FIXTURE_READ_ERROR) from exc


def read_csv(body: bytes, day: date) -> str:
    if len(body) > MAX_ZIP:
        raise SourceError(ErrorCode.RESPONSE_TOO_LARGE)
    expected = bulletin_name(day) + ".csv"
    try:
        with ZipFile(io.BytesIO(body)) as archive:
            members = archive.infolist()
            if len(members) != 1:
                raise SourceError(ErrorCode.INVALID_ZIP)
            member = members[0]
            if member.orig_filename != expected:
                if re.fullmatch(r"thb[0-9]{8}1\.csv", member.orig_filename):
                    raise SourceError(ErrorCode.INCORRECT_BULLETIN_DATE)
                raise SourceError(ErrorCode.INVALID_ZIP)
            if member.file_size > MAX_CSV:
                raise SourceError(ErrorCode.RESPONSE_TOO_LARGE)
            if member.compress_type not in (ZIP_DEFLATED, ZIP_STORED):
                raise SourceError(ErrorCode.INVALID_ZIP)
            content = archive.read(member)
    except (BadZipFile, CompressionError, RuntimeError, EOFError, OSError, UnicodeError) as exc:
        raise SourceError(ErrorCode.INVALID_ZIP) from exc
    try:
        return content.decode("utf-8-sig")
    except UnicodeDecodeError as exc:
        raise SourceError(ErrorCode.UNEXPECTED_CSV_STRUCTURE) from exc


def header_indexes(turkish: list[str], english: list[str]) -> tuple[int, ...]:
    if len(turkish) != len(english) or any(english.count(field) != 1 for field in HEADERS):
        raise SourceError(ErrorCode.UNEXPECTED_CSV_STRUCTURE)
    indexes = tuple(english.index(field) for field in HEADERS)
    if any(
        " ".join(turkish[index].split()) != label
        for index, label in zip(indexes, HEADERS.values(), strict=True)
    ):
        raise SourceError(ErrorCode.UNEXPECTED_CSV_STRUCTURE)
    return indexes


def parse_bulletin(body: bytes, day: date) -> list[Observation]:
    records = csv.reader(io.StringIO(read_csv(body, day), newline=""), delimiter=";", strict=True)
    expected_dates = {day.isoformat(), day.strftime("%d.%m.%Y"), f"{day.day}.{day:%m.%Y}"}
    source_rows: dict[str, list[str]] = {}
    observations = []
    try:
        turkish, english = next(records, []), next(records, [])
        indexes = header_indexes(turkish, english)
        for row in records:
            if len(row) != len(english):
                raise SourceError(ErrorCode.PARTIAL_RESPONSE)
            row_date, code, market, group, kind, cls, suspended, close, volume = (
                row[index] for index in indexes
            )
            if row_date not in expected_dates:
                raise SourceError(ErrorCode.INCORRECT_BULLETIN_DATE)
            if not code:
                raise SourceError(ErrorCode.UNEXPECTED_CSV_STRUCTURE)
            if market != "MSPOT":
                continue
            series = SERIES.get(code[-2:])
            if series is None and (group, kind) not in SERIES.values():
                continue
            if (
                series != (group, kind)
                or cls != kind + code[:-2]
                or not re.fullmatch(r"[^\s]+\.[EF]", code)
                or suspended not in ("0", "1", "")
            ):
                raise SourceError(ErrorCode.UNEXPECTED_CSV_STRUCTURE)
            if code in source_rows:
                if row != source_rows[code]:
                    raise SourceError(ErrorCode.CONFLICTING_DUPLICATE)
                continue
            source_rows[code] = row

            if (close and not re.fullmatch(PRICE_PATTERN, close)) or not re.fullmatch(
                PRICE_PATTERN, volume
            ):
                raise SourceError(ErrorCode.INVALID_NUMERIC_VALUE)
            price = Decimal(close) if close else None
            if price is not None and price >= Decimal("1e20"):
                raise SourceError(ErrorCode.INVALID_NUMERIC_VALUE)
            if suspended == "1":
                observation = UnpricedObservation(source_code=code, status="SUSPENDED")
            elif Decimal(volume) == 0:
                observation = UnpricedObservation(source_code=code, status="NO_TRADE")
            elif not price:
                observation = UnpricedObservation(source_code=code, status="MISSING_CLOSE")
            else:
                observation = OfficialClose(
                    source_code=code, status="OFFICIAL_CLOSE", raw_close=price
                )
            observations.append(observation)
    except csv.Error as exc:
        raise SourceError(ErrorCode.UNEXPECTED_CSV_STRUCTURE) from exc
    if not observations:
        raise SourceError(ErrorCode.PARTIAL_RESPONSE)
    return observations
