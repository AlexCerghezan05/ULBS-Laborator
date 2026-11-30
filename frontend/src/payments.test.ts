import { describe, expect, it } from 'vitest';
import { ApiError } from './api';
import { PAY_MSG, paymentError, validatePayment } from './paymentForm';

const ctx = { remaining: 210, issueDate: '2026-11-28', today: '2026-11-30' };

describe('payment form (DS-p21-payments, D-058)', () => {
  it('accepts up to the remaining balance, with a comma or a dot', () => {
    expect(validatePayment({ amount: '210,00', paidOn: '2026-11-30', method: 'NUMERAR' }, ctx)).toEqual({});
    expect(validatePayment({ amount: '0.01', paidOn: '2026-11-28', method: 'TRANSFER' }, ctx)).toEqual({});
  });

  it('names the wrong amount and date', () => {
    expect(validatePayment({ amount: '210.01', paidOn: '2026-11-30', method: 'NUMERAR' }, ctx)).toEqual({ amount: PAY_MSG.over('210.00') });
    expect(validatePayment({ amount: '0', paidOn: '2026-11-30', method: 'NUMERAR' }, ctx)).toEqual({ amount: PAY_MSG.amount });
    expect(validatePayment({ amount: '1.005', paidOn: '2026-11-30', method: 'NUMERAR' }, ctx)).toEqual({ amount: PAY_MSG.amount });
    expect(validatePayment({ amount: '10', paidOn: '2026-12-01', method: 'NUMERAR' }, ctx)).toEqual({ paidOn: PAY_MSG.future('2026-11-30') });
    expect(validatePayment({ amount: '10', paidOn: '2026-11-27', method: 'NUMERAR' }, ctx)).toEqual({ paidOn: PAY_MSG.beforeIssue('2026-11-28') });
    expect(validatePayment({ amount: '10', paidOn: '', method: 'NUMERAR' }, ctx)).toEqual({ paidOn: PAY_MSG.paidOn });
  });

  it('turns server errors into a field or a message', () => {
    expect(paymentError(new ApiError(422, 'PAYMENT_EXCEEDS_BALANCE'), ctx)).toEqual({ amount: PAY_MSG.over('210.00') });
    expect(paymentError(new ApiError(422, 'VALIDATION', { field: 'paidOn' }), ctx)).toEqual({ paidOn: PAY_MSG.paidOn });
    expect(paymentError(new ApiError(409, 'RECEIPT_SERIES_MISSING'), ctx)).toEqual({ failure: PAY_MSG.noReceiptSeries });
    expect(paymentError(new TypeError('network'), ctx)).toEqual({ failure: PAY_MSG.server });
  });
});
