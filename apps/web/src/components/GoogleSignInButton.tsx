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
    callback: (res: GoogleCredentialResponse) => void;
  }) => void;
  renderButton: (
    parent: HTMLElement,
    options: {
      theme?: string;
      size?: string;
      width?: number | string;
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
      if (!res?.credential || busy) return;
      setBusy(true);
      try {
        const session = await apiRequest<AuthTokenResponse>("/api/v1/auth/google", {
          method: "POST",
          auth: false,
          body: JSON.stringify({
            idToken: res.credential,
            deviceLabel: "web-google",
            ...(roles && roles.length > 0 ? { roles } : {}),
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
        onError?.(msg);
      } finally {
        if (!cancelled) setBusy(false);
      }
    };

    const renderBtn = () => {
      const api = window.google?.accounts?.id;
      if (!api || !containerRef.current || cancelled) return false;
      containerRef.current.innerHTML = "";
      api.initialize({
        client_id: clientId,
        callback: (resp) => void handleCredential(resp),
      });
      api.renderButton(containerRef.current, {
        theme: "outline",
        size: "large",
        width: "100%",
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
  }, [clientId, buttonText, onError, roles, router, busy]);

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
    <div className="mt-4 space-y-3">
      <div className="relative flex items-center justify-center">
        <span className="w-full border-t border-slate-200" />
        <span className="bg-white px-2.5 text-[11px] font-medium uppercase tracking-wide text-slate-400">
          or
        </span>
        <span className="w-full border-t border-slate-200" />
      </div>
      <div ref={containerRef} className="flex min-h-[42px] items-center justify-center" />
      {busy && (
        <p className="text-center text-xs font-medium text-indigo-600">
          Signing in with Google...
        </p>
      )}
    </div>
  );
}
