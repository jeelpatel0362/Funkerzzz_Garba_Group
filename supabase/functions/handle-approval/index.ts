import { serve } from "https://deno.land/std@0.190.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const SUPABASE_URL             = Deno.env.get("SUPABASE_URL")!;
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;

serve(async (req) => {
  const url    = new URL(req.url);
  const token  = url.searchParams.get("token");
  const action = url.searchParams.get("action"); // 'approved' | 'inactive'

  const html = (title: string, icon: string, color: string, message: string, sub: string) => `
<!DOCTYPE html>
<html>
<head>
  <meta charset="UTF-8"/>
  <meta name="viewport" content="width=device-width,initial-scale=1.0"/>
  <title>${title}</title>
  <style>
    body { margin:0; font-family:'Segoe UI',Arial,sans-serif; background:#f4f4f7; display:flex; align-items:center; justify-content:center; min-height:100vh; }
    .card { background:#fff; border-radius:16px; box-shadow:0 8px 32px rgba(0,0,0,0.10); padding:48px 40px; max-width:420px; text-align:center; }
    .icon { font-size:64px; margin-bottom:16px; }
    h1 { color:${color}; margin:0 0 12px; font-size:24px; }
    p { color:#555; font-size:15px; line-height:1.6; margin:0 0 8px; }
    small { color:#aaa; font-size:12px; }
  </style>
</head>
<body>
  <div class="card">
    <div class="icon">${icon}</div>
    <h1>${title}</h1>
    <p>${message}</p>
    <small>${sub}</small>
  </div>
</body>
</html>`;

  if (!token || !action || !["approved", "inactive"].includes(action)) {
    return new Response(
      html("Invalid Request", "⚠️", "#f59e0b", "This link is invalid or malformed.", "Please contact the developer."),
      { status: 400, headers: { "Content-Type": "text/html" } }
    );
  }

  try {
    const supabase = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY);

    // Verify the token and get user details
    const { data: user, error: fetchError } = await supabase
      .from("users")
      .select("id, full_name, email, approval_status")
      .eq("approval_token", token)
      .single();

    if (fetchError || !user) {
      return new Response(
        html("Link Expired", "🔗", "#ef4444", "This approval link is no longer valid.", "The user may have already been processed."),
        { status: 404, headers: { "Content-Type": "text/html" } }
      );
    }

    // Prevent re-processing an already actioned account
    if (user.approval_status === action) {
      const alreadyMsg = action === "approved"
        ? `${user.full_name}'s account is already approved.`
        : `${user.full_name}'s account is already deactivated.`;
      return new Response(
        html("Already Done", "ℹ️", "#6366f1", alreadyMsg, "No changes were made."),
        { status: 200, headers: { "Content-Type": "text/html" } }
      );
    }

    // Update the approval status
    const { error: updateError } = await supabase
      .from("users")
      .update({ approval_status: action })
      .eq("approval_token", token);

    if (updateError) throw updateError;

    // Rotate the token so the link cannot be reused
    await supabase
      .from("users")
      .update({ approval_token: crypto.randomUUID() })
      .eq("id", user.id);

    if (action === "approved") {
      return new Response(
        html(
          "Account Approved ✅",
          "✅",
          "#10b981",
          `<strong>${user.full_name}</strong> (${user.email}) has been <strong>approved</strong> and can now log in to the app.`,
          "You can close this tab."
        ),
        { status: 200, headers: { "Content-Type": "text/html" } }
      );
    } else {
      return new Response(
        html(
          "Account Deactivated 🚫",
          "🚫",
          "#ef4444",
          `<strong>${user.full_name}</strong> (${user.email}) has been <strong>deactivated</strong>. They will not be able to log in.`,
          "You can close this tab."
        ),
        { status: 200, headers: { "Content-Type": "text/html" } }
      );
    }

  } catch (err) {
    return new Response(
      html("Server Error", "❌", "#ef4444", "Something went wrong processing this request.", err.message),
      { status: 500, headers: { "Content-Type": "text/html" } }
    );
  }
});
