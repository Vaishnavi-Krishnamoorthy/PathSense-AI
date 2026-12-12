import math
from typing import Any

from geoalchemy2 import Geography
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from app.models.hazard import HazardReport


def haversine_m(latitude_a: float, longitude_a: float, latitude_b: float, longitude_b: float) -> float:
    """Great-circle distance used by SQLite tests and non-PostGIS development databases."""
    earth_radius_m = 6_371_008.8
    lat_a, lat_b = math.radians(latitude_a), math.radians(latitude_b)
    delta_lat = math.radians(latitude_b - latitude_a)
    delta_lon = math.radians(longitude_b - longitude_a)
    term = math.sin(delta_lat / 2) ** 2 + math.cos(lat_a) * math.cos(lat_b) * math.sin(delta_lon / 2) ** 2
    return 2 * earth_radius_m * math.asin(min(1.0, math.sqrt(term)))


def nearby_hazards(
    db: Session,
    *,
    latitude: float,
    longitude: float,
    radius_m: int,
    category: str | None = None,
    severity: str | None = None,
    include_resolved: bool = False,
) -> list[tuple[HazardReport, float]]:
    filters: list[Any] = [HazardReport.deleted_at.is_(None)]
    if not include_resolved:
        filters.append(HazardReport.status == "active")
    if category:
        filters.append(HazardReport.category.has(slug=category))
    if severity:
        filters.append(HazardReport.severity == severity)

    if db.get_bind().dialect.name == "postgresql":
        point = func.ST_SetSRID(func.ST_MakePoint(longitude, latitude), 4326).cast(
            Geography(geometry_type="POINT", srid=4326, spatial_index=False)
        )
        distance = func.ST_Distance(HazardReport.location, point).label("distance_m")
        statement = (
            select(HazardReport, distance)
            .where(*filters, func.ST_DWithin(HazardReport.location, point, radius_m))
            .order_by(distance.asc())
        )
        return [(hazard, float(distance_m)) for hazard, distance_m in db.execute(statement).all()]

    hazards = db.scalars(select(HazardReport).where(*filters)).all()
    nearby = [
        (hazard, haversine_m(latitude, longitude, hazard.latitude, hazard.longitude))
        for hazard in hazards
    ]
    return sorted(((hazard, distance) for hazard, distance in nearby if distance <= radius_m), key=lambda item: item[1])
