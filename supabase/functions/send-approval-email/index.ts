import { serve } from "https://deno.land/std@0.190.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const RESEND_API_KEY  = Deno.env.get("RESEND_API_KEY");
const SUPABASE_URL    = Deno.env.get("SUPABASE_URL")!;
const SUPABASE_SERVICE_ROLE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const ADMIN_EMAIL     = "jeelpatel0362@gmail.com";

serve(async (req) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: { "Access-Control-Allow-Origin": "*" } });
  }

  try {
    const payload = await req.json();
    const { type, record } = payload;

    // Only process new user signups
    if (type !== "INSERT") {
      return new Response(JSON.stringify({ message: "Skipping non-INSERT event" }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }

    const { id: userId, full_name, email, mobile_number, created_at } = record;

    // Fetch the approval_token using the service role key
    const supabase = createClient(SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY);
    const { data: userRow, error } = await supabase
      .from("users")
      .select("approval_token")
      .eq("id", userId)
      .single();

    if (error || !userRow) {
      throw new Error(`Could not fetch approval_token: ${error?.message}`);
    }

    const token = userRow.approval_token;

    // Build one-click action URLs pointing to the handle-approval function
    const baseUrl = `${SUPABASE_URL}/functions/v1`;
    const approveUrl  = `${baseUrl}/handle-approval?token=${token}&action=approved`;
    const deactivateUrl = `${baseUrl}/handle-approval?token=${token}&action=inactive`;

    const registeredAt = new Date(created_at).toLocaleString("en-IN", {
      timeZone: "Asia/Kolkata",
      dateStyle: "long",
      timeStyle: "short",
    });

    const emailHtml = `
<!DOCTYPE html>
<html>
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
</head>
<body style="margin:0; padding:0; background-color:#f4f4f7; font-family: 'Segoe UI', Arial, sans-serif;">
  <table width="100%" cellpadding="0" cellspacing="0" style="background-color:#f4f4f7; padding: 40px 20px;">
    <tr>
      <td align="center">
        <table width="600" cellpadding="0" cellspacing="0" style="background-color:#ffffff; border-radius:12px; overflow:hidden; box-shadow:0 4px 24px rgba(0,0,0,0.08);">
          
          <!-- Header -->
          <tr>
            <td style="background: linear-gradient(135deg, #7F3DFF 0%, #C850C0 100%); padding: 32px 40px;">
              <h1 style="color:#ffffff; margin:0; font-size:22px; font-weight:700; letter-spacing:0.5px;">
                🔔 New Account Registration
              </h1>
              <p style="color:rgba(255,255,255,0.85); margin:8px 0 0; font-size:14px;">
                Funkerzzz Garba Group — Admin Notification
              </p>
            </td>
          </tr>

          <!-- Body -->
          <tr>
            <td style="padding: 36px 40px;">
              <p style="color:#333; font-size:16px; margin:0 0 24px;">
                A new user has registered and is awaiting your approval.
              </p>

              <!-- User Details Card -->
              <table width="100%" cellpadding="0" cellspacing="0" style="background:#f8f7ff; border-radius:8px; border:1px solid #e8e3ff; margin-bottom:32px;">
                <tr>
                  <td style="padding:14px 20px; border-bottom:1px solid #e8e3ff;">
                    <span style="color:#888; font-size:12px; text-transform:uppercase; letter-spacing:0.5px;">Full Name</span><br/>
                    <strong style="color:#1a1a2e; font-size:15px;">${full_name}</strong>
                  </td>
                </tr>
                <tr>
                  <td style="padding:14px 20px; border-bottom:1px solid #e8e3ff;">
                    <span style="color:#888; font-size:12px; text-transform:uppercase; letter-spacing:0.5px;">Email Address</span><br/>
                    <strong style="color:#1a1a2e; font-size:15px;">${email}</strong>
                  </td>
                </tr>
                <tr>
                  <td style="padding:14px 20px; border-bottom:1px solid #e8e3ff;">
                    <span style="color:#888; font-size:12px; text-transform:uppercase; letter-spacing:0.5px;">Mobile Number</span><br/>
                    <strong style="color:#1a1a2e; font-size:15px;">${mobile_number || "Not provided"}</strong>
                  </td>
                </tr>
                <tr>
                  <td style="padding:14px 20px;">
                    <span style="color:#888; font-size:12px; text-transform:uppercase; letter-spacing:0.5px;">Registered At (IST)</span><br/>
                    <strong style="color:#1a1a2e; font-size:15px;">${registeredAt}</strong>
                  </td>
                </tr>
              </table>

              <!-- Action Buttons -->
              <p style="color:#555; font-size:14px; margin:0 0 20px;">
                Click one of the buttons below to take action on this account:
              </p>
              <table width="100%" cellpadding="0" cellspacing="0">
                <tr>
                  <td width="48%" align="center">
                    <a href="${approveUrl}"
                       style="display:block; background:linear-gradient(135deg, #00b09b, #43e97b); color:#ffffff; text-decoration:none; padding:14px 24px; border-radius:8px; font-size:16px; font-weight:700; text-align:center;">
                      ✅ Approve Account
                    </a>
                  </td>
                  <td width="4%"></td>
                  <td width="48%" align="center">
                    <a href="${deactivateUrl}"
                       style="display:block; background:linear-gradient(135deg, #f85032, #e73827); color:#ffffff; text-decoration:none; padding:14px 24px; border-radius:8px; font-size:16px; font-weight:700; text-align:center;">
                      🚫 Deactivate Account
                    </a>
                  </td>
                </tr>
              </table>

              <p style="color:#aaa; font-size:12px; margin:32px 0 0; text-align:center;">
                These links are unique and tied to this registration. Each link can only change this specific user's status.
              </p>
            </td>
          </tr>

          <!-- Footer -->
          <tr>
            <td style="background:#f8f7ff; padding:20px 40px; text-align:center; border-top:1px solid #eee;">
              <p style="color:#aaa; font-size:12px; margin:0;">
                Funkerzzz Garba Group &bull; Admin Panel Notification
              </p>
            </td>
          </tr>

        </table>
      </td>
    </tr>
  </table>
</body>
</html>`;

    const response = await fetch("https://api.resend.com/emails", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Authorization": `Bearer ${RESEND_API_KEY}`,
      },
      body: JSON.stringify({
        from: "Funkerzzz Garba Group <onboarding@resend.dev>",
        to: [ADMIN_EMAIL],
        subject: `🔔 New Registration: ${full_name} — Action Required`,
        html: emailHtml,
      }),
    });

    const result = await response.json();
    return new Response(JSON.stringify(result), {
      status: response.status,
      headers: { "Content-Type": "application/json", "Access-Control-Allow-Origin": "*" },
    });
  } catch (error) {
    return new Response(JSON.stringify({ error: error.message }), {
      status: 500,
      headers: { "Content-Type": "application/json", "Access-Control-Allow-Origin": "*" },
    });
  }
});
