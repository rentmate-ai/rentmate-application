import type { Metadata } from "next";
import "./globals.css";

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
        className="min-h-screen bg-slate-50 text-slate-900 antialiased"
      >
        {children}
      </body>
    </html>
  );
}
