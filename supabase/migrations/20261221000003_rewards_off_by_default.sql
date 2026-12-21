-- Referral and scratch-card rewards were seeded ON with provisional amounts the owner has not
-- agreed. Undecided reward rules stay OFF until the owner answers (docs/DECISIONS.md, D-REWARDS).
-- Settings, reward pool, codes and coupons already issued are kept; a manager can switch either
-- programme on from the web dashboard.

BEGIN;

ALTER TABLE public.referral_settings ALTER COLUMN enabled SET DEFAULT false;
ALTER TABLE public.scratch_card_settings ALTER COLUMN enabled SET DEFAULT false;
UPDATE public.referral_settings SET enabled = false WHERE id = true;
UPDATE public.scratch_card_settings SET enabled = false WHERE id = true;

COMMIT;
