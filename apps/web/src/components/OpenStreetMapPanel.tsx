"use client";

import { useEffect, useRef } from "react";
import { formatMoneyMinor } from "@/lib/api";
import type { MapPinItem } from "@/lib/types";

interface OpenStreetMapPanelProps {
  pins: MapPinItem[];
  centerLat?: number | null;
  centerLng?: number | null;
  radiusKm?: number | null;
}

function escapeHtml(raw: string): string {
  return raw
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

export function OpenStreetMapPanel({
  pins,
  centerLat,
  centerLng,
  radiusKm,
}: OpenStreetMapPanelProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    const el = containerRef.current;
    if (!el || typeof window === "undefined") return;

    let disposed = false;
    let mapInstance: import("leaflet").Map | null = null;

    async function initMap() {
      try {
        const L = await import("leaflet");
        // @ts-expect-error CSS module side-effect import
        await import("leaflet/dist/leaflet.css");
        if (disposed || !containerRef.current) return;

        const defaultLat =
          centerLat ?? (pins[0]?.latitude != null ? pins[0].latitude : 17.425);
        const defaultLng =
          centerLng ?? (pins[0]?.longitude != null ? pins[0].longitude : 78.345);

        mapInstance = L.map(containerRef.current, {
          center: [defaultLat, defaultLng],
          zoom: pins.length > 0 || centerLat != null ? 12 : 5,
          scrollWheelZoom: true,
        });

        L.tileLayer("https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png", {
          attribution: "&copy; OpenStreetMap contributors",
          maxZoom: 18,
        }).addTo(mapInstance);

        if (centerLat != null && centerLng != null) {
          const targetIcon = L.divIcon({
            className: "rentmate-target-pin",
            html: `<div style="background:#0f172a;color:#fff;font-weight:700;font-size:11px;padding:3px 8px;border-radius:9999px;border:2px solid #fff;box-shadow:0 2px 6px rgba(15,23,42,.35);white-space:nowrap;">📍 Search Area</div>`,
            iconSize: [96, 26],
            iconAnchor: [48, 13],
          });
          L.marker([centerLat, centerLng], { icon: targetIcon }).addTo(mapInstance);

          if (radiusKm && radiusKm > 0) {
            L.circle([centerLat, centerLng], {
              radius: radiusKm * 1000,
              color: "#4f46e5",
              fillColor: "#6366f1",
              fillOpacity: 0.08,
              weight: 1.5,
            }).addTo(mapInstance);
          }
        }

        const bounds: [number, number][] = [];
        const coordCounts = new Map<string, number>();
        for (const pin of pins) {
          if (pin.latitude == null || pin.longitude == null) continue;
          const bucketKey = `${pin.latitude.toFixed(4)},${pin.longitude.toFixed(4)}`;
          const dupIdx = coordCounts.get(bucketKey) ?? 0;
          coordCounts.set(bucketKey, dupIdx + 1);
          const angle = dupIdx * 2.1;
          const offsetScale = dupIdx === 0 ? 0 : 0.00045 * Math.ceil(dupIdx / 2);
          const plotLat = pin.latitude + Math.sin(angle) * offsetScale;
          const plotLng = pin.longitude + Math.cos(angle) * offsetScale;

          const label = formatMoneyMinor(pin.rentMinor, pin.currency);
          const icon = L.divIcon({
            className: "rentmate-map-pin",
            html: `<div style="background:#4f46e5;color:#fff;font-weight:700;font-size:11px;padding:3px 8px;border-radius:9999px;border:2px solid #fff;box-shadow:0 2px 6px rgba(15,23,42,.28);white-space:nowrap;">${escapeHtml(label)}</div>`,
            iconSize: [72, 26],
            iconAnchor: [36, 13],
          });

          const place = [pin.localityName, pin.cityName].filter(Boolean).join(", ");
          const popupHtml = `
            <div style="min-width:170px;font-family:system-ui,sans-serif;">
              <div style="font-weight:700;font-size:13px;color:#0f172a;">${escapeHtml(pin.title)}</div>
              <div style="font-size:11px;color:#64748b;margin-top:2px;">${escapeHtml(place || "India")}</div>
              <div style="font-weight:700;font-size:13px;color:#4f46e5;margin-top:4px;">${escapeHtml(label)} / mo</div>
              <a href="/listings/${encodeURIComponent(pin.id)}" style="display:inline-block;margin-top:6px;font-size:11px;font-weight:600;color:#4f46e5;text-decoration:underline;">View listing →</a>
            </div>
          `;
          L.marker([plotLat, plotLng], { icon })
            .addTo(mapInstance)
            .bindPopup(popupHtml);
          bounds.push([plotLat, plotLng]);
        }

        if (bounds.length > 1) {
          mapInstance.fitBounds(bounds, { padding: [36, 36], maxZoom: 14 });
        }
      } catch {
        // Non-browser / headless test environment fallback
      }
    }

    void initMap();
    return () => {
      disposed = true;
      if (mapInstance) {
        mapInstance.remove();
      }
    };
  }, [pins, centerLat, centerLng, radiusKm]);

  return (
    <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xs">
      <div className="flex items-center justify-between border-b border-slate-100 px-4 py-2.5 text-xs">
        <span className="font-semibold text-slate-800">
          🗺️ Interactive Map ({pins.length} geo-pinned)
        </span>
        <span className="text-[11px] text-slate-500">Powered by OpenStreetMap</span>
      </div>
      <div ref={containerRef} className="h-[360px] w-full bg-slate-100 lg:h-[560px]" />
    </div>
  );
}
