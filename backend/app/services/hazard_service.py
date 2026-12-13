from datetime import datetime, timezone
from uuid import UUID

from sqlalchemy import func, select
from sqlalchemy.orm import Session, joinedload

from app.models.hazard import HazardCategory, HazardReport
from app.models.hazard_history import HazardHistory
from app.schemas.hazard import HazardCreate, HazardRead, HazardUpdate
from app.services.location_service import nearby_hazards

CATEGORY_SEEDS = [
    ("pothole", "Pothole"),
    ("obstacle", "Obstacle"),
    ("construction", "Construction"),
    ("stairs", "Stairs"),
    ("blocked_path", "Blocked path"),
    ("uneven_surface", "Uneven surface"),
    ("traffic", "Traffic"),
    ("other", "Other"),
]


def ensure_categories(db: Session) -> None:
    existing = set(db.scalars(select(HazardCategory.slug)).all())
    missing = [(slug, name) for slug, name in CATEGORY_SEEDS if slug not in existing]
    if missing:
        db.add_all(HazardCategory(slug=slug, name=name) for slug, name in missing)
        db.commit()


def get_category(db: Session, slug: str) -> HazardCategory | None:
    return db.scalar(select(HazardCategory).where(HazardCategory.slug == slug))


def hazard_snapshot(hazard: HazardReport) -> dict[str, object]:
    return {
        "id": str(hazard.id),
        "category": hazard.category.slug if hazard.category else None,
        "description": hazard.description,
        "latitude": hazard.latitude,
        "longitude": hazard.longitude,
        "severity": hazard.severity,
        "confidence": hazard.confidence,
        "direction": hazard.direction,
        "distance_category": hazard.distance_category,
        "verification_status": hazard.verification_status,
        "status": hazard.status,
        "reporter_id": str(hazard.reporter_id),
        "created_at": hazard.created_at.isoformat() if hazard.created_at else None,
        "updated_at": hazard.updated_at.isoformat() if hazard.updated_at else None,
        "expires_at": hazard.expires_at.isoformat() if hazard.expires_at else None,
        "deleted_at": hazard.deleted_at.isoformat() if hazard.deleted_at else None,
    }


def record_history(db: Session, hazard: HazardReport, actor_id: UUID | None, action: str) -> None:
    db.add(HazardHistory(hazard_id=hazard.id, actor_id=actor_id, action=action, snapshot=hazard_snapshot(hazard)))


def serialize_hazard(hazard: HazardReport, distance_m: float | None = None) -> HazardRead:
    return HazardRead(
        id=hazard.id,
        category=hazard.category.slug,
        description=hazard.description,
        latitude=hazard.latitude,
        longitude=hazard.longitude,
        severity=hazard.severity,
        confidence=hazard.confidence,
        direction=hazard.direction,
        distance_category=hazard.distance_category,
        verification_status=hazard.verification_status,
        status=hazard.status,
        reporter_id=hazard.reporter_id,
        created_at=hazard.created_at,
        updated_at=hazard.updated_at,
        expires_at=hazard.expires_at,
        distance_m=round(distance_m, 2) if distance_m is not None else None,
    )


def create_hazard(db: Session, payload: HazardCreate, reporter_id: UUID) -> HazardReport:
    category = get_category(db, payload.category)
    if category is None:
        raise LookupError("Unknown hazard category")
    hazard = HazardReport(
        category_id=category.id,
        description=payload.description.strip(),
        latitude=payload.latitude,
        longitude=payload.longitude,
        location=(payload.latitude, payload.longitude),
        severity=payload.severity.value,
        confidence=payload.confidence,
        direction=payload.direction,
        distance_category=payload.distance_category,
        reporter_id=reporter_id,
        expires_at=payload.expires_at,
        status="active",
        verification_status="unverified",
    )
    db.add(hazard)
    db.flush()
    db.refresh(hazard)
    record_history(db, hazard, reporter_id, "created")
    db.commit()
    db.refresh(hazard)
    return db.scalar(select(HazardReport).options(joinedload(HazardReport.category)).where(HazardReport.id == hazard.id))


def find_possible_duplicates(db: Session, hazard: HazardReport, radius_m: int = 50) -> list[UUID]:
    candidates = nearby_hazards(
        db,
        latitude=hazard.latitude,
        longitude=hazard.longitude,
        radius_m=radius_m,
        category=hazard.category.slug,
    )
    return [candidate.id for candidate, _distance in candidates if candidate.id != hazard.id]


def expire_stale_hazards(db: Session) -> int:
    now = datetime.now(timezone.utc)
    expired = db.scalars(
        select(HazardReport)
        .options(joinedload(HazardReport.category))
        .where(
            HazardReport.status == "active",
            HazardReport.deleted_at.is_(None),
            HazardReport.expires_at.is_not(None),
            HazardReport.expires_at <= now,
        )
    ).all()
    for hazard in expired:
        hazard.status = "expired"
        hazard.updated_at = now
        record_history(db, hazard, None, "expired")
    if expired:
        db.commit()
    return len(expired)


def list_hazards(
    db: Session,
    *,
    category: str | None,
    severity: str | None,
    status: str | None,
    limit: int,
    offset: int,
) -> tuple[list[HazardReport], int]:
    filters = [HazardReport.deleted_at.is_(None)]
    if status:
        filters.append(HazardReport.status == status)
    else:
        filters.append(HazardReport.status == "active")
    if category:
        filters.append(HazardReport.category.has(slug=category))
    if severity:
        filters.append(HazardReport.severity == severity)
    total = db.scalar(select(func.count()).select_from(HazardReport).where(*filters)) or 0
    rows = db.scalars(
        select(HazardReport)
        .options(joinedload(HazardReport.category))
        .where(*filters)
        .order_by(HazardReport.created_at.desc())
        .limit(limit)
        .offset(offset)
    ).all()
    return rows, total


def get_hazard(db: Session, hazard_id: UUID) -> HazardReport | None:
    return db.scalar(
        select(HazardReport)
        .options(joinedload(HazardReport.category))
        .where(HazardReport.id == hazard_id, HazardReport.deleted_at.is_(None))
    )


def update_hazard(db: Session, hazard: HazardReport, payload: HazardUpdate, actor_id: UUID) -> HazardReport:
    updates = payload.model_dump(exclude_unset=True)
    if not updates:
        raise LookupError("At least one field is required")
    if "category" in updates:
        category = get_category(db, updates.pop("category"))
        if category is None:
            raise LookupError("Unknown hazard category")
        hazard.category = category
    if "severity" in updates and updates["severity"] is not None:
        updates["severity"] = updates["severity"].value
    if "status" in updates and updates["status"] is not None:
        updates["status"] = updates["status"].value
        if updates["status"] == "active":
            expiry = updates.get("expires_at", hazard.expires_at)
            if expiry is not None:
                if expiry.tzinfo is None:
                    expiry = expiry.replace(tzinfo=timezone.utc)
                if expiry <= datetime.now(timezone.utc):
                    raise LookupError("An expired hazard needs a future expires_at before it can be reactivated")
    if updates.get("latitude") is not None and updates.get("longitude") is not None:
        hazard.location = (updates["latitude"], updates["longitude"])
    for key, value in updates.items():
        setattr(hazard, key, value)
    hazard.updated_at = datetime.now(timezone.utc)
    record_history(db, hazard, actor_id, "updated")
    db.commit()
    return get_hazard(db, hazard.id)
