import uuid
from datetime import datetime
from enum import Enum

from pydantic import BaseModel, Field


class VerificationVote(str, Enum):
    VERIFIED = "verified"
    DISPUTED = "disputed"
    RESOLVED = "resolved"


class VerificationCreate(BaseModel):
    status: VerificationVote
    note: str | None = Field(default=None, max_length=500)


class VerificationRead(BaseModel):
    id: uuid.UUID
    hazard_id: uuid.UUID
    verifier_id: uuid.UUID
    status: VerificationVote
    note: str | None
    created_at: datetime
