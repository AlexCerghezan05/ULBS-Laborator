import { describe, expect, it } from 'vitest';
import { canManageUsers, checkNewUser, checkPasswordChange, passwordError, userStatus } from './users';

describe('passwordError (D-067, aceeași regulă ca serverul)', () => {
  it('needs at least 12 characters', () => {
    expect(passwordError('12345678901')).toBe('Parola are cel puțin 12 caractere.');
    expect(passwordError('123456789012')).toBeNull();
  });
  it('counts characters, not bytes, for the minimum', () => {
    expect(passwordError('ăăăăăăăăăăăă')).toBeNull();
  });
  it('allows at most 72 bytes in UTF-8', () => {
    expect(passwordError('a'.repeat(72))).toBeNull();
    expect(passwordError('ă'.repeat(37))).toBe('Parola e prea lungă: cel mult 72 de caractere fără diacritice.');
  });
});

describe('checkNewUser', () => {
  const ok = { fullName: 'Elena Vasile', username: 'elena.v', role: 'CONTABIL' as const, password: 'parola-noua-12', confirm: 'parola-noua-12' };
  it('accepts a valid account', () => {
    expect(checkNewUser(ok)).toEqual({});
  });
  it('names every wrong field', () => {
    const e = checkNewUser({ fullName: ' ', username: 'cu spatiu', role: 'OPERATOR', password: 'scurta', confirm: 'alta' });
    expect(Object.keys(e)).toEqual(['fullName', 'username', 'password', 'confirm']);
  });
  it('checks that the two passwords match', () => {
    expect(checkNewUser({ ...ok, confirm: 'parola-noua-13' })).toEqual({ confirm: 'Parolele nu coincid.' });
  });
  it('uses the username format of D-046', () => {
    expect(checkNewUser({ ...ok, username: 'a'.repeat(65) }).username).toBeDefined();
    expect(checkNewUser({ ...ok, username: 'Ion_Pop-2.x' })).toEqual({});
  });
});

describe('checkPasswordChange', () => {
  it('needs the current password, a valid new one and the confirmation', () => {
    expect(checkPasswordChange({ current: '', next: 'scurta', confirm: 'x' })).toEqual({
      current: 'Introduceți parola actuală.',
      next: 'Parola are cel puțin 12 caractere.',
      confirm: 'Parolele nu coincid.',
    });
    expect(checkPasswordChange({ current: 'veche', next: 'parola-noua-12', confirm: 'parola-noua-12' })).toEqual({});
  });
});

describe('canManageUsers (D-012, D-066)', () => {
  it('is only for Admin', () => {
    expect(canManageUsers('ADMIN')).toBe(true);
    expect(canManageUsers('OPERATOR')).toBe(false);
    expect(canManageUsers('CONTABIL')).toBe(false);
    expect(canManageUsers(undefined)).toBe(false);
  });
});

describe('userStatus', () => {
  it('shows inactive first, then the lock time in Romania, then active', () => {
    expect(userStatus({ active: false, lockedUntil: '2026-12-01T12:35:00Z' })).toEqual({ kind: 'inactive', label: 'Inactiv' });
    expect(userStatus({ active: true, lockedUntil: '2026-12-01T12:35:00Z' })).toEqual({ kind: 'locked', label: 'Blocat până la 14:35' });
    expect(userStatus({ active: true, lockedUntil: null })).toEqual({ kind: 'active', label: 'Activ' });
  });
});
