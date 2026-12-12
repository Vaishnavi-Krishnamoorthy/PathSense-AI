import uuid
from datetime import datetime

from sqlalchemy import Boolean, DateTime, ForeignKey, Integer, String, Uuid, func
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.database.base import Base, JSON_TYPE


class UserPreference(Base):
    __tablename__ = "user_preferences"

    id: Mapped[uuid.UUID] = mapped_column(Uuid(as_uuid=True), primary_key=True, default=uuid.uuid4)
    user_id: Mapped[uuid.UUID] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), unique=True, nullable=False)
    accessible_mode: Mapped[bool] = mapped_column(Boolean, nullable=False, default=True, server_default="true")
    voice_guidance_enabled: Mapped[bool] = mapped_column(Boolean, nullable=False, default=True, server_default="true")
    notification_radius_m: Mapped[int] = mapped_column(Integer, nullable=False, default=1000, server_default="1000")
    min_severity: Mapped[str] = mapped_column(String(16), nullable=False, default="LOW", server_default="LOW")
    category_filters: Mapped[list[str]] = mapped_column(JSON_TYPE, nullable=False, default=list)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), onupdate=func.now(), nullable=False)

    user: Mapped["User"] = relationship(back_populates="preferences")
