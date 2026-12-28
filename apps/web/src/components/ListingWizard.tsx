"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { ChangeEvent, DragEvent, FormEvent, useEffect, useState } from "react";
import { ClientOnly } from "@/components/ClientOnly";
import { aiRequest, ApiClientError, apiRequest, formatMoneyMinor, getStoredUser } from "@/lib/api";
import type {
  BillingPeriod,
  BrokerageType,
  ContactVisibility,
  CustomAttributeItem,
  DietPreference,
  FurnishingStatus,
  GenderPreference,
  ListingDetail,
  ListingDraftSuggestion,
  ListingType,
  OccupancyType,
  PresignImageResponse,
  PropertyType,
  TenantPreference,
} from "@/lib/types";

interface ListingWizardProps {
  initial?: ListingDetail;
}

const DRAFT_STORAGE_KEY = "rentmate_pending_post_draft";
const AI_PROMPT_MAX_CHARS = 12000;
const DESCRIPTION_MAX_CHARS = 5000;
const TITLE_MAX_CHARS = 180;

const AMENITY_OPTIONS: { code: string; label: string }[] = [
  { code: "WIFI", label: "Wi-Fi" },
  { code: "ATTACHED_BATHROOM", label: "Attached Bath" },
  { code: "AC", label: "AC" },
  { code: "POWER_BACKUP", label: "Power Backup" },
  { code: "PARKING", label: "Parking" },
  { code: "LIFT", label: "Lift" },
  { code: "SECURITY", label: "24x7 Security" },
  { code: "WASHING_MACHINE", label: "Washing Machine" },
  { code: "FRIDGE", label: "Fridge" },
  { code: "BALCONY", label: "Balcony" },
];

const LISTING_TYPE_OPTIONS: { value: ListingType; label: string; hint: string }[] = [
  { value: "PRIVATE_ROOM", label: "Private Room", hint: "Single room in flat" },
  { value: "ENTIRE_PROPERTY", label: "Entire Place", hint: "Full 1/2/3BHK flat" },
  { value: "REPLACEMENT", label: "Replacement", hint: "Replace outgoing tenant" },
  { value: "ROOMMATE_WANTED", label: "Flatmate Wanted", hint: "Find co-tenant" },
  { value: "SHARED_ROOM", label: "Shared Room", hint: "Twin / bed space" },
];

const QUICK_CITIES: { city: string; state: string }[] = [
  { city: "Bengaluru", state: "Karnataka" },
  { city: "Hyderabad", state: "Telangana" },
  { city: "Pune", state: "Maharashtra" },
  { city: "Mumbai", state: "Maharashtra" },
  { city: "New Delhi", state: "Delhi" },
  { city: "Gurugram", state: "Haryana" },
  { city: "Chennai", state: "Tamil Nadu" },
];

const AI_POST_EXAMPLES = [
  {
    label: "Replacement + Setup/Maid",
    prompt:
      "Leaving my furnished 3BHK room in Golf Edge Hyderabad, rent 15k, 2 months deposit, setup cost 8k, maintenance 2k, maid is there 1500/month, cook available 2k, electricity split equally, wifi ac attached bathroom, no brokerage",
  },
  {
    label: "2BHK Flat in Gachibowli",
    prompt:
      "Semi-furnished 2BHK flat in Gachibowli Hyderabad near HITEC City, rent 28k/month, deposit 56k, maintenance included, no brokerage, parking lift balcony power backup, immediate move-in",
  },
  {
    label: "Flatmate in Koramangala",
    prompt:
      "Flatmate needed for furnished 3BHK in Koramangala Bengaluru, rent 18k, setup cost 6k, maid and cook available, veg only, no smoking, wifi ac fridge",
  },
];

const HOUSE_RULE_PRESETS = [
  "No smoking",
  "Pets allowed",
  "No pets",
  "Visitors allowed",
  "No curfew",
  "No alcohol",
];

const CUSTOM_ATTRIBUTE_PRESETS: CustomAttributeItem[] = [
  { label: "Electricity", value: "Split equally" },
  { label: "Wi-Fi Split", value: "₹400 / month" },
  { label: "Water Charges", value: "Included" },
  { label: "Notice Period", value: "1 month" },
  { label: "Parking Fee", value: "₹500 / month" },
];

const STEP_LABELS = [
  { id: 1, title: "Location & Basics" },
  { id: 2, title: "Rent & Amenities" },
  { id: 3, title: "Photos & Contact" },
  { id: 4, title: "Preview & Publish" },
];

function getTodayIsoLocal(): string {
  const now = new Date();
  const year = now.getFullYear();
  const month = String(now.getMonth() + 1).padStart(2, "0");
  const day = String(now.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

export function ListingWizard({ initial }: ListingWizardProps) {
  const router = useRouter();
  const todayIso = getTodayIsoLocal();
  const [step, setStep] = useState(1);
  const [listingId, setListingId] = useState<string | null>(initial?.id ?? null);
  const [saving, setSaving] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [dragActive, setDragActive] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [signedIn, setSignedIn] = useState(true);

  // AI Magic Fill state
  const [aiPrompt, setAiPrompt] = useState("");
  const [aiGenerating, setAiGenerating] = useState(false);
  const [aiStatus, setAiStatus] = useState<string | null>(null);
  const [aiHighlights, setAiHighlights] = useState<string[]>([]);
  const [aiMissing, setAiMissing] = useState<string[]>([]);

  const [listingType, setListingType] = useState<ListingType>(
    initial?.listingType ?? "PRIVATE_ROOM"
  );
  const [propertyType, setPropertyType] = useState<PropertyType>(
    initial?.propertyType ?? "APARTMENT"
  );
  const [title, setTitle] = useState(initial?.title ?? "");
  const [description, setDescription] = useState(initial?.description ?? "");
  const [cityName, setCityName] = useState(initial?.location.cityName ?? "");
  const [localityName, setLocalityName] = useState(initial?.location.localityName ?? "");
  const [stateName, setStateName] = useState(initial?.location.stateName ?? "");
  const [postalCode, setPostalCode] = useState(initial?.location.postalCode ?? "");
  const [publicAddress, setPublicAddress] = useState(initial?.location.publicAddress ?? "");
  const [privateAddress, setPrivateAddress] = useState(initial?.privateAddress ?? "");
  const initialReg = (initial?.regionalAttributes ?? {}) as Record<string, unknown>;
  const [buildingName, setBuildingName] = useState(initial?.buildingName ?? "");
  const [locationUrl, setLocationUrl] = useState(String(initialReg.locationUrl ?? ""));
  const [rentMajor, setRentMajor] = useState(
    initial ? String(Math.round(initial.rentMinor / 100)) : ""
  );
  const [depositMajor, setDepositMajor] = useState(
    initial?.depositMinor ? String(Math.round(initial.depositMinor / 100)) : ""
  );
  const [billingPeriod, setBillingPeriod] = useState<BillingPeriod>(
    initial?.billingPeriod ?? "MONTHLY"
  );
  const [brokerageType, setBrokerageType] = useState<BrokerageType>(
    initial?.brokerageType ?? "NO_BROKERAGE"
  );
  const [availableFrom, setAvailableFrom] = useState(initial?.availableFrom ?? "");
  const [furnishing, setFurnishing] = useState<FurnishingStatus>(
    initial?.furnishing ?? "FURNISHED"
  );
  const [occupancyType, setOccupancyType] = useState<OccupancyType>(
    initial?.occupancyType ?? "SINGLE"
  );
  const [bhk, setBhk] = useState(String(initialReg.bhk ?? ""));
  const [setupCostMajor, setSetupCostMajor] = useState(
    initialReg.setupCostMajor != null ? String(initialReg.setupCostMajor) : ""
  );
  const [maintenanceMonthlyMajor, setMaintenanceMonthlyMajor] = useState(
    initialReg.maintenanceMonthlyMajor != null ? String(initialReg.maintenanceMonthlyMajor) : ""
  );
  const [maidAvailable, setMaidAvailable] = useState<"" | "YES" | "NO">(
    initialReg.maidAvailable === true ? "YES" : initialReg.maidAvailable === false ? "NO" : ""
  );
  const [maidCostMonthlyMajor, setMaidCostMonthlyMajor] = useState(
    initialReg.maidCostMonthlyMajor != null ? String(initialReg.maidCostMonthlyMajor) : ""
  );
  const [cookAvailable, setCookAvailable] = useState<"" | "YES" | "NO">(
    initialReg.cookAvailable === true ? "YES" : initialReg.cookAvailable === false ? "NO" : ""
  );
  const [cookCostMonthlyMajor, setCookCostMonthlyMajor] = useState(
    initialReg.cookCostMonthlyMajor != null ? String(initialReg.cookCostMonthlyMajor) : ""
  );
  const [otherMonthlyCostsNote, setOtherMonthlyCostsNote] = useState(
    String(initialReg.otherMonthlyCostsNote ?? "")
  );
  const [tenantPreference, setTenantPreference] = useState<TenantPreference | "">(
    ((initialReg.tenantPreference ?? initialReg.genderPreference) as TenantPreference) ?? ""
  );
  const [dietPreference, setDietPreference] = useState<DietPreference | "">(
    (initialReg.dietPreference as DietPreference) ?? ""
  );
  const [houseRules, setHouseRules] = useState<string[]>(initial?.houseRules ?? []);
  const [newRuleInput, setNewRuleInput] = useState("");
  const [customAttributes, setCustomAttributes] = useState<CustomAttributeItem[]>(
    Array.isArray(initialReg.customAttributes)
      ? (initialReg.customAttributes as CustomAttributeItem[])
      : []
  );
  const [newAttrLabel, setNewAttrLabel] = useState("");
  const [newAttrValue, setNewAttrValue] = useState("");
  const [amenities, setAmenities] = useState<string[]>(initial?.amenities ?? []);
  const [contactVisibility, setContactVisibility] = useState<ContactVisibility>(
    initial?.contactVisibility ?? "INQUIRY_ONLY"
  );
  const [images, setImages] = useState(initial?.images ?? []);

  useEffect(() => {
    setSignedIn(Boolean(getStoredUser()));
    if (!initial && typeof window !== "undefined") {
      const saved = window.sessionStorage.getItem(DRAFT_STORAGE_KEY);
      if (saved) {
        try {
          const parsed = JSON.parse(saved);
          if (parsed.listingType) setListingType(parsed.listingType);
          if (parsed.propertyType) setPropertyType(parsed.propertyType);
          if (parsed.title) setTitle(parsed.title);
          if (parsed.description) setDescription(parsed.description);
          if (parsed.cityName) setCityName(parsed.cityName);
          if (parsed.localityName) setLocalityName(parsed.localityName);
          if (parsed.stateName) setStateName(parsed.stateName);
          if (parsed.postalCode) setPostalCode(parsed.postalCode);
          if (parsed.publicAddress) setPublicAddress(parsed.publicAddress);
          if (parsed.buildingName) setBuildingName(parsed.buildingName);
          if (parsed.locationUrl) setLocationUrl(parsed.locationUrl);
          if (parsed.rentMajor) setRentMajor(String(parsed.rentMajor));
          if (parsed.depositMajor) setDepositMajor(String(parsed.depositMajor));
          if (parsed.billingPeriod) setBillingPeriod(parsed.billingPeriod);
          if (parsed.brokerageType) setBrokerageType(parsed.brokerageType);
          if (parsed.availableFrom && parsed.availableFrom >= getTodayIsoLocal()) {
            setAvailableFrom(parsed.availableFrom);
          }
          if (parsed.furnishing) setFurnishing(parsed.furnishing);
          if (parsed.occupancyType) setOccupancyType(parsed.occupancyType);
          if (parsed.bhk) setBhk(parsed.bhk);
          if (parsed.setupCostMajor != null) setSetupCostMajor(String(parsed.setupCostMajor));
          if (parsed.maintenanceMonthlyMajor != null)
            setMaintenanceMonthlyMajor(String(parsed.maintenanceMonthlyMajor));
          if (parsed.maidAvailable) setMaidAvailable(parsed.maidAvailable);
          if (parsed.maidCostMonthlyMajor != null)
            setMaidCostMonthlyMajor(String(parsed.maidCostMonthlyMajor));
          if (parsed.cookAvailable) setCookAvailable(parsed.cookAvailable);
          if (parsed.cookCostMonthlyMajor != null)
            setCookCostMonthlyMajor(String(parsed.cookCostMonthlyMajor));
          if (parsed.otherMonthlyCostsNote) setOtherMonthlyCostsNote(parsed.otherMonthlyCostsNote);
          if (parsed.tenantPreference || parsed.genderPreference)
            setTenantPreference((parsed.tenantPreference ?? parsed.genderPreference) as TenantPreference);
          if (parsed.dietPreference) setDietPreference(parsed.dietPreference);
          if (Array.isArray(parsed.houseRules)) setHouseRules(parsed.houseRules);
          if (Array.isArray(parsed.customAttributes)) setCustomAttributes(parsed.customAttributes);
          if (Array.isArray(parsed.amenities)) setAmenities(parsed.amenities);
        } catch {
          // ignore corrupted session draft
        }
      }
    }
  }, [initial]);

  useEffect(() => {
    if (!initial && !listingId && typeof window !== "undefined") {
      const snapshot = {
        listingType,
        propertyType,
        title,
        description,
        cityName,
        localityName,
        stateName,
        postalCode,
        publicAddress,
        buildingName,
        locationUrl,
        rentMajor,
        depositMajor,
        billingPeriod,
        brokerageType,
        availableFrom,
        furnishing,
        occupancyType,
        bhk,
        setupCostMajor,
        maintenanceMonthlyMajor,
        maidAvailable,
        maidCostMonthlyMajor,
        cookAvailable,
        cookCostMonthlyMajor,
        otherMonthlyCostsNote,
        tenantPreference,
        dietPreference,
        houseRules,
        customAttributes,
        amenities,
      };
      if (title || cityName || rentMajor || description) {
        window.sessionStorage.setItem(DRAFT_STORAGE_KEY, JSON.stringify(snapshot));
      }
    }
  }, [
    initial,
    listingId,
    listingType,
    propertyType,
    title,
    description,
    cityName,
    localityName,
    stateName,
    postalCode,
    publicAddress,
    buildingName,
    locationUrl,
    rentMajor,
    depositMajor,
    billingPeriod,
    brokerageType,
    availableFrom,
    furnishing,
    occupancyType,
    bhk,
    setupCostMajor,
    maintenanceMonthlyMajor,
    maidAvailable,
    maidCostMonthlyMajor,
    cookAvailable,
    cookCostMonthlyMajor,
    otherMonthlyCostsNote,
    tenantPreference,
    dietPreference,
    houseRules,
    customAttributes,
    amenities,
  ]);

  function toggleAmenity(code: string) {
    setAmenities((prev) =>
      prev.includes(code) ? prev.filter((item) => item !== code) : [...prev, code]
    );
  }

  function toggleHouseRule(rule: string) {
    setHouseRules((prev) =>
      prev.includes(rule) ? prev.filter((r) => r !== rule) : [...prev, rule]
    );
  }

  function addCustomAttribute(label = newAttrLabel, value = newAttrValue) {
    const cleanLabel = label.trim();
    const cleanValue = value.trim();
    if (!cleanLabel || !cleanValue) return;
    setCustomAttributes((prev) => {
      const idx = prev.findIndex((a) => a.label.toLowerCase() === cleanLabel.toLowerCase());
      if (idx >= 0) {
        const next = [...prev];
        next[idx] = { label: cleanLabel, value: cleanValue };
        return next;
      }
      return [...prev, { label: cleanLabel, value: cleanValue }];
    });
    if (label === newAttrLabel) {
      setNewAttrLabel("");
      setNewAttrValue("");
    }
  }

  function removeCustomAttribute(idx: number) {
    setCustomAttributes((prev) => prev.filter((_, i) => i !== idx));
  }

  function applyAiSuggestion(draft: ListingDraftSuggestion) {
    setListingType(draft.listingType);
    setPropertyType(draft.propertyType);
    if (draft.title) setTitle(draft.title.slice(0, TITLE_MAX_CHARS));
    if (draft.description) setDescription(draft.description.slice(0, DESCRIPTION_MAX_CHARS));
    if (draft.cityName) setCityName(draft.cityName.slice(0, 120));
    if (draft.localityName) setLocalityName(draft.localityName.slice(0, 160));
    if (draft.stateName) setStateName(draft.stateName.slice(0, 120));
    if (draft.postalCode) setPostalCode(draft.postalCode.slice(0, 20));
    if (draft.publicAddress) setPublicAddress(draft.publicAddress.slice(0, 250));
    if (draft.buildingName) setBuildingName(draft.buildingName.slice(0, 160));
    if (draft.locationUrl) setLocationUrl(draft.locationUrl);
    if (draft.rentMajor != null) setRentMajor(String(draft.rentMajor));
    if (draft.depositMajor != null) setDepositMajor(String(draft.depositMajor));
    setBillingPeriod(draft.billingPeriod);
    setBrokerageType(draft.brokerageType);
    if (draft.availableFrom && draft.availableFrom >= getTodayIsoLocal()) {
      setAvailableFrom(draft.availableFrom);
    }
    setFurnishing(draft.furnishing);
    setOccupancyType(draft.occupancyType);
    if (draft.bhk) setBhk(draft.bhk);
    if (draft.amenities?.length) setAmenities(draft.amenities);
    if (draft.setupCostMajor != null) setSetupCostMajor(String(draft.setupCostMajor));
    if (draft.maintenanceMonthlyMajor != null)
      setMaintenanceMonthlyMajor(String(draft.maintenanceMonthlyMajor));
    if (draft.maidAvailable === true) setMaidAvailable("YES");
    else if (draft.maidAvailable === false) setMaidAvailable("NO");
    if (draft.maidCostMonthlyMajor != null)
      setMaidCostMonthlyMajor(String(draft.maidCostMonthlyMajor));
    if (draft.cookAvailable === true) setCookAvailable("YES");
    else if (draft.cookAvailable === false) setCookAvailable("NO");
    if (draft.cookCostMonthlyMajor != null)
      setCookCostMonthlyMajor(String(draft.cookCostMonthlyMajor));
    if (draft.otherMonthlyCostsNote) setOtherMonthlyCostsNote(draft.otherMonthlyCostsNote);
    if (draft.tenantPreference || draft.genderPreference) {
      setTenantPreference(
        (draft.tenantPreference ??
          (draft.genderPreference === "COED" ? "ANY" : draft.genderPreference)) as TenantPreference
      );
    }
    if (draft.dietPreference) setDietPreference(draft.dietPreference);
    if (draft.houseRules?.length) setHouseRules(draft.houseRules);
    if (draft.customAttributes?.length) setCustomAttributes(draft.customAttributes);
    setAiHighlights(draft.highlights ?? []);
    setAiMissing(draft.missingFields ?? []);
  }

  async function handleAiGenerate(polishOnly = false) {
    const rawPromptText = polishOnly
      ? aiPrompt.trim() ||
        description.trim() ||
        `Polish listing for ${listingType.replace("_", " ")} in ${localityName || ""} ${cityName || ""}, rent ${rentMajor || ""} INR, ${furnishing.replace("_", " ")}, ${amenities.join(", ")}`
      : aiPrompt.trim();

    if (rawPromptText.length < 5) {
      setAiStatus("Enter a short description (at least 5 characters) for AI to extract details.");
      return;
    }

    const wasTruncated = rawPromptText.length > AI_PROMPT_MAX_CHARS;
    const promptText = wasTruncated
      ? rawPromptText.slice(0, AI_PROMPT_MAX_CHARS)
      : rawPromptText;

    setAiGenerating(true);
    setAiStatus(null);
    setError(null);
    try {
      const currentDraft = polishOnly
        ? {
            listingType,
            propertyType,
            title: title || null,
            description: description ? description.slice(0, 4000) : null,
            cityName: cityName || null,
            localityName: localityName || null,
            stateName: stateName || null,
            postalCode: postalCode || null,
            publicAddress: publicAddress || null,
            buildingName: buildingName || null,
            locationUrl: locationUrl || null,
            rentMajor: rentMajor ? Number(rentMajor) : null,
            depositMajor: depositMajor ? Number(depositMajor) : null,
            billingPeriod,
            brokerageType,
            availableFrom: availableFrom || null,
            furnishing,
            occupancyType,
            bhk: bhk || null,
            setupCostMajor: setupCostMajor ? Number(setupCostMajor) : null,
            maintenanceMonthlyMajor: maintenanceMonthlyMajor
              ? Number(maintenanceMonthlyMajor)
              : null,
            maidAvailable:
              maidAvailable === "YES" ? true : maidAvailable === "NO" ? false : null,
            maidCostMonthlyMajor: maidCostMonthlyMajor ? Number(maidCostMonthlyMajor) : null,
            cookAvailable:
              cookAvailable === "YES" ? true : cookAvailable === "NO" ? false : null,
            cookCostMonthlyMajor: cookCostMonthlyMajor ? Number(cookCostMonthlyMajor) : null,
            otherMonthlyCostsNote: otherMonthlyCostsNote || null,
            tenantPreference: tenantPreference || null,
            dietPreference: dietPreference || null,
            houseRules,
            customAttributes,
            amenities,
          }
        : undefined;

      const draft = await aiRequest<ListingDraftSuggestion>("/api/v1/ai/listings/draft-from-text", {
        method: "POST",
        auth: false,
        body: JSON.stringify({ prompt: promptText, currentDraft }),
      });
      applyAiSuggestion(draft);
      const trimNote = wasTruncated
        ? ` (first ${AI_PROMPT_MAX_CHARS.toLocaleString()} characters analyzed)`
        : "";
      setAiStatus(
        polishOnly
          ? `Polished title and description with AI${trimNote}.`
          : `Auto-filled your listing draft (${draft.fallbackUsed ? "smart parser" : draft.modelUsed})${trimNote}. Review or publish right away!`
      );
    } catch (err) {
      setAiStatus(
        err instanceof Error
          ? `AI assistant unavailable (${err.message}). You can fill fields below manually.`
          : "AI assistant unavailable right now."
      );
    } finally {
      setAiGenerating(false);
    }
  }

  function buildPayload() {
    const rentNum = Number(rentMajor || 0);
    const depositNum = depositMajor ? Number(depositMajor) : null;
    const regionalAttributes: Record<string, unknown> = {};
    if (bhk) regionalAttributes.bhk = bhk;
    if (setupCostMajor !== "") regionalAttributes.setupCostMajor = Number(setupCostMajor);
    if (maintenanceMonthlyMajor !== "")
      regionalAttributes.maintenanceMonthlyMajor = Number(maintenanceMonthlyMajor);
    if (maidAvailable) regionalAttributes.maidAvailable = maidAvailable === "YES";
    if (maidAvailable === "YES" && maidCostMonthlyMajor !== "")
      regionalAttributes.maidCostMonthlyMajor = Number(maidCostMonthlyMajor);
    if (cookAvailable) regionalAttributes.cookAvailable = cookAvailable === "YES";
    if (cookAvailable === "YES" && cookCostMonthlyMajor !== "")
      regionalAttributes.cookCostMonthlyMajor = Number(cookCostMonthlyMajor);
    if (otherMonthlyCostsNote.trim())
      regionalAttributes.otherMonthlyCostsNote = otherMonthlyCostsNote.trim();
    if (tenantPreference) regionalAttributes.tenantPreference = tenantPreference;
    if (dietPreference) regionalAttributes.dietPreference = dietPreference;
    if (locationUrl.trim()) regionalAttributes.locationUrl = locationUrl.trim();
    if (customAttributes.length > 0) regionalAttributes.customAttributes = customAttributes;

    let parsedLat: number | null = null;
    let parsedLng: number | null = null;
    if (locationUrl.trim()) {
      const coordMatch = /@(-?\d+\.\d+),(-?\d+\.\d+)|[?&](?:q|query)=(-?\d+\.\d+),(-?\d+\.\d+)/.exec(
        locationUrl.trim()
      );
      if (coordMatch) {
        parsedLat = Number(coordMatch[1] ?? coordMatch[3]);
        parsedLng = Number(coordMatch[2] ?? coordMatch[4]);
      }
    }

    return {
      listingType,
      propertyType,
      title: title.trim().slice(0, TITLE_MAX_CHARS),
      description: description.trim().slice(0, DESCRIPTION_MAX_CHARS),
      countryCode: "IN",
      stateName: stateName ? stateName.trim().slice(0, 120) : null,
      cityName: cityName.trim().slice(0, 120),
      localityName: localityName ? localityName.trim().slice(0, 160) : null,
      postalCode: postalCode ? postalCode.trim().slice(0, 20) : null,
      publicAddress: publicAddress ? publicAddress.trim().slice(0, 250) : null,
      privateAddress: privateAddress ? privateAddress.trim().slice(0, 400) : null,
      buildingName: buildingName ? buildingName.trim().slice(0, 160) : null,
      latitude: parsedLat,
      longitude: parsedLng,
      rentMinor: Math.max(0, Math.round(rentNum * 100)),
      currency: "INR",
      billingPeriod,
      depositMinor: depositNum !== null ? Math.max(0, Math.round(depositNum * 100)) : null,
      depositCurrency: "INR",
      brokerageType,
      availableFrom: availableFrom || null,
      furnishing,
      occupancyType,
      houseRules,
      amenities,
      regionalAttributes,
      contactVisibility,
    };
  }

  async function saveDraftAndGo(nextStep: number) {
    setError(null);
    if (availableFrom && availableFrom < getTodayIsoLocal()) {
      setError("Available from date cannot be in the past.");
      return;
    }
    setSaving(true);
    try {
      const payload = buildPayload();
      let saved: ListingDetail;
      if (listingId) {
        saved = await apiRequest<ListingDetail>(`/api/v1/listings/${listingId}`, {
          method: "PATCH",
          body: JSON.stringify(payload),
        });
      } else {
        saved = await apiRequest<ListingDetail>("/api/v1/listings", {
          method: "POST",
          body: JSON.stringify(payload),
        });
        setListingId(saved.id);
      }
      if (typeof window !== "undefined") {
        window.sessionStorage.removeItem(DRAFT_STORAGE_KEY);
      }
      setImages(saved.images);
      setStep(nextStep);
    } catch (err) {
      setError(
        err instanceof ApiClientError ? err.message : "Could not save draft. Please sign in first."
      );
    } finally {
      setSaving(false);
    }
  }

  async function uploadFiles(files: FileList | File[]) {
    if (!files || files.length === 0 || !listingId) return;
    setError(null);
    setUploading(true);
    try {
      for (const file of Array.from(files)) {
        try {
          const presign = await apiRequest<PresignImageResponse>(
            `/api/v1/listings/${listingId}/images/presign`,
            {
              method: "POST",
              body: JSON.stringify({
                contentType: file.type,
                fileSizeBytes: file.size,
              }),
            }
          );

          if (!presign.uploadUrl || !presign.uploadUrl.startsWith("http")) {
            throw new Error("DIRECT_UPLOAD_REQUIRED");
          }

          const putRes = await fetch(presign.uploadUrl, {
            method: "PUT",
            headers: { "Content-Type": file.type },
            body: file,
          });
          if (!putRes.ok) {
            throw new Error("Direct object storage PUT failed.");
          }

          const updated = await apiRequest<ListingDetail>(
            `/api/v1/listings/${listingId}/images/complete`,
            {
              method: "POST",
              body: JSON.stringify({
                imageId: presign.imageId,
                objectKey: presign.objectKey,
                contentType: file.type,
              }),
            }
          );
          setImages(updated.images);
        } catch (directErr) {
          if (
            directErr instanceof ApiClientError &&
            (directErr.status === 401 ||
              directErr.code === "UNSUPPORTED_MEDIA_TYPE" ||
              directErr.code === "INVALID_FILE_SIZE" ||
              directErr.code === "IMAGE_LIMIT_REACHED")
          ) {
            throw directErr;
          }
          // Fallback: upload via backend API when browser cannot reach MinIO presign host directly
          const form = new FormData();
          form.append("file", file);
          const updated = await apiRequest<ListingDetail>(
            `/api/v1/listings/${listingId}/images/upload`,
            {
              method: "POST",
              body: form,
            }
          );
          setImages(updated.images);
        }
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Image upload failed.");
    } finally {
      setUploading(false);
    }
  }

  async function handleImageUpload(e: ChangeEvent<HTMLInputElement>) {
    if (e.target.files) {
      await uploadFiles(e.target.files);
    }
  }

  async function handleDrop(e: DragEvent<HTMLDivElement>) {
    e.preventDefault();
    setDragActive(false);
    if (e.dataTransfer.files?.length) {
      await uploadFiles(e.dataTransfer.files);
    }
  }

  async function handleDeleteImage(imageId: string) {
    if (!listingId) return;
    try {
      const updated = await apiRequest<ListingDetail>(
        `/api/v1/listings/${listingId}/images/${imageId}`,
        { method: "DELETE" }
      );
      setImages(updated.images);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Failed to remove image.");
    }
  }

  async function handlePublish(e: FormEvent) {
    e.preventDefault();
    if (!listingId) return;
    setError(null);
    if (availableFrom && availableFrom < getTodayIsoLocal()) {
      setError("Available from date cannot be in the past.");
      return;
    }
    setSaving(true);
    try {
      await apiRequest(`/api/v1/listings/${listingId}`, {
        method: "PATCH",
        body: JSON.stringify(buildPayload()),
      });
      await apiRequest(`/api/v1/listings/${listingId}/publish`, { method: "POST" });
      if (typeof window !== "undefined") {
        window.sessionStorage.removeItem(DRAFT_STORAGE_KEY);
      }
      router.push(`/listings/${listingId}`);
    } catch (err) {
      setError(err instanceof ApiClientError ? err.message : "Publish failed.");
    } finally {
      setSaving(false);
    }
  }

  const readyForExpress = title.trim().length >= 5 && cityName.trim().length > 0 && Number(rentMajor) > 0;
  const previewLocation = [localityName, cityName, stateName].filter(Boolean).join(", ");

  return (
    <div className="grid gap-6 lg:grid-cols-12">
      <div className="space-y-6 lg:col-span-8">
        <ClientOnly>
          {!signedIn && (
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-900">
              <span>
                Try <strong>AI Auto-Fill</strong> below right away — sign in when you are ready to save or publish (your draft stays saved!).
              </span>
              <Link
                href="/auth/login"
                className="rounded-lg bg-amber-900 px-3 py-1.5 text-xs font-semibold text-white hover:bg-amber-800"
              >
                Sign In
              </Link>
            </div>
          )}

          {!initial && (
            <section className="rounded-2xl border border-indigo-200 bg-gradient-to-br from-indigo-50/90 via-white to-violet-50/80 p-5 shadow-sm">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <span className="inline-flex items-center gap-1 rounded-full bg-indigo-600 px-2.5 py-0.5 text-[11px] font-bold text-white">
                    ✨ AI Quick-Post
                  </span>
                  <h2 className="mt-1.5 text-base font-bold text-slate-900">
                    Describe your place in 1–2 lines — AI fills the whole form
                  </h2>
                </div>
                {readyForExpress && (
                  <button
                    type="button"
                    disabled={saving}
                    onClick={() => saveDraftAndGo(3)}
                    className="rounded-xl bg-emerald-600 px-3.5 py-2 text-xs font-semibold text-white shadow-xs transition hover:bg-emerald-700 disabled:opacity-50"
                  >
                    ⚡ Save &amp; Add Photos →
                  </button>
                )}
              </div>

              <textarea
                rows={3}
                aria-label="Describe your listing for AI"
                placeholder="e.g. Leaving my furnished 2BHK private room in Koramangala Bengaluru near Sony Signal, rent 16k, 2 months deposit, no brokerage, wifi ac washing machine..."
                value={aiPrompt}
                onChange={(e) => setAiPrompt(e.target.value)}
                className="mt-3 w-full rounded-xl border border-indigo-200 bg-white px-3.5 py-2.5 text-sm text-slate-800 outline-none focus:border-indigo-500 focus:ring-2 focus:ring-indigo-200"
              />
              <div className="mt-1 flex items-center justify-between text-[11px] text-slate-500">
                <span>Paste long WhatsApp or Facebook posts — up to {AI_PROMPT_MAX_CHARS.toLocaleString()} chars supported.</span>
                <span className={aiPrompt.length > AI_PROMPT_MAX_CHARS ? "font-semibold text-amber-700" : ""}>
                  {aiPrompt.length.toLocaleString()} / {AI_PROMPT_MAX_CHARS.toLocaleString()}
                </span>
              </div>

              <div className="mt-3 flex flex-wrap items-center justify-between gap-2">
                <div className="flex flex-wrap gap-1.5">
                  {AI_POST_EXAMPLES.map((ex) => (
                    <button
                      key={ex.label}
                      type="button"
                      onClick={() => setAiPrompt(ex.prompt)}
                      className="rounded-full border border-indigo-200 bg-white px-2.5 py-1 text-[11px] font-medium text-indigo-700 transition hover:bg-indigo-50"
                    >
                      Try: {ex.label}
                    </button>
                  ))}
                </div>
                <button
                  type="button"
                  disabled={aiGenerating || aiPrompt.trim().length < 5}
                  onClick={() => handleAiGenerate(false)}
                  className="rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white shadow-xs transition hover:bg-indigo-700 disabled:opacity-50"
                >
                  {aiGenerating ? "Extracting details..." : "✨ Auto-Fill with AI"}
                </button>
              </div>

              {aiStatus && (
                <p className="mt-3 text-xs font-medium text-indigo-800">{aiStatus}</p>
              )}

              {(aiHighlights.length > 0 || aiMissing.length > 0) && (
                <div className="mt-2.5 flex flex-wrap gap-1.5">
                  {aiHighlights.map((h) => (
                    <span
                      key={h}
                      className="rounded-full bg-emerald-50 px-2.5 py-0.5 text-[11px] font-semibold text-emerald-700 ring-1 ring-emerald-200"
                    >
                      ✓ {h}
                    </span>
                  ))}
                  {aiMissing.map((m) => (
                    <span
                      key={m}
                      className="rounded-full bg-amber-50 px-2.5 py-0.5 text-[11px] font-semibold text-amber-800 ring-1 ring-amber-200"
                    >
                      Still needed: {m === "cityName" ? "City" : m === "rentMajor" ? "Monthly Rent" : "Locality"}
                    </span>
                  ))}
                </div>
              )}
            </section>
          )}
        </ClientOnly>

        <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm sm:p-6">
          <div className="mb-6 border-b border-slate-100 pb-4">
            <div className="mb-4 grid grid-cols-2 gap-2 sm:grid-cols-4">
              {STEP_LABELS.map((item) => {
                const isCurrent = step === item.id;
                const isComplete = step > item.id || (item.id <= 2 && readyForExpress);
                const clickable = item.id <= 2 || item.id <= step || Boolean(listingId);
                return (
                  <button
                    key={item.id}
                    type="button"
                    disabled={!clickable}
                    onClick={() => clickable && setStep(item.id)}
                    className={`rounded-xl px-2.5 py-2 text-left transition ${
                      isCurrent
                        ? "bg-indigo-50 ring-1 ring-indigo-300"
                        : clickable
                          ? "hover:bg-slate-50"
                          : "opacity-60"
                    }`}
                  >
                    <div className="flex items-center gap-1.5">
                      <span
                        className={`inline-flex h-5 w-5 items-center justify-center rounded-full text-[11px] font-bold ${
                          isCurrent
                            ? "bg-indigo-600 text-white"
                            : isComplete
                              ? "bg-emerald-600 text-white"
                              : "bg-slate-200 text-slate-600"
                        }`}
                      >
                        {isComplete && !isCurrent ? "✓" : item.id}
                      </span>
                      <span className="hidden text-xs font-semibold text-slate-800 sm:inline">
                        {item.title}
                      </span>
                    </div>
                  </button>
                );
              })}
            </div>

            <div className="flex items-center justify-between">
              <div>
                <span className="text-xs font-semibold uppercase tracking-wide text-indigo-600">
                  Step {step} of 4
                </span>
                <h2 className="text-xl font-bold text-slate-900">
                  {step === 1 && "Category, Property & Location"}
                  {step === 2 && "Rent, Deposit & Details"}
                  {step === 3 && "Photos & Contact Visibility"}
                  {step === 4 && "Preview & Publish"}
                </h2>
              </div>
              {listingId && (
                <span className="rounded-full bg-emerald-50 px-3 py-1 text-xs font-semibold text-emerald-700">
                  ✓ Draft saved
                </span>
              )}
            </div>
          </div>

          {error && (
            <div className="mb-4 rounded-xl bg-red-50 px-4 py-3 text-sm text-red-700">
              {error}
              {(!signedIn || /sign in|authentication/i.test(error)) && (
                <>
                  {" "}
                  <Link href="/auth/login" className="font-semibold underline">
                    Sign in
                  </Link>
                </>
              )}
            </div>
          )}

          <ClientOnly>
            {step === 1 && (
              <div className="space-y-5">
                <div>
                  <label className="block text-sm font-medium text-slate-700">Listing Category</label>
                  <div className="mt-2 grid gap-2 sm:grid-cols-3">
                    {LISTING_TYPE_OPTIONS.map((opt) => (
                      <button
                        key={opt.value}
                        type="button"
                        onClick={() => setListingType(opt.value)}
                        className={`rounded-xl border p-2.5 text-left transition ${
                          listingType === opt.value
                            ? "border-indigo-500 bg-indigo-50/80 ring-1 ring-indigo-500"
                            : "border-slate-200 hover:border-slate-300 hover:bg-slate-50"
                        }`}
                      >
                        <div className="text-xs font-bold text-slate-900">{opt.label}</div>
                        <div className="text-[11px] text-slate-500">{opt.hint}</div>
                      </button>
                    ))}
                  </div>
                </div>

                <div className="grid gap-4 sm:grid-cols-3">
                  <div className="sm:col-span-2">
                    <label className="block text-sm font-medium text-slate-700">Listing Title *</label>
                    <input
                      type="text"
                      required
                      minLength={5}
                      maxLength={TITLE_MAX_CHARS}
                      placeholder="e.g. Furnished single room in Koramangala 4th Block"
                      value={title}
                      onChange={(e) => setTitle(e.target.value)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm outline-none focus:border-indigo-500"
                    />
                  </div>
                  <div>
                    <label className="block text-sm font-medium text-slate-700">Property Type</label>
                    <select
                      value={propertyType}
                      onChange={(e) => setPropertyType(e.target.value as PropertyType)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    >
                      <option value="APARTMENT">Apartment / Flat</option>
                      <option value="HOUSE">Independent House / Villa</option>
                      <option value="STUDIO">Studio / 1RK</option>
                      <option value="OTHER">Other</option>
                    </select>
                  </div>
                </div>

                <div>
                  <div className="grid gap-4 sm:grid-cols-2">
                    <div>
                      <label className="block text-sm font-medium text-slate-700">City (India) *</label>
                      <input
                        type="text"
                        required
                        placeholder="e.g. Bengaluru, Hyderabad, Pune"
                        value={cityName}
                        onChange={(e) => setCityName(e.target.value)}
                        className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm outline-none focus:border-indigo-500"
                      />
                    </div>
                    <div>
                      <label className="block text-sm font-medium text-slate-700">Locality / Area</label>
                      <input
                        type="text"
                        placeholder="e.g. Gachibowli, Indiranagar, Bandra West"
                        value={localityName}
                        onChange={(e) => setLocalityName(e.target.value)}
                        className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm outline-none focus:border-indigo-500"
                      />
                    </div>
                  </div>
                  <div className="mt-2 flex flex-wrap gap-1.5">
                    {QUICK_CITIES.map((c) => (
                      <button
                        key={c.city}
                        type="button"
                        onClick={() => {
                          setCityName(c.city);
                          setStateName(c.state);
                        }}
                        className={`rounded-full px-2.5 py-0.5 text-[11px] font-medium transition ${
                          cityName === c.city
                            ? "bg-indigo-600 text-white"
                            : "bg-slate-100 text-slate-600 hover:bg-slate-200"
                        }`}
                      >
                        {c.city}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="grid gap-4 sm:grid-cols-2">
                  <div>
                    <label className="block text-sm font-medium text-slate-700">State</label>
                    <input
                      type="text"
                      placeholder="e.g. Karnataka, Telangana, Maharashtra"
                      value={stateName}
                      onChange={(e) => setStateName(e.target.value)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                  <div>
                    <label className="block text-sm font-medium text-slate-700">PIN Code</label>
                    <input
                      type="text"
                      placeholder="e.g. 560034"
                      value={postalCode}
                      onChange={(e) => setPostalCode(e.target.value)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                </div>

                <div className="grid gap-4 sm:grid-cols-2">
                  <div>
                    <label className="block text-sm font-medium text-slate-700">
                      Society / Apartment / Building Name
                    </label>
                    <input
                      type="text"
                      placeholder="e.g. Prestige High Fields, Golf Edge"
                      value={buildingName}
                      onChange={(e) => setBuildingName(e.target.value)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                  <div>
                    <label className="block text-sm font-medium text-slate-700">
                      Location Link (Google Maps URL)
                    </label>
                    <input
                      type="url"
                      placeholder="https://maps.google.com/... or Google Maps share link"
                      value={locationUrl}
                      onChange={(e) => setLocationUrl(e.target.value)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                </div>

                <div className="grid gap-4 sm:grid-cols-2">
                  <div>
                    <label className="block text-sm font-medium text-slate-700">
                      Public Landmark (shown to seekers)
                    </label>
                    <input
                      type="text"
                      placeholder="e.g. Near Cyber Towers, HITEC City"
                      value={publicAddress}
                      onChange={(e) => setPublicAddress(e.target.value)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                  <div>
                    <label className="block text-sm font-medium text-slate-700">
                      Private Address (encrypted; hidden)
                    </label>
                    <input
                      type="text"
                      placeholder="Flat / House number, street"
                      value={privateAddress}
                      onChange={(e) => setPrivateAddress(e.target.value)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                </div>

                <div className="flex flex-wrap items-center justify-between gap-3 pt-2">
                  {readyForExpress ? (
                    <button
                      type="button"
                      disabled={saving}
                      onClick={() => saveDraftAndGo(4)}
                      className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-2.5 text-sm font-semibold text-emerald-700 hover:bg-emerald-100 disabled:opacity-50"
                    >
                      ⚡ Express Preview &amp; Publish
                    </button>
                  ) : (
                    <span className="text-xs text-slate-400">
                      Fill title &amp; city to continue
                    </span>
                  )}
                  <button
                    type="button"
                    disabled={saving || title.length < 5 || !cityName}
                    onClick={() => saveDraftAndGo(2)}
                    className="rounded-xl bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
                  >
                    {saving ? "Saving..." : "Save Draft & Continue →"}
                  </button>
                </div>
              </div>
            )}

            {step === 2 && (
              <div className="space-y-5">
                <div className="grid gap-4 sm:grid-cols-3">
                  <div>
                    <label className="block text-sm font-medium text-slate-700">Rent (INR) *</label>
                    <input
                      type="number"
                      min={0}
                      required
                      value={rentMajor}
                      onChange={(e) => setRentMajor(e.target.value)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                  <div>
                    <label className="block text-sm font-medium text-slate-700">Deposit (INR)</label>
                    <input
                      type="number"
                      min={0}
                      value={depositMajor}
                      onChange={(e) => setDepositMajor(e.target.value)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                  <div>
                    <label className="block text-sm font-medium text-slate-700">Billing Period</label>
                    <select
                      value={billingPeriod}
                      onChange={(e) => setBillingPeriod(e.target.value as BillingPeriod)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    >
                      <option value="MONTHLY">Monthly</option>
                      <option value="WEEKLY">Weekly</option>
                      <option value="NIGHTLY">Nightly</option>
                    </select>
                  </div>
                </div>

                <div className="grid gap-4 sm:grid-cols-3">
                  <div>
                    <label className="block text-sm font-medium text-slate-700">Furnishing</label>
                    <select
                      value={furnishing}
                      onChange={(e) => setFurnishing(e.target.value as FurnishingStatus)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    >
                      <option value="FURNISHED">Furnished</option>
                      <option value="SEMI_FURNISHED">Semi-Furnished</option>
                      <option value="UNFURNISHED">Unfurnished</option>
                    </select>
                  </div>
                  <div>
                    <label className="block text-sm font-medium text-slate-700">Occupancy</label>
                    <select
                      value={occupancyType}
                      onChange={(e) => setOccupancyType(e.target.value as OccupancyType)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    >
                      <option value="SINGLE">Single</option>
                      <option value="DOUBLE">Double</option>
                      <option value="TRIPLE">Triple</option>
                      <option value="ANY">Any</option>
                    </select>
                  </div>
                  <div>
                    <label className="block text-sm font-medium text-slate-700">Brokerage</label>
                    <select
                      value={brokerageType}
                      onChange={(e) => setBrokerageType(e.target.value as BrokerageType)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    >
                      <option value="NO_BROKERAGE">No Brokerage</option>
                      <option value="FIXED">Fixed Fee</option>
                      <option value="DAYS_OF_RENT">Days of Rent</option>
                      <option value="PERCENTAGE">Percentage</option>
                    </select>
                  </div>
                </div>

                <div className="grid gap-4 sm:grid-cols-2">
                  <div>
                    <div className="flex items-center justify-between">
                      <label className="block text-sm font-medium text-slate-700">
                        Available From (today or future)
                      </label>
                      <div className="flex gap-2 text-[11px]">
                        <button
                          type="button"
                          onClick={() => setAvailableFrom(todayIso)}
                          className="font-semibold text-indigo-600 hover:underline"
                        >
                          Today
                        </button>
                        {availableFrom && (
                          <button
                            type="button"
                            onClick={() => setAvailableFrom("")}
                            className="font-medium text-slate-500 hover:underline"
                          >
                            Clear
                          </button>
                        )}
                      </div>
                    </div>
                    <input
                      type="date"
                      min={todayIso}
                      value={availableFrom}
                      onChange={(e) => setAvailableFrom(e.target.value)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    />
                    {availableFrom && availableFrom < todayIso && (
                      <p className="mt-1 text-xs font-medium text-red-600">
                        Past dates are not allowed. Choose today or a future date.
                      </p>
                    )}
                  </div>
                  <div>
                    <label className="block text-sm font-medium text-slate-700">BHK (optional)</label>
                    <input
                      type="text"
                      placeholder="e.g. 2BHK, 3BHK"
                      value={bhk}
                      onChange={(e) => setBhk(e.target.value)}
                      className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                    />
                  </div>
                </div>

                <div>
                  <div className="flex items-center justify-between">
                    <label className="block text-sm font-medium text-slate-700">Description</label>
                    <button
                      type="button"
                      disabled={aiGenerating}
                      onClick={() => handleAiGenerate(true)}
                      className="text-xs font-semibold text-indigo-600 hover:text-indigo-700 disabled:opacity-50"
                    >
                      {aiGenerating ? "Polishing..." : "✨ Polish Title & Description with AI"}
                    </button>
                  </div>
                  <textarea
                    rows={4}
                    maxLength={DESCRIPTION_MAX_CHARS}
                    placeholder="Describe the room, flatmates, nearby transit, and house rules..."
                    value={description}
                    onChange={(e) => setDescription(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                  />
                  <div className="mt-1 text-right text-[11px] text-slate-400">
                    {description.length.toLocaleString()} / {DESCRIPTION_MAX_CHARS.toLocaleString()}
                  </div>
                </div>

                <div>
                  <span className="block text-sm font-medium text-slate-700">Amenities</span>
                  <div className="mt-2 flex flex-wrap gap-2">
                    {AMENITY_OPTIONS.map((item) => {
                      const active = amenities.includes(item.code);
                      return (
                        <button
                          key={item.code}
                          type="button"
                          onClick={() => toggleAmenity(item.code)}
                          className={`rounded-full px-3 py-1.5 text-xs font-medium transition ${
                            active
                              ? "bg-indigo-600 text-white shadow-xs"
                              : "border border-slate-300 bg-white text-slate-700 hover:bg-slate-50"
                          }`}
                        >
                          {active ? "✓ " : "+ "}
                          {item.label}
                        </button>
                      );
                    })}
                  </div>
                </div>

                <div className="space-y-4 rounded-2xl border border-slate-200 bg-slate-50/70 p-4">
                  <div>
                    <h3 className="text-sm font-semibold text-slate-900">
                      Setup Cost, House Help &amp; Extra Monthly Costs
                    </h3>
                    <p className="text-xs text-slate-500">
                      Optional — auto-detected by AI Quick-Post or customize below.
                    </p>
                  </div>

                  <div className="grid gap-3 sm:grid-cols-2">
                    <div>
                      <label className="block text-xs font-medium text-slate-700">
                        One-Time Setup Cost (INR)
                      </label>
                      <input
                        type="number"
                        min={0}
                        placeholder="e.g. 8000"
                        value={setupCostMajor}
                        onChange={(e) => setSetupCostMajor(e.target.value)}
                        className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm"
                      />
                    </div>
                    <div>
                      <label className="block text-xs font-medium text-slate-700">
                        Monthly Maintenance (INR)
                      </label>
                      <input
                        type="number"
                        min={0}
                        placeholder="0 if included"
                        value={maintenanceMonthlyMajor}
                        onChange={(e) => setMaintenanceMonthlyMajor(e.target.value)}
                        className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm"
                      />
                    </div>
                  </div>

                  <div className="grid gap-3 sm:grid-cols-2">
                    <div className="grid grid-cols-2 gap-2">
                      <div>
                        <label className="block text-xs font-medium text-slate-700">
                          Maid Available?
                        </label>
                        <select
                          aria-label="Maid available"
                          value={maidAvailable}
                          onChange={(e) => setMaidAvailable(e.target.value as "" | "YES" | "NO")}
                          className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-2.5 py-2 text-xs"
                        >
                          <option value="">Not specified</option>
                          <option value="YES">Yes, maid is there</option>
                          <option value="NO">No maid</option>
                        </select>
                      </div>
                      <div>
                        <label className="block text-xs font-medium text-slate-700">
                          Maid Cost / mo
                        </label>
                        <input
                          type="number"
                          min={0}
                          placeholder="e.g. 1500"
                          disabled={maidAvailable === "NO"}
                          value={maidCostMonthlyMajor}
                          onChange={(e) => {
                            setMaidCostMonthlyMajor(e.target.value);
                            if (e.target.value && !maidAvailable) setMaidAvailable("YES");
                          }}
                          className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-2.5 py-2 text-xs disabled:opacity-50"
                        />
                      </div>
                    </div>

                    <div className="grid grid-cols-2 gap-2">
                      <div>
                        <label className="block text-xs font-medium text-slate-700">
                          Cook Available?
                        </label>
                        <select
                          aria-label="Cook available"
                          value={cookAvailable}
                          onChange={(e) => setCookAvailable(e.target.value as "" | "YES" | "NO")}
                          className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-2.5 py-2 text-xs"
                        >
                          <option value="">Not specified</option>
                          <option value="YES">Yes, cook available</option>
                          <option value="NO">No cook</option>
                        </select>
                      </div>
                      <div>
                        <label className="block text-xs font-medium text-slate-700">
                          Cook Cost / mo
                        </label>
                        <input
                          type="number"
                          min={0}
                          placeholder="e.g. 2000"
                          disabled={cookAvailable === "NO"}
                          value={cookCostMonthlyMajor}
                          onChange={(e) => {
                            setCookCostMonthlyMajor(e.target.value);
                            if (e.target.value && !cookAvailable) setCookAvailable("YES");
                          }}
                          className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-2.5 py-2 text-xs disabled:opacity-50"
                        />
                      </div>
                    </div>
                  </div>

                  <div className="grid gap-3 sm:grid-cols-3">
                    <div>
                      <label className="block text-xs font-medium text-slate-700">
                        Flatmate / Tenant Type
                      </label>
                      <select
                        aria-label="Flatmate or tenant type"
                        value={tenantPreference}
                        onChange={(e) => setTenantPreference(e.target.value as TenantPreference | "")}
                        className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-2.5 py-2 text-xs"
                      >
                        <option value="">Any / Not specified</option>
                        <option value="ANY">Any</option>
                        <option value="MALE">Male</option>
                        <option value="FEMALE">Female</option>
                        <option value="BACHELORS">Bachelors</option>
                        <option value="FAMILY">Family</option>
                      </select>
                    </div>
                    <div>
                      <label className="block text-xs font-medium text-slate-700">
                        Food Preference
                      </label>
                      <select
                        value={dietPreference}
                        onChange={(e) => setDietPreference(e.target.value as DietPreference | "")}
                        className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-2.5 py-2 text-xs"
                      >
                        <option value="">Any / Not specified</option>
                        <option value="ANY">Any Diet</option>
                        <option value="VEG_ONLY">Veg Only</option>
                        <option value="EGGETARIAN">Eggetarian</option>
                        <option value="NON_VEG_OK">Non-Veg Allowed</option>
                      </select>
                    </div>
                    <div>
                      <label className="block text-xs font-medium text-slate-700">
                        Other Shared Costs
                      </label>
                      <input
                        type="text"
                        placeholder="e.g. Electricity & Wi-Fi split"
                        value={otherMonthlyCostsNote}
                        onChange={(e) => setOtherMonthlyCostsNote(e.target.value)}
                        className="mt-1 w-full rounded-xl border border-slate-300 bg-white px-2.5 py-2 text-xs"
                      />
                    </div>
                  </div>

                  <div>
                    <span className="block text-xs font-medium text-slate-700">House Rules</span>
                    <div className="mt-1.5 flex flex-wrap gap-1.5">
                      {HOUSE_RULE_PRESETS.map((rule) => {
                        const active = houseRules.includes(rule);
                        return (
                          <button
                            key={rule}
                            type="button"
                            onClick={() => toggleHouseRule(rule)}
                            className={`rounded-full px-2.5 py-1 text-[11px] font-medium transition ${
                              active
                                ? "bg-amber-600 text-white"
                                : "border border-slate-300 bg-white text-slate-600 hover:bg-slate-50"
                            }`}
                          >
                            {active ? "✓ " : "+ "}
                            {rule}
                          </button>
                        );
                      })}
                    </div>
                    <div className="mt-2 flex gap-2">
                      <input
                        type="text"
                        placeholder="Add custom rule (e.g. Working professionals preferred)"
                        value={newRuleInput}
                        onChange={(e) => setNewRuleInput(e.target.value)}
                        className="flex-1 rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-xs"
                      />
                      <button
                        type="button"
                        onClick={() => {
                          if (!newRuleInput.trim()) return;
                          toggleHouseRule(newRuleInput.trim());
                          setNewRuleInput("");
                        }}
                        className="rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-xs font-semibold text-slate-700 hover:bg-slate-100"
                      >
                        Add Rule
                      </button>
                    </div>
                  </div>

                  <div className="border-t border-slate-200 pt-3">
                    <span className="block text-xs font-medium text-slate-700">
                      Custom Attributes &amp; Other Costs
                    </span>
                    <div className="mt-1.5 flex flex-wrap gap-1.5">
                      {CUSTOM_ATTRIBUTE_PRESETS.map((preset) => (
                        <button
                          key={preset.label}
                          type="button"
                          onClick={() => addCustomAttribute(preset.label, preset.value)}
                          className="rounded-full border border-indigo-200 bg-white px-2.5 py-0.5 text-[11px] font-medium text-indigo-700 hover:bg-indigo-50"
                        >
                          + {preset.label}
                        </button>
                      ))}
                    </div>

                    {customAttributes.length > 0 && (
                      <div className="mt-2.5 space-y-1.5">
                        {customAttributes.map((attr, idx) => (
                          <div
                            key={`${attr.label}-${idx}`}
                            className="flex items-center justify-between gap-2 rounded-xl border border-slate-200 bg-white px-3 py-1.5 text-xs"
                          >
                            <div>
                              <span className="font-semibold text-slate-800">{attr.label}:</span>{" "}
                              <span className="text-slate-600">{attr.value}</span>
                            </div>
                            <button
                              type="button"
                              onClick={() => removeCustomAttribute(idx)}
                              className="text-slate-400 hover:text-red-600"
                            >
                              Remove
                            </button>
                          </div>
                        ))}
                      </div>
                    )}

                    <div className="mt-2.5 grid gap-2 sm:grid-cols-5">
                      <input
                        type="text"
                        placeholder="Label (e.g. Wi-Fi Split)"
                        aria-label="Custom attribute label"
                        value={newAttrLabel}
                        onChange={(e) => setNewAttrLabel(e.target.value)}
                        className="rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-xs sm:col-span-2"
                      />
                      <input
                        type="text"
                        placeholder="Value (e.g. ₹400/month)"
                        aria-label="Custom attribute value"
                        value={newAttrValue}
                        onChange={(e) => setNewAttrValue(e.target.value)}
                        className="rounded-xl border border-slate-300 bg-white px-3 py-1.5 text-xs sm:col-span-2"
                      />
                      <button
                        type="button"
                        onClick={() => addCustomAttribute()}
                        className="rounded-xl bg-slate-900 px-3 py-1.5 text-xs font-semibold text-white hover:bg-slate-800"
                      >
                        + Add
                      </button>
                    </div>
                  </div>
                </div>

                <div className="flex justify-between pt-2">
                  <button
                    type="button"
                    onClick={() => setStep(1)}
                    className="rounded-xl border border-slate-300 px-4 py-2 text-sm hover:bg-slate-50"
                  >
                    ← Back
                  </button>
                  <button
                    type="button"
                    disabled={saving || !rentMajor}
                    onClick={() => saveDraftAndGo(3)}
                    className="rounded-xl bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
                  >
                    {saving ? "Saving..." : "Save & Continue →"}
                  </button>
                </div>
              </div>
            )}

            {step === 3 && (
              <div className="space-y-5">
                <div
                  onDragOver={(e) => {
                    e.preventDefault();
                    setDragActive(true);
                  }}
                  onDragLeave={() => setDragActive(false)}
                  onDrop={handleDrop}
                  className={`rounded-2xl border-2 border-dashed p-6 text-center transition ${
                    dragActive
                      ? "border-indigo-500 bg-indigo-50"
                      : "border-slate-300 bg-slate-50/60"
                  }`}
                >
                  <p className="text-sm font-semibold text-slate-800">
                    Drag &amp; drop property photos here, or select files
                  </p>
                  <p className="mt-1 text-xs text-slate-500">
                    JPEG, PNG, or WebP up to 10 MB per image
                  </p>
                  <input
                    type="file"
                    accept="image/jpeg,image/png,image/webp"
                    multiple
                    disabled={uploading}
                    onChange={handleImageUpload}
                    className="mx-auto mt-4 block text-sm text-slate-600 file:mr-3 file:rounded-lg file:border-0 file:bg-indigo-600 file:px-3 file:py-1.5 file:text-xs file:font-semibold file:text-white hover:file:bg-indigo-700"
                  />
                  {uploading && <p className="mt-2 text-xs font-semibold text-indigo-600">Uploading images...</p>}
                </div>

                {images.length > 0 && (
                  <div className="grid grid-cols-2 gap-3 sm:grid-cols-3">
                    {images.map((img, idx) => (
                      <div key={img.id} className="relative overflow-hidden rounded-xl border border-slate-200">
                        <img src={img.url} alt="Listing" className="h-32 w-full object-cover" />
                        {idx === 0 && (
                          <span className="absolute left-2 top-2 rounded bg-indigo-600 px-2 py-0.5 text-[10px] font-bold text-white">
                            Cover
                          </span>
                        )}
                        <button
                          type="button"
                          onClick={() => handleDeleteImage(img.id)}
                          className="absolute right-2 top-2 rounded bg-black/70 px-2 py-0.5 text-xs text-white hover:bg-black"
                        >
                          Remove
                        </button>
                      </div>
                    ))}
                  </div>
                )}

                <div>
                  <label className="block text-sm font-medium text-slate-700">Contact Visibility</label>
                  <select
                    value={contactVisibility}
                    onChange={(e) => setContactVisibility(e.target.value as ContactVisibility)}
                    className="mt-1 w-full rounded-xl border border-slate-300 px-3 py-2 text-sm"
                  >
                    <option value="INQUIRY_ONLY">Inquiry form only (recommended)</option>
                    <option value="AUTHENTICATED_USERS">Signed-in verified users</option>
                    <option value="MASKED">Masked contact</option>
                  </select>
                </div>

                <div className="flex justify-between pt-2">
                  <button
                    type="button"
                    onClick={() => setStep(2)}
                    className="rounded-xl border border-slate-300 px-4 py-2 text-sm hover:bg-slate-50"
                  >
                    ← Back
                  </button>
                  <button
                    type="button"
                    onClick={() => saveDraftAndGo(4)}
                    className="rounded-xl bg-indigo-600 px-5 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700"
                  >
                    Preview Listing →
                  </button>
                </div>
              </div>
            )}

            {step === 4 && (
              <form onSubmit={handlePublish} className="space-y-4">
                <div className="rounded-2xl border border-slate-200 bg-slate-50 p-5">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="rounded-full bg-indigo-100 px-2.5 py-0.5 text-xs font-semibold text-indigo-700">
                      {listingType.replace("_", " ")} • {propertyType}
                    </span>
                    {brokerageType === "NO_BROKERAGE" && (
                      <span className="rounded-full bg-emerald-100 px-2.5 py-0.5 text-xs font-semibold text-emerald-700">
                        Zero Brokerage
                      </span>
                    )}
                  </div>
                  <h3 className="mt-2 text-xl font-bold text-slate-900">{title}</h3>
                  <p className="mt-1 text-sm text-slate-600">
                    {[buildingName, localityName, cityName, stateName, "India"]
                      .filter(Boolean)
                      .join(", ")}
                  </p>
                  {locationUrl && (
                    <a
                      href={locationUrl}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="mt-1 inline-block text-xs font-semibold text-indigo-600 underline"
                    >
                      📍 View Location Link ↗
                    </a>
                  )}
                  <p className="mt-2 text-lg font-bold text-slate-900">
                    {formatMoneyMinor(Math.round(Number(rentMajor || 0) * 100), "INR")} /{" "}
                    {billingPeriod.toLowerCase()}
                    {depositMajor && (
                      <span className="ml-3 text-xs font-normal text-slate-500">
                        Deposit {formatMoneyMinor(Math.round(Number(depositMajor) * 100), "INR")}
                      </span>
                    )}
                  </p>
                  {description && <p className="mt-3 text-sm leading-relaxed text-slate-700">{description}</p>}
                  {(setupCostMajor !== "" ||
                    maintenanceMonthlyMajor !== "" ||
                    maidAvailable ||
                    cookAvailable ||
                    customAttributes.length > 0) && (
                    <div className="mt-3 flex flex-wrap gap-2 text-xs text-slate-700">
                      {setupCostMajor !== "" && (
                        <span className="rounded-lg bg-white px-2.5 py-1 ring-1 ring-slate-200">
                          Setup: ₹{Number(setupCostMajor).toLocaleString("en-IN")}
                        </span>
                      )}
                      {maintenanceMonthlyMajor !== "" && (
                        <span className="rounded-lg bg-white px-2.5 py-1 ring-1 ring-slate-200">
                          Maintenance:{" "}
                          {Number(maintenanceMonthlyMajor) === 0
                            ? "Included"
                            : `₹${Number(maintenanceMonthlyMajor).toLocaleString("en-IN")}/mo`}
                        </span>
                      )}
                      {maidAvailable === "YES" && (
                        <span className="rounded-lg bg-white px-2.5 py-1 ring-1 ring-slate-200">
                          Maid:{" "}
                          {maidCostMonthlyMajor
                            ? `₹${Number(maidCostMonthlyMajor).toLocaleString("en-IN")}/mo`
                            : "Available"}
                        </span>
                      )}
                      {cookAvailable === "YES" && (
                        <span className="rounded-lg bg-white px-2.5 py-1 ring-1 ring-slate-200">
                          Cook:{" "}
                          {cookCostMonthlyMajor
                            ? `₹${Number(cookCostMonthlyMajor).toLocaleString("en-IN")}/mo`
                            : "Available"}
                        </span>
                      )}
                      {customAttributes.map((attr, idx) => (
                        <span
                          key={`${attr.label}-${idx}`}
                          className="rounded-lg bg-white px-2.5 py-1 ring-1 ring-slate-200"
                        >
                          {attr.label}: {attr.value}
                        </span>
                      ))}
                    </div>
                  )}
                  {amenities.length > 0 && (
                    <div className="mt-3 flex flex-wrap gap-1.5">
                      {amenities.map((a) => (
                        <span key={a} className="rounded-md bg-white px-2 py-0.5 text-xs text-slate-700 ring-1 ring-slate-200">
                          {a.replace("_", " ")}
                        </span>
                      ))}
                    </div>
                  )}
                </div>

                <div className="flex justify-between pt-2">
                  <button
                    type="button"
                    onClick={() => setStep(3)}
                    className="rounded-xl border border-slate-300 px-4 py-2 text-sm hover:bg-slate-50"
                  >
                    ← Back
                  </button>
                  <button
                    type="submit"
                    disabled={saving}
                    className="rounded-xl bg-emerald-600 px-6 py-2.5 text-sm font-semibold text-white shadow-xs hover:bg-emerald-700 disabled:opacity-50"
                  >
                    {saving ? "Publishing..." : "🚀 Publish Listing"}
                  </button>
                </div>
              </form>
            )}
          </ClientOnly>
        </div>
      </div>

      <aside className="lg:col-span-4">
        <div className="sticky top-20 rounded-2xl border border-slate-200 bg-white p-4 shadow-sm">
          <p className="text-xs font-bold uppercase tracking-wide text-slate-400">
            Live Seeker Preview
          </p>
          <div className="mt-3 overflow-hidden rounded-xl border border-slate-200">
            {images[0]?.url ? (
              <img src={images[0].url} alt="Preview" className="h-36 w-full object-cover" />
            ) : (
              <div className="flex h-36 flex-col items-center justify-center bg-gradient-to-br from-indigo-50 via-slate-50 to-emerald-50 px-3 text-center">
                <span className="rounded-full bg-white px-3 py-1 text-[11px] font-semibold text-indigo-700 shadow-xs">
                  {listingType.replace("_", " ")}
                </span>
                <span className="mt-1.5 text-xs text-slate-500">
                  {previewLocation || "Your city & locality"}
                </span>
              </div>
            )}
            <div className="p-3.5">
              <div className="text-base font-bold text-slate-900">
                {rentMajor
                  ? formatMoneyMinor(Math.round(Number(rentMajor) * 100), "INR")
                  : "₹ —"}
                <span className="text-xs font-normal text-slate-500">
                  {" "}
                  / {billingPeriod.toLowerCase()}
                </span>
              </div>
              <p className="mt-1 line-clamp-2 text-sm font-semibold text-slate-900">
                {title || "Your listing headline appears here"}
              </p>
              <p className="mt-1 text-xs text-slate-500">
                {previewLocation || "City, State"}
              </p>
              <div className="mt-2.5 flex flex-wrap gap-1 text-[10px] font-medium text-slate-600">
                <span className="rounded bg-slate-100 px-1.5 py-0.5">
                  {furnishing.replace("_", " ")}
                </span>
                <span className="rounded bg-slate-100 px-1.5 py-0.5">{occupancyType}</span>
                {bhk && <span className="rounded bg-slate-100 px-1.5 py-0.5">{bhk}</span>}
                {brokerageType === "NO_BROKERAGE" && (
                  <span className="rounded bg-emerald-50 px-1.5 py-0.5 text-emerald-700">
                    NO BROKERAGE
                  </span>
                )}
                {setupCostMajor !== "" && (
                  <span className="rounded bg-slate-100 px-1.5 py-0.5">
                    Setup ₹{Number(setupCostMajor).toLocaleString("en-IN")}
                  </span>
                )}
                {maidAvailable === "YES" && (
                  <span className="rounded bg-slate-100 px-1.5 py-0.5">
                    Maid {maidCostMonthlyMajor ? `₹${maidCostMonthlyMajor}` : "✓"}
                  </span>
                )}
              </div>
            </div>
          </div>
          {description && (
            <p className="mt-3 line-clamp-4 text-xs leading-relaxed text-slate-600">
              {description}
            </p>
          )}
        </div>
      </aside>
    </div>
  );
}
