import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, x-ledger-session",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Content-Type": "application/json; charset=utf-8"
};
const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";

async function sha256(value: string) {
  const bytes = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return Array.from(new Uint8Array(bytes), b => b.toString(16).padStart(2, "0")).join("");
}
function response(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: cors });
}
function newToken() {
  const bytes = crypto.getRandomValues(new Uint8Array(32));
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (!["GET", "POST"].includes(req.method)) return response({ error: "Method not allowed" }, 405);
  if (!supabaseUrl || !serviceKey) return response({ error: "Server configuration incomplete" }, 500);
  const db = createClient(supabaseUrl, serviceKey, { auth: { persistSession: false, autoRefreshToken: false } });

  let body: any = {};
  if (req.method === "POST") {
    try { body = await req.json(); } catch { return response({ error: "Invalid JSON" }, 400); }
  }

  if (req.method === "POST" && body.action === "authorize") {
    const supplied = typeof body.access_code === "string" ? body.access_code : "";
    if (supplied.length < 32 || supplied.length > 256) return response({ error: "رمز الوصول غير صحيح" }, 401);
    const suppliedHash = await sha256(supplied);
    const { data: access, error: accessError } = await db.from("ledger_access").select("token_hash").limit(1).maybeSingle();
    if (accessError || !access?.token_hash || suppliedHash !== access.token_hash) {
      return response({ error: "رمز الوصول غير صحيح" }, 401);
    }
    const token = newToken();
    const tokenHash = await sha256(token);
    const expiresAt = new Date(Date.now() + 30 * 24 * 60 * 60 * 1000).toISOString();
    const { error } = await db.from("ledger_device_sessions").insert({ token_hash: tokenHash, expires_at: expiresAt });
    if (error) return response({ error: "تعذر حفظ صلاحية هذا الجهاز" }, 500);
    await db.from("ledger_device_sessions").delete().lt("expires_at", new Date().toISOString());
    return response({ session_token: token, expires_at: expiresAt });
  }

  const session = req.headers.get("x-ledger-session") ?? "";
  if (session.length < 32 || session.length > 256) return response({ error: "يلزم إدخال رمز الوصول لهذا الجهاز" }, 401);
  const tokenHash = await sha256(session);
  const { data: validSession, error: sessionError } = await db.from("ledger_device_sessions")
    .select("token_hash").eq("token_hash", tokenHash)
    .gt("expires_at", new Date().toISOString()).maybeSingle();
  if (sessionError || !validSession) return response({ error: "انتهت صلاحية هذا الجهاز. أدخل رمز الوصول مجدداً." }, 401);

  if (req.method === "POST" && body.action === "favorite") {
    const accountKey = typeof body.account_key === "string" ? body.account_key : "";
    if (!accountKey || accountKey.length > 300 || typeof body.is_favorite !== "boolean") {
      return response({ error: "بيانات المفضلة غير صالحة" }, 400);
    }
    const { error } = await db.rpc("ledger_set_favorite", {
      p_account_key: accountKey,
      p_is_favorite: body.is_favorite
    });
    if (error) return response({ error: "تعذر تحديث المفضلة" }, 500);
    return response({ success: true });
  }

  if (req.method === "GET") {
    const [a, p] = await Promise.all([
      db.from("ledger_shared_accounts").select("account_key,account_number,customer_name,balance,currency,imported_on,previous_balance,changed_since_previous,change_amount,changed_on").order("customer_name"),
      db.from("ledger_shared_preferences").select("account_key,is_favorite,is_blocked")
    ]);
    if (a.error || p.error) return response({ error: "تعذر تحميل البيانات" }, 500);
    return response({ accounts: a.data ?? [], preferences: p.data ?? [] });
  }

  if (!Array.isArray(body.accounts) || !Array.isArray(body.preferences) || body.accounts.length > 10000 || body.preferences.length > 20000) {
    return response({ error: "حجم البيانات أو بنيتها غير صالح" }, 400);
  }
  const seenKeys = new Set<string>();
  for (const account of body.accounts) {
    if (!account || typeof account.customer_name !== "string" || !account.customer_name.trim() ||
        (account.balance !== null && account.balance !== undefined && !Number.isFinite(Number(account.balance))) ||
        !/^[A-Z]{3}$/.test(account.currency || "YER") ||
        typeof account.account_key !== "string" || !account.account_key.trim() || account.account_key.length > 300) {
      return response({ error: "يوجد سجل حساب غير صالح" }, 400);
    }
    if (seenKeys.has(account.account_key)) return response({ error: "يوجد حساب مكرر في الملف: " + account.account_key }, 400);
    seenKeys.add(account.account_key);
  }
  for (const p of body.preferences) {
    if (!p || typeof p.account_key !== "string" || p.account_key.length > 300) return response({ error: "يوجد تفضيل غير صالح" }, 400);
  }
  const date = typeof body.imported_on === "string" && /^\d{4}-\d{2}-\d{2}$/.test(body.imported_on)
    ? body.imported_on : new Date().toISOString().slice(0, 10);

  const existingByKey = new Map<string, any>();
  const incomingKeys = body.accounts.map((account: any) => account.account_key);
  for (let i = 0; i < incomingKeys.length; i += 300) {
    const chunk = incomingKeys.slice(i, i + 300);
    const { data: existingRows, error: lookupError } = await db.from("ledger_shared_accounts")
      .select("account_key,customer_name,balance,currency").in("account_key", chunk);
    if (lookupError) return response({ error: "تعذر مقارنة الحسابات الحالية" }, 500);
    for (const row of existingRows ?? []) existingByKey.set(row.account_key, row);
  }
  let addedCount = 0;
  let changedCount = 0;
  for (const account of body.accounts) {
    const old = existingByKey.get(account.account_key);
    if (!old) addedCount++;
    else {
      const balanceDiff = old.balance == null
        ? account.balance != null
        : account.balance == null || Number(old.balance) !== Number(account.balance);
      if (balanceDiff || old.customer_name !== account.customer_name || old.currency !== (account.currency || "YER")) changedCount++;
    }
  }

  const { error } = await db.rpc("ledger_replace_snapshot", {
    p_accounts: body.accounts, p_preferences: body.preferences, p_imported_on: date
  });
  if (error) return response({ error: "تعذرت مزامنة البيانات" }, 500);

  const sourceFile = typeof body.source_file === "string" && body.source_file.trim()
    ? body.source_file.trim().slice(0, 255) : "مزامنة من التطبيق";
  const missingBalances = body.accounts.filter((account: any) => account.balance === null || account.balance === undefined).length;
  const { error: auditError } = await db.from("ledger_import_batches").insert({
    source_file: sourceFile,
    imported_on: date,
    total_accounts: body.accounts.length,
    missing_balances: missingBalances
  });
  if (auditError) return response({ error: "تمت مزامنة الحسابات لكن تعذر تسجيل سجل الاستيراد" }, 500);
  return response({ success: true, count: body.accounts.length, added_count: addedCount, changed_count: changedCount, unchanged_count: body.accounts.length - addedCount - changedCount, imported_on: date, source_file: sourceFile, missing_balances: missingBalances });
});