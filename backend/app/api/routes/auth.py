from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.api.dependencies import AuthContext, get_auth_context, get_current_user
from app.core.config import get_settings
from app.core.security import create_access_token
from app.database.connection import get_db
from app.models.user import RevokedToken, User
from app.schemas.auth import LoginRequest, MessageResponse, TokenResponse
from app.schemas.user import UserCreate, UserRead
from app.services.auth_service import authenticate_user, normalize_email, register_user

router = APIRouter(prefix="/auth", tags=["Authentication"])


@router.post(
    "/register",
    response_model=UserRead,
    status_code=status.HTTP_201_CREATED,
    summary="Register a user",
    description="Creates an account with an Argon2 password hash. Email addresses are normalized and unique.",
    responses={409: {"description": "Email already registered"}, 422: {"description": "Invalid request"}},
)
def register(payload: UserCreate, db: Session = Depends(get_db)):
    """Create a new PathSense account."""
    try:
        user = register_user(db, payload)
    except IntegrityError:
        db.rollback()
        raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail="Email is already registered")
    return user


@router.post(
    "/login",
    response_model=TokenResponse,
    summary="Log in",
    description="Exchanges an email and password for a short-lived signed bearer access token.",
    responses={401: {"description": "Invalid email or password"}, 422: {"description": "Invalid request"}},
)
def login(payload: LoginRequest, db: Session = Depends(get_db)):
    """Authenticate a user and issue a JWT."""
    user = authenticate_user(db, payload.email, payload.password)
    if user is None:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid email or password",
            headers={"WWW-Authenticate": "Bearer"},
        )
    token, _token_id, expires_at = create_access_token(str(user.id))
    expires_in = max(0, int((expires_at - datetime.now(timezone.utc)).total_seconds()))
    return TokenResponse(access_token=token, expires_in=expires_in, user=user)


@router.get(
    "/me",
    response_model=UserRead,
    summary="Get the current user",
    description="Returns the account associated with the bearer access token.",
    responses={401: {"description": "Missing, expired, or revoked token"}},
)
def read_current_user(user: User = Depends(get_current_user)):
    """Return the authenticated account."""
    return user


@router.post(
    "/logout",
    response_model=MessageResponse,
    summary="Log out",
    description="Revokes the current access token until its expiry time.",
    responses={401: {"description": "Missing, expired, or revoked token"}},
)
def logout(context: AuthContext = Depends(get_auth_context), db: Session = Depends(get_db)):
    """Revoke the presented JWT by its unique token ID."""
    token_id = str(context.claims["jti"])
    expires_at = datetime.fromtimestamp(int(context.claims["exp"]), tz=timezone.utc)
    db.add(RevokedToken(jti=token_id, user_id=context.user.id, expires_at=expires_at))
    db.commit()
    return MessageResponse(message="Logged out")
