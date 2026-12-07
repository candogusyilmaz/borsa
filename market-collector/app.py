import logging
import os
from datetime import date
from hashlib import sha256
from pathlib import Path
from time import monotonic
from typing import Annotated

import httpx
from fastapi import FastAPI, Query, Request
from fastapi.concurrency import run_in_threadpool
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import AnyHttpUrl

from bist import (
    FIRST_BISTECH_DAY,
    SourceError,
    fetch_bulletin,
    parse_bulletin,
    read_fixture,
    source_url,
)
from models import DailyPrices, ErrorCode, ErrorDetail, ErrorResponse

LOG = logging.getLogger("uvicorn.error.market_collector")
ERRORS = {
    ErrorCode.INVALID_DATE: (422, "Supply one valid date in YYYY-MM-DD format."),
    ErrorCode.UNSUPPORTED_DATE: (422, f"THB dates start on {FIRST_BISTECH_DAY}."),
    ErrorCode.SOURCE_FILE_UNAVAILABLE: (404, "BIST has no bulletin at the requested URL."),
    ErrorCode.FIXTURE_UNAVAILABLE: (404, "No local bulletin fixture for the requested date."),
    ErrorCode.FIXTURE_READ_ERROR: (500, "The local bulletin fixture could not be read."),
    ErrorCode.SOURCE_RATE_LIMITED: (503, "BIST rate-limited the request."),
    ErrorCode.SOURCE_TIMEOUT: (504, "The BIST acquisition deadline expired."),
    ErrorCode.UPSTREAM_HTTP: (502, "BIST returned an unexpected HTTP response."),
    ErrorCode.SOURCE_TRANSPORT: (502, "The BIST HTTP request failed."),
    ErrorCode.INVALID_ZIP: (502, "The bulletin is not a valid expected THB ZIP."),
    ErrorCode.UNEXPECTED_CSV_STRUCTURE: (502, "The bulletin does not match the expected THB CSV."),
    ErrorCode.INCORRECT_BULLETIN_DATE: (502, "The bulletin contains an incorrect date."),
    ErrorCode.CONFLICTING_DUPLICATE: (502, "The bulletin has conflicting rows for a series."),
    ErrorCode.INVALID_NUMERIC_VALUE: (502, "A required THB numeric field is invalid."),
    ErrorCode.PARTIAL_RESPONSE: (502, "The bulletin response is incomplete."),
    ErrorCode.RESPONSE_TOO_LARGE: (502, "The bulletin exceeds the permitted size."),
    ErrorCode.LIVE_ACQUISITION_DISABLED: (503, "Live BIST acquisition is disabled."),
}


def error_response(error: SourceError, day: date | None = None) -> JSONResponse:
    status, message = ERRORS[error.code]
    detail = ErrorDetail(
        code=error.code, message=message, trading_date=day, upstream_status=error.upstream_status
    )
    retry_after = error.retry_after
    headers = (
        {"Retry-After": retry_after}
        if retry_after and retry_after.isascii() and retry_after.isprintable()
        else None
    )
    return JSONResponse(
        status_code=status,
        content=ErrorResponse(detail=detail).model_dump(mode="json", exclude_none=True),
        headers=headers,
    )


def create_app(
    *,
    fixture_directory: Path | None = None,
    live_enabled: bool = False,
    transport: httpx.AsyncBaseTransport | None = None,
) -> FastAPI:
    app = FastAPI(title="Market Collector", version="0.1.0")

    @app.exception_handler(RequestValidationError)
    async def invalid_request(_request: Request, _error: RequestValidationError) -> JSONResponse:
        return error_response(SourceError(ErrorCode.INVALID_DATE))

    @app.get("/health")
    async def health() -> dict[str, str]:
        return {"status": "ok"}

    @app.get(
        "/bist/daily-prices",
        response_model=DailyPrices,
        response_model_exclude_none=True,
        responses={
            404: {"model": ErrorResponse, "description": "Bulletin unavailable"},
            422: {"model": ErrorResponse, "description": "Invalid or unsupported date"},
            500: {"model": ErrorResponse, "description": "Cannot read local fixture"},
            502: {"model": ErrorResponse, "description": "Upstream or bulletin validation failure"},
            503: {
                "model": ErrorResponse,
                "description": "Rate limited or live acquisition disabled",
            },
            504: {"model": ErrorResponse, "description": "Upstream deadline expired"},
        },
    )
    async def daily_prices(
        request: Request,
        date_text: Annotated[str, Query(alias="date", pattern=r"^[0-9]{4}-[0-9]{2}-[0-9]{2}$")],
    ) -> DailyPrices | JSONResponse:
        try:
            day = date.fromisoformat(date_text)
        except ValueError:
            return error_response(SourceError(ErrorCode.INVALID_DATE))
        if len(request.query_params.getlist("date")) != 1:
            return error_response(SourceError(ErrorCode.INVALID_DATE))

        started = monotonic()
        mode = "RETAINED_FIXTURE" if fixture_directory is not None else "HTTP"
        retrieved_at = None
        try:
            if day < FIRST_BISTECH_DAY:
                raise SourceError(ErrorCode.UNSUPPORTED_DATE)
            if fixture_directory is not None:
                body = await run_in_threadpool(read_fixture, fixture_directory, day)
            elif live_enabled:
                body, retrieved_at = await fetch_bulletin(day, transport=transport)
            else:
                raise SourceError(ErrorCode.LIVE_ACQUISITION_DISABLED)
            observations = await run_in_threadpool(parse_bulletin, body, day)
            checksum = sha256(body).hexdigest()
        except SourceError as error:
            LOG.info(
                "bist_daily_prices source=BIST_THB date=%s mode=%s duration_ms=%.1f "
                "result=error category=%s upstream_status=%s",
                day,
                mode,
                (monotonic() - started) * 1000,
                error.code,
                error.upstream_status,
            )
            return error_response(error, day)

        LOG.info(
            "bist_daily_prices source=BIST_THB date=%s mode=%s duration_ms=%.1f "
            "result=success observations=%d sha256=%s",
            day,
            mode,
            (monotonic() - started) * 1000,
            len(observations),
            checksum,
        )
        return DailyPrices(
            mode=mode,
            source_url=AnyHttpUrl(source_url(day)),
            sha256=checksum,
            retrieved_at=retrieved_at,
            trading_date=day,
            observations=observations,
        )

    return app


fixture_path = os.environ.get("MARKET_COLLECTOR_BIST_FIXTURES")
app = create_app(
    fixture_directory=Path(fixture_path) if fixture_path else None,
    live_enabled=os.environ.get("MARKET_COLLECTOR_BIST_LIVE_ENABLED") == "true",
)
