"use client";

import { useEffect, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { ApiClientError, apiRequest, saveAuthSession } from "@/lib/api";
import type { AuthTokenResponse, UserRole } from "@/lib/types";

interface GoogleCredentialResponse {
  credential?: string;
}

interface GoogleIdApi {
  initialize: (cfg: {
    client_id: string;
    ux_mode?: "popup" | "redirect";
    callback: (res: GoogleCredentialResponse) => void;
  }) => void;
  renderButton: (
    parent: HTMLElement,
    options: {
      theme?: string;
      size?: string;
      width?: number;
      text?: string;
      shape?: string;
    }
  ) => void;
}

declare global {
  interface Window {
    google?: {
      accounts?: {
        id?: GoogleIdApi;
      };
    };
  }
}

export const GOOGLE_NONCE_KEY = "rentmate_google_nonce";
export const GOOGLE_ROLES_KEY = "rentmate_google_roles";

export function GoogleSignInButton({
  roles,
  onError,
  buttonText = "continue_with",
}: {
  roles?: UserRole[];
  onError?: (message: string) => void;
  buttonText?: "continue_with" | "signin_with" | "signup_with";
}) {
  const router = useRouter();
  const containerRef = useRef<HTMLDivElement | null>(null);
  const rolesRef = useRef<UserRole[] | undefined>(roles);
  const onErrorRef = useRef(onError);
  const busyRef = useRef(false);

  rolesRef.current = roles;
  onErrorRef.current = onError;

  const [clientId, setClientId] = useState<string | null>(
    process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID || null
  );
  const [loadedConfig, setLoadedConfig] = useState(
    Boolean(process.env.NEXT_PUBLIC_GOOGLE_CLIENT_ID)
  );
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (clientId) return;
    let cancelled = false;
    apiRequest<{ enabled: boolean; clientId?: string | null }>("/api/v1/auth/google/config", {
      auth: false,
    })
      .then((res) => {
        if (cancelled) return;
        if (res?.enabled && res.clientId) {
          setClientId(res.clientId);
        }
        setLoadedConfig(true);
      })
      .catch(() => {
        if (!cancelled) setLoadedConfig(true);
      });
    return () => {
      cancelled = true;
    };
  }, [clientId]);

  useEffect(() => {
    if (!clientId || !containerRef.current || typeof window === "undefined") return;

    let cancelled = false;

    const handleCredential = async (res: GoogleCredentialResponse) => {
      if (!res?.credential || busyRef.current) return;
      busyRef.current = true;
      setBusy(true);
      try {
        const selectedRoles = rolesRef.current;
        const session = await apiRequest<AuthTokenResponse>("/api/v1/auth/google", {
          method: "POST",
          auth: false,
          body: JSON.stringify({
            idToken: res.credential,
            deviceLabel: "web-google",
            ...(selectedRoles && selectedRoles.length > 0 ? { roles: selectedRoles } : {}),
          }),
        });
        saveAuthSession(session);
        if (
          session.user.roles?.includes("ADMIN") ||
          session.user.roles?.includes("DATA_OPS")
        ) {
          router.push("/admin");
        } else {
          router.push("/my-listings");
        }
      } catch (err) {
        const msg = err instanceof ApiClientError ? err.message : "Google Sign-In failed.";
        onErrorRef.current?.(msg);
      } finally {
        busyRef.current = false;
        if (!cancelled) setBusy(false);
      }
    };

    const renderBtn = () => {
      const api = window.google?.accounts?.id;
      if (!api || !containerRef.current || cancelled) return false;
      containerRef.current.innerHTML = "";
      const boxWidth = Math.min(Math.max(containerRef.current.offsetWidth || 340, 220), 400);
      api.initialize({
        client_id: clientId,
        ux_mode: "popup",
        callback: (resp) => void handleCredential(resp),
      });
      api.renderButton(containerRef.current, {
        theme: "outline",
        size: "large",
        width: boxWidth,
        text: buttonText,
        shape: "pill",
      });
      return true;
    };

    if (renderBtn()) {
      return () => {
        cancelled = true;
      };
    }

    const existingScript = document.querySelector<HTMLScriptElement>(
      'script[src="https://accounts.google.com/gsi/client"]'
    );
    if (existingScript) {
      const onLoad = () => {
        renderBtn();
      };
      existingScript.addEventListener("load", onLoad);
      return () => {
        cancelled = true;
        existingScript.removeEventListener("load", onLoad);
      };
    }

    const script = document.createElement("script");
    script.src = "https://accounts.google.com/gsi/client";
    script.async = true;
    script.defer = true;
    script.onload = () => {
      renderBtn();
    };
    document.head.appendChild(script);

    return () => {
      cancelled = true;
    };
  }, [clientId, buttonText, router]);

  function startSameTabRedirect() {
    if (!clientId || typeof window === "undefined") return;
    const nonce =
      typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
        ? crypto.randomUUID()
        : `${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
    try {
      window.sessionStorage.setItem(GOOGLE_NONCE_KEY, nonce);
      if (rolesRef.current && rolesRef.current.length > 0) {
        window.sessionStorage.setItem(GOOGLE_ROLES_KEY, JSON.stringify(rolesRef.current));
      } else {
        window.sessionStorage.removeItem(GOOGLE_ROLES_KEY);
      }
    } catch {
      // ignore storage errors
    }

    const redirectUri = `${window.location.origin}/auth/google/callback`;
    const authUrl = new URL("https://accounts.google.com/o/oauth2/v2/auth");
    authUrl.searchParams.set("client_id", clientId);
    authUrl.searchParams.set("redirect_uri", redirectUri);
    authUrl.searchParams.set("response_type", "id_token");
    authUrl.searchParams.set("scope", "openid email profile");
    authUrl.searchParams.set("nonce", nonce);
    authUrl.searchParams.set("prompt", "select_account");
    window.location.assign(authUrl.toString());
  }

  if (!loadedConfig) {
    return null;
  }

  if (!clientId) {
    return (
      <div className="mt-4 rounded-xl border border-slate-200 bg-slate-50 px-3.5 py-2.5 text-center text-[11px] text-slate-500">
        Google Sign-In ready — add <code className="font-mono text-slate-700">GOOGLE_OAUTH_CLIENT_ID</code> in <code className="font-mono text-slate-700">.env</code> to enable 1-click Google login.
      </div>
    );
  }

  return (
    <div className="mt-4 space-y-2.5">
      <div className="relative flex items-center justify-center">
        <span className="w-full border-t border-slate-200" />
        <span className="bg-white px-2.5 text-[11px] font-medium uppercase tracking-wide text-slate-400">
          or
        </span>
        <span className="w-full border-t border-slate-200" />
      </div>
      <div ref={containerRef} className="flex min-h-[42px] items-center justify-center" />
      <div className="text-center">
        <button
          type="button"
          onClick={startSameTabRedirect}
          disabled={busy}
          className="text-[11px] font-medium text-indigo-600 hover:underline disabled:opacity-50"
        >
          Popup blocked? Continue with Google in this tab →
        </button>
      </div>
      {busy && (
        <p className="text-center text-xs font-medium text-indigo-600">
          Signing in with Google...
        </p>
      )}
    </div>
  );
}
