-- Migration: 20261217000005_referral_reward_caps.sql
-- Follow-up to 20261217000002_referrals.sql: the provisional defaults are
-- 10% off up to ₹100 (10000 paise) on both sides. The original table creation
-- omitted DEFAULT 10000 on the two cap columns, leaving the seeded row NULL.
-- Applied as a follow-up because 000002 is already applied locally.

BEGIN;

ALTER TABLE public.referral_settings
  ALTER COLUMN referrer_max_discount_paise SET DEFAULT 10000,
  ALTER COLUMN referee_max_discount_paise SET DEFAULT 10000;

UPDATE public.referral_settings
SET referrer_max_discount_paise = 10000
WHERE id = true
  AND referrer_max_discount_paise IS NULL
  AND referrer_reward_type IN ('percent_off', 'rupees_off');

UPDATE public.referral_settings
SET referee_max_discount_paise = 10000
WHERE id = true
  AND referee_max_discount_paise IS NULL
  AND referee_reward_type IN ('percent_off', 'rupees_off');

NOTIFY pgrst, 'reload schema';

COMMIT;
