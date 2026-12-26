"use client";

import Link from "next/link";
import { Fragment, ReactNode } from "react";

const INLINE_TOKEN_PATTERN =
  "(\\[[^\\]]+\\]\\((?:https?:\\/\\/[^\\s)]+|\\/[^\\s)]+)\\)|\\*\\*[^*]+\\*\\*|`[^`]+`|https?:\\/\\/[^\\s<)]+|\\/listings\\/[a-zA-Z0-9_-]+)";

function renderLink(label: string, href: string, key: string): ReactNode {
  if (href.startsWith("/")) {
    return (
      <Link
        key={key}
        href={href}
        className="font-semibold text-indigo-600 underline decoration-indigo-300 underline-offset-2 hover:text-indigo-800"
      >
        {label}
      </Link>
    );
  }
  return (
    <a
      key={key}
      href={href}
      target="_blank"
      rel="noopener noreferrer"
      className="font-semibold text-indigo-600 underline decoration-indigo-300 underline-offset-2 hover:text-indigo-800"
    >
      {label} ↗
    </a>
  );
}

function renderInline(text: string, keyPrefix: string): ReactNode[] {
  const nodes: ReactNode[] = [];
  const regex = new RegExp(INLINE_TOKEN_PATTERN, "g");
  let lastIndex = 0;
  let match: RegExpExecArray | null;

  while ((match = regex.exec(text)) !== null) {
    if (match.index > lastIndex) {
      nodes.push(text.slice(lastIndex, match.index));
    }
    const token = match[0];
    const key = `${keyPrefix}-${match.index}`;

    if (token.startsWith("[")) {
      const mdMatch = /^\[([^\]]+)\]\(([^)]+)\)$/.exec(token);
      if (mdMatch) {
        nodes.push(renderLink(mdMatch[1], mdMatch[2], key));
      } else {
        nodes.push(token);
      }
    } else if (token.startsWith("**") && token.endsWith("**")) {
      nodes.push(
        <strong key={key} className="font-semibold text-slate-900">
          {renderInline(token.slice(2, -2), `${key}-b`)}
        </strong>
      );
    } else if (token.startsWith("`") && token.endsWith("`")) {
      nodes.push(
        <code key={key} className="rounded bg-slate-200/70 px-1 py-0.5 text-xs">
          {token.slice(1, -1)}
        </code>
      );
    } else if (token.startsWith("http://") || token.startsWith("https://")) {
      nodes.push(renderLink("Open Link", token, key));
    } else if (token.startsWith("/listings/")) {
      nodes.push(renderLink("Open Listing", token, key));
    } else {
      nodes.push(token);
    }

    lastIndex = match.index + token.length;
  }

  if (lastIndex < text.length) {
    nodes.push(text.slice(lastIndex));
  }
  return nodes;
}

export function ChatMarkdown({ content }: { content: string }) {
  const lines = content.replace(/\r\n/g, "\n").split("\n");
  const blocks: ReactNode[] = [];
  let listItems: { key: string; text: string; ordered: boolean }[] = [];

  function flushList(keySuffix: number) {
    if (listItems.length === 0) return;
    const ordered = listItems[0].ordered;
    const ListTag = ordered ? "ol" : "ul";
    blocks.push(
      <ListTag
        key={`list-${keySuffix}`}
        className={`my-1.5 space-y-1 pl-5 ${ordered ? "list-decimal" : "list-disc"}`}
      >
        {listItems.map((item) => (
          <li key={item.key} className="leading-relaxed">
            {renderInline(item.text, item.key)}
          </li>
        ))}
      </ListTag>
    );
    listItems = [];
  }

  lines.forEach((rawLine, idx) => {
    const trimmed = rawLine.trim();
    if (!trimmed) {
      flushList(idx);
      return;
    }

    const bulletMatch = /^(?:[-*•])\s+(.+)$/.exec(trimmed);
    if (bulletMatch) {
      if (listItems.length > 0 && listItems[0].ordered) flushList(idx);
      listItems.push({ key: `li-${idx}`, text: bulletMatch[1], ordered: false });
      return;
    }

    const orderedMatch = /^\d+\.\s+(.+)$/.exec(trimmed);
    if (orderedMatch) {
      if (listItems.length > 0 && !listItems[0].ordered) flushList(idx);
      listItems.push({ key: `li-${idx}`, text: orderedMatch[1], ordered: true });
      return;
    }

    flushList(idx);

    const headingMatch = /^#{1,3}\s+(.+)$/.exec(trimmed);
    if (headingMatch) {
      blocks.push(
        <p key={`h-${idx}`} className="mt-1.5 font-semibold text-slate-900">
          {renderInline(headingMatch[1], `h-${idx}`)}
        </p>
      );
      return;
    }

    blocks.push(
      <p key={`p-${idx}`} className="leading-relaxed">
        <Fragment>{renderInline(trimmed, `p-${idx}`)}</Fragment>
      </p>
    );
  });

  flushList(lines.length);

  return <div className="space-y-1.5">{blocks}</div>;
}
