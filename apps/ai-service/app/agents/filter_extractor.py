import re
from typing import Optional

from app.agents.models import (
    AlertDraftSuggestion,
    BrokerageType,
    FilterExtractionResult,
    FurnishingType,
    ListingType,
    NearbyPlaceSuggestion,
    OccupancyType,
    SearchFilters,
)

CITY_ALIASES: dict[str, str] = {
    "bangalore": "Bengaluru",
    "bengaluru": "Bengaluru",
    "blr": "Bengaluru",
    "hyderabad": "Hyderabad",
    "hyd": "Hyderabad",
    "mumbai": "Mumbai",
    "bombay": "Mumbai",
    "delhi": "New Delhi",
    "new delhi": "New Delhi",
    "gurugram": "Gurugram",
    "gurgaon": "Gurugram",
    "noida": "Noida",
    "pune": "Pune",
    "chennai": "Chennai",
    "madras": "Chennai",
    "kolkata": "Kolkata",
    "calcutta": "Kolkata",
    "ahmedabad": "Ahmedabad",
    "jaipur": "Jaipur",
    "kochi": "Kochi",
    "cochin": "Kochi",
    "chandigarh": "Chandigarh",
    "indore": "Indore",
    "lucknow": "Lucknow",
    "coimbatore": "Coimbatore",
    "vizag": "Visakhapatnam",
    "visakhapatnam": "Visakhapatnam",
    "trivandrum": "Thiruvananthapuram",
    "surat": "Surat",
    "nagpur": "Nagpur",
}

KNOWN_LOCALITIES: dict[str, tuple[str, str]] = {
    "koramangala": ("Koramangala", "Bengaluru"),
    "indiranagar": ("Indiranagar", "Bengaluru"),
    "whitefield": ("Whitefield", "Bengaluru"),
    "hsr": ("HSR Layout", "Bengaluru"),
    "hsr layout": ("HSR Layout", "Bengaluru"),
    "gachibowli": ("Gachibowli", "Hyderabad"),
    "gachiboli": ("Gachibowli", "Hyderabad"),
    "hitec city": ("HITEC City", "Hyderabad"),
    "hitech city": ("HITEC City", "Hyderabad"),
    "madhapur": ("HITEC City", "Hyderabad"),
    "kondapur": ("Kondapur", "Hyderabad"),
    "financial district": ("Financial District", "Hyderabad"),
    "nanakramguda": ("Nanakramguda", "Hyderabad"),
    "manikonda": ("Manikonda", "Hyderabad"),
    "kokapet": ("Kokapet", "Hyderabad"),
    "tellapur": ("Tellapur", "Hyderabad"),
    "banjara hills": ("Banjara Hills", "Hyderabad"),
    "jubilee hills": ("Jubilee Hills", "Hyderabad"),
    "kukatpally": ("Kukatpally", "Hyderabad"),
    "miyapur": ("Miyapur", "Hyderabad"),
    "bellandur": ("Bellandur", "Bengaluru"),
    "marathahalli": ("Marathahalli", "Bengaluru"),
    "sarjapur": ("Sarjapur Road", "Bengaluru"),
    "btm": ("BTM Layout", "Bengaluru"),
    "btm layout": ("BTM Layout", "Bengaluru"),
    "jayanagar": ("Jayanagar", "Bengaluru"),
    "electronic city": ("Electronic City", "Bengaluru"),
    "baner": ("Baner", "Pune"),
    "wakad": ("Wakad", "Pune"),
    "viman nagar": ("Viman Nagar", "Pune"),
    "koregaon park": ("Koregaon Park", "Pune"),
    "lower parel": ("Lower Parel", "Mumbai"),
    "goregaon": ("Goregaon", "Mumbai"),
    "malad": ("Malad", "Mumbai"),
    "bandra": ("Bandra West", "Mumbai"),
    "powai": ("Powai", "Mumbai"),
    "andheri": ("Andheri West", "Mumbai"),
    "hinjewadi": ("Hinjewadi", "Pune"),
    "hinjawadi": ("Hinjewadi", "Pune"),
    "kharadi": ("Kharadi", "Pune"),
    "cyber city": ("DLF Cyber City", "Gurugram"),
    "omr": ("OMR Thoraipakkam", "Chennai"),
}

# Popular Indian malls, tech parks, signals & transit landmarks:
# key -> (landmarkLabel, city, primaryLocality, nearbyLocalities, lat, lng, radiusKm)
KNOWN_LANDMARKS: dict[str, tuple[str, str, str, list[str], float, float, float]] = {
    "amb mall": (
        "AMB Mall (Sarath City Capital Mall), Kondapur, Hyderabad",
        "Hyderabad",
        "Kondapur",
        ["Kondapur", "Gachibowli", "HITEC City"],
        17.4581,
        78.3728,
        5.0,
    ),
    "amb cinemas": (
        "AMB Cinemas (Sarath City Capital Mall), Kondapur, Hyderabad",
        "Hyderabad",
        "Kondapur",
        ["Kondapur", "Gachibowli", "HITEC City"],
        17.4581,
        78.3728,
        5.0,
    ),
    "sarath city": (
        "Sarath City Capital Mall (AMB Mall), Kondapur, Hyderabad",
        "Hyderabad",
        "Kondapur",
        ["Kondapur", "Gachibowli", "HITEC City"],
        17.4581,
        78.3728,
        5.0,
    ),
    "inorbit mall": (
        "Inorbit Mall, HITEC City, Hyderabad",
        "Hyderabad",
        "HITEC City",
        ["HITEC City", "Madhapur", "Gachibowli"],
        17.4352,
        78.3867,
        5.0,
    ),
    "mindspace": (
        "Mindspace IT Park, HITEC City, Hyderabad",
        "Hyderabad",
        "HITEC City",
        ["HITEC City", "Gachibowli", "Kondapur"],
        17.4416,
        78.3806,
        5.0,
    ),
    "cyber towers": (
        "Cyber Towers, HITEC City, Hyderabad",
        "Hyderabad",
        "HITEC City",
        ["HITEC City", "Kondapur", "Madhapur"],
        17.4504,
        78.3812,
        5.0,
    ),
    "ikea hyderabad": (
        "IKEA Hyderabad, Raidurg / HITEC City",
        "Hyderabad",
        "HITEC City",
        ["HITEC City", "Gachibowli", "Kondapur"],
        17.4391,
        78.3753,
        5.0,
    ),
    "continental hospital": (
        "Continental Hospitals, Financial District, Hyderabad",
        "Hyderabad",
        "Financial District",
        ["Financial District", "Nanakramguda", "Gachibowli"],
        17.4176,
        78.3398,
        5.0,
    ),
    "amazon hyderabad": (
        "Amazon Hyderabad Campus, Financial District, Hyderabad",
        "Hyderabad",
        "Financial District",
        ["Financial District", "Nanakramguda", "Gachibowli"],
        17.4192,
        78.3425,
        8.0,
    ),
    "amazon campus": (
        "Amazon Hyderabad Campus, Financial District, Hyderabad",
        "Hyderabad",
        "Financial District",
        ["Financial District", "Nanakramguda", "Gachibowli"],
        17.4192,
        78.3425,
        8.0,
    ),
    "amazon office": (
        "Amazon Hyderabad Campus, Financial District, Hyderabad",
        "Hyderabad",
        "Financial District",
        ["Financial District", "Nanakramguda", "Gachibowli"],
        17.4192,
        78.3425,
        8.0,
    ),
    "microsoft hyderabad": (
        "Microsoft Campus, Gachibowli / Financial District, Hyderabad",
        "Hyderabad",
        "Gachibowli",
        ["Gachibowli", "Financial District", "Nanakramguda"],
        17.4312,
        78.3426,
        8.0,
    ),
    "wipro circle": (
        "Wipro Circle, Financial District, Hyderabad",
        "Hyderabad",
        "Financial District",
        ["Financial District", "Nanakramguda", "Gachibowli"],
        17.4235,
        78.3422,
        8.0,
    ),
    "dlf cyberhub": (
        "DLF CyberHub, Gurugram",
        "Gurugram",
        "DLF Cyber City",
        ["DLF Cyber City", "MG Road", "Udyog Vihar"],
        28.4950,
        77.0895,
        5.0,
    ),
    "cyberhub": (
        "DLF CyberHub, Gurugram",
        "Gurugram",
        "DLF Cyber City",
        ["DLF Cyber City", "MG Road", "Udyog Vihar"],
        28.4950,
        77.0895,
        5.0,
    ),
    "manyata tech park": (
        "Manyata Tech Park, Bengaluru",
        "Bengaluru",
        "Nagawara",
        ["Nagawara", "Hebbal", "HBR Layout"],
        13.0458,
        77.6203,
        5.0,
    ),
    "sony signal": (
        "Sony World Signal, Koramangala, Bengaluru",
        "Bengaluru",
        "Koramangala",
        ["Koramangala", "Indiranagar", "HSR Layout"],
        12.9367,
        77.6267,
        5.0,
    ),
    "sony world": (
        "Sony World Signal, Koramangala, Bengaluru",
        "Bengaluru",
        "Koramangala",
        ["Koramangala", "Indiranagar", "HSR Layout"],
        12.9367,
        77.6267,
        5.0,
    ),
    "ecospace": (
        "RMZ Ecospace, Bellandur, Bengaluru",
        "Bengaluru",
        "Bellandur",
        ["Bellandur", "Marathahalli", "Sarjapur Road"],
        12.9279,
        77.6808,
        5.0,
    ),
    "phoenix marketcity": (
        "Phoenix Marketcity, Whitefield, Bengaluru",
        "Bengaluru",
        "Whitefield",
        ["Whitefield", "KR Puram", "Mahadevapura"],
        12.9975,
        77.6968,
        5.0,
    ),
    "itpl": (
        "ITPL, Whitefield, Bengaluru",
        "Bengaluru",
        "Whitefield",
        ["Whitefield", "Marathahalli"],
        12.9866,
        77.7366,
        5.0,
    ),
}

AMENITY_PATTERNS: list[tuple[re.Pattern[str], str]] = [
    (re.compile(r"\bwifi\b|\bwi-fi\b|\binternet\b", re.I), "WIFI"),
    (re.compile(r"\battached\s+bath(?:room)?\b|\bprivate\s+bath\b", re.I), "ATTACHED_BATHROOM"),
    (re.compile(r"\bac\b|\bair\s*condition", re.I), "AC"),
    (re.compile(r"\bpower\s*backup\b|\binverter\b|\bdg\b", re.I), "POWER_BACKUP"),
    (re.compile(r"\bparking\b", re.I), "PARKING"),
    (re.compile(r"\blift\b|\belevator\b", re.I), "LIFT"),
    (re.compile(r"\bsecurity\b|\bgated\b", re.I), "SECURITY"),
    (re.compile(r"\bwashing\s*machine\b", re.I), "WASHING_MACHINE"),
    (re.compile(r"\bfridge\b|\brefrigerator\b", re.I), "FRIDGE"),
    (re.compile(r"\bbalcony\b", re.I), "BALCONY"),
]

PIN_RE = re.compile(r"\b([1-9]\d{5})\b")
UNDER_BUDGET_RE = re.compile(
    r"(?:under|below|max|at\s+most|not\s+more\s+than|within|budget\s*(?:of)?|ke\s+andar|tak)\s*"
    r"(?:rs\.?|inr|₹)?\s*(\d[\d,]*(?:\.\d+)?)\s*(k|lakh|lac|l)?\b",
    re.I,
)
AROUND_BUDGET_RE = re.compile(
    r"(?:around|approx|about|near)\s*(?:rs\.?|inr|₹)?\s*(\d[\d,]*(?:\.\d+)?)\s*(k|lakh|lac|l)?\b",
    re.I,
)
MIN_BUDGET_RE = re.compile(
    r"(?:above|min|minimum|at\s+least|from)\s*(?:rs\.?|inr|₹)?\s*(\d[\d,]*(?:\.\d+)?)\s*(k|lakh|lac|l)?\b",
    re.I,
)
CURRENCY_RS_RE = re.compile(r"(?:rs\.?|inr|₹)\s*(\d[\d,]*(?:\.\d+)?)\s*(k|lakh|lac|l)?\b", re.I)
PLAIN_K_RE = re.compile(r"\b(\d[\d,]*(?:\.\d+)?)\s*(k)\b", re.I)
IN_LOCATION_RE = re.compile(
    r"\b(?:in|near|nearby|at|around)\s+([a-zA-Z0-9][a-zA-Z0-9\s\-]{2,45}?)(?=,|$|\s+(?:in|near|under|below|above|with|for|around|me|chahiye)\b)",
    re.I,
)
SOCIETY_NOISE_RE = re.compile(
    r"\b(?:society|socienty|socity|apartments|apartment|apts|apt|residency|enclave|towers|tower|complex|colony|area|locality)\b",
    re.I,
)


def _to_rupees(num_str: str, unit: Optional[str]) -> int:
    val = float(num_str.replace(",", ""))
    u = (unit or "").lower()
    if u == "k":
        val *= 1_000
    elif u in ("lakh", "lac", "l"):
        val *= 100_000
    return int(round(val))


def extract_filters_deterministic(
    message: str, previous: Optional[SearchFilters] = None
) -> FilterExtractionResult:
    text = (message or "").strip()
    lower = text.lower()

    reset = bool(re.search(r"\b(reset|clear\s+filters?|start\s+over|new\s+search)\b", lower))
    delta = SearchFilters()

    # City detection
    detected_city: Optional[str] = None
    for alias, canonical in CITY_ALIASES.items():
        if re.search(rf"\b{re.escape(alias)}\b", lower):
            detected_city = canonical
            break

    # Locality detection
    detected_localities: list[str] = []
    for loc_key, (canonical_loc, parent_city) in KNOWN_LOCALITIES.items():
        if re.search(rf"\b{re.escape(loc_key)}\b", lower):
            if canonical_loc not in detected_localities:
                detected_localities.append(canonical_loc)
            if not detected_city:
                detected_city = parent_city

    # Known Indian landmark / mall / tech park detection (e.g. "near AMB Mall")
    landmark_lat: Optional[float] = None
    landmark_lng: Optional[float] = None
    landmark_radius: Optional[float] = None
    for lm_key, (_label, lm_city, _primary, lm_nearby, lm_lat, lm_lng, lm_rad) in KNOWN_LANDMARKS.items():
        if re.search(rf"\b{re.escape(lm_key)}\b", lower):
            if not detected_city:
                detected_city = lm_city
            for loc in lm_nearby:
                if loc not in detected_localities:
                    detected_localities.append(loc)
            landmark_lat = lm_lat
            landmark_lng = lm_lng
            landmark_radius = lm_rad
            break

    location_query: Optional[str] = None
    if not detected_localities:
        for m in IN_LOCATION_RE.finditer(text):
            raw_cand = SOCIETY_NOISE_RE.sub("", m.group(1)).strip(" ,.-")
            low_cand = raw_cand.lower()
            if (
                len(raw_cand) >= 2
                and low_cand not in {"india", "furnished", "private", "shared", "me", "budget"}
                and low_cand not in CITY_ALIASES
                and (not detected_city or low_cand != detected_city.lower())
            ):
                location_query = raw_cand
                break

    pin_match = PIN_RE.search(text)
    if pin_match:
        delta.postalCode = pin_match.group(1)

    if detected_city:
        delta.city = detected_city
    if detected_localities:
        delta.localities = detected_localities
    if landmark_lat is not None and landmark_lng is not None:
        delta.latitude = landmark_lat
        delta.longitude = landmark_lng
        delta.radiusKm = landmark_radius or 5.0

    # Listing types
    listing_types: list[ListingType] = []
    if re.search(r"\breplacement\b|\breplace\s+me\b|\btakeover\b", lower):
        listing_types.append("REPLACEMENT")
    if re.search(r"\bflatmate\b|\broommate\b", lower):
        listing_types.append("ROOMMATE_WANTED")
    if re.search(r"\bprivate\s+room\b|\bsingle\s+room\b|\b1\s*room\b", lower):
        listing_types.append("PRIVATE_ROOM")
    if re.search(r"\bshared\s+room\b|\bsharing\b|\bbed\s+space\b|\bpg\b", lower):
        listing_types.append("SHARED_ROOM")
    if re.search(r"\b(?:entire|full)\s+(?:flat|house|apartment|home|property)\b|\b[1-4]\s*bhk\b|\bstudio\b|\b1rk\b", lower):
        if "PRIVATE_ROOM" not in listing_types and "REPLACEMENT" not in listing_types:
            listing_types.append("ENTIRE_PROPERTY")
    delta.listingTypes = listing_types

    # Budget extraction (INR minor units)
    if m := UNDER_BUDGET_RE.search(text):
        delta.maxRentMinor = _to_rupees(m.group(1), m.group(2)) * 100
        delta.currency = "INR"
    elif m := AROUND_BUDGET_RE.search(text):
        mid = _to_rupees(m.group(1), m.group(2)) * 100
        delta.minRentMinor = int(round(mid * 0.8))
        delta.maxRentMinor = int(round(mid * 1.2))
        delta.currency = "INR"
    elif m := CURRENCY_RS_RE.search(text):
        delta.maxRentMinor = _to_rupees(m.group(1), m.group(2)) * 100
        delta.currency = "INR"
    elif m := PLAIN_K_RE.search(text):
        delta.maxRentMinor = _to_rupees(m.group(1), m.group(2)) * 100
        delta.currency = "INR"

    if m := MIN_BUDGET_RE.search(text):
        delta.minRentMinor = _to_rupees(m.group(1), m.group(2)) * 100
        delta.currency = "INR"

    # Furnishing
    furnishing: list[FurnishingType] = []
    if re.search(r"\bsemi[\-\s]?furnished\b", lower):
        furnishing.append("SEMI_FURNISHED")
    elif re.search(r"\bunfurnished\b", lower):
        furnishing.append("UNFURNISHED")
    elif re.search(r"\bfurnished\b", lower):
        furnishing.append("FURNISHED")
    delta.furnishing = furnishing

    # Occupancy
    occupancy: list[OccupancyType] = []
    if re.search(r"\bsingle\s+occupancy\b|\bsingle\b", lower):
        occupancy.append("SINGLE")
    elif re.search(r"\bdouble\s+occupancy\b|\bdouble\b|\btwin\b", lower):
        occupancy.append("DOUBLE")
    elif re.search(r"\btriple\b", lower):
        occupancy.append("TRIPLE")
    delta.occupancy = occupancy

    # Brokerage
    brokerage: Optional[BrokerageType] = None
    if re.search(r"\bno\s+brokerage\b|\bzero\s+brokerage\b|\bwithout\s+broker", lower):
        brokerage = "NO_BROKERAGE"
    delta.brokerageType = brokerage

    # Tenant / gender preference ("male occupancy", "male flatmate", "female only", etc.)
    if re.search(r"\b(?:female|girls?|ladies|women)\b", lower):
        delta.tenantPreference = "FEMALE"
    elif re.search(r"\b(?:male|boys?|gents|men)\b", lower):
        delta.tenantPreference = "MALE"
    elif re.search(r"\bbachelors?\b", lower):
        delta.tenantPreference = "BACHELORS"
    elif re.search(r"\bfamil(?:y|ies)\b", lower):
        delta.tenantPreference = "FAMILY"

    # Amenities
    amenities: list[str] = []
    for pattern, code in AMENITY_PATTERNS:
        if pattern.search(text):
            amenities.append(code)
    delta.amenities = amenities

    # Sorting
    if re.search(r"\bcheapest\b|\blowest\s+price\b|\blow\s+to\s+high\b", lower):
        delta.sort = "PRICE_ASC"
    elif re.search(r"\bnewest\b|\blatest\b|\brecent\b", lower):
        delta.sort = "NEWEST"

    merged = merge_filters(None if reset else previous, delta)
    clarification = determine_clarification(merged, location_query)
    return FilterExtractionResult(
        filters=merged,
        resetFilters=reset,
        clarificationQuestion=clarification,
        locationQuery=location_query,
    )


def merge_filters(
    previous: Optional[SearchFilters], delta: SearchFilters
) -> SearchFilters:
    """Preserves unchanged constraints from previous turn while applying new explicit updates."""
    if previous is None:
        return delta.model_copy(deep=True)

    merged = previous.model_copy(deep=True)
    if delta.city:
        # Changing city clears stale localities/geo from the old city unless new localities were also given
        if previous.city and previous.city.lower() != delta.city.lower() and not delta.localities:
            merged.localities = []
            merged.q = None
            merged.latitude = None
            merged.longitude = None
            merged.radiusKm = None
        merged.city = delta.city
    if delta.q:
        merged.q = delta.q
    if delta.localities:
        merged.localities = delta.localities
    if delta.postalCode:
        merged.postalCode = delta.postalCode
    if delta.latitude is not None and delta.longitude is not None:
        merged.latitude = delta.latitude
        merged.longitude = delta.longitude
        merged.radiusKm = delta.radiusKm
    if delta.listingTypes:
        merged.listingTypes = delta.listingTypes
    if delta.currency:
        merged.currency = delta.currency
    if delta.minRentMinor is not None:
        merged.minRentMinor = delta.minRentMinor
    if delta.maxRentMinor is not None:
        merged.maxRentMinor = delta.maxRentMinor
    if delta.furnishing:
        merged.furnishing = delta.furnishing
    if delta.occupancy:
        merged.occupancy = delta.occupancy
    if delta.amenities:
        combined = list(dict.fromkeys([*merged.amenities, *delta.amenities]))
        merged.amenities = combined
    if delta.brokerageType:
        merged.brokerageType = delta.brokerageType
    if delta.tenantPreference:
        merged.tenantPreference = delta.tenantPreference
    if delta.availableFrom:
        merged.availableFrom = delta.availableFrom
    if delta.sort != "RELEVANCE":
        merged.sort = delta.sort

    return merged


def determine_clarification(
    filters: SearchFilters, location_query: Optional[str] = None
) -> Optional[str]:
    if not filters.city and not filters.localities and not filters.postalCode and not location_query:
        return "Which Indian city or locality would you like to search in (for example, Bengaluru, Hyderabad, Pune, or a PIN code)?"
    return None


CUSTOM_TRAIT_PATTERNS: list[tuple[re.Pattern[str], str]] = [
    (re.compile(r"\b(\d(?:\.\d)?\s*(?:bhk|rk))\b", re.I), ""),
    (re.compile(r"\b(male|female|bachelors?|family|couples?|students?)\b", re.I), ""),
    (re.compile(r"\b(veg\s*only|vegetarian|eggetarian)\b", re.I), ""),
    (re.compile(r"\b(gated\s+community|metro|tech\s+park|it\s+park|pet\s+friendly|pets\s+allowed)\b", re.I), ""),
]


def _extract_custom_alert_keywords(
    text: str,
    location_query: Optional[str],
    filters: SearchFilters,
) -> Optional[str]:
    keywords: list[str] = []
    seen_lower: set[str] = set()
    existing_loc_text = " ".join([filters.city or "", *filters.localities]).lower()

    def add_phrase(raw: str) -> None:
        cleaned = re.sub(r"\s+", " ", raw).strip(" ,.-")
        low = cleaned.lower()
        if not cleaned or low in seen_lower or low in existing_loc_text:
            return
        seen_lower.add(low)
        keywords.append(cleaned)

    if location_query:
        add_phrase(location_query)

    for pattern, _ in CUSTOM_TRAIT_PATTERNS:
        for match in pattern.finditer(text):
            add_phrase(match.group(1))

    # Preserve capitalized society / building names (e.g., "Prestige High Fields", "Golf Edge")
    for cap_match in re.finditer(r"\b([A-Z][a-zA-Z0-9]+(?:\s+[A-Z][a-zA-Z0-9]+){1,3})\b", text):
        cand = cap_match.group(1).strip()
        if cand.lower() not in {"looking for", "available from", "no brokerage", "private room"}:
            add_phrase(cand)

    if not keywords:
        return None
    return " ".join(keywords)[:120]


def build_alert_summary_tags(filters: SearchFilters) -> list[str]:
    tags: list[str] = []
    if filters.city:
        tags.append(f"City: {filters.city}")
    if filters.localities:
        tags.append(f"Area: {', '.join(filters.localities[:3])}")
    if filters.postalCode:
        tags.append(f"PIN: {filters.postalCode}")
    if filters.listingTypes:
        pretty = ", ".join(t.replace("_", " ").title() for t in filters.listingTypes[:2])
        tags.append(f"Type: {pretty}")
    if filters.minRentMinor is not None and filters.maxRentMinor is not None:
        tags.append(
            f"Rent: ₹{filters.minRentMinor // 100:,}–₹{filters.maxRentMinor // 100:,}/mo"
        )
    elif filters.maxRentMinor is not None:
        tags.append(f"Max Rent: ₹{filters.maxRentMinor // 100:,}/mo")
    elif filters.minRentMinor is not None:
        tags.append(f"Min Rent: ₹{filters.minRentMinor // 100:,}/mo")
    if filters.furnishing:
        tags.append(filters.furnishing[0].replace("_", " ").title())
    if filters.occupancy:
        tags.append(f"{filters.occupancy[0].title()} Occupancy")
    if filters.brokerageType == "NO_BROKERAGE":
        tags.append("Zero Brokerage")
    if filters.tenantPreference and filters.tenantPreference != "ANY":
        tags.append(f"For {filters.tenantPreference.title()}")
    if filters.availableFrom:
        tags.append(f"From {filters.availableFrom}")
    if filters.amenities:
        tags.append(f"Amenities: {', '.join(a.replace('_', ' ').title() for a in filters.amenities[:4])}")
    if filters.q:
        tags.append(f"Keywords: {filters.q}")
    return tags


def build_default_alert_name(filters: SearchFilters, fallback_prompt: str) -> str:
    parts: list[str] = []
    if filters.listingTypes:
        parts.append(filters.listingTypes[0].replace("_", " ").title())
    elif filters.q:
        parts.append(filters.q)
    place_parts = [*filters.localities[:2], *([filters.city] if filters.city else [])]
    if place_parts:
        parts.append(f"in {', '.join(place_parts)}")
    if filters.maxRentMinor is not None:
        parts.append(f"≤ ₹{filters.maxRentMinor // 100:,}")
    elif filters.minRentMinor is not None:
        parts.append(f"≥ ₹{filters.minRentMinor // 100:,}")
    name = " ".join(parts).strip()
    if len(name) < 4:
        clean = re.sub(r"\s+", " ", fallback_prompt).strip()
        name = clean[:75] if clean else "Custom Rental Alert"
    return name[:120]


def build_alert_draft_deterministic(prompt: str) -> AlertDraftSuggestion:
    from app.agents.listing_draft_extractor import _extract_available_from

    extraction = extract_filters_deterministic(prompt, None)
    filters = extraction.filters
    if filters.sort == "RELEVANCE":
        filters.sort = "NEWEST"
    if (filters.minRentMinor is not None or filters.maxRentMinor is not None) and not filters.currency:
        filters.currency = "INR"
    avail = _extract_available_from(prompt)
    if avail:
        filters.availableFrom = avail
    custom_q = _extract_custom_alert_keywords(prompt, extraction.locationQuery, filters)
    if custom_q and not filters.q:
        filters.q = custom_q
    return AlertDraftSuggestion(
        name=build_default_alert_name(filters, prompt),
        filters=filters,
        summaryTags=build_alert_summary_tags(filters),
        customPrompt=prompt.strip()[:500] or None,
        notificationEnabled=True,
        fallbackUsed=True,
        modelUsed="deterministic-fallback",
    )


PROXIMITY_CLEAN_RE = re.compile(
    r"^(?:near(?:by)?|around|close\s+to|next\s+to|opposite|opp\.?|beside|in)\s+",
    re.I,
)


def resolve_nearby_place_deterministic(raw_query: str) -> NearbyPlaceSuggestion:
    cleaned = PROXIMITY_CLEAN_RE.sub("", (raw_query or "").strip()).strip(" ,.-")
    lower = cleaned.lower()

    for lm_key, (label, city, primary, nearby, lat, lng, radius) in KNOWN_LANDMARKS.items():
        if lm_key in lower:
            return NearbyPlaceSuggestion(
                landmarkLabel=label,
                city=city,
                primaryLocality=primary,
                nearbyLocalities=list(nearby),
                geocoderQuery=f"{primary}, {city}",
                latitude=lat,
                longitude=lng,
                suggestedRadiusKm=radius,
                fallbackUsed=True,
                modelUsed="deterministic-fallback",
            )

    extraction = extract_filters_deterministic(raw_query, None)
    f = extraction.filters
    place_name = (
        (f.localities[0] if f.localities else None)
        or extraction.locationQuery
        or cleaned
        or f.city
        or "India"
    )
    city_name = f.city or ""
    if city_name and place_name.lower() != city_name.lower():
        if city_name.lower() in place_name.lower():
            geo_query = place_name
            label = place_name
        else:
            geo_query = f"{place_name}, {city_name}"
            label = f"{place_name}, {city_name}"
    else:
        geo_query = city_name or place_name
        label = geo_query
    return NearbyPlaceSuggestion(
        landmarkLabel=label,
        city=f.city,
        primaryLocality=f.localities[0] if f.localities else (extraction.locationQuery or None),
        nearbyLocalities=list(f.localities),
        geocoderQuery=geo_query,
        latitude=f.latitude,
        longitude=f.longitude,
        suggestedRadiusKm=5.0,
        fallbackUsed=True,
        modelUsed="deterministic-fallback",
    )
