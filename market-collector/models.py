from datetime import date, datetime
from decimal import Decimal
from enum import StrEnum
from typing import Annotated, Literal

from pydantic import AnyHttpUrl, BaseModel, Field

SourceCode = Annotated[str, Field(pattern=r"^[^\s]+\.[EF]$")]
RawClose = Annotated[Decimal, Field(gt=0, lt=Decimal("1e20"), decimal_places=18)]


class OfficialClose(BaseModel):
    source_code: SourceCode
    status: Literal["OFFICIAL_CLOSE"]
    raw_close: RawClose


class UnpricedObservation(BaseModel):
    source_code: SourceCode
    status: Literal["SUSPENDED", "NO_TRADE", "MISSING_CLOSE"]


Observation = Annotated[OfficialClose | UnpricedObservation, Field(discriminator="status")]


class DailyPrices(BaseModel):
    source: Literal["BIST_THB"] = "BIST_THB"
    venue: Literal["XIST"] = "XIST"
    mode: Literal["HTTP", "RETAINED_FIXTURE"]
    source_url: AnyHttpUrl
    sha256: Annotated[str, Field(pattern=r"^[a-f0-9]{64}$")]
    retrieved_at: datetime | None = None
    trading_date: date
    observations: Annotated[list[Observation], Field(min_length=1)]


class ErrorCode(StrEnum):
    INVALID_DATE = "invalid_date"
    UNSUPPORTED_DATE = "unsupported_date"
    SOURCE_FILE_UNAVAILABLE = "source_file_unavailable"
    FIXTURE_UNAVAILABLE = "fixture_unavailable"
    FIXTURE_READ_ERROR = "fixture_read_error"
    SOURCE_RATE_LIMITED = "source_rate_limited"
    SOURCE_TIMEOUT = "source_timeout"
    UPSTREAM_HTTP = "upstream_http"
    SOURCE_TRANSPORT = "source_transport"
    INVALID_ZIP = "invalid_zip"
    UNEXPECTED_CSV_STRUCTURE = "unexpected_csv_structure"
    INCORRECT_BULLETIN_DATE = "incorrect_bulletin_date"
    CONFLICTING_DUPLICATE = "conflicting_duplicate"
    INVALID_NUMERIC_VALUE = "invalid_numeric_value"
    PARTIAL_RESPONSE = "partial_response"
    RESPONSE_TOO_LARGE = "response_too_large"
    LIVE_ACQUISITION_DISABLED = "live_acquisition_disabled"


class ErrorDetail(BaseModel):
    code: ErrorCode
    message: str
    trading_date: date | None = None
    upstream_status: int | None = None


class ErrorResponse(BaseModel):
    detail: ErrorDetail
