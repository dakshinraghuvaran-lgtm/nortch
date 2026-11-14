// Hand-drawn line glyphs in the same stroke style as lucide (24×24, currentColor).

export function Flute({ size = 24, strokeWidth = 1.6, className = "" }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth={strokeWidth} strokeLinecap="round" strokeLinejoin="round" className={className}>
      <path d="M3.5 18.5 18.8 3.2a1.4 1.4 0 0 1 2 2L5.5 20.5a1.4 1.4 0 0 1-2-2Z" />
      <circle cx="9.6" cy="14.4" r=".55" fill="currentColor" />
      <circle cx="12" cy="12" r=".55" fill="currentColor" />
      <circle cx="14.4" cy="9.6" r=".55" fill="currentColor" />
      <path d="M17.6 6.4 16 4.8M7 21l-1.2 1.6M5.4 19.4 3.6 20.6" />
    </svg>
  );
}

export function Lotus({ size = 24, strokeWidth = 1.6, className = "" }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth={strokeWidth} strokeLinecap="round" strokeLinejoin="round" className={className}>
      <path d="M12 19c-2.6-1.8-3.6-4.6-3.6-7.4 0-2.4 1.4-4.9 3.6-6.6 2.2 1.7 3.6 4.2 3.6 6.6 0 2.8-1 5.6-3.6 7.4Z" />
      <path d="M12 19c-3.8.1-7.2-1.6-8.6-5 1.8-.9 3.6-1 5.2-.6" />
      <path d="M12 19c3.8.1 7.2-1.6 8.6-5-1.8-.9-3.6-1-5.2-.6" />
      <path d="M4 20.5h16" />
    </svg>
  );
}

export function Peacock({ size = 24, strokeWidth = 1.6, className = "" }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth={strokeWidth} strokeLinecap="round" strokeLinejoin="round" className={className}>
      <path d="M12 22V12" />
      <path d="M12 12c-3.8 0-6-2.8-6-5.6C6 3.6 8.6 2 12 2s6 1.6 6 4.4C18 9.2 15.8 12 12 12Z" />
      <path d="M12 9.6c-1.6 0-2.6-1.1-2.6-2.4S10.4 4.6 12 4.6s2.6 1.3 2.6 2.6S13.6 9.6 12 9.6Z" />
      <circle cx="12" cy="7.2" r=".9" fill="currentColor" />
      <path d="M12 15.5 9 13.8M12 18l-3.4-2M12 15.5l3-1.7M12 18l3.4-2" />
    </svg>
  );
}
