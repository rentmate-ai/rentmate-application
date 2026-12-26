"use client";

import { useEffect, useState, type ReactNode } from "react";

/**
 * Defers rendering of interactive form controls until after client hydration so
 * browser extensions that inject attributes (e.g. `fdprocessedid`) onto inputs
 * and buttons cannot trigger React hydration mismatches.
 */
export function ClientOnly({
  children,
  fallback = null,
}: {
  children: ReactNode;
  fallback?: ReactNode;
}) {
  const [mounted, setMounted] = useState(false);

  useEffect(() => {
    setMounted(true);
  }, []);

  if (!mounted) {
    return <>{fallback}</>;
  }
  return <>{children}</>;
}
