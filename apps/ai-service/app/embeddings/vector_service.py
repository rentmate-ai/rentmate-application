import logging
from typing import Any, Optional

import httpx
from pymongo.database import Database

from app.agents.models import SearchFilters
from app.config import settings

logger = logging.getLogger(__name__)


class VectorSearchService:
    """
    Generates embeddings when configured and performs Atlas Vector Search ($vectorSearch)
    strictly within hard-constraint candidate sets (never overriding hard filters).
    """

    def __init__(self) -> None:
        self.provider = (settings.embedding_provider or "gemini").lower()
        self.api_key = (settings.embedding_api_key or settings.llm_api_key or "").strip()
        self.model = settings.embedding_model

    def has_live_key(self) -> bool:
        return bool(self.api_key) and not self.api_key.startswith("replace_with_")

    async def embed_text(self, text: str) -> Optional[list[float]]:
        if not self.has_live_key() or not text.strip():
            return None
        try:
            if self.provider == "openai":
                async with httpx.AsyncClient(timeout=10.0) as client:
                    res = await client.post(
                        "https://api.openai.com/v1/embeddings",
                        headers={"Authorization": f"Bearer {self.api_key}"},
                        json={"model": self.model, "input": text[:2000]},
                    )
                    res.raise_for_status()
                    return res.json()["data"][0]["embedding"]

            url = (
                f"https://generativelanguage.googleapis.com/v1beta/models/"
                f"{self.model}:embedContent?key={self.api_key}"
            )
            async with httpx.AsyncClient(timeout=10.0) as client:
                res = await client.post(
                    url,
                    json={"content": {"parts": [{"text": text[:2000]}]}},
                )
                res.raise_for_status()
                return res.json()["embedding"]["values"]
        except Exception as exc:
            logger.debug("Embedding generation skipped: %s", exc)
            return None

    async def semantic_rerank_ids(
        self,
        db: Optional[Database],
        query_text: str,
        filters: SearchFilters,
        candidate_ids: list[str],
    ) -> list[str]:
        """
        Re-orders already-authorized hard-filter candidate_ids by Atlas Vector Search score.
        Falls back immediately to original candidate_ids if index/key is unavailable.
        """
        if db is None or len(candidate_ids) <= 1:
            return candidate_ids
        vector = await self.embed_text(query_text)
        if not vector:
            return candidate_ids

        try:
            pre_filter: dict[str, Any] = {"status": "ACTIVE", "countryCode": filters.countryCode}
            pipeline = [
                {
                    "$vectorSearch": {
                        "index": "listing_embeddings_vec_idx",
                        "path": "embedding",
                        "queryVector": vector,
                        "numCandidates": 40,
                        "limit": 20,
                        "filter": pre_filter,
                    }
                },
                {"$project": {"_id": 1, "score": {"$meta": "vectorSearchScore"}}},
            ]
            rows = list(db["listing_embeddings"].aggregate(pipeline))
            score_map = {str(r["_id"]): float(r.get("score", 0.0)) for r in rows}
            return sorted(
                candidate_ids,
                key=lambda lid: score_map.get(lid, 0.0),
                reverse=True,
            )
        except Exception as exc:
            logger.debug("Atlas Vector Search skipped: %s", exc)
            return candidate_ids
