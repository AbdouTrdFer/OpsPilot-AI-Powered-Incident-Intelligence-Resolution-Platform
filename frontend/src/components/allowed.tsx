import type { ReactNode } from "react";
import type { Role } from "@/lib/types";
import { allows, currentUser } from "@/lib/user";

/** Renders its children for users with at least the given role. Needs a Suspense boundary above it. */
export async function Allowed({ role, children, otherwise = null }: { role: Role; children: ReactNode; otherwise?: ReactNode }) {
  return allows(await currentUser(), role) ? children : otherwise;
}
