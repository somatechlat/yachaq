"""ASGI entry point: Django HTTP routes plus the MCP server at /mcp."""
import os

from django.core.asgi import get_asgi_application

os.environ.setdefault("DJANGO_SETTINGS_MODULE", "yachaq_control.settings")

django_app = get_asgi_application()

from control.mcp_server import build_http_app  # noqa: E402

mcp_app = build_http_app()


async def application(scope, receive, send):
    if scope["type"] == "lifespan":
        await mcp_app(scope, receive, send)
        return
    if scope["type"] == "http" and scope.get("path", "").startswith("/mcp"):
        await mcp_app(scope, receive, send)
        return
    await django_app(scope, receive, send)
