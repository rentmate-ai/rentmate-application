import json
from pathlib import Path

from app.agents.filter_extractor import extract_filters_deterministic
from app.agents.models import SearchFilters


def test_eval_dataset_filter_extraction():
    dataset_path = Path(__file__).parent / "eval" / "dataset.json"
    dataset = json.loads(dataset_path.read_text(encoding="utf-8"))

    for case in dataset["cases"]:
        res = extract_filters_deterministic(case["query"])
        if case.get("expectClarification"):
            assert res.clarificationQuestion is not None, f"{case['id']} expected clarification"
            continue

        expected = case["expected"]
        for field, expected_val in expected.items():
            actual_val = getattr(res.filters, field)
            assert actual_val == expected_val, (
                f"Case {case['id']} mismatch on {field}: expected {expected_val}, got {actual_val}"
            )


def test_followup_refinement_preserves_prior_constraints():
    turn1 = extract_filters_deterministic("Private room in Hyderabad under 15k")
    assert turn1.filters.city == "Hyderabad"
    assert turn1.filters.maxRentMinor == 1500000
    assert turn1.filters.listingTypes == ["PRIVATE_ROOM"]

    turn2 = extract_filters_deterministic(
        "Make it furnished with attached bathroom and AC", previous=turn1.filters
    )
    assert turn2.filters.city == "Hyderabad"
    assert turn2.filters.maxRentMinor == 1500000
    assert turn2.filters.listingTypes == ["PRIVATE_ROOM"]
    assert turn2.filters.furnishing == ["FURNISHED"]
    assert set(turn2.filters.amenities) == {"ATTACHED_BATHROOM", "AC"}

    turn3 = extract_filters_deterministic("Reset filters and search Pune", previous=turn2.filters)
    assert turn3.resetFilters is True
    assert turn3.filters.city == "Pune"
    assert turn3.filters.maxRentMinor is None
    assert turn3.filters.amenities == []
