import hashlib
from dataclasses import dataclass
from typing import Optional

import jwt
from fastapi import Header, HTTPException, status

from app.config import settings


@dataclass(frozen=True)
class AuthenticatedUser:
    user_id: str
    email: Optional[str]
    roles: list[str]
    raw_token: str


def _signing_key() -> bytes:
    return hashlib.sha256(settings.jwt_access_secret.encode("utf-8")).digest()


def decode_bearer_token(authorization: Optional[str]) -> Optional[AuthenticatedUser]:
    if not authorization or not authorization.startswith("Bearer "):
        return None
    token = authorization[len("Bearer ") :].strip()
    if not token:
        return None
    try:
        payload = jwt.decode(
            token,
            _signing_key(),
            algorithms=["HS256"],
            issuer=settings.jwt_issuer,
        )
        return AuthenticatedUser(
            user_id=str(payload["sub"]),
            email=payload.get("email"),
            roles=list(payload.get("roles") or []),
            raw_token=token,
        )
    except Exception:
        return None


def require_user(
    authorization: Optional[str] = Header(default=None),
) -> AuthenticatedUser:
    user = decode_bearer_token(authorization)
    if user is None:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail={
                "error": {
                    "code": "UNAUTHORIZED",
                    "message": "Authentication required.",
                }
            },
        )
    return user


def optional_user(
    authorization: Optional[str] = Header(default=None),
) -> Optional[AuthenticatedUser]:
    return decode_bearer_token(authorization)
