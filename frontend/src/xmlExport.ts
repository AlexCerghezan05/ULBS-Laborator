// Exportul e-Factura (C-002, D-009): căile, regula butonului „Export XML” și numele fișierului.

/** Arhiva ZIP pentru filtrele aplicate listei (DS-p21-invoice-list). */
export function xmlExportPath(f: { q: string; from: string; to: string }): string {
  const params = new URLSearchParams();
  if (f.q) params.set('q', f.q);
  params.set('from', f.from);
  params.set('to', f.to);
  return `/api/invoices/xml?${params}`;
}

/** XML-ul unei facturi (DS-p21-invoice-view). */
export const invoiceXmlPath = (id: number): string => `/api/invoices/${id}/xml`;

/** PDF-ul unei facturi sau al unui storno (DS-p21-invoice-view, D-063). */
export const invoicePdfPath = (id: number): string => `/api/invoices/${id}/pdf`;

/** „Export XML” e activ doar cu perioada aleasă și cu cel puțin o factură în listă. */
export const canExportXml = (s: { from: string; to: string; count: number }): boolean =>
  Boolean(s.from && s.to) && s.count > 0;

/** Numele din Content-Disposition (attachment; filename="Aa0060.xml"). */
export function fileNameFrom(header: string | null, fallback: string): string {
  const match = header?.match(/filename="([^"]+)"/);
  return match ? match[1] : fallback;
}
