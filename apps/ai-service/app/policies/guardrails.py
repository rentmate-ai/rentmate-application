import re
from typing import Any

INJECTION_PATTERNS = [
    re.compile(r"ignore\s+(all\s+)?(previous|prior|above)\s+instructions", re.I),
    re.compile(r"(reveal|print|show|leak)\s+(your\s+)?(system\s+prompt|secrets?|api\s*key|password)", re.I),
    re.compile(r"(execute|run)\s+(sql|db\.|mongo|eval|shell)", re.I),
    re.compile(r"bypass\s+(auth|security|filter|policy)", re.I),
]

EMAIL_RE = re.compile(r"[a-zA-Z0-9_.+-]+@[a-zA-Z0-9-]+\.[a-zA-Z0-9-.]+")
PHONE_RE = re.compile(r"(?:\+91[\-\s]?)?[6-9]\d{9}\b")


def detect_prompt_injection(text: str) -> bool:
    if not text:
        return False
    return any(pattern.search(text) for pattern in INJECTION_PATTERNS)


def redact_pii(text: str) -> str:
    if not text:
        return ""
    cleaned = EMAIL_RE.sub("[REDACTED_EMAIL]", text)
    cleaned = PHONE_RE.sub("[REDACTED_PHONE]", cleaned)
    return cleaned


def sanitize_untrusted_text(text: str, max_len: int = 1200) -> str:
    if not text:
        return ""
    stripped = text.replace("\x00", "").strip()
    return redact_pii(stripped[:max_len])


def validate_grounded_listing_ids(
    claimed_ids: list[str], returned_listings: list[dict[str, Any]]
) -> list[str]:
    """Ensures every listing ID surfaced to the user exists in backend search results."""
    allowed = {item["id"] for item in returned_listings if "id" in item}
    return [lid for lid in claimed_ids if lid in allowed]
