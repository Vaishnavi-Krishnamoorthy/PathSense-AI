import uuid
from datetime import datetime

from pydantic import BaseModel, ConfigDict, EmailStr, Field, field_validator, model_validator


class UserCreate(BaseModel):
    email: EmailStr
    display_name: str = Field(min_length=1, max_length=80)
    password: str = Field(min_length=10, max_length=128)

    @field_validator("display_name")
    @classmethod
    def display_name_must_not_be_blank(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("display_name cannot be blank")
        return value


class UserRead(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: uuid.UUID
    email: EmailStr
    display_name: str
    is_active: bool
    created_at: datetime


class UserPreferenceRead(BaseModel):
    id: uuid.UUID
    user_id: uuid.UUID
    accessible_mode: bool
    voice_guidance_enabled: bool
    notification_radius_m: int
    min_severity: str
    category_filters: list[str]
    updated_at: datetime


class UserPreferenceUpdate(BaseModel):
    accessible_mode: bool | None = None
    voice_guidance_enabled: bool | None = None
    notification_radius_m: int | None = Field(default=None, ge=50, le=50_000)
    min_severity: str | None = Field(default=None, pattern="^(LOW|MEDIUM|HIGH|CRITICAL)$")
    category_filters: list[str] | None = None

    @model_validator(mode="after")
    def non_nullable_preferences_cannot_be_null(self):
        non_nullable_fields = {
            "accessible_mode",
            "voice_guidance_enabled",
            "notification_radius_m",
            "min_severity",
            "category_filters",
        }
        explicit_nulls = sorted(
            field for field in non_nullable_fields if field in self.model_fields_set and getattr(self, field) is None
        )
        if explicit_nulls:
            raise ValueError(f"Fields cannot be null: {', '.join(explicit_nulls)}")
        return self
