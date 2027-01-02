import { redirect } from "next/navigation";
import { cache } from "react";
import { api, ApiError } from "./api";
import type { Role, User } from "./types";

export const SESSION_ENDED_PATH = "/login?ended=1";

/**
 * The signed-in user, read once per request. Redirects to the sign-in page when the session has
 * ended. Returns null when the API cannot answer: pages then show their own outage message.
 */
export const currentUser = cache(async (): Promise<User | null> => {
  try {
    return await api.me();
  } catch (error) {
    if (!(error instanceof ApiError && error.status === 401)) return null;
  }
  redirect(SESSION_ENDED_PATH);
});

const RANK: Record<Role, number> = { VIEWER: 0, RESPONDER: 1, ADMIN: 2 };

/**
 * Whether to offer a control. This is about showing people what they can use, not about security:
 * the API checks the role on every request. An unknown user (API outage) therefore sees everything.
 */
export function allows(user: User | null, role: Role): boolean {
  return user === null || RANK[user.role] >= RANK[role];
}
