import uuid
from dataclasses import dataclass
from datetime import datetime, timezone

import jwt
from fastapi import Depends, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy.orm import Session

from app.core.security import decode_access_token
from app.database.connection import get_db
from app.models.user import RevokedToken, User

bearer_scheme = HTTPBearer(auto_error=False, scheme_name="BearerAuth", description="JWT access token")


@dataclass
class AuthContext:
    user: User
    claims: dict[str, object]


def get_auth_context(
    credentials: HTTPAuthorizationCredentials | None = Depends(bearer_scheme),
    db: Session = Depends(get_db),
) -> AuthContext:
    unauthorized = HTTPException(
        status_code=status.HTTP_401_UNAUTHORIZED,
        detail="Valid bearer token required",
        headers={"WWW-Authenticate": "Bearer"},
    )
    if credentials is None:
        raise unauthorized
    try:
        claims = decode_access_token(credentials.credentials)
        subject = uuid.UUID(str(claims["sub"]))
        token_id = str(claims["jti"])
        expires = int(claims["exp"])
    except (jwt.PyJWTError, KeyError, TypeError, ValueError):
        raise unauthorized
    revoked = db.get(RevokedToken, token_id)
    if revoked is not None:
        raise unauthorized
    user = db.get(User, subject)
    if user is None or not user.is_active:
        raise unauthorized
    # PyJWT verifies exp too; this explicit guard keeps the intent clear if decode options change.
    if datetime.fromtimestamp(expires, tz=timezone.utc) <= datetime.now(timezone.utc):
        raise unauthorized
    return AuthContext(user=user, claims=claims)


def get_current_user(context: AuthContext = Depends(get_auth_context)) -> User:
    return context.user
