from django.db import connection
from django.http import JsonResponse


def root(request):
    return JsonResponse(
        {
            "service": "yachaq-control",
            "status": "UP",
            "mcp_endpoint": "/mcp",
        }
    )


def healthz(request):
    try:
        with connection.cursor() as cursor:
            cursor.execute("SELECT 1")
            cursor.fetchone()
    except Exception:
        return JsonResponse({"status": "DOWN", "database": "DOWN"}, status=503)
    return JsonResponse({"status": "UP", "database": "UP"})
