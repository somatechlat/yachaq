"""Django settings for the YACHAQ control plane and MCP server."""
import os
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent.parent

# Required: fail closed when the secret is not provided.
SECRET_KEY = os.environ["DJANGO_SECRET_KEY"]

DEBUG = os.environ.get("DJANGO_DEBUG", "false").lower() == "true"

ALLOWED_HOSTS = [
    host.strip()
    for host in os.environ.get(
        "DJANGO_ALLOWED_HOSTS", "localhost,127.0.0.1,control,api"
    ).split(",")
    if host.strip()
]

INSTALLED_APPS = [
    "control",
]

MIDDLEWARE = [
    "django.middleware.security.SecurityMiddleware",
    "django.middleware.common.CommonMiddleware",
]

ROOT_URLCONF = "yachaq_control.urls"

TEMPLATES = []

WSGI_APPLICATION = "yachaq_control.wsgi.application"
ASGI_APPLICATION = "yachaq_control.asgi.application"

DATABASES = {
    "default": {
        "ENGINE": "django.db.backends.postgresql",
        "NAME": os.environ.get("CONTROL_DB_NAME", "yachaq_control"),
        "USER": os.environ.get("DB_USERNAME", "yachaq"),
        "PASSWORD": os.environ.get("DB_PASSWORD", "yachaq"),
        "HOST": os.environ.get("DB_HOST", "localhost"),
        "PORT": os.environ.get("DB_PORT", "55432"),
        "CONN_MAX_AGE": 60,
    }
}

LANGUAGE_CODE = "en-us"
TIME_ZONE = "UTC"
USE_I18N = True
USE_TZ = True

DEFAULT_AUTO_FIELD = "django.db.models.BigAutoField"

# Spring API base URL used by MCP tools.
YACHAQ_API_URL = os.environ.get("YACHAQ_API_URL", "http://localhost:55080").rstrip("/")
YACHAQ_HTTP_TIMEOUT_SECONDS = float(
    os.environ.get("YACHAQ_HTTP_TIMEOUT_SECONDS", "15")
)
