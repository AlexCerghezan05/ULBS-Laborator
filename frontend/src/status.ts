// Statusul facturii (A1, C-002) ca etichetă cu text, după DESIGN.md: niciodată doar culoarea.
import type { InvoiceStatus } from './api';

export type Tone = 'success' | 'warning' | 'danger' | 'neutral' | 'plain' | 'accent';

export const STATUS: Record<InvoiceStatus, { label: string; tone: Tone }> = {
  PLATITA: { label: 'Plătită', tone: 'success' },
  PARTIAL: { label: 'Parțial plătită', tone: 'warning' },
  RESTANTA: { label: 'Restantă', tone: 'danger' },
  STORNATA: { label: 'Stornată', tone: 'neutral' },
  NEINCASATA: { label: 'Neîncasată', tone: 'plain' },
  STORNO: { label: 'Storno', tone: 'accent' },
};

export const statusLabel = (s: InvoiceStatus): string => STATUS[s].label;
