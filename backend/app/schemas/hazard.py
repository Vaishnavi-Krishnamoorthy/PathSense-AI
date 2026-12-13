import uuid
from datetime import datetime, timezone
from enum import Enum

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator


class Severity(str, Enum):
    LOW = "LOW"
    MEDIUM = "MEDIUM"
    HIGH = "HIGH"
    CRITICAL = "CRITICAL"


class HazardState(str, Enum):
    ACTIVE = "active"
    RESOLVED = "resolved"
    EXPIRED = "expired"


class VerificationState(str, Enum):
    UNVERIFIED = "unverified"
    VERIFIED = "verified"
    DISPUTED = "disputed"


class HazardCategoryRead(BaseModel):
    slug: str
    name: str


class HazardCreate(BaseModel):
    category: str = Field(min_length=2, max_length=64, pattern="^[a-z0-9_-]+$")
    description: str = Field(min_length=5, max_length=2000)
    latitude: float = Field(ge=-90, le=90, allow_inf_nan=False)
    longitude: float = Field(ge=-180, le=180, allow_inf_nan=False)
    severity: Severity = Severity.MEDIUM
    confidence: float = Field(default=0.5, ge=0, le=1, allow_inf_nan=False)
    direction: str | None = Field(default=None, max_length=32)
    distance_category: str | None = Field(default=None, pattern="^(near|medium|far)$")
    expires_at: datetime | None = None

    @model_validator(mode="after")
    def expiry_must_be_future(self):
        if self.expires_at is not None:
            expiry = self.expires_at
            if expiry.tzinfo is None:
                expiry = expiry.replace(tzinfo=timezone.utc)
            if expiry <= datetime.now(timezone.utc):
                raise ValueError("expires_at must be in the future")
            self.expires_at = expiry
        return self

    @field_validator("description")
    @classmethod
    def description_must_not_be_blank(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("description cannot be blank")
        return value


class HazardUpdate(BaseModel):
    category: str | None = Field(default=None, min_length=2, max_length=64, pattern="^[a-z0-9_-]+$")
    description: str | None = Field(default=None, min_length=5, max_length=2000)
    latitude: float | None = Field(default=None, ge=-90, le=90, allow_inf_nan=False)
    longitude: float | None = Field(default=None, ge=-180, le=180, allow_inf_nan=False)
    severity: Severity | None = None
    confidence: float | None = Field(default=None, ge=0, le=1, allow_inf_nan=False)
    direction: str | None = Field(default=None, max_length=32)
    distance_category: str | None = Field(default=None, pattern="^(near|medium|far)$")
    expires_at: datetime | None = None
    status: HazardState | None = None

    @model_validator(mode="after")
    def coordinates_must_be_updated_together(self):
        non_nullable_fields = {"category", "description", "latitude", "longitude", "severity", "confidence", "status"}
        explicit_nulls = sorted(
            field for field in non_nullable_fields if field in self.model_fields_set and getattr(self, field) is None
        )
        if explicit_nulls:
            raise ValueError(f"Fields cannot be null: {', '.join(explicit_nulls)}")
        if (self.latitude is None) != (self.longitude is None):
            raise ValueError("latitude and longitude must be provided together")
        if self.expires_at is not None:
            expiry = self.expires_at
            if expiry.tzinfo is None:
                expiry = expiry.replace(tzinfo=timezone.utc)
            if expiry <= datetime.now(timezone.utc):
                raise ValueError("expires_at must be in the future")
            self.expires_at = expiry
        return self

    @field_validator("description")
    @classmethod
    def optional_description_must_not_be_blank(cls, value: str | None) -> str | None:
        if value is None:
            return value
        value = value.strip()
        if not value:
            raise ValueError("description cannot be blank")
        return value


class HazardRead(BaseModel):
    id: uuid.UUID
    category: str
    description: str
    latitude: float
    longitude: float
    severity: Severity
    confidence: float
    direction: str | None
    distance_category: str | None
    verification_status: VerificationState
    status: HazardState
    reporter_id: uuid.UUID
    created_at: datetime
    updated_at: datetime
    expires_at: datetime | None
    distance_m: float | None = None


class HazardListResponse(BaseModel):
    items: list[HazardRead]
    total: int
    limit: int
    offset: int


class HazardHistoryRead(BaseModel):
    id: uuid.UUID
    hazard_id: uuid.UUID | None
    actor_id: uuid.UUID | None
    action: str
    snapshot: dict[str, object]
    created_at: datetime


class ReportSubmission(BaseModel):
    hazard: HazardRead
    possible_duplicate_ids: list[uuid.UUID]


class GeoLocation(BaseModel):
    latitude: float = Field(ge=-90, le=90, allow_inf_nan=False)
    longitude: float = Field(ge=-180, le=180, allow_inf_nan=False)


class DetectionDirection(str, Enum):
    FRONT = "front"
    CENTER = "center"
    LEFT = "left"
    RIGHT = "right"
    BEHIND = "behind"
    UNKNOWN = "unknown"


class AIDetectedHazard(BaseModel):
    class_name: str = Field(alias="class", min_length=1, max_length=64, pattern="^[a-zA-Z0-9_-]+$")
    confidence: float = Field(ge=0, le=1, allow_inf_nan=False)
    direction: DetectionDirection
    distance_category: str = Field(pattern="^(near|medium|far)$")
    severity: Severity
    bbox: list[float] = Field(min_length=4, max_length=4)

    model_config = ConfigDict(populate_by_name=True)

    @model_validator(mode="after")
    def bounding_box_has_positive_area(self):
        x1, y1, x2, y2 = self.bbox
        if any(value != value or value in (float("inf"), float("-inf")) for value in self.bbox):
            raise ValueError("bbox coordinates must be finite")
        if min(self.bbox) < 0 or x2 <= x1 or y2 <= y1:
            raise ValueError("bbox must contain positive-area nonnegative [x1, y1, x2, y2] coordinates")
        return self


class AIDetectionCreate(BaseModel):
    detected: bool
    hazards: list[AIDetectedHazard] = Field(max_length=100)
    location: GeoLocation | None = None

    @model_validator(mode="after")
    def detections_require_location_and_consistent_flag(self):
        if self.hazards and not self.detected:
            raise ValueError("detected must be true when hazards are provided")
        if self.detected and self.hazards and self.location is None:
            raise ValueError("location is required when hazards are detected")
        return self


class AIDetectionRead(BaseModel):
    id: uuid.UUID
    detected: bool
    hazards: list[dict[str, object]]
    latitude: float | None
    longitude: float | None
    created_at: datetime
    is_community_report: bool = False
