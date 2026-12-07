import asyncio
from hashlib import sha256

import httpx
import pytest
from conftest import NORMAL_DAY, csv_document, zip_csv

import bist
from app import create_app

DAILY = "/bist/daily-prices?date=2026-12-01"
APPROVED_URL = "https://www.borsaistanbul.com/data/thb/2026/12/thb202612011.zip"
pytestmark = pytest.mark.anyio


@pytest.fixture
def anyio_backend():
    return "asyncio"


def api_client(**settings):
    return httpx.AsyncClient(
        transport=httpx.ASGITransport(app=create_app(**settings)),
        base_url="http://collector.test",
    )


def unexpected_network(_request):
    pytest.fail("This request must not reach the source")


async def test_health_without_source_access():
    transport = httpx.MockTransport(unexpected_network)
    async with api_client(live_enabled=True, transport=transport) as client:
        response = await client.get("/health")
    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


@pytest.mark.parametrize(
    "query",
    [
        "",
        "?date=1760000",
        "?date=2026-2-01",
        "?date=2026-02-30",
        "?date=0000-12-01",
        "?date=2026-12-01&date=2026-12-02",
    ],
)
async def test_invalid_date(query):
    async with api_client() as client:
        response = await client.get("/bist/daily-prices" + query)
    assert response.status_code == 422
    assert response.json()["detail"]["code"] == "invalid_date"


async def test_unsupported_date_precedes_acquisition():
    async with api_client(
        live_enabled=True, transport=httpx.MockTransport(unexpected_network)
    ) as client:
        response = await client.get("/bist/daily-prices?date=2015-11-29")
    assert response.status_code == 422
    assert response.json()["detail"]["code"] == "unsupported_date"


async def test_live_is_disabled_by_default():
    async with api_client(transport=httpx.MockTransport(unexpected_network)) as client:
        response = await client.get(DAILY)
    assert response.status_code == 503
    assert response.json()["detail"]["code"] == "live_acquisition_disabled"


async def test_fixture_repeated_and_exact(tmp_path):
    rows = csv_document(
        NORMAL_DAY,
        entries=[{}, {"INSTRUMENT SERIES CODE": "HALTED.E", "SUSPENDED": "1"}],
    )
    body = zip_csv(NORMAL_DAY, rows)
    (tmp_path / "thb202612011.zip").write_bytes(body)
    async with api_client(
        fixture_directory=tmp_path,
        live_enabled=True,
        transport=httpx.MockTransport(unexpected_network),
    ) as client:
        first = await client.get(DAILY)
        again = await client.get(DAILY)
        missing = await client.get("/bist/daily-prices?date=2026-12-02")

    assert first.status_code == 200
    assert (
        first.json()
        == again.json()
        == {
            "source": "BIST_THB",
            "venue": "XIST",
            "mode": "RETAINED_FIXTURE",
            "source_url": APPROVED_URL,
            "sha256": sha256(body).hexdigest(),
            "trading_date": "2026-12-01",
            "observations": [
                {"source_code": "SAMPLE.E", "status": "OFFICIAL_CLOSE", "raw_close": "319.2500"},
                {"source_code": "HALTED.E", "status": "SUSPENDED"},
            ],
        }
    )
    assert missing.status_code == 404
    assert missing.json()["detail"]["code"] == "fixture_unavailable"


async def test_openapi_models():
    async with api_client() as client:
        schema = (await client.get("/openapi.json")).json()
    assert schema["openapi"].startswith("3.1.")
    assert set(schema["paths"]) == {"/health", "/bist/daily-prices"}
    daily = schema["paths"]["/bist/daily-prices"]["get"]
    assert daily["parameters"][0]["required"]
    assert set(daily["responses"]) == {"200", "404", "422", "500", "502", "503", "504"}
    assert (
        schema["components"]["schemas"]["OfficialClose"]["properties"]["raw_close"]["type"]
        == "string"
    )
    assert daily["responses"]["422"]["content"]["application/json"]["schema"] == {
        "$ref": "#/components/schemas/ErrorResponse"
    }


@pytest.mark.parametrize(
    ("upstream", "headers", "expected", "code"),
    [
        (404, {}, 404, "source_file_unavailable"),
        (429, {"Retry-After": "45"}, 503, "source_rate_limited"),
        (503, {"Retry-After": "Tue, 08 Dec 2026 10:00:00 GMT"}, 502, "upstream_http"),
        (302, {"Location": "https://example.test/unapproved"}, 502, "upstream_http"),
        (206, {}, 502, "partial_response"),
        (200, {"Content-Range": "bytes 0-5/30"}, 502, "partial_response"),
        (200, {"Content-Encoding": "gzip"}, 502, "upstream_http"),
        (200, {}, 502, "invalid_zip"),
    ],
)
async def test_upstream_http_errors(upstream, headers, expected, code):
    def handle(request):
        assert str(request.url) == APPROVED_URL
        return httpx.Response(
            upstream, headers=headers, stream=ResponseStream(b"private upstream HTML")
        )

    async with api_client(live_enabled=True, transport=httpx.MockTransport(handle)) as client:
        response = await client.get(DAILY)
    assert response.status_code == expected
    assert response.json()["detail"]["code"] == code
    assert response.headers.get("Retry-After") == headers.get("Retry-After")
    assert "private upstream" not in response.text


@pytest.mark.parametrize(
    ("error", "status", "code"),
    [
        (httpx.ConnectTimeout, 504, "source_timeout"),
        (httpx.ReadTimeout, 504, "source_timeout"),
        (httpx.ConnectError, 502, "source_transport"),
    ],
)
async def test_transport_errors(error, status, code):
    def handle(request):
        raise error("internal upstream detail", request=request)

    async with api_client(live_enabled=True, transport=httpx.MockTransport(handle)) as client:
        response = await client.get(DAILY)
    assert response.status_code == status
    assert response.json()["detail"]["code"] == code
    assert "internal" not in response.text


class ResponseStream(httpx.AsyncByteStream):
    def __init__(self, *chunks, pause=0):
        self.chunks = chunks
        self.pause = pause
        self.closed = False

    async def __aiter__(self):
        for chunk in self.chunks:
            await asyncio.sleep(self.pause)
            if isinstance(chunk, Exception):
                raise chunk
            yield chunk

    async def aclose(self):
        self.closed = True


async def test_live_has_download_timestamp_and_fixed_source(bulletin):
    def handle(request):
        assert request.method == "GET"
        assert request.headers["Accept-Encoding"] == "identity"
        assert str(request.url) == APPROVED_URL
        return httpx.Response(200, headers={"Content-Length": str(len(bulletin))}, stream=stream)

    stream = ResponseStream(bulletin[:8], bulletin[8:])
    async with api_client(live_enabled=True, transport=httpx.MockTransport(handle)) as client:
        response = await client.get(DAILY)
    assert response.status_code == 200
    assert response.json()["mode"] == "HTTP"
    assert response.json()["retrieved_at"].endswith("Z")
    assert response.json()["sha256"] == sha256(bulletin).hexdigest()
    assert stream.closed


@pytest.mark.parametrize(
    ("headers", "chunks", "error"),
    [
        ({"Content-Length": "20"}, (b"short",), "partial_response"),
        ({}, (b"short", httpx.RemoteProtocolError("incomplete chunk")), "partial_response"),
        ({"Content-Length": "21"}, (b"short",), "response_too_large"),
        ({}, (b"too much data", b" more data"), "response_too_large"),
    ],
)
async def test_invalid_stream(monkeypatch, headers, chunks, error):
    monkeypatch.setattr(bist, "MAX_ZIP", 20)
    stream = ResponseStream(*chunks)
    transport = httpx.MockTransport(lambda _: httpx.Response(200, headers=headers, stream=stream))
    async with api_client(live_enabled=True, transport=transport) as client:
        response = await client.get(DAILY)
    assert response.status_code == 502
    assert response.json()["detail"]["code"] == error
    assert stream.closed


async def test_overall_deadline_cancels_stream(monkeypatch):
    monkeypatch.setattr(bist, "ACQUISITION_TIMEOUT", 0.05)
    stream = ResponseStream(*([b"x"] * 100), pause=0.01)
    transport = httpx.MockTransport(lambda _: httpx.Response(200, stream=stream))
    async with api_client(live_enabled=True, transport=transport) as client:
        response = await client.get(DAILY)
    assert response.status_code == 504
    assert response.json()["detail"]["code"] == "source_timeout"
    assert stream.closed
