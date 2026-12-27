from typing import Any, Optional
import httpx

from app.agents.models import SearchFilters
from app.config import settings


class BackendToolsClient:
    """Authorized REST tool client calling apps/api. Never accesses DB for unvalidated writes."""

    def __init__(self, base_url: Optional[str] = None) -> None:
        self.base_url = (base_url or settings.api_base_url).rstrip("/")

    async def get_location_suggestions(
        self, query: str, country_code: str = "IN", limit: int = 5
    ) -> list[dict[str, Any]]:
        if not query or len(query.strip()) < 2:
            return []
        async with httpx.AsyncClient(timeout=5.0) as client:
            res = await client.get(
                f"{self.base_url}/api/v1/search/suggestions",
                params={"q": query.strip(), "country": country_code, "limit": limit},
            )
            res.raise_for_status()
            return list(res.json().get("data") or [])

    async def search_listings(
        self,
        filters: SearchFilters,
        limit: int = 10,
        cursor: Optional[str] = None,
    ) -> dict[str, Any]:
        safe_limit = min(max(limit, 1), 20)
        params: list[tuple[str, str]] = [
            ("country", filters.countryCode or "IN"),
            ("sort", filters.sort),
            ("limit", str(safe_limit)),
        ]
        if filters.q:
            params.append(("q", filters.q))
        if filters.city:
            params.append(("city", filters.city))
        for loc in filters.localities:
            params.append(("localities", loc))
        if filters.postalCode:
            params.append(("postalCode", filters.postalCode))
        if filters.latitude is not None and filters.longitude is not None:
            params.append(("latitude", str(filters.latitude)))
            params.append(("longitude", str(filters.longitude)))
            if filters.radiusKm is not None:
                params.append(("radiusKm", str(filters.radiusKm)))
        for lt in filters.listingTypes:
            params.append(("listingType", lt))
        if filters.minRentMinor is not None or filters.maxRentMinor is not None:
            params.append(("currency", filters.currency or "INR"))
            if filters.minRentMinor is not None:
                params.append(("minRentMinor", str(filters.minRentMinor)))
            if filters.maxRentMinor is not None:
                params.append(("maxRentMinor", str(filters.maxRentMinor)))
        for f in filters.furnishing:
            params.append(("furnishing", f))
        for occ in filters.occupancy:
            params.append(("occupancy", occ))
        for am in filters.amenities:
            params.append(("amenities", am))
        if filters.brokerageType:
            params.append(("brokerageType", filters.brokerageType))
        if filters.tenantPreference:
            params.append(("tenantPreference", filters.tenantPreference))
        if filters.availableFrom:
            params.append(("availableFrom", filters.availableFrom))
        if cursor:
            params.append(("cursor", cursor))

        async with httpx.AsyncClient(timeout=8.0) as client:
            res = await client.get(f"{self.base_url}/api/v1/search/listings", params=params)
            res.raise_for_status()
            return dict(res.json().get("data") or {"items": [], "totalMatching": 0})

    async def get_listing_details(
        self, listing_id: str, bearer_token: Optional[str] = None
    ) -> dict[str, Any]:
        headers = {"Authorization": f"Bearer {bearer_token}"} if bearer_token else {}
        async with httpx.AsyncClient(timeout=5.0) as client:
            res = await client.get(
                f"{self.base_url}/api/v1/listings/{listing_id}", headers=headers
            )
            res.raise_for_status()
            return dict(res.json().get("data") or {})

    async def get_similar_listings(
        self, listing_id: str, limit: int = 4
    ) -> list[dict[str, Any]]:
        async with httpx.AsyncClient(timeout=5.0) as client:
            res = await client.get(
                f"{self.base_url}/api/v1/listings/{listing_id}/similar",
                params={"limit": min(limit, 8)},
            )
            res.raise_for_status()
            return list(res.json().get("data") or [])

    async def get_user_preferences(self, bearer_token: str) -> dict[str, Any]:
        async with httpx.AsyncClient(timeout=5.0) as client:
            res = await client.get(
                f"{self.base_url}/api/v1/users/me/preferences",
                headers={"Authorization": f"Bearer {bearer_token}"},
            )
            res.raise_for_status()
            return dict(res.json().get("data") or {})
