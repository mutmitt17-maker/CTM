-- Hardware identity binding (IMEI + persistent Widevine ID hash) and client device reporting
-- Supports:
-- 1. Persistent hardware identification after factory reset / manual APK reinstall
-- 2. Authenticated telemetry & compliance submission from CTM Client DPC (record_device_report)
-- 3. Pre-login hardware lock verification (lookup_device_lock_by_hardware)

ALTER TABLE public.managed_device
  ADD COLUMN IF NOT EXISTS widevine_id_hash varchar(128),
  ADD COLUMN IF NOT EXISTS device_model varchar(120),
  ADD COLUMN IF NOT EXISTS android_version varchar(40),
  ADD COLUMN IF NOT EXISTS app_version varchar(30),
  ADD COLUMN IF NOT EXISTS is_device_owner boolean,
  ADD COLUMN IF NOT EXISTS frp_enabled boolean;

CREATE INDEX IF NOT EXISTS managed_device_widevine_idx
  ON public.managed_device (widevine_id_hash)
  WHERE widevine_id_hash IS NOT NULL;

CREATE INDEX IF NOT EXISTS managed_device_imei_idx
  ON public.managed_device (imei);

-- Authenticated client device compliance & hardware report (called via /functions/v1/api)
CREATE OR REPLACE FUNCTION public.submit_client_device_report(
  p_user uuid,
  p_report jsonb
)
RETURNS jsonb
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  u public.app_user%ROWTYPE;
  d public.managed_device%ROWTYPE;
  v_imei text := nullif(trim(coalesce(p_report ->> 'imei', '')), '');
  v_widevine text := nullif(trim(coalesce(p_report ->> 'widevine_id_hash', '')), '');
  v_model text := nullif(trim(coalesce(p_report ->> 'device_model', '')), '');
  v_android text := nullif(trim(coalesce(p_report ->> 'android_version', '')), '');
  v_app_ver text := nullif(trim(coalesce(p_report ->> 'app_version', '')), '');
  v_is_owner boolean := (p_report ->> 'is_device_owner')::boolean;
  v_frp boolean := (p_report ->> 'frp_enabled')::boolean;
  v_report_res jsonb;
BEGIN
  SELECT * INTO u FROM public.app_user WHERE id = p_user;
  IF NOT FOUND THEN
    RAISE EXCEPTION 'unknown user' USING ERRCODE = '42501';
  END IF;

  -- Locate the active (or most recent non-released) managed_device belonging to this customer
  IF u.customer_id IS NOT NULL THEN
    SELECT md.*
      INTO d
      FROM public.managed_device AS md
      JOIN public.loan_contract AS lc ON lc.id = md.contract_id
      JOIN public.loan_application AS la ON la.id = lc.loan_application_id
      WHERE la.customer_id = u.customer_id
        AND md.lock_state <> 'released'
      ORDER BY
        CASE WHEN v_imei IS NOT NULL AND md.imei = v_imei THEN 0 ELSE 1 END,
        CASE WHEN v_widevine IS NOT NULL AND md.widevine_id_hash = v_widevine THEN 0 ELSE 1 END,
        md.created_at DESC
      LIMIT 1;
  END IF;

  IF d.id IS NULL THEN
    RETURN jsonb_build_object(
      'matched', false,
      'managed_device_id', NULL,
      'contract_id', NULL,
      'state', NULL,
      'hard_violations', '[]'::jsonb,
      'soft_violations', '[]'::jsonb
    );
  END IF;

  -- Bind Widevine ID hash on first report; alert if an already-enrolled device swaps hardware ID
  IF v_widevine IS NOT NULL THEN
    IF d.widevine_id_hash IS NULL THEN
      UPDATE public.managed_device
         SET widevine_id_hash = v_widevine
       WHERE id = d.id;
      PERFORM public.emit_device_event(
        d.id,
        'hardware_bound',
        jsonb_build_object('widevine_id_hash', left(v_widevine, 16) || '...'),
        p_user
      );
    ELSIF d.widevine_id_hash IS DISTINCT FROM v_widevine THEN
      PERFORM public.emit_device_event(
        d.id,
        'hardware_mismatch',
        jsonb_build_object(
          'expected_prefix', left(d.widevine_id_hash, 12),
          'reported_prefix', left(v_widevine, 12)
        ),
        p_user
      );
    END IF;
  END IF;

  UPDATE public.managed_device
     SET device_model = coalesce(v_model, device_model),
         android_version = coalesce(v_android, android_version),
         app_version = coalesce(v_app_ver, app_version),
         is_device_owner = coalesce(v_is_owner, is_device_owner),
         frp_enabled = coalesce(v_frp, frp_enabled)
   WHERE id = d.id;

  IF v_is_owner IS FALSE THEN
    PERFORM public.emit_device_event(
      d.id,
      'device_owner_absent',
      jsonb_build_object('app_version', v_app_ver),
      p_user
    );
  END IF;

  v_report_res := public.record_device_report(d.id, p_report);

  RETURN jsonb_build_object(
    'matched', true,
    'managed_device_id', d.id,
    'contract_id', d.contract_id,
    'state', v_report_res ->> 'state',
    'hard_violations', coalesce(v_report_res -> 'hard_violations', '[]'::jsonb),
    'soft_violations', coalesce(v_report_res -> 'soft_violations', '[]'::jsonb)
  );
END;
$$;

-- Pre-login lock check by hardware identifier (Widevine ID hash and/or IMEI).
-- Returns ONLY contract lock metadata (no PII) so a wiped + manually reinstalled APK
-- immediately enforces the contract lock screen.
CREATE OR REPLACE FUNCTION public.lookup_device_lock_by_hardware(
  p_widevine_id_hash text DEFAULT NULL,
  p_imei text DEFAULT NULL
)
RETURNS jsonb
LANGUAGE plpgsql
STABLE
SECURITY DEFINER
SET search_path = ''
AS $$
DECLARE
  v_widevine text := nullif(trim(coalesce(p_widevine_id_hash, '')), '');
  v_imei text := nullif(trim(coalesce(p_imei, '')), '');
  r record;
BEGIN
  IF v_widevine IS NULL AND v_imei IS NULL THEN
    RETURN jsonb_build_object('matched', false);
  END IF;

  SELECT
    md.contract_id,
    lc.contract_number,
    lc.status AS contract_status,
    lc.terms_snapshot ->> 'device' AS device_name,
    md.imei,
    md.lock_state,
    md.lock_reason,
    md.lock_provider
  INTO r
  FROM public.managed_device AS md
  JOIN public.loan_contract AS lc ON lc.id = md.contract_id
  WHERE md.lock_state <> 'released'
    AND lc.status <> 'closed'
    AND (
      (v_widevine IS NOT NULL AND md.widevine_id_hash = v_widevine)
      OR (v_imei IS NOT NULL AND md.imei = v_imei)
    )
  ORDER BY
    CASE WHEN md.lock_state = 'locked' THEN 0 ELSE 1 END,
    md.created_at DESC
  LIMIT 1;

  IF NOT FOUND THEN
    RETURN jsonb_build_object('matched', false);
  END IF;

  RETURN jsonb_build_object(
    'matched', true,
    'contract_id', r.contract_id,
    'contract_number', r.contract_number,
    'device_name', r.device_name,
    'imei_masked', CASE
      WHEN length(coalesce(r.imei, '')) > 8 THEN left(r.imei, 4) || ' ••••• ' || right(r.imei, 4)
      ELSE r.imei
    END,
    'device_state', r.lock_state,
    'lock_reason', r.lock_reason,
    'lock_provider', r.lock_provider,
    'overdue_days', public.device_overdue_days(r.contract_id),
    'penalty_outstanding_usd', public.penalty_outstanding(r.contract_id),
    'total_outstanding_usd', public.contract_outstanding(r.contract_id)
  );
END;
$$;

REVOKE EXECUTE ON FUNCTION public.submit_client_device_report(uuid, jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.submit_client_device_report(uuid, jsonb) TO service_role;

REVOKE EXECUTE ON FUNCTION public.lookup_device_lock_by_hardware(text, text) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.lookup_device_lock_by_hardware(text, text) TO service_role;
