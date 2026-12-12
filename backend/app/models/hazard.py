import uuid
from datetime import datetime

from sqlalchemy import DateTime, Float, ForeignKey, Index, String, Uuid, func
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.database.base import Base
from app.models.geo import GeoPoint


class HazardCategory(Base):
    __tablename__ = "hazard_categories"

    id: Mapped[int] = mapped_column(primary_key=True, autoincrement=True)
    slug: Mapped[str] = mapped_column(String(64), unique=True, nullable=False)
    name: Mapped[str] = mapped_column(String(100), nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), nullable=False)

    hazards: Mapped[list["HazardReport"]] = relationship(back_populates="category")


class HazardReport(Base):
    __tablename__ = "hazard_reports"
    __table_args__ = (
        Index("ix_hazard_reports_location_gist", "location", postgresql_using="gist"),
        Index("ix_hazard_reports_status_expiry", "status", "expires_at"),
    )

    id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4)
    category_id: Mapped[int] = mapped_column(ForeignKey("hazard_categories.id", ondelete="RESTRICT"), nullable=False, index=True)
    description: Mapped[str] = mapped_column(String(2000), nullable=False)
    latitude: Mapped[float] = mapped_column(Float, nullable=False)
    longitude: Mapped[float] = mapped_column(Float, nullable=False)
    location: Mapped[object] = mapped_column(GeoPoint(), nullable=False)
    severity: Mapped[str] = mapped_column(String(16), nullable=False, default="MEDIUM")
    confidence: Mapped[float] = mapped_column(Float, nullable=False, default=1.0)
    direction: Mapped[str | None] = mapped_column(String(32))
    distance_category: Mapped[str | None] = mapped_column(String(16))
    verification_status: Mapped[str] = mapped_column(String(16), nullable=False, default="unverified")
    status: Mapped[str] = mapped_column(String(16), nullable=False, default="active", index=True)
    reporter_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id", ondelete="RESTRICT"), nullable=False, index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), nullable=False)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), onupdate=func.now(), nullable=False)
    expires_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), index=True)
    deleted_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))

    category: Mapped[HazardCategory] = relationship(back_populates="hazards")
    reporter: Mapped["User"] = relationship(back_populates="hazards")
    verifications: Mapped[list["HazardVerification"]] = relationship(back_populates="hazard")
