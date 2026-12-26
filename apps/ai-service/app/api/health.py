from datetime import datetime, timezone
from fastapi import APIRouter, Request

router = APIRouter(tags=["health"])


@router.get("/health")
@router.get("/api/v1/ai/health")
def health(request: Request) -> dict:
    request_id = request.headers.get("X-Request-Id", "generated")
    return {
        "data": {
            "service": "rentmate-ai-service",
            "status": "UP",
            "database": "mongodb",
            "defaultCountry": "IN",
            "defaultCurrency": "INR",
            "timestamp": datetime.now(timezone.utc).isoformat(),
        },
        "meta": {"requestId": request_id},
    }
