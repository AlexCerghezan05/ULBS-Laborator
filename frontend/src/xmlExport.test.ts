import { describe, expect, it } from 'vitest';
import { canExportXml, fileNameFrom, invoicePdfPath, invoiceXmlPath, xmlExportPath } from './xmlExport';

describe('xmlExport (DS-p21-invoice-list, DS-p21-invoice-view, C-002)', () => {
  it('builds the ZIP path from the filters applied to the list', () => {
    expect(xmlExportPath({ q: 'client exemplu', from: '2026-11-01', to: '2026-11-30' }))
      .toBe('/api/invoices/xml?q=client+exemplu&from=2026-11-01&to=2026-11-30');
    expect(xmlExportPath({ q: '', from: '2026-11-01', to: '2026-11-30' })).toBe('/api/invoices/xml?from=2026-11-01&to=2026-11-30');
  });

  it('builds the path of one invoice', () => {
    expect(invoiceXmlPath(7)).toBe('/api/invoices/7/xml');
  });

  it('builds the PDF path of one invoice (D-063)', () => {
    expect(invoicePdfPath(7)).toBe('/api/invoices/7/pdf');
  });

  it('allows the export only with a period and at least one invoice in the list', () => {
    expect(canExportXml({ from: '2026-11-01', to: '2026-11-30', count: 6 })).toBe(true);
    expect(canExportXml({ from: '', to: '2026-11-30', count: 6 })).toBe(false);
    expect(canExportXml({ from: '2026-11-01', to: '', count: 6 })).toBe(false);
    expect(canExportXml({ from: '2026-11-01', to: '2026-11-30', count: 0 })).toBe(false);
  });

  it('reads the file name from Content-Disposition, with a fallback', () => {
    expect(fileNameFrom('attachment; filename="Aa0060.xml"', 'factura.xml')).toBe('Aa0060.xml');
    expect(fileNameFrom('attachment; filename="facturi_2026-11-01_2026-11-30.zip"', 'x.zip')).toBe('facturi_2026-11-01_2026-11-30.zip');
    expect(fileNameFrom(null, 'factura.xml')).toBe('factura.xml');
  });
});
