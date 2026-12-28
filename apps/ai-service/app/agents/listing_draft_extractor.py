from datetime import date, datetime
import re
from typing import Any, Optional

from app.agents.filter_extractor import (
    CITY_ALIASES,
    KNOWN_LOCALITIES,
    PIN_RE,
    _to_rupees,
    extract_filters_deterministic,
)
from app.agents.models import (
    BillingPeriodType,
    BrokerageType,
    CustomAttributeItem,
    DietPreferenceType,
    FurnishingType,
    GenderPreferenceType,
    ListingDraftSuggestion,
    ListingType,
    OccupancyType,
    PropertyType,
    TenantPreferenceType,
)

CITY_TO_STATE: dict[str, str] = {
    "Bengaluru": "Karnataka",
    "Hyderabad": "Telangana",
    "Mumbai": "Maharashtra",
    "Pune": "Maharashtra",
    "Nagpur": "Maharashtra",
    "New Delhi": "Delhi",
    "Gurugram": "Haryana",
    "Noida": "Uttar Pradesh",
    "Lucknow": "Uttar Pradesh",
    "Chennai": "Tamil Nadu",
    "Coimbatore": "Tamil Nadu",
    "Kolkata": "West Bengal",
    "Ahmedabad": "Gujarat",
    "Surat": "Gujarat",
    "Jaipur": "Rajasthan",
    "Kochi": "Kerala",
    "Thiruvananthapuram": "Kerala",
    "Chandigarh": "Chandigarh",
    "Indore": "Madhya Pradesh",
    "Visakhapatnam": "Andhra Pradesh",
}

VALID_AMENITIES = {
    "WIFI",
    "ATTACHED_BATHROOM",
    "AC",
    "POWER_BACKUP",
    "PARKING",
    "LIFT",
    "SECURITY",
    "WASHING_MACHINE",
    "FRIDGE",
    "BALCONY",
}

AMT = r"(\d[\d,]*(?:\.\d+)?)"
DEPOSIT_MONTHS_RE = re.compile(r"(\d+)\s*months?\s*(?:security\s*)?deposit", re.I)
DEPOSIT_AMOUNT_RE = re.compile(
    rf"(?:security\s*)?deposit\s*(?:of|:|is)?\s*(?:rs\.?|inr|₹)?\s*{AMT}\s*(k|lakh|lac|l)?\b",
    re.I,
)
SETUP_COST_RE = re.compile(
    rf"(?:one[\-\s]*time\s*|initial\s*)?(?:setup|set[\-\s]*up|move[\-\s]*in)\s*(?:cost|fee|charges?)?\s*(?:of|:|is|around)?\s*(?:rs\.?|inr|₹)?\s*{AMT}\s*(k|lakh|lac|l)?\b",
    re.I,
)
MAINTENANCE_RE = re.compile(
    rf"(?:society\s*)?(?:maintenance|maint\.?)\s*(?:cost|fee|charges?)?\s*(?:of|:|is)?\s*(?:rs\.?|inr|₹)?\s*{AMT}\s*(k|lakh|lac|l)?\b",
    re.I,
)
MAID_COST_RE = re.compile(
    rf"\b(?:maid|made|house\s*help|bai)\b[^,\n.;]*?(?:rs\.?|inr|₹)?\s*{AMT}\s*(k)?\b",
    re.I,
)
COOK_COST_RE = re.compile(
    rf"\bcook\b[^,\n.;]*?(?:rs\.?|inr|₹)?\s*{AMT}\s*(k)?\b",
    re.I,
)
RENT_LABELED_RE = re.compile(
    rf"(?:rent|price|budget|monthly\s*rent)\s*(?:of|:|is)?\s*(?:rs\.?|inr|₹)?\s*{AMT}\s*(k|lakh|lac|l)?\b",
    re.I,
)
AMOUNT_TOKEN_RE = re.compile(
    rf"(?:rs\.?|inr|₹)\s*{AMT}\s*(k|lakh|lac|l)?\b|\b{AMT}\s*(k|lakh|lac|l)\b",
    re.I,
)
BHK_RE = re.compile(r"\b(\d+(?:\.\d+)?)\s*(bhk|rk)\b", re.I)
LANDMARK_RE = re.compile(
    r"\b((?:near|opp\.?|opposite|beside|behind|next to)\s+[a-zA-Z0-9\s\-]{3,50})(?:,|\.|\n|$)",
    re.I,
)
LOCATION_LINE_RE = re.compile(r"(?:^|\n)\s*(?:📍\s*)?location\s*:\s*([^\n]+)", re.I)
MAPS_URL_RE = re.compile(
    r"(https?://(?:(?:www\.)?google\.com/maps[^\s)]+|maps\.app\.goo\.gl/[^\s)]+|goo\.gl/maps/[^\s)]+|maps\.google\.com[^\s)]+))",
    re.I,
)
ISO_DATE_RE = re.compile(r"\b(20\d{2}-\d{2}-\d{2})\b")

LISTING_TYPE_LABELS: dict[ListingType, str] = {
    "ENTIRE_PROPERTY": "Entire Flat / Home",
    "PRIVATE_ROOM": "Private Room",
    "SHARED_ROOM": "Shared Room",
    "REPLACEMENT": "Replacement Tenant Needed",
    "ROOMMATE_WANTED": "Flatmate Wanted",
}


def _extract_rent_major(text: str) -> Optional[int]:
    if m := RENT_LABELED_RE.search(text):
        return _to_rupees(m.group(1), m.group(2))
    cleaned = DEPOSIT_AMOUNT_RE.sub("", text)
    cleaned = SETUP_COST_RE.sub("", cleaned)
    cleaned = MAINTENANCE_RE.sub("", cleaned)
    cleaned = MAID_COST_RE.sub("", cleaned)
    cleaned = COOK_COST_RE.sub("", cleaned)
    if m := AMOUNT_TOKEN_RE.search(cleaned):
        num = m.group(1) or m.group(3)
        unit = m.group(2) or m.group(4)
        return _to_rupees(num, unit)
    return None


def _extract_deposit_major(text: str, rent_major: Optional[int]) -> Optional[int]:
    if m := DEPOSIT_AMOUNT_RE.search(text):
        return _to_rupees(m.group(1), m.group(2))
    if rent_major and (m := DEPOSIT_MONTHS_RE.search(text)):
        months = int(m.group(1))
        if 1 <= months <= 12:
            return rent_major * months
    return None


def _extract_location_details(
    text: str,
    parsed_city: Optional[str],
    parsed_localities: list[str],
    cur: dict[str, Any],
) -> tuple[Optional[str], Optional[str], Optional[str], Optional[str]]:
    """Extracts (cityName, localityName, buildingName, publicAddress) from structured Location lines & text."""
    city_name = parsed_city or cur.get("cityName") or None
    locality_name = (parsed_localities[0] if parsed_localities else None) or cur.get("localityName") or None
    building_name = cur.get("buildingName") or None
    public_address = cur.get("publicAddress") or None

    if m := LOCATION_LINE_RE.search(text):
        raw_loc_line = m.group(1).strip().rstrip(".")
        parts = [p.strip() for p in raw_loc_line.split(",") if p.strip()]
        non_city_parts: list[str] = []
        matched_localities: list[str] = []

        for part in parts:
            low = part.lower()
            if low in CITY_ALIASES:
                city_name = CITY_ALIASES[low]
                continue
            matched_known = False
            for loc_key, (canonical_loc, parent_city) in KNOWN_LOCALITIES.items():
                if loc_key in low:
                    matched_localities.append(canonical_loc)
                    if not city_name:
                        city_name = parent_city
                    matched_known = True
                    break
            if not matched_known:
                non_city_parts.append(part)

        if matched_localities:
            # Prefer broader hub name (e.g. Financial District) if multiple, or first known locality
            locality_name = matched_localities[-1]
        elif non_city_parts:
            locality_name = non_city_parts[-1]

        if non_city_parts and not building_name:
            # First segment on Location line is typically society / apartment name (e.g., Prestige High Fields)
            first_part = non_city_parts[0]
            if not locality_name or first_part.lower() != locality_name.lower():
                building_name = first_part

        addr_parts = [p for p in parts if p.lower() not in CITY_ALIASES and (not locality_name or p.lower() != locality_name.lower())]
        if addr_parts:
            public_address = ", ".join(addr_parts)[:240]

    # Also check headline/first line for society pattern (e.g. "... – Prestige High Fields, Financial District, Hyderabad")
    if not building_name:
        if m := re.search(
            r"\b([A-Z][a-zA-Z0-9\s]{2,35}?\s(?:High\s*Fields|Golf\s*Edge|Residency|Apartments|Heights|Towers|Enclave|Gardens|Meadows|Park|Villas|Society))\b",
            text,
        ):
            building_name = m.group(1).strip()

    if not public_address:
        if m := LANDMARK_RE.search(text):
            public_address = m.group(1).strip().rstrip(",.")

    return city_name, locality_name, building_name, public_address


def _extract_extra_costs_and_attributes(
    text: str, cur: dict[str, Any]
) -> tuple[
    Optional[int],
    Optional[int],
    Optional[bool],
    Optional[int],
    Optional[bool],
    Optional[int],
    Optional[str],
    Optional[TenantPreferenceType],
    Optional[GenderPreferenceType],
    Optional[DietPreferenceType],
    list[str],
    list[CustomAttributeItem],
]:
    lower = text.lower()

    setup_cost: Optional[int] = cur.get("setupCostMajor")
    if m := SETUP_COST_RE.search(text):
        setup_cost = _to_rupees(m.group(1), m.group(2))
    elif re.search(r"\bno\s+setup\s*(?:cost|fee)\b|\bzero\s+setup\b", lower):
        setup_cost = 0

    maintenance_cost: Optional[int] = cur.get("maintenanceMonthlyMajor")
    if m := MAINTENANCE_RE.search(text):
        maintenance_cost = _to_rupees(m.group(1), m.group(2))
    elif re.search(
        r"\b(?:including|incl\.?|with)\s+maintenance\b|\bmaintenance\s+included\b|\bno\s+maintenance\b",
        lower,
    ):
        maintenance_cost = 0

    maid_available: Optional[bool] = cur.get("maidAvailable")
    maid_cost: Optional[int] = cur.get("maidCostMonthlyMajor")
    if re.search(r"\bno\s+(?:maid|made|house\s*help)\b", lower):
        maid_available = False
    elif re.search(r"\b(?:maid|made|house\s*help|bai)\b", lower):
        maid_available = True
        if m := MAID_COST_RE.search(text):
            maid_cost = _to_rupees(m.group(1), m.group(2))

    cook_available: Optional[bool] = cur.get("cookAvailable")
    cook_cost: Optional[int] = cur.get("cookCostMonthlyMajor")
    if re.search(r"\bno\s+cook\b", lower):
        cook_available = False
    elif re.search(r"\bcook\b", lower):
        cook_available = True
        if m := COOK_COST_RE.search(text):
            cook_cost = _to_rupees(m.group(1), m.group(2))

    other_notes: list[str] = []
    custom_attrs: list[CustomAttributeItem] = []
    for existing in cur.get("customAttributes") or []:
        if isinstance(existing, dict) and existing.get("label") and existing.get("value"):
            custom_attrs.append(CustomAttributeItem(label=existing["label"], value=existing["value"]))

    def _add_custom(label: str, value: str) -> None:
        if not any(a.label.lower() == label.lower() for a in custom_attrs):
            custom_attrs.append(CustomAttributeItem(label=label, value=value))

    if re.search(r"\b(?:maid|made)\s*[:\-]?\s*(?:shared\s*equally|split\s*equally)\b", lower):
        _add_custom("Maid", "Shared equally")
        other_notes.append("Maid shared equally")

    if m := re.search(
        r"\b(?:electricity|power|eb)\s*(?:bill|charges?)?\s*[:\-]?\s*(split\s*equally|shared\s*equally|extra|included|shared|actuals?|(?:rs\.?|inr|₹)?\s*\d[\d,]*(?:\.\d+)?\s*k?)",
        lower,
    ):
        val = m.group(1).strip().capitalize()
        _add_custom("Electricity", val)
        other_notes.append(f"Electricity: {val}")

    if m := re.search(
        r"\bwater\s*(?:bill|charges?)?\s*[:\-]?\s*(split\s*equally|shared\s*equally|extra|included|shared|(?:rs\.?|inr|₹)?\s*\d[\d,]*(?:\.\d+)?\s*k?)",
        lower,
    ):
        val = m.group(1).strip().capitalize()
        _add_custom("Water Charges", val)
        other_notes.append(f"Water: {val}")

    if m := re.search(
        r"\bnotice\s*(?:period)?\s*(?:of|is|:)?\s*(\d+\s*(?:month|months|days?))",
        lower,
    ):
        _add_custom("Notice Period", m.group(1).strip())

    if m := re.search(r"\bagreement\s*(?:till|until|upto)\s*([a-zA-Z]{3,9}\s*20\d{2})\b", text, re.I):
        _add_custom("Agreement Till", m.group(1).strip())

    if re.search(r"\b(?:other\s*costs?|bills?|utilities)\s*(?:split|shared)\b", lower):
        other_notes.append("Utilities split among flatmates")

    other_note_str = cur.get("otherMonthlyCostsNote")
    if other_notes:
        other_note_str = "; ".join(dict.fromkeys(other_notes))

    tenant_pref: Optional[TenantPreferenceType] = cur.get("tenantPreference")
    if re.search(r"\bfamil(?:y|ies)\b", lower):
        tenant_pref = "FAMILY"
    elif re.search(r"\bbachelor(?:s)?\b", lower):
        tenant_pref = "BACHELORS"
    elif re.search(r"\b(?:female|girls?\s*only|ladies|women)\b", lower):
        tenant_pref = "FEMALE"
    elif re.search(r"\b(?:male|boys?\s*only|men)\b", lower):
        tenant_pref = "MALE"
    elif re.search(r"\b(?:co[\-\s]?ed|any\s*gender|anyone)\b", lower):
        tenant_pref = "ANY"

    gender_pref: Optional[GenderPreferenceType] = cur.get("genderPreference")
    if re.search(r"\b(?:female|girls?\s*only|ladies|women)\b", lower):
        gender_pref = "FEMALE"
    elif re.search(r"\b(?:male|boys?\s*only|men|bachelor\s*boys?)\b", lower):
        gender_pref = "MALE"
    elif re.search(r"\b(?:co[\-\s]?ed|any\s*gender)\b", lower):
        gender_pref = "ANY"

    diet_pref: Optional[DietPreferenceType] = cur.get("dietPreference")
    if re.search(r"\bveg\s*only\b|\bpure\s*veg\b|\bvegetarian\b", lower):
        diet_pref = "VEG_ONLY"
    elif re.search(r"\beggetarian\b", lower):
        diet_pref = "EGGETARIAN"
    elif re.search(r"\bnon[\-\s]?veg\s*(?:ok|allowed|welcome|fine)\b", lower):
        diet_pref = "NON_VEG_OK"

    house_rules: list[str] = list(cur.get("houseRules") or [])
    rule_checks = [
        (r"\bno\s+smoking\b|\bnon[\-\s]?smoker", "No smoking"),
        (r"\bno\s+(?:smoking/)?(?:drinking|alcohol)\b", "No alcohol"),
        (r"\bpets?\s*(?:allowed|ok|welcome|friendly)\b", "Pets allowed"),
        (r"\bno\s+pets?\b", "No pets"),
        (r"\bno\s+curfew\b|\bno\s+restrictions\b", "No curfew"),
        (r"\bvisitors?\s*(?:allowed|welcome|ok)\b|\bfriends\s*allowed\b", "Visitors allowed"),
    ]
    for pat, label in rule_checks:
        if re.search(pat, lower) and label not in house_rules:
            house_rules.append(label)

    return (
        setup_cost,
        maintenance_cost,
        maid_available,
        maid_cost,
        cook_available,
        cook_cost,
        other_note_str,
        tenant_pref,
        gender_pref,
        diet_pref,
        house_rules,
        custom_attrs,
    )


def _normalize_future_or_today_date(raw: Optional[str]) -> Optional[str]:
    if not raw or not isinstance(raw, str):
        return None
    try:
        parsed = date.fromisoformat(raw.strip()[:10])
    except ValueError:
        return None
    if parsed < date.today():
        return None
    return parsed.isoformat()


def _extract_available_from(text: str) -> Optional[str]:
    today = date.today()
    if m := ISO_DATE_RE.search(text):
        return _normalize_future_or_today_date(m.group(1))
    if re.search(r"\b(immediate|immediately|right away|from today|available now|turant)\b", text, re.I):
        return today.isoformat()
    month_match = re.search(
        r"\b(?:from\s+)?(\d{1,2})(?:st|nd|rd|th)?\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*(?:\s+(20\d{2}))?\b",
        text,
        re.I,
    )
    if month_match:
        day = int(month_match.group(1))
        month_abbr = month_match.group(2).capitalize()
        year_str = month_match.group(3)
        year = int(year_str) if year_str else today.year
        try:
            parsed = datetime.strptime(f"{year}-{month_abbr}-{day:02d}", "%Y-%b-%d").date()
            if not year_str and parsed < today:
                parsed = parsed.replace(year=today.year + 1)
            if parsed < today:
                return None
            return parsed.isoformat()
        except ValueError:
            return None
    return None


def _build_title(
    listing_type: ListingType,
    property_type: PropertyType,
    furnishing: FurnishingType,
    bhk: Optional[str],
    building_name: Optional[str],
    locality: Optional[str],
    city: Optional[str],
) -> str:
    furnish_word = {
        "FURNISHED": "Furnished",
        "SEMI_FURNISHED": "Semi-Furnished",
        "UNFURNISHED": "Unfurnished",
    }[furnishing]
    kind_phrase = {
        "REPLACEMENT": f"Replacement for {bhk + ' ' if bhk else ''}Private Room".strip(),
        "ROOMMATE_WANTED": f"Flatmate Needed for {bhk + ' ' if bhk else ''}Flat".strip(),
        "PRIVATE_ROOM": f"Private Room in {bhk or property_type.title()}",
        "SHARED_ROOM": f"Shared Room in {bhk or property_type.title()}",
        "ENTIRE_PROPERTY": bhk or property_type.title(),
    }[listing_type]
    place_parts = [p for p in [building_name, locality, city] if p]
    where = ", ".join(place_parts)
    headline = f"{furnish_word} {kind_phrase}"
    if where:
        headline = f"{headline} at {where}" if building_name else f"{headline} in {where}"
    return headline[:95]


def _build_description(
    prompt: str,
    listing_type: ListingType,
    furnishing: FurnishingType,
    occupancy: OccupancyType,
    brokerage: BrokerageType,
    rent_major: Optional[int],
    deposit_major: Optional[int],
    setup_cost: Optional[int],
    maintenance_cost: Optional[int],
    maid_available: Optional[bool],
    maid_cost: Optional[int],
    cook_available: Optional[bool],
    cook_cost: Optional[int],
    building_name: Optional[str],
    locality: Optional[str],
    city: Optional[str],
    public_address: Optional[str],
    amenities: list[str],
) -> str:
    where = ", ".join([p for p in [building_name, locality, city] if p]) or "prime residential area"
    kind_desc = LISTING_TYPE_LABELS[listing_type].lower()
    furnish_desc = furnishing.replace("_", "-").lower()
    occ_desc = f" for {occupancy.lower()} occupancy" if occupancy != "ANY" else ""

    parts = [f"Available {kind_desc} ({furnish_desc}{occ_desc}) at {where}."]
    if public_address and public_address.lower() not in where.lower():
        parts.append(f"Located at {public_address.strip()}.")

    terms: list[str] = []
    if rent_major is not None:
        terms.append(f"Monthly rent is ₹{rent_major:,}")
    if deposit_major is not None:
        terms.append(f"security deposit ₹{deposit_major:,}")
    if setup_cost is not None:
        terms.append("zero setup cost" if setup_cost == 0 else f"one-time setup cost ₹{setup_cost:,}")
    if maintenance_cost is not None:
        terms.append(
            "maintenance included" if maintenance_cost == 0 else f"maintenance ₹{maintenance_cost:,}/month"
        )
    if brokerage == "NO_BROKERAGE":
        terms.append("zero brokerage")
    if terms:
        parts.append(", ".join(terms).capitalize() + ".")

    help_items: list[str] = []
    if maid_available is True:
        help_items.append(
            f"maid available (₹{maid_cost:,}/month)" if maid_cost is not None else "maid available"
        )
    if cook_available is True:
        help_items.append(
            f"cook available (₹{cook_cost:,}/month)" if cook_cost is not None else "cook available"
        )
    if help_items:
        parts.append(", ".join(help_items).capitalize() + ".")

    if amenities:
        nice_amenities = ", ".join(a.replace("_", " ").lower() for a in amenities[:6])
        parts.append(f"Includes {nice_amenities}.")
    elif prompt.strip():
        parts.append(prompt.strip()[:2500].rstrip(".") + ".")
    return " ".join(parts)[:4800]


def compute_missing_fields(draft: ListingDraftSuggestion) -> list[str]:
    missing: list[str] = []
    if not draft.cityName:
        missing.append("cityName")
    if draft.rentMajor is None:
        missing.append("rentMajor")
    if not draft.localityName:
        missing.append("localityName")
    return missing


def compute_highlights(draft: ListingDraftSuggestion) -> list[str]:
    highlights: list[str] = [LISTING_TYPE_LABELS[draft.listingType]]
    if draft.bhk:
        highlights.append(draft.bhk)
    if draft.buildingName or draft.localityName or draft.cityName:
        highlights.append(
            ", ".join(p for p in [draft.buildingName, draft.localityName, draft.cityName] if p)
        )
    if draft.rentMajor is not None:
        highlights.append(f"₹{draft.rentMajor:,}/{draft.billingPeriod.lower()}")
    if draft.setupCostMajor is not None:
        highlights.append(
            "Zero Setup Cost" if draft.setupCostMajor == 0 else f"Setup ₹{draft.setupCostMajor:,}"
        )
    if draft.maidAvailable is True:
        highlights.append(
            f"Maid ₹{draft.maidCostMonthlyMajor:,}/mo"
            if draft.maidCostMonthlyMajor is not None
            else "Maid Available"
        )
    if draft.cookAvailable is True:
        highlights.append(
            f"Cook ₹{draft.cookCostMonthlyMajor:,}/mo"
            if draft.cookCostMonthlyMajor is not None
            else "Cook Available"
        )
    if draft.maintenanceMonthlyMajor is not None:
        highlights.append(
            "Maintenance Included"
            if draft.maintenanceMonthlyMajor == 0
            else f"Maintenance ₹{draft.maintenanceMonthlyMajor:,}/mo"
        )
    if draft.brokerageType == "NO_BROKERAGE":
        highlights.append("Zero Brokerage")
    if draft.amenities:
        highlights.append(f"{len(draft.amenities)} amenities detected")
    return highlights


def extract_listing_draft_deterministic(
    prompt: str, current_draft: Optional[dict[str, Any]] = None
) -> ListingDraftSuggestion:
    text = (prompt or "").strip()
    lower = text.lower()
    cur = current_draft or {}

    parsed = extract_filters_deterministic(text)
    f = parsed.filters

    listing_type: ListingType = cur.get("listingType") or "PRIVATE_ROOM"
    if re.search(r"\breplacement\b|\breplace\b|\btakeover\b|\bleaving\b", lower):
        listing_type = "REPLACEMENT"
    elif re.search(r"\bflatmate\b|\broommate\b", lower):
        listing_type = "ROOMMATE_WANTED"
    elif f.listingTypes:
        listing_type = f.listingTypes[0]

    property_type: PropertyType = cur.get("propertyType") or "APARTMENT"
    if re.search(r"\bstudio\b|\b1\s*rk\b", lower):
        property_type = "STUDIO"
    elif re.search(r"\bindependent\s+house\b|\bvilla\b|\bbungalow\b", lower):
        property_type = "HOUSE"

    bhk: Optional[str] = cur.get("bhk") or None
    if m := BHK_RE.search(text):
        bhk = f"{m.group(1)}{m.group(2).upper()}"

    city_name, locality_name, building_name, public_address = _extract_location_details(
        text, f.city, f.localities, cur
    )
    state_name = (CITY_TO_STATE.get(city_name) if city_name else None) or cur.get("stateName") or None
    postal_code = (
        f.postalCode
        or cur.get("postalCode")
        or (PIN_RE.search(text).group(1) if PIN_RE.search(text) else None)
    )
    location_url = cur.get("locationUrl") or (
        MAPS_URL_RE.search(text).group(1) if MAPS_URL_RE.search(text) else None
    )

    rent_major = _extract_rent_major(text)
    if rent_major is None and cur.get("rentMajor") is not None:
        rent_major = int(cur["rentMajor"])

    deposit_major = _extract_deposit_major(text, rent_major)
    if deposit_major is None and cur.get("depositMajor") is not None:
        deposit_major = int(cur["depositMajor"])

    billing_period: BillingPeriodType = cur.get("billingPeriod") or "MONTHLY"
    if re.search(r"\bper\s+week\b|\bweekly\b", lower):
        billing_period = "WEEKLY"
    elif re.search(r"\bper\s+night\b|\bnightly\b", lower):
        billing_period = "NIGHTLY"

    furnishing: FurnishingType = f.furnishing[0] if f.furnishing else (cur.get("furnishing") or "FURNISHED")
    occupancy_type: OccupancyType = f.occupancy[0] if f.occupancy else (cur.get("occupancyType") or "SINGLE")
    brokerage_type: BrokerageType = f.brokerageType or cur.get("brokerageType") or "NO_BROKERAGE"
    if re.search(r"\bfixed\s+brokerage\b|\bbrokerage\s+(?:applicable|fee)\b", lower):
        brokerage_type = "FIXED"

    available_from = _extract_available_from(text) or _normalize_future_or_today_date(
        cur.get("availableFrom")
    )

    merged_amenities: list[str] = []
    for code in [*(cur.get("amenities") or []), *f.amenities]:
        if code in VALID_AMENITIES and code not in merged_amenities:
            merged_amenities.append(code)

    (
        setup_cost,
        maintenance_cost,
        maid_available,
        maid_cost,
        cook_available,
        cook_cost,
        other_costs_note,
        tenant_pref,
        gender_pref,
        diet_pref,
        house_rules,
        custom_attrs,
    ) = _extract_extra_costs_and_attributes(text, cur)

    title = _build_title(
        listing_type, property_type, furnishing, bhk, building_name, locality_name, city_name
    )
    description = _build_description(
        text,
        listing_type,
        furnishing,
        occupancy_type,
        brokerage_type,
        rent_major,
        deposit_major,
        setup_cost,
        maintenance_cost,
        maid_available,
        maid_cost,
        cook_available,
        cook_cost,
        building_name,
        locality_name,
        city_name,
        public_address,
        merged_amenities,
    )

    draft = ListingDraftSuggestion(
        listingType=listing_type,
        propertyType=property_type,
        title=title,
        description=description,
        cityName=city_name,
        localityName=locality_name,
        stateName=state_name,
        postalCode=postal_code,
        publicAddress=public_address,
        buildingName=building_name,
        locationUrl=location_url,
        rentMajor=rent_major,
        depositMajor=deposit_major,
        billingPeriod=billing_period,
        brokerageType=brokerage_type,
        availableFrom=available_from,
        furnishing=furnishing,
        occupancyType=occupancy_type,
        bhk=bhk,
        amenities=merged_amenities,
        setupCostMajor=setup_cost,
        maintenanceMonthlyMajor=maintenance_cost,
        maidAvailable=maid_available,
        maidCostMonthlyMajor=maid_cost,
        cookAvailable=cook_available,
        cookCostMonthlyMajor=cook_cost,
        otherMonthlyCostsNote=other_costs_note,
        tenantPreference=tenant_pref,
        genderPreference=gender_pref,
        dietPreference=diet_pref,
        houseRules=house_rules,
        customAttributes=custom_attrs,
        fallbackUsed=True,
        modelUsed="deterministic-fallback",
    )
    draft.missingFields = compute_missing_fields(draft)
    draft.highlights = compute_highlights(draft)
    return draft
