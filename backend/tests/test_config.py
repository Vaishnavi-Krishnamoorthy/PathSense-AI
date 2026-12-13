import pytest
from pydantic import ValidationError

from app.core.config import Settings


def test_production_requires_postgres_and_strong_jwt_secret():
    with pytest.raises(ValidationError):
        Settings(
            app_env="production",
            database_url="sqlite+pysqlite:///pathsense.db",
            jwt_secret_key="weak",
        )

    settings = Settings(
        app_env="production",
        database_url="postgresql+psycopg://pathsense:configured-password@localhost:5432/pathsense",
        jwt_secret_key="a-unique-production-secret-that-is-long-enough",
        cors_origins="https://pathsense.example",
    )
    assert settings.database_url.startswith("postgresql+psycopg://")


def test_production_rejects_wildcard_cors_origin():
    with pytest.raises(ValidationError):
        Settings(
            app_env="production",
            database_url="postgresql+psycopg://pathsense:configured-password@localhost:5432/pathsense",
            jwt_secret_key="a-unique-production-secret-that-is-long-enough",
            cors_origins="*",
        )
