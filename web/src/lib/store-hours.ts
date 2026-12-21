// Opening and closing times are typed as text ("08:00 AM"). The database reads the same
// forms (see public.parse_store_time); anything else would stop automatic hours working.
const TWELVE_HOUR = /^(0?[1-9]|1[0-2])(:[0-5]\d)?\s*(am|pm)$/i;
const TWENTY_FOUR_HOUR = /^([01]?\d|2[0-3]):[0-5]\d$/;

export function isReadableStoreTime(value: string): boolean {
  const text = value.trim();
  return TWELVE_HOUR.test(text) || TWENTY_FOUR_HOUR.test(text);
}
