import { AiChatWorkspace } from "@/components/AiChatWorkspace";
import { Navbar } from "@/components/Navbar";

export default function AiPage() {
  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <AiChatWorkspace />
    </div>
  );
}
