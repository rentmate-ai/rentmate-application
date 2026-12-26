"use client";

import { useParams } from "next/navigation";
import { AiChatWorkspace } from "@/components/AiChatWorkspace";
import { Navbar } from "@/components/Navbar";

export default function AiConversationPage() {
  const params = useParams<{ conversationId: string }>();
  return (
    <div className="min-h-screen bg-slate-50">
      <Navbar />
      <AiChatWorkspace initialConversationId={params.conversationId} />
    </div>
  );
}
