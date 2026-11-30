import { describe, expect, it } from 'vitest';
import { currencyLabel, date, dateTime, decimal, decimalPlaces, money, price, rate } from './format';

describe('format', () => {
  it('writes amounts with a dot and 2 decimals, as on the SmartBill PDF', () => {
    expect(money(360)).toBe('360.00');
    expect(money(-1.4)).toBe('-1.40');
    expect(money(12.8)).toBe('12.80');
    expect(money(-0)).toBe('0.00');
  });

  it('keeps up to 4 decimals of a unit price', () => {
    expect(price(297.52)).toBe('297.52');
    expect(price(297.5207)).toBe('297.5207');
    expect(price(360)).toBe('360.00');
    expect(price(1.4)).toBe('1.40');
  });

  it('writes dates as dd.mm.yyyy', () => {
    expect(date('2026-11-30')).toBe('30.11.2026');
  });

  it('normalizes a typed decimal and refuses what is not one', () => {
    expect(decimal(' 360,00 ')).toBe('360.00');
    expect(decimal('-1')).toBe('-1');
    expect(decimal('1e3')).toBeNull();
    expect(decimal('1.2.3')).toBeNull();
    expect(decimal('')).toBeNull();
    expect(decimalPlaces('1.2300')).toBe(2);
    expect(decimalPlaces('5')).toBe(0);
  });
});

describe('format for exchange rates', () => {
  it('writes a BNR rate with its 4 decimals', () => {
    expect(rate(5.3434)).toBe('5.3434');
    expect(rate(5.34)).toBe('5.3400');
  });

  it('writes a moment as dd.mm.yyyy, hh:mm in Bucharest time', () => {
    expect(dateTime('2026-11-30T13:45:00+02:00')).toBe('30.11.2026, 13:45');
    expect(dateTime('2026-11-30T11:45:00Z')).toBe('30.11.2026, 13:45');
  });

  it('names the currency as on the invoice: Lei for RON', () => {
    expect(currencyLabel('RON')).toBe('Lei');
    expect(currencyLabel('EUR')).toBe('EUR');
  });
});
