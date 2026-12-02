const bdt = (cents: number, forceDecimals: boolean): string => {
  const value = cents / 100;
  const decimals = forceDecimals || cents % 100 !== 0 ? 2 : 0;
  return `৳${value.toLocaleString('en-US', { minimumFractionDigits: decimals, maximumFractionDigits: decimals })}`;
};

/** ৳1,250 — hides the decimals when they are not needed. */
export const money = (cents: number): string => bdt(cents, false);

/** ৳1,250.00 */
export const moneyExact = (cents: number): string => bdt(cents, true);

/** Parses "1250.50" or "1,250" into integer poisha. */
export function parseAmount(value: string): number | null {
  const cleaned = value.replace(/[^\d.]/g, '');
  if (!cleaned) return null;
  const parsed = Number.parseFloat(cleaned);
  if (!Number.isFinite(parsed)) return null;
  return Math.round(parsed * 100);
}

const dateTimeFormatter = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Dhaka',
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hour12: true,
});

const shortFormatter = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Dhaka',
  day: '2-digit',
  month: 'short',
});

export const formatDateTime = (iso: string): string => dateTimeFormatter.format(new Date(iso));
export const formatDate = (iso: string): string => shortFormatter.format(new Date(iso));

export function relativeDays(iso: string): string {
  const days = Math.floor((Date.now() - new Date(iso).getTime()) / 86_400_000);
  if (days <= 0) return 'today';
  if (days === 1) return 'yesterday';
  return `${days} days ago`;
}

export const paymentLabel: Record<string, string> = {
  cash: 'Paid up front',
  transfer: 'Transfer',
  credit: 'Balance due',
  cod: 'COD',
};

export function initials(name: string): string {
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return '?';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

export function localDigits(value: string): string {
  return value.replace(/[^\d]/g, '');
}

/**
 * A wa.me link for a Bangladeshi number, or null when the number cannot be
 * turned into one. Accepts 017…, 017-…, +88017… and 88017….
 */
export function whatsappLink(phone: string, message: string): string | null {
  let digits = localDigits(phone);
  if (digits.startsWith('00')) digits = digits.slice(2);
  if (!digits.startsWith('880')) {
    if (digits.startsWith('0')) digits = `880${digits.slice(1)}`;
    else if (digits.length === 10) digits = `880${digits}`;
  }
  if (digits.length < 11 || digits.length > 15) return null;
  return `https://wa.me/${digits}?text=${encodeURIComponent(message)}`;
}
