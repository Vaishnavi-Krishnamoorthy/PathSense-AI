import uuid

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.api.dependencies import get_current_user
from app.database.connection import get_db
from app.models.hazard import HazardReport
from app.models.hazard_history import HazardHistory
from app.models.verification import HazardVerification
from app.models.user import User
from app.schemas.hazard import HazardHistoryRead
from app.schemas.verification import VerificationCreate, VerificationRead
from app.services.hazard_service import expire_stale_hazards, get_hazard, record_history

router = APIRouter(prefix="/hazards", tags=["Verification and history"])


@router.post(
    "/{hazard_id}/verification",
    response_model=VerificationRead,
    status_code=status.HTTP_201_CREATED,
    summary="Verify or resolve a hazard report",
    description="Records a community verification vote. Reporters cannot verify their own submissions; every vote is retained as history.",
    responses={401: {"description": "Missing, expired, or revoked token"}, 403: {"description": "Reporter cannot verify their own report"}, 404: {"description": "Hazard not found"}, 409: {"description": "Hazard is inactive"}},
)
def verify_hazard(
    hazard_id: uuid.UUID,
    payload: VerificationCreate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    expire_stale_hazards(db)
    hazard = get_hazard(db, hazard_id)
    if hazard is None:
        raise HTTPException(status_code=404, detail="Hazard not found")
    if hazard.status != "active":
        raise HTTPException(status_code=409, detail="Only active hazards can receive verification votes")
    if hazard.reporter_id == user.id:
        raise HTTPException(status_code=403, detail="A reporter cannot verify their own report")
    vote = payload.status.value
    verification = HazardVerification(hazard_id=hazard.id, verifier_id=user.id, status=vote, note=payload.note)
    db.add(verification)
    if vote == "verified":
        hazard.verification_status = "verified"
    elif vote == "disputed":
        hazard.verification_status = "disputed"
    elif vote == "resolved":
        hazard.status = "resolved"
        hazard.verification_status = "verified"
    record_history(db, hazard, user.id, f"verification_{vote}")
    db.commit()
    db.refresh(verification)
    return verification


@router.get(
    "/{hazard_id}/verification",
    response_model=list[VerificationRead],
    summary="Read verification history",
    description="Lists community verification votes for a hazard in chronological order.",
    responses={404: {"description": "Hazard not found"}},
)
def read_verification_history(hazard_id: uuid.UUID, db: Session = Depends(get_db)):
    expire_stale_hazards(db)
    if get_hazard(db, hazard_id) is None:
        raise HTTPException(status_code=404, detail="Hazard not found")
    return db.scalars(
        select(HazardVerification).where(HazardVerification.hazard_id == hazard_id).order_by(HazardVerification.created_at)
    ).all()


@router.get(
    "/{hazard_id}/history",
    response_model=list[HazardHistoryRead],
    summary="Read hazard change history",
    description="Returns audit snapshots for report creation, updates, deletion, expiry, and verification changes.",
    responses={404: {"description": "Hazard not found"}},
)
def read_hazard_history(hazard_id: uuid.UUID, db: Session = Depends(get_db)):
    expire_stale_hazards(db)
    if get_hazard(db, hazard_id) is None:
        # A soft-deleted report remains available to its history through the internal table only.
        exists = db.get(HazardReport, hazard_id)
        if exists is None:
            raise HTTPException(status_code=404, detail="Hazard not found")
    rows = db.scalars(
        select(HazardHistory).where(HazardHistory.hazard_id == hazard_id).order_by(HazardHistory.created_at)
    ).all()
    return rows
