import { describe, expect, it } from 'vitest';
import { ApiError } from './api';
import { date, money } from './format';
import { REMINDER_MSG, emailPreview, reminderError, sentAt, sentBy } from './reminders';

describe('reminders (DS-p21-invoice-view, D-072)', () => {
  it('maps a refusal to its reason and a failed send to the red banner', () => {
    expect(reminderError(new ApiError(409, 'EMAIL_NOT_CONFIGURED'))).toEqual({ reason: 'EMAIL_NOT_CONFIGURED' });
    expect(reminderError(new ApiError(409, 'NO_CLIENT_EMAIL'))).toEqual({ reason: 'NO_CLIENT_EMAIL' });
    expect(reminderError(new ApiError(409, 'NOT_PAYABLE'))).toEqual({ reason: 'NOT_PAYABLE' });
    expect(reminderError(new ApiError(409, 'ALREADY_SENT_TODAY'))).toEqual({ reason: 'ALREADY_SENT_TODAY' });
    expect(reminderError(new ApiError(502, 'EMAIL_SEND_FAILED'))).toEqual({ failure: REMINDER_MSG.sendFailed });
    expect(reminderError(new TypeError('network'))).toEqual({ failure: REMINDER_MSG.server });
  });

  it('shows the time in Romania and who sent it', () => {
    expect(sentAt('2026-12-01T08:42:05Z')).toBe('01.12.2026 10:42');
    expect(sentBy({ id: 1, sentAt: '', recipient: 'a@b.ro', kind: 'AUTO', sentBy: null, status: 'OK', error: null })).toBe('Automat');
    expect(sentBy({ id: 2, sentAt: '', recipient: 'a@b.ro', kind: 'MANUAL', sentBy: 'Ion Ionescu', status: 'OK', error: null }))
      .toBe('Manual · Ion Ionescu');
  });

  it('previews the same email as the server, in the invoice currency', () => {
    const lei = emailPreview({ number: 'Aa0069', issueDate: '2026-11-20', dueDate: '2026-11-21', remaining: 360, currency: 'RON',
      supplier: 'FURNIZOR EXEMPLU S.R.L.' }, date, money);
    expect(lei.subject).toBe('Reminder de plată: factura Aa0069 din 20.11.2026');
    expect(lei.body).toBe('Bună ziua,\n\nVă reamintim că factura Aa0069 din 20.11.2026, cu termenul de plată 21.11.2026, '
      + 'are un rest de plată de 360.00 Lei.\n\nGăsiți factura atașată. Dacă ați plătit deja, vă rugăm să ignorați acest mesaj.\n\n'
      + 'Cu stimă,\nFURNIZOR EXEMPLU S.R.L.\n');
    expect(emailPreview({ number: 'Aa0072', issueDate: '2026-11-30', dueDate: '2026-11-30', remaining: 180, currency: 'EUR', supplier: 'F' },
      date, money).body).toContain('are un rest de plată de 180.00 EUR.');
  });
});
