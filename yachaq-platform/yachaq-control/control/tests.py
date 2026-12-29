import asyncio
import json
import os
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from django.test import Client, TestCase, override_settings
from starlette.testclient import TestClient

from control.mcp_server import (
    build_http_app,
    get_attestation_status,
    get_wallet_balance,
    list_audit_receipts,
    platform_health,
)


class _CaptureHandler(BaseHTTPRequestHandler):
    requests = []

    def _handle(self):
        length = int(self.headers.get("Content-Length", "0"))
        body = self.rfile.read(length).decode("utf-8") if length else None
        self.__class__.requests.append(
            {
                "method": self.command,
                "path": self.path,
                "authorization": self.headers.get("Authorization"),
                "body": body,
            }
        )
        payload = json.dumps({"status": "UP", "echo_path": self.path}).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)

    do_GET = _handle
    do_POST = _handle

    def log_message(self, format, *args):
        return


class _CaptureServer:
    def __enter__(self):
        _CaptureHandler.requests = []
        self.httpd = ThreadingHTTPServer(("127.0.0.1", 0), _CaptureHandler)
        self.thread = threading.Thread(target=self.httpd.serve_forever, daemon=True)
        self.thread.start()
        return "http://127.0.0.1:%d" % self.httpd.server_address[1]

    def __exit__(self, exc_type, exc, tb):
        self.httpd.shutdown()
        self.httpd.server_close()
        self.thread.join(timeout=5)


class McpToolForwardingTests(TestCase):
    """Verify MCP tools call the Spring API over real HTTP and forward headers."""

    def test_platform_health_calls_health_endpoint(self):
        with _CaptureServer() as base_url:
            with override_settings(YACHAQ_API_URL=base_url):
                result = asyncio.run(platform_health())

        self.assertEqual(result["status"], 200)
        self.assertEqual(result["body"]["status"], "UP")
        self.assertEqual(_CaptureHandler.requests[0]["method"], "GET")
        self.assertEqual(_CaptureHandler.requests[0]["path"], "/api/v1/health")

    def test_list_audit_receipts_forwards_token_and_paging(self):
        with _CaptureServer() as base_url:
            with override_settings(YACHAQ_API_URL=base_url):
                result = asyncio.run(
                    list_audit_receipts("secret-token", page=2, size=500)
                )

        self.assertEqual(result["status"], 200)
        request = _CaptureHandler.requests[0]
        self.assertEqual(request["authorization"], "Bearer secret-token")
        self.assertEqual(request["path"], "/api/v1/audit/receipts?page=2&size=100")
        self.assertNotIn("secret-token", json.dumps(result))

    def test_wallet_balance_forwards_token(self):
        with _CaptureServer() as base_url:
            with override_settings(YACHAQ_API_URL=base_url):
                asyncio.run(get_wallet_balance("wallet-token"))

        request = _CaptureHandler.requests[0]
        self.assertEqual(request["path"], "/api/v1/wallet/balance")
        self.assertEqual(request["authorization"], "Bearer wallet-token")

    def test_attestation_status_encodes_device_id(self):
        with _CaptureServer() as base_url:
            with override_settings(YACHAQ_API_URL=base_url):
                asyncio.run(get_attestation_status("device/with space", "att-token"))

        request = _CaptureHandler.requests[0]
        self.assertEqual(
            request["path"],
            "/api/v1/attestation/device/device%2Fwith%20space/status",
        )
        self.assertEqual(request["authorization"], "Bearer att-token")

    def test_tools_reject_missing_token_or_device(self):
        self.assertEqual(asyncio.run(list_audit_receipts(""))["status"], 400)
        self.assertEqual(asyncio.run(get_wallet_balance(""))["status"], 400)
        self.assertEqual(
            asyncio.run(get_attestation_status("device-1", ""))["status"], 400
        )
        self.assertEqual(
            asyncio.run(get_attestation_status("", "token"))["status"], 400
        )


class McpProtocolTests(TestCase):
    """Exercise the mounted MCP endpoint over HTTP."""

    HEADERS = {
        "Content-Type": "application/json",
        "Accept": "application/json, text/event-stream",
    }

    def _post(self, client, payload):
        response = client.post("/mcp", content=json.dumps(payload), headers=self.HEADERS)
        self.assertEqual(response.status_code, 200)
        text = response.text
        data_lines = [
            line[len("data: ") :]
            for line in text.splitlines()
            if line.startswith("data: ")
        ]
        self.assertTrue(data_lines, "MCP response must contain an SSE data line")
        return json.loads(data_lines[-1])

    def test_mcp_initialize_and_list_tools(self):
        with TestClient(build_http_app(), base_url="http://localhost") as client:
            init = self._post(
                client,
                {
                    "jsonrpc": "2.0",
                    "id": 1,
                    "method": "initialize",
                    "params": {
                        "protocolVersion": "2025-06-18",
                        "capabilities": {},
                        "clientInfo": {"name": "django-test", "version": "1"},
                    },
                },
            )
            self.assertIn("result", init)
            self.assertEqual(init["result"]["serverInfo"]["name"], "yachaq-control")

            tools = self._post(
                client,
                {"jsonrpc": "2.0", "id": 2, "method": "tools/list", "params": {}},
            )
            names = {tool["name"] for tool in tools["result"]["tools"]}
            self.assertEqual(
                names,
                {
                    "platform_health",
                    "list_audit_receipts",
                    "get_wallet_balance",
                    "get_attestation_status",
                },
            )

    def test_mcp_platform_health_reaches_live_spring_api(self):
        with TestClient(build_http_app(), base_url="http://localhost") as client:
            response = self._post(
                client,
                {
                    "jsonrpc": "2.0",
                    "id": 3,
                    "method": "tools/call",
                    "params": {"name": "platform_health", "arguments": {}},
                },
            )
        self.assertFalse(response["result"]["isError"])
        payload = json.loads(response["result"]["content"][0]["text"])
        self.assertEqual(payload["status"], 200)
        self.assertEqual(payload["body"]["status"], "UP")

    def test_mcp_invalid_token_is_rejected_by_spring_api(self):
        self.assertTrue(
            os.environ.get("YACHAQ_API_URL", "").startswith("http"),
            "YACHAQ_API_URL must point to the running Spring API",
        )
        with TestClient(build_http_app(), base_url="http://localhost") as client:
            response = self._post(
                client,
                {
                    "jsonrpc": "2.0",
                    "id": 4,
                    "method": "tools/call",
                    "params": {
                        "name": "get_wallet_balance",
                        "arguments": {"access_token": "not-a-real-token"},
                    },
                },
            )
        text = response["result"]["content"][0]["text"]
        payload = json.loads(text)
        self.assertEqual(payload["status"], 401)
        self.assertEqual(payload["body"]["code"], "AUTH_001")
        self.assertNotIn("not-a-real-token", text)


class ControlHttpTests(TestCase):
    def test_root_reports_service(self):
        response = Client().get("/")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["service"], "yachaq-control")
        self.assertEqual(response.json()["mcp_endpoint"], "/mcp")

    def test_healthz_checks_database(self):
        response = Client().get("/healthz")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json(), {"status": "UP", "database": "UP"})
