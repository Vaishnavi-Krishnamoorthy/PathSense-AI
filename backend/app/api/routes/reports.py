from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.orm import Session

from app.api.dependencies import get_current_user
from app.database.connection import get_db
from app.models.user import User
from app.schemas.hazard import HazardCreate, HazardRead, ReportSubmission
from app.services.hazard_service import create_hazard, expire_stale_hazards, find_possible_duplicates, serialize_hazard

router = APIRouter(prefix="/reports", tags=["Community reports"])


@router.post(
    "",
    response_model=ReportSubmission,
    status_code=status.HTTP_201_CREATED,
    summary="Submit a community report",
    description="Creates a community hazard report and returns nearby same-category report IDs that may be duplicates. Existing reports are retained for review.",
    responses={401: {"description": "Missing, expired, or revoked token"}, 422: {"description": "Invalid request or unknown category"}},
)
def submit_report(
    payload: HazardCreate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    expire_stale_hazards(db)
    try:
        hazard = create_hazard(db, payload, user.id)
    except LookupError as exc:
        db.rollback()
        raise HTTPException(status_code=422, detail=str(exc))
    duplicates = find_possible_duplicates(db, hazard)
    return ReportSubmission(hazard=serialize_hazard(hazard), possible_duplicate_ids=duplicates)
