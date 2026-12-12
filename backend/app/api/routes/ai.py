from fastapi import APIRouter, Depends, status
from sqlalchemy.orm import Session

from app.api.dependencies import get_current_user
from app.database.connection import get_db
from app.models.ai_detection import AIDetection
from app.models.user import User
from app.schemas.hazard import AIDetectionCreate, AIDetectionRead

router = APIRouter(prefix="/ai", tags=["AI detections"])


@router.post(
    "/detections",
    response_model=AIDetectionRead,
    status_code=status.HTTP_201_CREATED,
    summary="Record an AI detection event",
    description="Validates and stores real-time model output separately. This endpoint never creates or verifies a community hazard report.",
    responses={401: {"description": "Missing, expired, or revoked token"}, 422: {"description": "Invalid detection payload"}},
)
def record_ai_detection(
    payload: AIDetectionCreate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    detection = AIDetection(
        submitted_by=user.id,
        detected=payload.detected,
        hazards=[item.model_dump(by_alias=True) for item in payload.hazards],
        latitude=payload.location.latitude if payload.location else None,
        longitude=payload.location.longitude if payload.location else None,
        location=(payload.location.latitude, payload.location.longitude) if payload.location else None,
    )
    db.add(detection)
    db.commit()
    db.refresh(detection)
    return AIDetectionRead(
        id=detection.id,
        detected=detection.detected,
        hazards=detection.hazards,
        latitude=detection.latitude,
        longitude=detection.longitude,
        created_at=detection.created_at,
        is_community_report=False,
    )
