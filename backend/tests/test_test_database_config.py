import pytest

from tests.conftest import resolve_test_database_url


def test_test_database_defaults_to_isolated_in_memory_sqlite():
    assert resolve_test_database_url(None) == "sqlite+pysqlite:///:memory:"


def test_postgres_test_database_requires_exact_local_disposable_target():
    safe_url = "postgresql+psycopg://localhost/pathsense_test"
    assert resolve_test_database_url(safe_url) == safe_url

    for unsafe_url in (
        "postgresql+psycopg://localhost/pathsense_dev",
        "postgresql+psycopg://database.example/pathsense_test",
        "postgresql+asyncpg://localhost/pathsense_test",
        "sqlite+pysqlite:///pathsense_test.db",
        "not-a-database-url",
    ):
        with pytest.raises(RuntimeError):
            resolve_test_database_url(unsafe_url)
