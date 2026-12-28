import { env } from "./env";
import type { ApiErrorBody, ApiResponse, AuthTokenResponse, AuthUserSummary } from "./types";

const ACCESS_TOKEN_KEY = "rentmate_access_token";
const REFRESH_TOKEN_KEY = "rentmate_refresh_token";
const USER_KEY = "rentmate_user";
export const AUTH_SESSION_EVENT = "rentmate-auth-changed";

function notifyAuthChanged(): void {
  if (typeof window === "undefined") return;
  window.dispatchEvent(new Event(AUTH_SESSION_EVENT));
}

export class ApiClientError extends Error {
  code: string;
  fieldErrors?: Record<string, string>;
  status: number;

  constructor(status: number, body: ApiErrorBody) {
    super(body.message);
    this.status = status;
    this.code = body.code;
    this.fieldErrors = body.fieldErrors;
  }
}

export function getStoredAccessToken(): string | null {
  if (typeof window === "undefined") return null;
  return window.localStorage.getItem(ACCESS_TOKEN_KEY);
}

export function getStoredUser(): AuthUserSummary | null {
  if (typeof window === "undefined") return null;
  const raw = window.localStorage.getItem(USER_KEY);
  if (!raw) return null;
  try {
    return JSON.parse(raw) as AuthUserSummary;
  } catch {
    return null;
  }
}

export function saveAuthSession(session: AuthTokenResponse): void {
  if (typeof window === "undefined") return;
  window.localStorage.setItem(ACCESS_TOKEN_KEY, session.accessToken);
  window.localStorage.setItem(REFRESH_TOKEN_KEY, session.refreshToken);
  window.localStorage.setItem(USER_KEY, JSON.stringify(session.user));
  notifyAuthChanged();
}

export function clearAuthSession(): void {
  if (typeof window === "undefined") return;
  window.localStorage.removeItem(ACCESS_TOKEN_KEY);
  window.localStorage.removeItem(REFRESH_TOKEN_KEY);
  window.localStorage.removeItem(USER_KEY);
  notifyAuthChanged();
}

export async function apiRequest<T>(
  path: string,
  options: RequestInit & { auth?: boolean } = {}
): Promise<T> {
  return baseRequest<T>(env.apiBaseUrl, path, options);
}

export async function aiRequest<T>(
  path: string,
  options: RequestInit & { auth?: boolean } = {}
): Promise<T> {
  return baseRequest<T>(env.aiServiceUrl, path, options);
}

async function baseRequest<T>(
  baseUrl: string,
  path: string,
  options: RequestInit & { auth?: boolean } = {}
): Promise<T> {
  const { auth = true, headers, ...rest } = options;
  const mergedHeaders = new Headers(headers);
  if (
    !mergedHeaders.has("Content-Type") &&
    rest.body &&
    !(typeof FormData !== "undefined" && rest.body instanceof FormData)
  ) {
    mergedHeaders.set("Content-Type", "application/json");
  }
  if (auth) {
    const token = getStoredAccessToken();
    if (token) {
      mergedHeaders.set("Authorization", `Bearer ${token}`);
    }
  }

  let response = await fetch(`${baseUrl}${path}`, {
    ...rest,
    headers: mergedHeaders,
  });

  if (response.status === 401 && auth && typeof window !== "undefined") {
    const refreshed = await tryRefreshSession();
    if (refreshed) {
      mergedHeaders.set("Authorization", `Bearer ${refreshed.accessToken}`);
      response = await fetch(`${baseUrl}${path}`, {
        ...rest,
        headers: mergedHeaders,
      });
    }
  }

  if (response.status === 204) {
    return undefined as T;
  }

  let rawText = "";
  let json: Record<string, unknown> | null = null;
  if (typeof response.text === "function") {
    rawText = await response.text();
    if (rawText) {
      try {
        json = JSON.parse(rawText) as Record<string, unknown>;
      } catch {
        json = null;
      }
    }
  } else if (typeof response.json === "function") {
    try {
      json = (await response.json()) as Record<string, unknown>;
    } catch {
      json = null;
    }
  }
  if (!response.ok) {
    const detailRaw = json?.detail;
    let errBody = (json?.error ??
      (detailRaw && typeof detailRaw === "object" && !Array.isArray(detailRaw)
        ? (detailRaw as { error?: ApiErrorBody }).error
        : undefined)) as ApiErrorBody | undefined;

    if (!errBody && Array.isArray(detailRaw) && detailRaw.length > 0) {
      const firstIssue = detailRaw[0] as { msg?: unknown; loc?: unknown };
      const msg =
        typeof firstIssue?.msg === "string"
          ? firstIssue.msg
          : "Validation failed for submitted input.";
      errBody = {
        code: `HTTP_${response.status}`,
        message: msg,
        requestId: "unknown",
      };
    } else if (!errBody && typeof detailRaw === "string" && detailRaw.trim()) {
      errBody = {
        code: `HTTP_${response.status}`,
        message: detailRaw.trim(),
        requestId: "unknown",
      };
    }

    throw new ApiClientError(
      response.status,
      errBody ?? {
        code: `HTTP_${response.status}`,
        message: rawText && rawText.length < 200 ? rawText : "Request failed.",
        requestId: "unknown",
      }
    );
  }
  return (json as ApiResponse<T> | null)?.data as T;
}

async function tryRefreshSession(): Promise<AuthTokenResponse | null> {
  const refreshToken = window.localStorage.getItem(REFRESH_TOKEN_KEY);
  if (!refreshToken) return null;
  try {
    const res = await fetch(`${env.apiBaseUrl}/api/v1/auth/refresh`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ refreshToken, deviceLabel: "web" }),
    });
    if (!res.ok) {
      clearAuthSession();
      return null;
    }
    const payload = (await res.json()) as ApiResponse<AuthTokenResponse>;
    saveAuthSession(payload.data);
    return payload.data;
  } catch {
    return null;
  }
}

export function formatMoneyMinor(minor: number, currency = "INR", locale = "en-IN"): string {
  const major = minor / 100;
  return new Intl.NumberFormat(locale, {
    style: "currency",
    currency,
    maximumFractionDigits: 0,
  }).format(major);
}
