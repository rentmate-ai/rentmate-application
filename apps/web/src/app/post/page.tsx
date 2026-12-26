import { ListingWizard } from "@/components/ListingWizard";
import { Navbar } from "@/components/Navbar";

export default function PostListingPage() {
  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <main className="mx-auto max-w-6xl px-6 py-10">
        <div className="mb-6">
          <span className="inline-block rounded-full bg-indigo-50 px-3 py-1 text-xs font-semibold text-indigo-700">
            Post in Seconds • AI Assisted
          </span>
          <h1 className="mt-2 text-3xl font-bold tracking-tight text-slate-900">
            Post a Rental or Flatmate Listing
          </h1>
          <p className="mt-1 text-sm text-slate-600">
            Describe your flat, room, or replacement in plain English or Hinglish and let AI fill in the details.
          </p>
        </div>
        <ListingWizard />
      </main>
    </div>
  );
}
