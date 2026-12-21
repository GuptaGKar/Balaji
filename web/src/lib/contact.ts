// Phone, map and address helpers for staff and rider views. Phone numbers and addresses
// are personal data: never log them. Same rules as the Android ContactActions.kt.

export type AddressSnapshot = {
  recipient_name?: string | null;
  phone?: string | null;
  address_lines?: string | null;
  landmark?: string | null;
  area?: string | null;
  city?: string | null;
  postal_code?: string | null;
  lat?: number | null;
  lng?: number | null;
};

export function telHref(phone: string | null | undefined): string | null {
  const trimmed = (phone ?? "").trim();
  const digits = trimmed.replace(/\D/g, "");
  if (!digits) return null;
  return trimmed.startsWith("+") ? `tel:+${digits}` : `tel:${digits}`;
}

export function mapsHref(lat: unknown, lng: unknown): string | null {
  if (typeof lat !== "number" || typeof lng !== "number") return null;
  if (!(Math.abs(lat) <= 90 && Math.abs(lng) <= 180)) return null;
  return `https://www.google.com/maps/dir/?api=1&destination=${lat},${lng}`;
}

export function addressText(address: AddressSnapshot | null | undefined): string {
  if (!address) return "";
  return [address.address_lines, address.landmark, address.area, address.city, address.postal_code]
    .filter((part): part is string => Boolean(part && part.trim()))
    .join(", ");
}
