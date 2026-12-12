import uuid
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Query, Response, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.api.dependencies import get_current_user
from app.core.config import get_settings
from app.database.connection import get_db
from app.models.hazard import HazardCategory, HazardReport
from app.models.user import User
from app.schemas.hazard import (
    HazardCategoryRead,
    HazardCreate,
    HazardListResponse,
    HazardRead,
    HazardState,
    HazardUpdate,
    Severity,
)
from app.services.hazard_service import (
    create_hazard,
    expire_stale_hazards,
    get_hazard,
    list_hazards,
    record_history,
    serialize_hazard,
    update_hazard,
)
from app.services.location_service import nearby_hazards

router = APIRouter(prefix="/hazards", tags=["Hazards"])


@router.get(
    "/categories",
    response_model=list[HazardCategoryRead],
    summary="List hazard categories",
    description="Returns the configured category slugs accepted by hazard reports and AI detections.",
)
def read_categories(db: Session = Depends(get_db)):
    return db.scalars(select(HazardCategory).order_by(HazardCategory.name)).all()


@router.post(
    "",
    response_model=HazardRead,
    status_code=status.HTTP_201_CREATED,
    summary="Create a community hazard report",
    description="Stores a community-submitted hazard. Authentication is required; AI detections use a separate endpoint and do not create reports.",
    responses={401: {"description": "Missing, expired, or revoked token"}, 422: {"description": "Invalid coordinates, category, or fields"}},
)
def create_community_hazard(
    payload: HazardCreate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    try:
        hazard = create_hazard(db, payload, user.id)
    except LookupError as exc:
        db.rollback()
        raise HTTPException(status_code=status.HTTP_422_UNPROCESSABLE_ENTITY, detail=str(exc))
    return serialize_hazard(hazard)


@router.get(
    "/nearby",
    response_model=list[HazardRead],
    summary="Find nearby hazards",
    description="Searches active, non-expired reports within a radius. PostgreSQL uses PostGIS geography distance and spatial filtering. Coordinates are WGS84 degrees; returned distances are meters.",
    responses={422: {"description": "Invalid coordinates, radius, or filter"}, 429: {"description": "Rate limit exceeded"}},
)
def read_nearby_hazards(
    latitude: float = Query(ge=-90, le=90, allow_inf_nan=False, description="WGS84 latitude"),
    longitude: float = Query(ge=-180, le=180, allow_inf_nan=False, description="WGS84 longitude"),
    radius_m: int = Query(default=1000, ge=1, le=50_000, description="Search radius in meters"),
    category: str | None = Query(default=None, min_length=2, max_length=64),
    severity: Severity | None = Query(default=None),
    db: Session = Depends(get_db),
):
    settings = get_settings()
    if radius_m > settings.max_nearby_radius_m:
        raise HTTPException(status_code=422, detail=f"radius_m cannot exceed {settings.max_nearby_radius_m}")
    expire_stale_hazards(db)
    rows = nearby_hazards(
        db,
        latitude=latitude,
        longitude=longitude,
        radius_m=radius_m,
        category=category,
        severity=severity.value if severity else None,
    )
    return [serialize_hazard(hazard, distance) for hazard, distance in rows]


@router.get(
    "",
    response_model=HazardListResponse,
    summary="List hazard reports",
    description="Returns paginated active reports by default. Category, severity, and status filters are optional.",
    responses={422: {"description": "Invalid query filters"}, 429: {"description": "Rate limit exceeded"}},
)
def read_hazards(
    category: str | None = Query(default=None, min_length=2, max_length=64),
    severity: Severity | None = Query(default=None),
    state: HazardState | None = Query(default=None, alias="status"),
    limit: int = Query(default=100, ge=1, le=500),
    offset: int = Query(default=0, ge=0),
    db: Session = Depends(get_db),
):
    expire_stale_hazards(db)
    rows, total = list_hazards(
        db,
        category=category,
        severity=severity.value if severity else None,
        status=state.value if state else None,
        limit=limit,
        offset=offset,
    )
    return HazardListResponse(items=[serialize_hazard(row) for row in rows], total=total, limit=limit, offset=offset)


@router.get(
    "/{hazard_id}",
    response_model=HazardRead,
    summary="Get a hazard report",
    description="Returns one active, resolved, or expired community report by identifier.",
    responses={404: {"description": "Hazard not found"}, 422: {"description": "Invalid hazard ID"}},
)
def read_hazard(hazard_id: uuid.UUID, db: Session = Depends(get_db)):
    expire_stale_hazards(db)
    hazard = get_hazard(db, hazard_id)
    if hazard is None:
        raise HTTPException(status_code=404, detail="Hazard not found")
    return serialize_hazard(hazard)


@router.put(
    "/{hazard_id}",
    response_model=HazardRead,
    summary="Update a hazard report",
    description="Updates a report owned by the authenticated reporter. Ownership is checked before any field is changed.",
    responses={401: {"description": "Missing, expired, or revoked token"}, 403: {"description": "Report belongs to another user"}, 404: {"description": "Hazard not found"}, 422: {"description": "Invalid request"}},
)
def update_community_hazard(
    hazard_id: uuid.UUID,
    payload: HazardUpdate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    hazard = get_hazard(db, hazard_id)
    if hazard is None:
        raise HTTPException(status_code=404, detail="Hazard not found")
    if hazard.reporter_id != user.id:
        raise HTTPException(status_code=403, detail="Only the reporter can update this hazard")
    try:
        hazard = update_hazard(db, hazard, payload, user.id)
    except LookupError as exc:
        db.rollback()
        raise HTTPException(status_code=422, detail=str(exc))
    return serialize_hazard(hazard)


@router.delete(
    "/{hazard_id}",
    status_code=status.HTTP_204_NO_CONTENT,
    summary="Delete a hazard report",
    description="Soft deletes a report owned by the authenticated reporter and retains an audit history entry.",
    responses={401: {"description": "Missing, expired, or revoked token"}, 403: {"description": "Report belongs to another user"}, 404: {"description": "Hazard not found"}},
)
def delete_community_hazard(
    hazard_id: uuid.UUID,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    hazard = get_hazard(db, hazard_id)
    if hazard is None:
        raise HTTPException(status_code=404, detail="Hazard not found")
    if hazard.reporter_id != user.id:
        raise HTTPException(status_code=403, detail="Only the reporter can delete this hazard")
    hazard.deleted_at = datetime.now(timezone.utc)
    hazard.status = "resolved"
    record_history(db, hazard, user.id, "deleted")
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)
