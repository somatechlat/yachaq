"""MCP server exposed by the Django control plane.

Tools call the Spring API over HTTP with the caller's access token. The MCP
server never writes to the Spring database directly, so consent, escrow, and
audit rules stay in one place.
"""
import asyncio
import json
import urllib.error
import urllib.parse
import urllib.request

from django.conf import settings
from mcp.server.mcpserver import MCPServer
from starlette.applications import Starlette

mcp = MCPServer(
    "yachaq-control",
    instructions=(
        "Tools for the YACHAQ platform. Read tools take the caller's JWT access "
        "token and call the Spring API. Never share or log the token."
    ),
)


def build_http_app() -> Starlette:
    """Build a fresh Streamable HTTP app. Each app has one session manager."""
    return mcp.streamable_http_app(
        streamable_http_path="/mcp",
        stateless_http=True,
        host="0.0.0.0",
    )


def _request(method, path, access_token=None, body=None):
    url = settings.YACHAQ_API_URL + path
    headers = {"Accept": "application/json"}
    data = None
    if body is not None:
        data = json.dumps(body).encode("utf-8")
        headers["Content-Type"] = "application/json"
    if access_token:
        headers["Authorization"] = "Bearer " + access_token

    request = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(
            request, timeout=settings.YACHAQ_HTTP_TIMEOUT_SECONDS
        ) as response:
            raw = response.read().decode("utf-8")
            return {
                "status": response.status,
                "body": json.loads(raw) if raw else None,
            }
    except urllib.error.HTTPError as error:
        raw = error.read().decode("utf-8", "replace")
        try:
            parsed = json.loads(raw) if raw else None
        except json.JSONDecodeError:
            parsed = raw
        return {"status": error.code, "body": parsed}
    except urllib.error.URLError as error:
        return {"status": 503, "error": str(error.reason)}


@mcp.tool()
async def platform_health() -> dict:
    """Check that the YACHAQ Spring API is reachable."""
    return await asyncio.to_thread(_request, "GET", "/api/v1/health")


@mcp.tool()
async def list_audit_receipts(
    access_token: str, page: int = 0, size: int = 20
) -> dict:
    """List audit receipts for the Data Subject that owns access_token."""
    if not access_token:
        return {"status": 400, "error": "access_token is required"}
    page = max(0, page)
    size = max(1, min(size, 100))
    query = urllib.parse.urlencode({"page": page, "size": size})
    return await asyncio.to_thread(
        _request, "GET", "/api/v1/audit/receipts?" + query, access_token
    )


@mcp.tool()
async def get_wallet_balance(access_token: str) -> dict:
    """Get the wallet balance for the Data Subject that owns access_token."""
    if not access_token:
        return {"status": 400, "error": "access_token is required"}
    return await asyncio.to_thread(
        _request, "GET", "/api/v1/wallet/balance", access_token
    )


@mcp.tool()
async def get_attestation_status(device_id: str, access_token: str) -> dict:
    """Get the attestation status of a device owned by the caller."""
    if not access_token:
        return {"status": 400, "error": "access_token is required"}
    if not device_id:
        return {"status": 400, "error": "device_id is required"}
    encoded = urllib.parse.quote(device_id, safe="")
    return await asyncio.to_thread(
        _request,
        "GET",
        "/api/v1/attestation/device/" + encoded + "/status",
        access_token,
    )
