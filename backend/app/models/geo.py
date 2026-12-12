from typing import Any

from geoalchemy2 import Geography
from geoalchemy2.elements import WKTElement
from sqlalchemy import String
from sqlalchemy.types import TypeDecorator


class GeoPoint(TypeDecorator[Any]):
    """Store WGS84 points as PostGIS geography and as WKT in SQLite tests."""

    impl = String
    cache_ok = True

    def load_dialect_impl(self, dialect):
        if dialect.name == "postgresql":
            return dialect.type_descriptor(Geography(geometry_type="POINT", srid=4326, spatial_index=False))
        return dialect.type_descriptor(String(80))

    def process_bind_param(self, value, dialect):
        if value is None:
            return None
        latitude, longitude = value
        point_wkt = f"POINT({longitude} {latitude})"
        if dialect.name == "postgresql":
            return WKTElement(point_wkt, srid=4326)
        return point_wkt
