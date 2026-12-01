// Ecranul Utilizatori (DS-p21-users, D-066) și „Parola mea” (D-067): verificările din formular,
// aceleași ca pe server (C-001), și starea unui cont pentru listă. Serverul verifică oricum tot.
import type { Role } from './api';

export const PASSWORD_MIN_CHARS = 12;
export const PASSWORD_MAX_BYTES = 72;
const USERNAME = /^[A-Za-z0-9._-]{1,64}$/;

export const ROLE_LABEL: Record<Role, string> = { ADMIN: 'Admin', OPERATOR: 'Operator', CONTABIL: 'Contabil' };
export const ROLES: Role[] = ['ADMIN', 'OPERATOR', 'CONTABIL'];

export const canManageUsers = (role: Role | undefined): boolean => role === 'ADMIN';

/** D-067: cel puțin 12 caractere, cel mult 72 de octeți în UTF-8 (limita BCrypt). */
export function passwordError(pw: string): string | null {
  if ([...pw].length < PASSWORD_MIN_CHARS) return `Parola are cel puțin ${PASSWORD_MIN_CHARS} caractere.`;
  if (new TextEncoder().encode(pw).length > PASSWORD_MAX_BYTES) return 'Parola e prea lungă: cel mult 72 de caractere fără diacritice.';
  return null;
}

export type NewUserForm = { fullName: string; username: string; role: Role; password: string; confirm: string };
export type Errors<K extends string> = Partial<Record<K, string>>;

export const USERNAME_TAKEN = (u: string) => `Numele de utilizator „${u}” există deja. Alegeți altul.`;

export function checkNewUser(v: NewUserForm): Errors<keyof NewUserForm> {
  const e: Errors<keyof NewUserForm> = {};
  if (!v.fullName.trim()) e.fullName = 'Scrieți numele afișat.';
  else if (v.fullName.trim().length > 200) e.fullName = 'Numele afișat are cel mult 200 de caractere.';
  if (!USERNAME.test(v.username)) e.username = 'Folosiți 1–64 de litere, cifre, „.”, „_” sau „-”, fără spații.';
  const pw = passwordError(v.password);
  if (pw) e.password = pw;
  if (v.confirm !== v.password) e.confirm = 'Parolele nu coincid.';
  return e;
}

export type PasswordChangeForm = { current: string; next: string; confirm: string };

export function checkPasswordChange(v: PasswordChangeForm): Errors<keyof PasswordChangeForm> {
  const e: Errors<keyof PasswordChangeForm> = {};
  if (!v.current) e.current = 'Introduceți parola actuală.';
  const pw = passwordError(v.next);
  if (pw) e.next = pw;
  if (v.confirm !== v.next) e.confirm = 'Parolele nu coincid.';
  return e;
}

/** Ora în România („14:35”), pentru blocare. */
function time(iso: string): string {
  return new Intl.DateTimeFormat('en-GB', { timeZone: 'Europe/Bucharest', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
    .format(new Date(iso));
}

export type UserStatus = { kind: 'active' | 'inactive' | 'locked'; label: string };

/** Starea scrisă, nu doar colorată: un cont inactiv e „Inactiv” chiar dacă e și blocat. */
export function userStatus(u: { active: boolean; lockedUntil: string | null }): UserStatus {
  if (!u.active) return { kind: 'inactive', label: 'Inactiv' };
  if (u.lockedUntil) return { kind: 'locked', label: `Blocat până la ${time(u.lockedUntil)}` };
  return { kind: 'active', label: 'Activ' };
}
