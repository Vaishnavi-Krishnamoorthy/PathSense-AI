# PathSense AI backend

FastAPI service for authentication, community hazard reports, PostGIS proximity search, accessibility preferences, verification history, and separate AI detection events.

## Requirements

- Python 3.11 or newer
- PostgreSQL 14 or newer with the PostGIS extension installed and enabled
- `psycopg` 3, SQLAlchemy 2, and Alembic (installed from `requirements.txt`)

## Windows PostgreSQL and PostGIS setup

Install a PostGIS bundle built for the same PostgreSQL major version as the server. For PostgreSQL 19, the official Windows downloads currently list PostGIS 3.7.0. Either run StackBuilder installed alongside PostgreSQL or download the PostgreSQL 19 bundle from the [official PostGIS Windows downloads](https://postgis.net/documentation/getting_started/install_windows/released_versions/) page.

For the existing PostgreSQL 19 installation, StackBuilder is at:

```powershell
& 'C:\Program Files\PostgreSQL\19\bin\stackbuilder.exe'
```

In StackBuilder, select the PostgreSQL 19 installation, open **Spatial Extensions**, select the PostGIS bundle, and finish the installer. Do not install a bundle for a different PostgreSQL major version. Confirm that the installer supplied the extension control file before creating or migrating databases:

```powershell
Test-Path 'C:\Program Files\PostgreSQL\19\share\extension\postgis.control'
```

It must return `True`. If `psql` is not on `PATH`, use its full path or add the PostgreSQL `bin` directory to the current PowerShell session:

```powershell
$env:Path = 'C:\Program Files\PostgreSQL\19\bin;' + $env:Path
psql --version
```

WSL is optional when using the native Windows PostgreSQL service. If a Linux environment is still needed for other work, follow [Microsoft's WSL installation instructions](https://learn.microsoft.com/en-us/windows/wsl/install); do not install a second PostgreSQL server in WSL unless you intend to manage a separate cluster and port.

## Local database and environment setup

From the repository root:

```powershell
cd backend
py -3.11 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
pip install -r requirements.txt
Copy-Item .env.example .env
```

`backend/.gitignore` excludes `.env`. Edit it locally and replace the example credentials in both database URLs with your PostgreSQL login. Do not commit `.env` or paste its contents into logs or chat. URL-encode reserved characters in database passwords. Use a unique random `JWT_SECRET_KEY`; production requires at least 32 characters.

Create a dedicated login and the two empty development databases from an administrator `psql` session. First inspect whether either database name already exists. If one exists, inspect and preserve its contents; do not drop or overwrite it. For example, check existing names with:

```sql
SELECT datname
FROM pg_database
WHERE datname IN ('pathsense_dev', 'pathsense_test');
```

For a new local setup with neither database present:

```sql
CREATE ROLE pathsense_app LOGIN;
```

Set the role password using the interactive `psql` command, which prompts without putting the password in the SQL statement or command history:

```text
\password pathsense_app
```

Then create only databases that do not already exist, and install PostGIS into each database as a PostgreSQL administrator:

```sql
CREATE DATABASE pathsense_dev OWNER pathsense_app;
CREATE DATABASE pathsense_test OWNER pathsense_app;
\connect pathsense_dev
CREATE EXTENSION IF NOT EXISTS postgis;
\connect pathsense_test
CREATE EXTENSION IF NOT EXISTS postgis;
SELECT PostGIS_Full_Version();
```

If the login already exists, reuse its configured credentials instead of creating or resetting it. Do not run these creation statements when the named databases already contain data.

## Migrations

From `backend/`, after confirming that `pathsense_dev` is the intended development database, run the forward migration and verify its revision:

```powershell
alembic upgrade head
alembic current
```

The initial migration creates the backend schema and seeds the eight hazard categories. It also defines a downgrade that drops tables; **do not run `alembic downgrade` against a database with data**. If `pathsense_dev` contains existing tables or data, stop and inspect its schema and Alembic revision before upgrading.

Useful read-only checks in `psql -d pathsense_dev`:

```sql
SELECT current_database();
SELECT extversion FROM pg_extension WHERE extname = 'postgis';
SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
ORDER BY table_name;
SELECT conrelid::regclass AS table_name, conname
FROM pg_constraint
WHERE contype = 'f'
ORDER BY table_name, conname;
SELECT count(*) AS category_count FROM hazard_categories;
SELECT slug FROM hazard_categories ORDER BY slug;
SELECT f_geography_column, type, srid
FROM geography_columns
WHERE f_table_name = 'hazard_reports';
SELECT indexname, indexdef
FROM pg_indexes
WHERE tablename = 'hazard_reports' AND indexname = 'ix_hazard_reports_location_gist';
```

The API uses `postgresql+psycopg://...` through SQLAlchemy. Start it from `backend/` after the migration:

```powershell
uvicorn app.main:app --reload
```

Interactive API documentation is available at `http://127.0.0.1:8000/docs`; ReDoc is at `/redoc`. FastAPI publishes request and response schemas at `/openapi.json`.

## Authentication

Register with `POST /api/auth/register`, then send the returned login token from `POST /api/auth/login` as `Authorization: Bearer <access_token>`. `POST /api/auth/logout` revokes the current JWT until its expiry. Passwords are hashed with Argon2id. Never commit `.env`.

## API outline

| Method | URL | Auth | Purpose |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | No | Create account |
| POST | `/api/auth/login` | No | Issue JWT |
| GET | `/api/auth/me` | Yes | Current account |
| POST | `/api/auth/logout` | Yes | Revoke current JWT |
| GET, PUT | `/api/users/me/preferences` | Yes | Read or update accessibility preferences |
| GET | `/api/hazards/categories` | No | List valid hazard category slugs |
| POST | `/api/hazards` | Yes | Create community report |
| GET | `/api/hazards` | No | Filter and page active reports |
| GET | `/api/hazards/nearby` | No | PostGIS radius query with distance in meters |
| GET, PUT, DELETE | `/api/hazards/{hazard_id}` | Read: no; write: yes | Read, update, soft-delete report (writes restricted to reporter) |
| POST | `/api/reports` | Yes | Create report and return possible duplicates within 50 m |
| POST | `/api/hazards/{hazard_id}/verification` | Yes | Verify, dispute, or resolve a report |
| GET | `/api/hazards/{hazard_id}/verification` | No | Read verification votes |
| GET | `/api/hazards/{hazard_id}/history` | No | Read audit history |
| POST | `/api/ai/detections` | Yes | Record model output without creating map reports |

Coordinates use WGS84 latitude and longitude. Nearby search radius is 1 to 50,000 meters (configurable maximum). Reports can be filtered by category and severity. Temporary reports expire when a read operation runs; a scheduled task can also run `python -m app.utils.expire_hazards` periodically to record expiry history promptly.

Rate limits are in-memory per process: 10 requests per minute to authentication endpoints and 120 per minute elsewhere by default. For multi-worker production deployments, enforce shared limits at the API gateway or with a shared backend. Configure allowed frontend origins with `CORS_ORIGINS`.

## Tests

By default, tests use an isolated in-memory SQLite database and do not connect to `DATABASE_URL`:

```powershell
cd backend
python -m pip install -r requirements.txt
python -m pytest -q
```

For PostgreSQL-backed tests, set `TEST_DATABASE_URL` in the ignored local `.env` to the local `pathsense_test` database, ensure PostGIS is enabled there, then run `python -m pytest -q`. The test fixture accepts only the `postgresql+psycopg` driver, a loopback host, and the exact `pathsense_test` database name; it fails before connecting for any other PostgreSQL target. The fixture recreates tables in this disposable test database before each test. Never point it at development or production data. An environment variable named `PATHSENSE_TEST_DATABASE_URL` can override the `.env` test URL and is subject to the same checks.

SQLite tests exercise the Haversine fallback and are useful for fast API tests; they do not verify PostGIS. PostgreSQL uses `geography(POINT,4326)`, a GiST spatial index, `ST_DWithin`, and `ST_Distance`. The PostgreSQL test fixture creates tables from ORM metadata, so Alembic must be verified separately against `pathsense_dev`.

## Troubleshooting

- **`psql` is not recognized:** run `C:\Program Files\PostgreSQL\19\bin\psql.exe` directly or add that `bin` folder to the current PowerShell `PATH` as shown above.
- **`postgis.control` is missing:** install the PostGIS package matching the installed PostgreSQL major version; PostGIS is not enabled just by installing the PostgreSQL server.
- **`CREATE EXTENSION postgis` fails:** confirm PostGIS files are installed under the active server's `share\extension` directory and run extension setup as a PostgreSQL administrator in each database.
- **Psycopg reports authentication failure:** check the host, port, database, role, and local `.env` values without printing the URL; percent-encode reserved password characters.
- **Alembic targets the wrong database:** inspect the local `DATABASE_URL` privately before running migrations. Do not use a test URL for migrations or a development URL for pytest.
