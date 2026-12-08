// Pre-login hardware lock check for CTM Client devices.
// Allows recognizing a financed phone by its persistent Widevine ID hash or IMEI
// even after a factory reset and manual APK reinstall.
import { corsHeaders, HttpError, json } from "../_shared/cors.ts";
import { serviceClient } from "../_shared/clients.ts";

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });

  try {
    if (req.method !== "POST") throw new HttpError(405, "POST only");

    const body = await req.json().catch(() => null);
    if (!body || typeof body !== "object") throw new HttpError(400, "JSON body is required");

    const widevine = typeof body.widevine_id_hash === "string" ? body.widevine_id_hash.trim() : "";
    const imei = typeof body.imei === "string" ? body.imei.trim() : "";

    if (!widevine && !imei) {
      return json({ matched: false });
    }

    const svc = serviceClient();
    const { data, error } = await svc.rpc("lookup_device_lock_by_hardware", {
      p_widevine_id_hash: widevine || null,
      p_imei: imei || null,
    });

    if (error) throw new HttpError(400, error.message);
    return json(data ?? { matched: false });
  } catch (e) {
    if (e instanceof HttpError) return json({ error: e.message }, e.status);
    console.error(e);
    return json({ error: "internal error" }, 500);
  }
});
