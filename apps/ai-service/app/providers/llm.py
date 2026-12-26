import json
import logging
from typing import Any, Optional

import httpx

from app.agents.filter_extractor import (
    build_alert_draft_deterministic,
    build_alert_summary_tags,
    build_default_alert_name,
    determine_clarification,
    extract_filters_deterministic,
    merge_filters,
    resolve_nearby_place_deterministic,
)
from app.agents.listing_draft_extractor import (
    VALID_AMENITIES,
    _normalize_future_or_today_date,
    compute_highlights,
    compute_missing_fields,
    extract_listing_draft_deterministic,
)
from app.agents.models import (
    AlertDraftSuggestion,
    FilterExtractionResult,
    ListingDraftSuggestion,
    NearbyPlaceSuggestion,
    SearchFilters,
)
from app.config import settings
from app.policies.guardrails import sanitize_untrusted_text
from app.prompts.listing_prompts import LISTING_DRAFT_SYSTEM_PROMPT
from app.prompts.search_prompts import (
    ALERT_DRAFT_SYSTEM_PROMPT,
    FILTER_EXTRACTION_SYSTEM_PROMPT,
    GROUNDED_RESPONSE_SYSTEM_PROMPT,
    NEARBY_LANDMARK_SYSTEM_PROMPT,
)

logger = logging.getLogger(__name__)


class LLMService:
    """
    Provider-abstracted LLM client (Gemini / OpenAI) with deterministic fallback
    when no key is configured or when the external LLM provider fails/times out.
    """

    def __init__(self) -> None:
        self.provider = (settings.llm_provider or "gemini").lower()
        self.api_key = (settings.llm_api_key or "").strip()
        self.model = settings.llm_chat_model

    def has_live_key(self) -> bool:
        return bool(self.api_key) and not self.api_key.startswith("replace_with_")

    async def extract_filters(
        self, message: str, previous: Optional[SearchFilters]
    ) -> tuple[FilterExtractionResult, bool, str]:
        """Returns (FilterExtractionResult, fallback_used, model_used)."""
        clean_msg = sanitize_untrusted_text(message)
        deterministic = extract_filters_deterministic(clean_msg, previous)

        if not self.has_live_key():
            return deterministic, True, "deterministic-fallback"

        try:
            prompt_payload = {
                "previousFilters": previous.model_dump() if previous else None,
                "userMessage": clean_msg,
            }
            raw_json = await self._call_json_completion(
                FILTER_EXTRACTION_SYSTEM_PROMPT, json.dumps(prompt_payload)
            )
            parsed = json.loads(raw_json)
            reset = bool(parsed.get("resetFilters", False))
            delta = SearchFilters.model_validate(
                {k: v for k, v in parsed.items() if k in SearchFilters.model_fields and v is not None}
            )
            merged = merge_filters(None if reset else previous, delta)
            clarification = parsed.get("clarificationQuestion") or determine_clarification(
                merged, deterministic.locationQuery
            )
            return (
                FilterExtractionResult(
                    filters=merged,
                    resetFilters=reset,
                    clarificationQuestion=clarification,
                    locationQuery=deterministic.locationQuery,
                ),
                False,
                f"{self.provider}:{self.model}",
            )
        except Exception as exc:
            logger.warning("LLM filter extraction failed, falling back to deterministic parser: %s", exc)
            return deterministic, True, "deterministic-fallback"

    async def generate_grounded_reply(
        self,
        user_message: str,
        filters: SearchFilters,
        listings: list[dict[str, Any]],
        clarification: Optional[str],
    ) -> tuple[str, bool, str]:
        """Generates a user-facing summary grounded strictly in returned backend records."""
        if clarification and not listings and not filters.city and not filters.localities:
            return clarification, False, "clarification"

        if not self.has_live_key():
            return self._deterministic_reply(filters, listings, clarification), True, "deterministic-fallback"

        try:
            safe_listings = [
                {
                    "id": item.get("id"),
                    "listingPath": f"/listings/{item.get('id')}" if item.get("id") else None,
                    "title": item.get("title"),
                    "listingType": item.get("listingType"),
                    "rentMinor": item.get("rentMinor"),
                    "currency": item.get("currency"),
                    "billingPeriod": item.get("billingPeriod"),
                    "cityName": item.get("cityName"),
                    "localityName": item.get("localityName"),
                    "furnishing": item.get("furnishing"),
                    "availableFrom": item.get("availableFrom"),
                    "sourceType": item.get("sourceType"),
                    "sourceUrl": (item.get("sourceAttribution") or {}).get("sourceUrl"),
                }
                for item in listings[:8]
            ]
            payload = {
                "userMessage": sanitize_untrusted_text(user_message, 500),
                "appliedFilters": filters.model_dump(exclude_none=True),
                "listings": safe_listings,
                "clarification": clarification,
                "searchNote": clarification if listings else None,
            }
            text = await self._call_text_completion(
                GROUNDED_RESPONSE_SYSTEM_PROMPT, json.dumps(payload)
            )
            if text.strip():
                return text.strip(), False, f"{self.provider}:{self.model}"
        except Exception as exc:
            logger.warning("LLM reply generation failed, using deterministic grounded summary: %s", exc)

        return self._deterministic_reply(filters, listings, clarification), True, "deterministic-fallback"

    async def generate_listing_draft(
        self, prompt: str, current_draft: Optional[dict[str, Any]] = None
    ) -> ListingDraftSuggestion:
        """Uses configured LLM to structure a rental listing draft with deterministic fallback."""
        clean_prompt = sanitize_untrusted_text(prompt, 2000)
        baseline = extract_listing_draft_deterministic(clean_prompt, current_draft)

        if not self.has_live_key():
            return baseline

        try:
            payload = {
                "userDescription": clean_prompt,
                "currentDraft": current_draft,
            }
            raw_json = await self._call_json_completion(
                LISTING_DRAFT_SYSTEM_PROMPT, json.dumps(payload)
            )
            cleaned_json = raw_json.strip()
            if cleaned_json.startswith("```"):
                cleaned_json = cleaned_json.split("\n", 1)[-1].rsplit("```", 1)[0].strip()
            parsed = json.loads(cleaned_json)
            if isinstance(parsed, list) and parsed:
                parsed = parsed[0]
            if not isinstance(parsed, dict):
                return baseline

            enum_sets: dict[str, set[str]] = {
                "listingType": {"ENTIRE_PROPERTY", "PRIVATE_ROOM", "SHARED_ROOM", "REPLACEMENT", "ROOMMATE_WANTED"},
                "propertyType": {"APARTMENT", "HOUSE", "STUDIO", "OTHER"},
                "billingPeriod": {"MONTHLY", "WEEKLY", "NIGHTLY"},
                "brokerageType": {"NO_BROKERAGE", "FIXED", "PERCENTAGE", "DAYS_OF_RENT"},
                "furnishing": {"FURNISHED", "SEMI_FURNISHED", "UNFURNISHED"},
                "occupancyType": {"SINGLE", "DOUBLE", "TRIPLE", "ANY"},
                "tenantPreference": {"ANY", "MALE", "FEMALE", "BACHELORS", "FAMILY"},
                "genderPreference": {"ANY", "MALE", "FEMALE", "COED"},
                "dietPreference": {"ANY", "VEG_ONLY", "NON_VEG_OK", "EGGETARIAN"},
            }
            int_fields = {
                "rentMajor",
                "depositMajor",
                "setupCostMajor",
                "maintenanceMonthlyMajor",
                "maidCostMonthlyMajor",
                "cookCostMonthlyMajor",
            }

            merged_fields = baseline.model_dump()
            for key, value in parsed.items():
                if key not in ListingDraftSuggestion.model_fields or value is None:
                    continue
                if key in {"amenities", "houseRules", "customAttributes"}:
                    continue
                if key in enum_sets:
                    norm_enum = str(value).strip().upper().replace(" ", "_").replace("-", "_")
                    if norm_enum in enum_sets[key]:
                        merged_fields[key] = norm_enum
                    continue
                if key in int_fields:
                    try:
                        num_str = str(value).replace(",", "").replace("₹", "").strip()
                        merged_fields[key] = max(0, int(round(float(num_str))))
                    except (TypeError, ValueError):
                        pass
                    continue
                if key == "availableFrom":
                    norm_date = _normalize_future_or_today_date(str(value))
                    if norm_date is not None:
                        merged_fields[key] = norm_date
                    continue
                merged_fields[key] = value

            llm_amenities = [
                a for a in (parsed.get("amenities") or []) if a in VALID_AMENITIES
            ]
            merged_fields["amenities"] = list(
                dict.fromkeys([*baseline.amenities, *llm_amenities])
            )

            llm_rules = [
                str(r).strip() for r in (parsed.get("houseRules") or []) if str(r).strip()
            ]
            merged_fields["houseRules"] = list(
                dict.fromkeys([*baseline.houseRules, *llm_rules])
            )

            merged_custom: dict[str, dict[str, str]] = {
                a.label.lower(): {"label": a.label, "value": a.value}
                for a in baseline.customAttributes
            }
            for item in parsed.get("customAttributes") or []:
                if isinstance(item, dict) and item.get("label") and item.get("value"):
                    lbl = str(item["label"]).strip()
                    val = str(item["value"]).strip()
                    if lbl and val:
                        merged_custom[lbl.lower()] = {"label": lbl, "value": val}
            merged_fields["customAttributes"] = list(merged_custom.values())

            draft = ListingDraftSuggestion.model_validate(merged_fields)
            draft.fallbackUsed = False
            draft.modelUsed = f"{self.provider}:{self.model}"
            draft.missingFields = compute_missing_fields(draft)
            draft.highlights = compute_highlights(draft)
            return draft
        except Exception as exc:
            logger.warning("LLM listing draft generation failed, using deterministic fallback: %s", exc)
            return baseline

    async def resolve_nearby_place(
        self, query: str, backend_tools: Optional[Any] = None
    ) -> NearbyPlaceSuggestion:
        """Resolves an Indian landmark/mall/metro/locality into structured nearby areas + grounded coordinates."""
        clean_query = sanitize_untrusted_text(query, 300)
        suggestion = resolve_nearby_place_deterministic(clean_query)

        if self.has_live_key():
            try:
                raw_json = await self._call_json_completion(
                    NEARBY_LANDMARK_SYSTEM_PROMPT,
                    json.dumps({"locationQuery": clean_query}),
                )
                cleaned_json = raw_json.strip()
                if cleaned_json.startswith("```"):
                    cleaned_json = cleaned_json.split("\n", 1)[-1].rsplit("```", 1)[0].strip()
                parsed = json.loads(cleaned_json)
                if isinstance(parsed, list) and parsed:
                    parsed = parsed[0]
                if isinstance(parsed, dict):
                    nearby_list = [
                        str(x).strip()
                        for x in (parsed.get("nearbyLocalities") or [])
                        if str(x).strip()
                    ]
                    primary = str(parsed.get("primaryLocality") or "").strip() or (
                        nearby_list[0] if nearby_list else suggestion.primaryLocality
                    )
                    city = str(parsed.get("city") or "").strip() or suggestion.city
                    label = (
                        str(parsed.get("landmarkLabel") or "").strip()
                        or suggestion.landmarkLabel
                    )
                    geo_q = (
                        str(parsed.get("geocoderQuery") or "").strip()
                        or (f"{primary}, {city}" if primary and city else city or clean_query)
                    )
                    radius_raw = parsed.get("suggestedRadiusKm")
                    try:
                        radius_val = min(25.0, max(2.0, float(radius_raw))) if radius_raw else 5.0
                    except (TypeError, ValueError):
                        radius_val = 5.0
                    suggestion = NearbyPlaceSuggestion(
                        landmarkLabel=label,
                        city=city,
                        primaryLocality=primary,
                        nearbyLocalities=nearby_list or ([primary] if primary else suggestion.nearbyLocalities),
                        geocoderQuery=geo_q,
                        latitude=suggestion.latitude,
                        longitude=suggestion.longitude,
                        suggestedRadiusKm=radius_val,
                        fallbackUsed=False,
                        modelUsed=f"{self.provider}:{self.model}",
                    )
            except Exception as exc:
                logger.warning("LLM nearby landmark resolution failed, using fallback: %s", exc)

        # Ground coordinates from backend geocoder / MongoDB location index whenever available
        if backend_tools is not None and (suggestion.latitude is None or suggestion.longitude is None):
            candidates = [
                suggestion.geocoderQuery or "",
                (
                    f"{suggestion.primaryLocality}, {suggestion.city}"
                    if suggestion.primaryLocality and suggestion.city
                    else ""
                ),
                suggestion.city or "",
            ]
            for cand in candidates:
                cand = cand.strip()
                if len(cand) < 2:
                    continue
                try:
                    hits = await backend_tools.get_location_suggestions(cand, "IN", limit=1)
                    if hits and hits[0].get("latitude") is not None and hits[0].get("longitude") is not None:
                        suggestion.latitude = float(hits[0]["latitude"])
                        suggestion.longitude = float(hits[0]["longitude"])
                        if not suggestion.city and hits[0].get("cityName"):
                            suggestion.city = hits[0]["cityName"]
                        break
                except Exception:
                    pass

        return suggestion

    async def generate_alert_draft(
        self, prompt: str, backend_tools: Optional[Any] = None
    ) -> AlertDraftSuggestion:
        """Converts custom natural-language words into a structured Search Alert draft."""
        clean_prompt = sanitize_untrusted_text(prompt, 1000)
        baseline = build_alert_draft_deterministic(clean_prompt)
        det = extract_filters_deterministic(clean_prompt, None)

        if self.has_live_key():
            try:
                raw_json = await self._call_json_completion(
                    ALERT_DRAFT_SYSTEM_PROMPT, json.dumps({"userAlertPrompt": clean_prompt})
                )
                cleaned_json = raw_json.strip()
                if cleaned_json.startswith("```"):
                    cleaned_json = cleaned_json.split("\n", 1)[-1].rsplit("```", 1)[0].strip()
                parsed = json.loads(cleaned_json)
                if isinstance(parsed, list) and parsed:
                    parsed = parsed[0]
                if isinstance(parsed, dict):
                    filter_payload = {
                        k: v
                        for k, v in parsed.items()
                        if k in SearchFilters.model_fields and v is not None
                    }
                    if "availableFrom" in filter_payload:
                        norm_avail = _normalize_future_or_today_date(str(filter_payload["availableFrom"]))
                        if norm_avail is None:
                            filter_payload.pop("availableFrom", None)
                        else:
                            filter_payload["availableFrom"] = norm_avail
                    if "amenities" in filter_payload and isinstance(filter_payload["amenities"], list):
                        filter_payload["amenities"] = [
                            a for a in filter_payload["amenities"] if a in VALID_AMENITIES
                        ]
                    llm_filters = SearchFilters.model_validate(filter_payload)
                    merged_filters = merge_filters(baseline.filters, llm_filters)
                    if not merged_filters.sort or merged_filters.sort == "RELEVANCE":
                        merged_filters.sort = "NEWEST"
                    if (
                        merged_filters.minRentMinor is not None
                        or merged_filters.maxRentMinor is not None
                    ) and not merged_filters.currency:
                        merged_filters.currency = "INR"

                    raw_name = str(parsed.get("name") or "").strip()
                    alert_name = (
                        raw_name[:120]
                        if len(raw_name) >= 4
                        else build_default_alert_name(merged_filters, clean_prompt)
                    )
                    baseline = AlertDraftSuggestion(
                        name=alert_name,
                        filters=merged_filters,
                        summaryTags=build_alert_summary_tags(merged_filters),
                        customPrompt=clean_prompt[:500] or None,
                        notificationEnabled=True,
                        fallbackUsed=False,
                        modelUsed=f"{self.provider}:{self.model}",
                    )
            except Exception as exc:
                logger.warning("LLM alert draft generation failed, using deterministic fallback: %s", exc)

        # Resolve arbitrary Indian city/locality if not set yet
        if backend_tools is not None and det.locationQuery and not baseline.filters.city:
            try:
                suggestions = await backend_tools.get_location_suggestions(
                    det.locationQuery, baseline.filters.countryCode, limit=1
                )
                if suggestions:
                    top = suggestions[0]
                    baseline.filters.city = top.get("cityName") or top.get("name")
                    if top.get("type") == "LOCALITY" and top.get("name"):
                        if top["name"] not in baseline.filters.localities:
                            baseline.filters.localities.append(top["name"])
                    baseline.summaryTags = build_alert_summary_tags(baseline.filters)
            except Exception:
                pass

        return baseline

    def _deterministic_reply(
        self,
        filters: SearchFilters,
        listings: list[dict[str, Any]],
        clarification: Optional[str],
    ) -> str:
        loc_parts = [*filters.localities, filters.city] if (filters.localities or filters.city) else []
        loc_desc = ", ".join([p for p in loc_parts if p]) or "India"
        budget_desc = (
            f" up to ₹{int(filters.maxRentMinor / 100):,}/month"
            if filters.maxRentMinor and (filters.currency or "INR") == "INR"
            else ""
        )

        if not listings:
            msg = f"I couldn't find active listings matching {loc_desc}{budget_desc} with all current filters."
            if clarification:
                msg += f" {clarification}"
            else:
                msg += " Try increasing your budget slightly, widening the locality, or opening standard search."
            return msg

        top_lines = []
        for item in listings[:3]:
            rent_inr = f"₹{int(item['rentMinor'] / 100):,}" if item.get("currency") == "INR" else f"{item.get('rentMinor')} {item.get('currency')}"
            where = ", ".join([p for p in [item.get("localityName"), item.get("cityName")] if p])
            title = item.get("title") or "View listing"
            listing_id = item.get("id")
            linked_title = f"[{title}](/listings/{listing_id})" if listing_id else title
            top_lines.append(f"• {linked_title} ({rent_inr}, {where})")

        header = f"Found {len(listings)} active listing(s) in {loc_desc}{budget_desc}:"
        if clarification:
            header = f"{clarification}\n\n{header}"
        return header + "\n" + "\n".join(top_lines)

    async def _call_json_completion(self, system_prompt: str, user_prompt: str) -> str:
        if self.provider == "openai":
            return await self._openai_chat(system_prompt, user_prompt, json_mode=True)
        return await self._gemini_chat(system_prompt, user_prompt, json_mode=True)

    async def _call_text_completion(self, system_prompt: str, user_prompt: str) -> str:
        if self.provider == "openai":
            return await self._openai_chat(system_prompt, user_prompt, json_mode=False)
        return await self._gemini_chat(system_prompt, user_prompt, json_mode=False)

    async def _gemini_chat(self, system_prompt: str, user_prompt: str, json_mode: bool) -> str:
        url = (
            f"https://generativelanguage.googleapis.com/v1beta/models/"
            f"{self.model}:generateContent?key={self.api_key}"
        )
        body: dict[str, Any] = {
            "systemInstruction": {"parts": [{"text": system_prompt}]},
            "contents": [{"role": "user", "parts": [{"text": user_prompt}]}],
            "generationConfig": {"temperature": 0.1},
        }
        if json_mode:
            body["generationConfig"]["responseMimeType"] = "application/json"

        async with httpx.AsyncClient(timeout=25.0) as client:
            res = await client.post(url, json=body)
            res.raise_for_status()
            data = res.json()
            return data["candidates"][0]["content"]["parts"][0]["text"]

    async def _openai_chat(self, system_prompt: str, user_prompt: str, json_mode: bool) -> str:
        url = "https://api.openai.com/v1/chat/completions"
        body: dict[str, Any] = {
            "model": self.model,
            "temperature": 0.1,
            "messages": [
                {"role": "system", "content": system_prompt},
                {"role": "user", "content": user_prompt},
            ],
        }
        if json_mode:
            body["response_format"] = {"type": "json_object"}

        async with httpx.AsyncClient(timeout=25.0) as client:
            res = await client.post(
                url,
                headers={"Authorization": f"Bearer {self.api_key}"},
                json=body,
            )
            res.raise_for_status()
            data = res.json()
            return data["choices"][0]["message"]["content"]
