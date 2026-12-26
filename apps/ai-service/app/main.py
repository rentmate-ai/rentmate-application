from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware

from app.api.conversations import router as ai_router
from app.api.health import router as health_router
from app.config import settings

app = FastAPI(
    title="RentMate AI Orchestration Service",
    version="0.2.0",
    description="Conversational search, filter extraction, and grounded ranking service.",
)

origins = [o.strip() for o in settings.cors_allowed_origins.split(",") if o.strip()]
app.add_middleware(
    CORSMiddleware,
    allow_origins=origins,
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

app.include_router(health_router)
app.include_router(ai_router)
