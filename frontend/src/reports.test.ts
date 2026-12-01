import { describe, expect, it } from 'vitest';
import { canSeeReports, defaultPeriod, reportFileName, reportPath, validatePeriod } from './reports';

describe('reports (DS-p21-reports, C-002, D-064)', () => {
  it('defaults to the current month, up to today', () => {
    expect(defaultPeriod('2026-11-30')).toEqual({ from: '2026-11-01', to: '2026-11-30' });
    expect(defaultPeriod('2027-01-05')).toEqual({ from: '2027-01-01', to: '2027-01-05' });
  });

  it('requires both dates, with "De la" not after "Până la"', () => {
    expect(validatePeriod({ from: '2026-11-01', to: '2026-11-30' })).toBeNull();
    expect(validatePeriod({ from: '2026-11-30', to: '2026-11-30' })).toBeNull();
    expect(validatePeriod({ from: '', to: '2026-11-30' })).toEqual({ field: 'from', message: 'Alegeți data de început.' });
    expect(validatePeriod({ from: '2026-11-01', to: '' })).toEqual({ field: 'to', message: 'Alegeți data de sfârșit.' });
    expect(validatePeriod({ from: '2026-12-01', to: '2026-11-30' }))
      .toEqual({ field: 'from', message: '„De la” nu poate fi după „Până la”.' });
  });

  it('builds the download paths of the two reports', () => {
    expect(reportPath('sales-journal', { from: '2026-11-01', to: '2026-11-30' }))
      .toBe('/api/reports/sales-journal?from=2026-11-01&to=2026-11-30');
    expect(reportPath('payments', { from: '2026-11-01', to: '2026-11-30' }))
      .toBe('/api/reports/payments?from=2026-11-01&to=2026-11-30');
  });

  it('builds the path and file name of the Excel file with both reports (D-073)', () => {
    const p = { from: '2026-11-01', to: '2026-11-30' };
    expect(reportPath('xlsx', p)).toBe('/api/reports/xlsx?from=2026-11-01&to=2026-11-30');
    expect(reportFileName('xlsx', p)).toBe('rapoarte_2026-11-01_2026-11-30.xlsx');
    expect(reportFileName('sales-journal', p)).toBe('jurnal_vanzari_2026-11-01_2026-11-30.csv');
    expect(reportFileName('payments', p)).toBe('incasari_2026-11-01_2026-11-30.csv');
  });

  it('shows the reports only to Admin and Contabil (D-012)', () => {
    expect(canSeeReports('ADMIN')).toBe(true);
    expect(canSeeReports('CONTABIL')).toBe(true);
    expect(canSeeReports('OPERATOR')).toBe(false);
    expect(canSeeReports(undefined)).toBe(false);
  });
});
