#!/usr/bin/env node
// Creates .env from .env.example and fills blank passwords and tokens with random values.
//
//   node scripts/setup-env.mjs
//
// Safe to run again: values that are already set in .env are never changed, only missing ones are
// added. Values are not printed; read them from .env. No dependencies.
import { randomBytes } from "node:crypto";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.join(path.dirname(fileURLToPath(import.meta.url)), "..");
const target = path.join(root, ".env");

/** Settings that must have a value and can be generated. An API key can not. */
const GENERATED = /_(PASSWORD|TOKEN)$/;
// Letters and digits only: safe in shells, URLs and Oracle passwords, which must start with a letter.
const secret = (name) => `Op1${randomBytes(name.endsWith("_TOKEN") ? 32 : 13).toString("hex")}`;

const setting = (line) => line.match(/^([A-Z][A-Z0-9_]*)=(.*)$/);
const parse = (text) => new Map(text.split(/\r?\n/).map(setting).filter(Boolean).map((match) => [match[1], match[2].trim()]));

const template = readFileSync(path.join(root, ".env.example"), "utf8");
const current = existsSync(target) ? parse(readFileSync(target, "utf8")) : new Map();
const generated = [];

const lines = template.split(/\r?\n/).map((line) => {
  const match = setting(line);
  if (!match) return line;
  const [, name, example] = match;
  let value = current.get(name) || example.trim();
  if (!value && GENERATED.test(name)) {
    value = secret(name);
    generated.push(name);
  }
  current.delete(name);
  return `${name}=${value}`;
});
// Keep settings the user added that the template does not know.
for (const [name, value] of current) lines.push(`${name}=${value}`);

writeFileSync(target, `${lines.join("\n").trimEnd()}\n`, { mode: 0o600 });
console.log(generated.length ? `.env updated; generated ${generated.join(", ")}` : ".env is already complete");
