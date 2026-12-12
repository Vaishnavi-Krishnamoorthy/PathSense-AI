from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.api.dependencies import get_current_user
from app.database.connection import get_db
from app.models.hazard import HazardCategory
from app.models.preference import UserPreference
from app.models.user import User
from app.schemas.user import UserPreferenceRead, UserPreferenceUpdate

router = APIRouter(prefix="/users", tags=["Users and preferences"])


@router.get(
    "/me/preferences",
    response_model=UserPreferenceRead,
    summary="Get accessibility preferences",
    description="Returns the current user's guidance, distance, and hazard-category preferences, creating defaults on first access.",
    responses={401: {"description": "Missing, expired, or revoked token"}},
)
def get_preferences(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    preference = db.scalar(select(UserPreference).where(UserPreference.user_id == user.id))
    if preference is None:
        preference = UserPreference(user_id=user.id)
        db.add(preference)
        db.commit()
        db.refresh(preference)
    return preference


@router.put(
    "/me/preferences",
    response_model=UserPreferenceRead,
    summary="Update accessibility preferences",
    description="Updates only the supplied preference fields. Category filters must use known category slugs.",
    responses={401: {"description": "Missing, expired, or revoked token"}, 422: {"description": "Invalid preference values"}},
)
def update_preferences(
    payload: UserPreferenceUpdate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    values = payload.model_dump(exclude_unset=True)
    if "category_filters" in values and values["category_filters"] is not None:
        known = set(db.scalars(select(HazardCategory.slug).where(HazardCategory.slug.in_(values["category_filters"]))).all())
        unknown = sorted(set(values["category_filters"]) - known)
        if unknown:
            raise HTTPException(status_code=status.HTTP_422_UNPROCESSABLE_ENTITY, detail=f"Unknown categories: {', '.join(unknown)}")
    preference = db.scalar(select(UserPreference).where(UserPreference.user_id == user.id))
    if preference is None:
        preference = UserPreference(user_id=user.id)
        db.add(preference)
    for key, value in values.items():
        setattr(preference, key, value)
    db.commit()
    db.refresh(preference)
    return preference
