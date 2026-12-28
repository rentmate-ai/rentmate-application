from datetime import datetime, timezone
import json
from typing import Any, Optional
import uuid

from fastapi import APIRouter, Depends, HTTPException, Query, Request, status
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field

from app.agents.models import SearchFilters
from app.agents.orchestrator import AiSearchOrchestrator
from app.auth import AuthenticatedUser, optional_user, require_user
from app.db import get_db

router = APIRouter(prefix="/api/v1/ai", tags=["ai"])
orchestrator = AiSearchOrchestrator()


class CreateConversationRequest(BaseModel):
    title: Optional[str] = Field(default=None, max_length=180)
    locale: str = "en-IN"


class SendMessageRequest(BaseModel):
    message: str = Field(min_length=1, max_length=2000)


class PreviewSearchRequest(BaseModel):
    query: str = Field(min_length=1, max_length=2000)
    previousFilters: Optional[SearchFilters] = None


class ExtractPreferencesRequest(BaseModel):
    message: str = Field(min_length=1, max_length=2000)


class ExplainMatchRequest(BaseModel):
    filters: Optional[SearchFilters] = None


class GenerateListingDraftRequest(BaseModel):
    prompt: str = Field(min_length=5, max_length=12000)
    currentDraft: Optional[dict[str, Any]] = None


class GenerateAlertDraftRequest(BaseModel):
    prompt: str = Field(min_length=3, max_length=1000)


class ResolveNearbyRequest(BaseModel):
    query: str = Field(min_length=2, max_length=300)


class ExtractExternalPostsRequest(BaseModel):
    rawText: str = Field(min_length=15, max_length=30000)
    sourceUrl: Optional[str] = Field(default=None, max_length=2000)
    sourceName: Optional[str] = Field(default=None, max_length=180)


def _request_id(request: Request) -> str:
    return request.headers.get("X-Request-Id", str(uuid.uuid4()))


def _serialize_doc(doc: dict[str, Any]) -> dict[str, Any]:
    out = dict(doc)
    if "_id" in out:
        out["id"] = str(out.pop("_id"))
    for k, v in list(out.items()):
        if isinstance(v, datetime):
            out[k] = v.isoformat()
    return out


@router.post("/conversations", status_code=status.HTTP_201_CREATED)
def create_conversation(
    req: CreateConversationRequest,
    request: Request,
    user: AuthenticatedUser = Depends(require_user),
) -> dict[str, Any]:
    db = get_db()
    now = datetime.now(timezone.utc)
    conv_id = str(uuid.uuid4())
    doc = {
        "_id": conv_id,
        "userId": user.user_id,
        "title": (req.title or "New rental search").strip(),
        "status": "ACTIVE",
        "locale": req.locale,
        "searchState": {
            "normalizedFilters": SearchFilters().model_dump(),
            "missingFields": [],
            "lastResultListingIds": [],
        },
        "createdAt": now,
        "updatedAt": now,
    }
    db["conversations"].insert_one(doc)
    return {"data": _serialize_doc(doc), "meta": {"requestId": _request_id(request)}}


@router.get("/conversations")
def list_conversations(
    request: Request,
    user: AuthenticatedUser = Depends(require_user),
) -> dict[str, Any]:
    db = get_db()
    docs = list(
        db["conversations"]
        .find({"userId": user.user_id, "status": "ACTIVE"})
        .sort("updatedAt", -1)
        .limit(30)
    )
    return {
        "data": [_serialize_doc(d) for d in docs],
        "meta": {"requestId": _request_id(request)},
    }


@router.get("/conversations/{conversation_id}")
def get_conversation(
    conversation_id: str,
    request: Request,
    user: AuthenticatedUser = Depends(require_user),
) -> dict[str, Any]:
    db = get_db()
    conv = db["conversations"].find_one(
        {"_id": conversation_id, "userId": user.user_id, "status": "ACTIVE"}
    )
    if conv is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail={"error": {"code": "NOT_FOUND", "message": "Conversation not found."}},
        )
    msgs = list(
        db["conversation_messages"]
        .find({"conversationId": conversation_id})
        .sort("createdAt", 1)
        .limit(100)
    )
    data = _serialize_doc(conv)
    data["messages"] = [_serialize_doc(m) for m in msgs]
    return {"data": data, "meta": {"requestId": _request_id(request)}}


@router.delete("/conversations/{conversation_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_conversation(
    conversation_id: str,
    user: AuthenticatedUser = Depends(require_user),
) -> None:
    db = get_db()
    res = db["conversations"].delete_one({"_id": conversation_id, "userId": user.user_id})
    if res.deleted_count == 0:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail={"error": {"code": "NOT_FOUND", "message": "Conversation not found."}},
        )
    db["conversation_messages"].delete_many({"conversationId": conversation_id})


@router.post("/conversations/{conversation_id}/messages")
async def send_message(
    conversation_id: str,
    req: SendMessageRequest,
    request: Request,
    stream: bool = Query(default=False),
    user: AuthenticatedUser = Depends(require_user),
):
    db = get_db()
    try:
        turn = await orchestrator.handle_conversation_message(
            db, user.user_id, conversation_id, req.message
        )
    except KeyError:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail={"error": {"code": "NOT_FOUND", "message": "Conversation not found."}},
        )

    accept = request.headers.get("accept", "")
    if stream or "text/event-stream" in accept:
        async def event_generator():
            yield f"event: tool_status\ndata: {json.dumps({'tool': turn.toolUsed, 'filters': turn.appliedFilters.model_dump(exclude_none=True)})}\n\n"
            if turn.clarificationRequired:
                yield f"event: clarification_required\ndata: {json.dumps({'question': turn.clarificationRequired})}\n\n"
            yield f"event: listing_results\ndata: {json.dumps({'listings': turn.listings, 'totalMatching': turn.totalMatching})}\n\n"
            yield f"event: message_delta\ndata: {json.dumps({'delta': turn.message})}\n\n"
            yield f"event: done\ndata: {json.dumps({'conversationId': turn.conversationId, 'fallbackUsed': turn.fallbackUsed})}\n\n"

        return StreamingResponse(event_generator(), media_type="text/event-stream")

    return {"data": turn.model_dump(), "meta": {"requestId": _request_id(request)}}


@router.post("/search/preview")
async def preview_search(
    req: PreviewSearchRequest,
    request: Request,
    _: Optional[AuthenticatedUser] = Depends(optional_user),
) -> dict[str, Any]:
    turn = await orchestrator.handle_preview(req.query, req.previousFilters)
    return {"data": turn.model_dump(), "meta": {"requestId": _request_id(request)}}


@router.post("/preferences/extract")
async def extract_preferences(
    req: ExtractPreferencesRequest,
    request: Request,
    _: AuthenticatedUser = Depends(require_user),
) -> dict[str, Any]:
    extraction, fallback_used, model_used = await orchestrator.llm.extract_filters(
        req.message, None
    )
    f = extraction.filters
    proposed = {
        "preferredCurrency": f.currency or "INR",
        "budgetMinMinor": f.minRentMinor,
        "budgetMaxMinor": f.maxRentMinor,
        "preferredListingTypes": f.listingTypes,
        "preferredOccupancy": f.occupancy,
        "preferredLocations": [*f.localities, *([f.city] if f.city else [])],
        "preferredAmenities": f.amenities,
        "requiresUserConfirmation": True,
        "fallbackUsed": fallback_used,
        "modelUsed": model_used,
    }
    return {"data": proposed, "meta": {"requestId": _request_id(request)}}


@router.post("/matches/{listing_id}/explain")
async def explain_match(
    listing_id: str,
    req: ExplainMatchRequest,
    request: Request,
    user: Optional[AuthenticatedUser] = Depends(optional_user),
) -> dict[str, Any]:
    token = user.raw_token if user else None
    explanation = await orchestrator.explain_match(listing_id, req.filters, bearer_token=token)
    return {"data": explanation, "meta": {"requestId": _request_id(request)}}


@router.post("/listings/draft-from-text")
async def generate_listing_draft(
    req: GenerateListingDraftRequest,
    request: Request,
    _: Optional[AuthenticatedUser] = Depends(optional_user),
) -> dict[str, Any]:
    draft = await orchestrator.llm.generate_listing_draft(req.prompt, req.currentDraft)
    return {"data": draft.model_dump(), "meta": {"requestId": _request_id(request)}}


@router.post("/alerts/draft-from-text")
async def generate_alert_draft(
    req: GenerateAlertDraftRequest,
    request: Request,
    _: Optional[AuthenticatedUser] = Depends(optional_user),
) -> dict[str, Any]:
    draft = await orchestrator.generate_alert_draft(req.prompt)
    return {"data": draft.model_dump(), "meta": {"requestId": _request_id(request)}}


@router.post("/locations/resolve-nearby")
async def resolve_nearby_location(
    req: ResolveNearbyRequest,
    request: Request,
    _: Optional[AuthenticatedUser] = Depends(optional_user),
) -> dict[str, Any]:
    place = await orchestrator.resolve_nearby_place(req.query)
    return {"data": place.model_dump(), "meta": {"requestId": _request_id(request)}}


@router.post("/ingestion/extract-posts")
async def extract_external_posts(
    req: ExtractExternalPostsRequest,
    request: Request,
    _: Optional[AuthenticatedUser] = Depends(optional_user),
) -> dict[str, Any]:
    result = await orchestrator.llm.extract_external_posts(
        raw_text=req.rawText,
        source_url=req.sourceUrl,
        source_name=req.sourceName,
    )
    return {"data": result.model_dump(), "meta": {"requestId": _request_id(request)}}
