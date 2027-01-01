import { cookies } from "next/headers";

/**
 * The signed-in user's API token, kept in a cookie that browser scripts cannot read. The dashboard
 * holds no session state of its own: the API decides on every request whether the token is valid.
 */
export const SESSION_COOKIE = "opspilot_session";

export async function sessionToken(): Promise<string | undefined> {
  return (await cookies()).get(SESSION_COOKIE)?.value;
}

/** Only callable from Server Actions, because cookies cannot be set while rendering. */
export async function startSession(token: string, expiresAt: string): Promise<void> {
  (await cookies()).set(SESSION_COOKIE, token, {
    httpOnly: true,
    sameSite: "lax",
    // Browsers accept secure cookies on http://localhost. Any other plain-HTTP address needs the opt-out.
    secure: process.env.OPSPILOT_COOKIE_SECURE !== "false",
    path: "/",
    expires: new Date(expiresAt),
  });
}

export async function endSession(): Promise<void> {
  (await cookies()).delete(SESSION_COOKIE);
}

/** Accepts only paths inside this dashboard, so a crafted link cannot redirect to another site. */
export function safeReturnPath(value: string | null | undefined): string {
  const base = "https://dashboard.invalid";
  if (!value || !value.startsWith("/") || !URL.canParse(value, base)) return "/incidents";
  const url = new URL(value, base);
  // URL parsing normalises tricks such as "//evil.example", "/\evil.example" and embedded tabs.
  return url.origin === base && url.pathname !== "/login" ? `${url.pathname}${url.search}` : "/incidents";
}
