from datetime import datetime, timezone
import re
from typing import Any, Optional
import uuid

from pymongo.database import Database

from app.agents.models import AlertDraftSuggestion, ChatTurnResponse, SearchFilters
from app.embeddings.vector_service import VectorSearchService
from app.policies.guardrails import (
    detect_prompt_injection,
    sanitize_untrusted_text,
    validate_grounded_listing_ids,
)
from app.prompts.search_prompts import PROMPT_VERSION
from app.providers.llm import LLMService
from app.tools.backend_tools import BackendToolsClient


class AiSearchOrchestrator:
    """
    Executes the controlled conversational search flow:
    1. Injection defense & PII redaction
    2. Typed filter extraction preserving prior searchState
    3. Deterministic Indian location resolution via backend tool
    4. Clarification check when required location is missing
    5. Structured search + optional semantic vector re-rank
    6. Grounded response generation & conversation persistence
    """

    def __init__(
        self,
        llm: Optional[LLMService] = None,
        tools: Optional[BackendToolsClient] = None,
        vector_service: Optional[VectorSearchService] = None,
    ) -> None:
        self.llm = llm or LLMService()
        self.tools = tools or BackendToolsClient()
        self.vector_service = vector_service or VectorSearchService()

    async def handle_preview(
        self,
        query: str,
        previous_filters: Optional[SearchFilters] = None,
        db: Optional[Database] = None,
    ) -> ChatTurnResponse:
        return await self._run_turn(
            conversation_id="preview",
            user_message=query,
            previous_filters=previous_filters,
            db=db,
        )

    async def handle_conversation_message(
        self,
        db: Database,
        user_id: str,
        conversation_id: str,
        user_message: str,
    ) -> ChatTurnResponse:
        conv = db["conversations"].find_one({"_id": conversation_id, "userId": user_id})
        if conv is None:
            raise KeyError("Conversation not found.")

        raw_state = (conv.get("searchState") or {}).get("normalizedFilters")
        previous_filters = SearchFilters.model_validate(raw_state) if raw_state else None

        turn = await self._run_turn(
            conversation_id=conversation_id,
            user_message=user_message,
            previous_filters=previous_filters,
            db=db,
        )

        now = datetime.now(timezone.utc)
        db["conversation_messages"].insert_many(
            [
                {
                    "_id": str(uuid.uuid4()),
                    "conversationId": conversation_id,
                    "role": "user",
                    "content": sanitize_untrusted_text(user_message),
                    "createdAt": now,
                },
                {
                    "_id": str(uuid.uuid4()),
                    "conversationId": conversation_id,
                    "role": "assistant",
                    "content": turn.message,
                    "listings": turn.listings,
                    "toolName": turn.toolUsed,
                    "toolArguments": turn.appliedFilters.model_dump(exclude_none=True),
                    "toolResultSummary": {
                        "totalMatching": turn.totalMatching,
                        "returnedIds": [item["id"] for item in turn.listings if "id" in item],
                    },
                    "promptVersion": turn.promptVersion,
                    "modelName": turn.modelUsed,
                    "createdAt": now,
                },
            ]
        )

        title = conv.get("title") or "New rental search"
        if title == "New rental search" and user_message.strip():
            title = sanitize_untrusted_text(user_message, 80)

        db["conversations"].update_one(
            {"_id": conversation_id},
            {
                "$set": {
                    "title": title,
                    "updatedAt": now,
                    "searchState": {
                        "normalizedFilters": turn.appliedFilters.model_dump(),
                        "missingFields": ["location"] if turn.clarificationRequired else [],
                        "lastResultListingIds": [
                            item["id"] for item in turn.listings if "id" in item
                        ],
                    },
                }
            },
        )
        return turn

    async def generate_alert_draft(self, prompt: str) -> AlertDraftSuggestion:
        if detect_prompt_injection(prompt):
            safe_filters = SearchFilters(sort="NEWEST")
            return AlertDraftSuggestion(
                name="Custom Rental Alert",
                filters=safe_filters,
                summaryTags=[],
                customPrompt=None,
                notificationEnabled=True,
                fallbackUsed=False,
                modelUsed="policy-guardrail",
            )
        return await self.llm.generate_alert_draft(prompt, backend_tools=self.tools)

    async def explain_match(
        self,
        listing_id: str,
        filters: Optional[SearchFilters],
        bearer_token: Optional[str] = None,
    ) -> dict[str, Any]:
        listing = await self.tools.get_listing_details(listing_id, bearer_token=bearer_token)
        reasons: list[str] = []
        if filters:
            loc = listing.get("location") or {}
            if filters.city and loc.get("cityName", "").lower() == filters.city.lower():
                reasons.append(f"Located in {loc.get('cityName')}.")
            if filters.localities and loc.get("localityName") in filters.localities:
                reasons.append(f"Located in {loc.get('localityName')}.")
            if (
                filters.maxRentMinor is not None
                and listing.get("currency") == (filters.currency or "INR")
                and listing.get("rentMinor") is not None
                and listing["rentMinor"] <= filters.maxRentMinor
            ):
                reasons.append("Rent is within your stated budget.")
            if filters.listingTypes and listing.get("listingType") in filters.listingTypes:
                reasons.append(f"Matches listing category {listing.get('listingType')}.")
            if filters.furnishing and listing.get("furnishing") in filters.furnishing:
                reasons.append(f"Furnishing status is {listing.get('furnishing')}.")
            if filters.amenities and listing.get("amenities"):
                overlap = [a for a in filters.amenities if a in listing["amenities"]]
                if overlap:
                    reasons.append(f"Includes requested amenities: {', '.join(overlap)}.")
        if not reasons:
            reasons.append("Active listing verified in marketplace inventory.")
        return {
            "listingId": listing_id,
            "reasons": reasons,
            "sourceType": listing.get("sourceType"),
            "lastConfirmedAt": listing.get("lastConfirmedAt"),
        }

    async def _run_turn(
        self,
        conversation_id: str,
        user_message: str,
        previous_filters: Optional[SearchFilters],
        db: Optional[Database],
    ) -> ChatTurnResponse:
        if detect_prompt_injection(user_message):
            safe_filters = previous_filters or SearchFilters()
            return ChatTurnResponse(
                conversationId=conversation_id,
                message=(
                    "I can only search RentMate AI rental listings using structured filters. "
                    "Tell me the city, locality, budget, or room type you are looking for."
                ),
                appliedFilters=safe_filters,
                toolUsed="guardrail_blocked",
                fallbackUsed=False,
                promptVersion=PROMPT_VERSION,
                modelUsed="policy-guardrail",
            )

        extraction, ext_fallback, ext_model = await self.llm.extract_filters(
            user_message, previous_filters
        )
        filters = extraction.filters

        # Resolve arbitrary Indian city/town/society/PIN via backend fuzzy/geocoder tool
        if extraction.locationQuery:
            if not filters.city:
                try:
                    suggestions = await self.tools.get_location_suggestions(
                        extraction.locationQuery, filters.countryCode, limit=1
                    )
                    if suggestions:
                        top = suggestions[0]
                        filters.city = top.get("cityName") or top.get("name")
                        if top.get("type") == "LOCALITY" and top.get("name"):
                            filters.localities = [top["name"]]
                        extraction.clarificationQuestion = None
                except Exception:
                    pass
            elif not filters.localities and extraction.locationQuery.lower() != filters.city.lower():
                filters.localities = [extraction.locationQuery]
                extraction.clarificationQuestion = None

        if (
            extraction.clarificationQuestion
            and not filters.city
            and not filters.localities
            and not filters.postalCode
        ):
            return ChatTurnResponse(
                conversationId=conversation_id,
                message=extraction.clarificationQuestion,
                appliedFilters=filters,
                clarificationRequired=extraction.clarificationQuestion,
                listings=[],
                totalMatching=0,
                toolUsed="clarification_prompt",
                fallbackUsed=ext_fallback,
                promptVersion=PROMPT_VERSION,
                modelUsed=ext_model,
            )

        search_data, relaxation_note = await self._search_with_nearby_fallback(
            filters, extraction.locationQuery, user_message
        )
        raw_items = list(search_data.get("items") or [])
        total_matching = int(search_data.get("totalMatching") or len(raw_items))

        # Grounding guarantee: only retain listings actually returned by backend search
        allowed_ids = validate_grounded_listing_ids(
            [item["id"] for item in raw_items if "id" in item], raw_items
        )
        reranked_ids = await self.vector_service.semantic_rerank_ids(
            db, user_message, filters, allowed_ids
        )
        by_id = {item["id"]: item for item in raw_items if "id" in item}
        grounded_listings = [by_id[lid] for lid in reranked_ids if lid in by_id]

        reply_note = relaxation_note or extraction.clarificationQuestion
        reply_text, rep_fallback, rep_model = await self.llm.generate_grounded_reply(
            user_message, filters, grounded_listings, reply_note
        )

        return ChatTurnResponse(
            conversationId=conversation_id,
            message=reply_text,
            appliedFilters=filters,
            clarificationRequired=extraction.clarificationQuestion,
            listings=grounded_listings,
            totalMatching=total_matching,
            toolUsed="search_listings",
            fallbackUsed=ext_fallback or rep_fallback,
            promptVersion=PROMPT_VERSION,
            modelUsed=rep_model,
        )

    async def _search_with_nearby_fallback(
        self,
        filters: SearchFilters,
        location_query: Optional[str],
        user_message: str,
    ) -> tuple[dict[str, Any], Optional[str]]:
        """
        Runs exact search first, then progressively relaxes category and expands
        to geo-radius / same-city nearby search if exact society/locality filters return 0.
        """
        primary = await self.tools.search_listings(filters, limit=10)
        if primary.get("items"):
            return primary, None

        loc_label = ", ".join(filters.localities) or filters.q or location_query or filters.city or "your area"

        # Stage 2: Same society/locality, relax listingTypes (e.g., "flat" vs room/replacement inside same society)
        if filters.listingTypes and (filters.localities or filters.q):
            relaxed_type = filters.model_copy(deep=True)
            relaxed_type.listingTypes = []
            res = await self.tools.search_listings(relaxed_type, limit=10)
            if res.get("items"):
                return (
                    res,
                    f"No exact {', '.join(t.replace('_', ' ').lower() for t in filters.listingTypes)} matched at {loc_label}; showing other active options in {loc_label}.",
                )

        # Stage 3: True geo-radius nearby search (10 km -> 25 km)
        has_sub_location = bool(filters.localities or filters.q or location_query)
        wants_nearby = bool(re.search(r"\b(near|nearby|around)\b", user_message, re.I))
        if has_sub_location or wants_nearby:
            clean_sub = re.sub(
                r"\b(?:society|socienty|socity|apartments|apartment|apts|apt|residency|enclave|towers|tower)\b",
                "",
                " ".join([*(filters.localities or []), filters.q or location_query or ""]).strip(),
                flags=re.I,
            ).strip()
            geo_queries = [
                " ".join(p for p in [clean_sub, filters.city] if p).strip(),
                filters.city or "",
            ]
            lat: Optional[float] = filters.latitude
            lng: Optional[float] = filters.longitude
            for gq in geo_queries:
                if lat is not None and lng is not None:
                    break
                if len(gq) < 2:
                    continue
                try:
                    suggestions = await self.tools.get_location_suggestions(
                        gq, filters.countryCode, limit=1
                    )
                    if suggestions and suggestions[0].get("latitude") is not None:
                        lat = float(suggestions[0]["latitude"])
                        lng = float(suggestions[0]["longitude"])
                except Exception:
                    pass

            if lat is not None and lng is not None:
                for radius in (10.0, 25.0):
                    geo_filter = filters.model_copy(deep=True)
                    geo_filter.localities = []
                    geo_filter.q = None
                    geo_filter.latitude = lat
                    geo_filter.longitude = lng
                    geo_filter.radiusKm = radius
                    res = await self.tools.search_listings(geo_filter, limit=10)
                    if res.get("items"):
                        return (
                            res,
                            f"No exact listings matched inside {loc_label}; showing active listings within {int(radius)} km nearby.",
                        )
                    if geo_filter.listingTypes:
                        geo_any_type = geo_filter.model_copy(deep=True)
                        geo_any_type.listingTypes = []
                        res_any = await self.tools.search_listings(geo_any_type, limit=10)
                        if res_any.get("items"):
                            return (
                                res_any,
                                f"No exact listings matched inside {loc_label}; showing active options within {int(radius)} km nearby.",
                            )

        # Stage 4: City-wide nearby fallback (for listings without coordinates)
        if filters.city and has_sub_location:
            city_filter = filters.model_copy(deep=True)
            city_filter.localities = []
            city_filter.q = None
            city_filter.latitude = None
            city_filter.longitude = None
            city_filter.radiusKm = None
            res = await self.tools.search_listings(city_filter, limit=10)
            if res.get("items"):
                return (
                    res,
                    f"No exact listings matched at {loc_label}; showing active options across {filters.city}.",
                )
            if city_filter.listingTypes:
                city_any_type = city_filter.model_copy(deep=True)
                city_any_type.listingTypes = []
                res_any = await self.tools.search_listings(city_any_type, limit=10)
                if res_any.get("items"):
                    return (
                        res_any,
                        f"No exact listings matched at {loc_label}; showing nearby active options across {filters.city}.",
                    )

        return primary, None
