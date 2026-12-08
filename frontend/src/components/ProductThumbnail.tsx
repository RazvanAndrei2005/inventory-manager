"use client";

/* eslint-disable @next/next/no-img-element */
import React, { useState } from "react";
import { Package } from "lucide-react";
import { resolveImageUrl } from "@/lib/api";

interface ProductThumbnailProps {
  src?: string | null;
  alt: string;
  size?: "sm" | "md" | "lg";
  className?: string;
}

const SIZE_CLASSES: Record<NonNullable<ProductThumbnailProps["size"]>, { box: string; icon: string }> = {
  sm: { box: "h-8 w-8 rounded-md", icon: "h-3.5 w-3.5" },
  md: { box: "h-10 w-10 rounded-lg", icon: "h-4 w-4" },
  lg: { box: "h-16 w-16 rounded-xl", icon: "h-6 w-6" },
};

export function ProductThumbnail({
  src,
  alt,
  size = "md",
  className = "",
}: ProductThumbnailProps) {
  const [failedSrc, setFailedSrc] = useState<string | null>(null);
  const resolved = resolveImageUrl(src);
  const dims = SIZE_CLASSES[size];

  if (resolved && failedSrc !== resolved) {
    return (
      <img
        src={resolved}
        alt={alt}
        loading="lazy"
        onError={() => setFailedSrc(resolved)}
        className={`${dims.box} shrink-0 border border-slate-700/80 bg-slate-950 object-cover ${className}`}
      />
    );
  }

  return (
    <div
      aria-hidden="true"
      className={`${dims.box} shrink-0 border border-slate-800 bg-slate-800/70 flex items-center justify-center text-slate-500 ${className}`}
    >
      <Package className={dims.icon} />
    </div>
  );
}
