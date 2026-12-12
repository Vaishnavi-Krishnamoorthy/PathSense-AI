# PathSense AI backend

FastAPI service for authentication, community hazard reports, PostGIS proximity search, accessibility preferences, verification history, and separate AI detection events.

## Requirements

- Python 3.11 or newer
- PostgreSQL 14 or newer with PostGIS enabled

## Local setup

From the repository root:

```powershell
cd backend
py -3.11 -m venv .venv
.\.venv\Scripts\Activate.ps1
python -m pip install --upgrade pip
pip install -r requirements.txt
Copy-Item .env.example .env
```

Edit `.env` with your PostgreSQL URL and a unique random `JWT_SECRET_KEY` (at least 32 characters for production). Create the database, then enable PostGIS and run migrations:

```sql
CREATE DATABASE pathsense;
\c pathsense
CREATE EXTENSION IF NOT EXISTS postgis;
```

```powershell
alembic upgrade head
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

Tests use a separate in-memory SQLite database and do not connect to the configured PostgreSQL database:

```powershell
cd backend
python -m pip install -r requirements.txt
pytest -q
```

The test database exercises API behavior and the Haversine fallback for proximity. PostgreSQL deployments use PostGIS `geography(POINT,4326)`, a GiST spatial index, `ST_DWithin`, and `ST_Distance`.
