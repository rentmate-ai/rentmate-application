import type { Metadata, Viewport } from "next";
import { VisitorTracker } from "@/components/VisitorTracker";
import { LiveNotificationsClient } from "@/components/LiveNotificationsClient";
import "./globals.css";

export const viewport: Viewport = {
  width: "device-width",
  initialScale: 1,
};

export const metadata: Metadata = {
  title: "RentMate AI — Find Rooms, Flats & Flatmates Across India",
  description:
    "Verified rental discovery marketplace across all Indian cities with AI-assisted search.",
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="en-IN" suppressHydrationWarning>
      <body
        suppressHydrationWarning
        className="min-h-screen overflow-x-hidden bg-slate-50 text-slate-900 antialiased"
      >
        {children}
        <LiveNotificationsClient />
        <VisitorTracker />
      </body>
    </html>
  );
}
