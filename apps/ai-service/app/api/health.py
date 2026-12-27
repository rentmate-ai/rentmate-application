from datetime import datetime, timezone
from fastapi import APIRouter, Request, Response

router = APIRouter(tags=["health"])


@router.head("/health")
@router.head("/api/v1/ai/health")
def health_head() -> Response:
    return Response(status_code=200)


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
