// Clientul API-ului de autentificare (C-001). Aceeași origine, prin nginx; sesiunea e în cookie.
// CSRF (D-039): orice cerere care modifică ceva trimite X-XSRF-TOKEN cu valoarea cookie-ului XSRF-TOKEN.

import { fileNameFrom } from './xmlExport';
import type { ReminderRow, ReminderState } from './reminders';

export type Role = 'ADMIN' | 'OPERATOR' | 'CONTABIL';

export type Me = {
  username: string;
  fullName: string;
  role: Role;
  companyName: string | null;
};

/** Răspuns de eroare de la server: statusul și codul din {"error":"COD"} (PATTERN-005). */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string | null,
    /** Câmpurile în plus din corpul erorii, de ex. {"field":"dueDate"} (C-002). */
    readonly detail?: Record<string, string>,
  ) {
    super(`HTTP ${status}${code ? ` ${code}` : ''}`);
  }
}

function xsrfToken(): string | null {
  const match = document.cookie.split('; ').find((c) => c.startsWith('XSRF-TOKEN='));
  return match ? decodeURIComponent(match.slice('XSRF-TOKEN='.length)) : null;
}

async function ensureXsrfToken(): Promise<string | null> {
  if (!xsrfToken()) await fetch('/api/csrf', { credentials: 'same-origin' });
  return xsrfToken();
}

async function errorBody(res: Response): Promise<Record<string, string> | null> {
  try {
    const body = await res.json();
    return typeof body?.error === 'string' ? body : null;
  } catch {
    return null;
  }
}

/**
 * O cerere către /api. Erorile HTTP devin ApiError; o eroare de rețea rămâne TypeError.
 * Un 403 CSRF (cookie vechi sau lipsă) se reîncearcă o dată, cu un token nou.
 */
async function request(method: string, path: string, body?: unknown, retried = false): Promise<Response> {
  const headers: Record<string, string> = { Accept: 'application/json' };
  if (method !== 'GET') {
    const token = await ensureXsrfToken();
    if (token) headers['X-XSRF-TOKEN'] = token;
  }
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const res = await fetch(path, {
    method,
    headers,
    credentials: 'same-origin',
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (res.ok) return res;
  const body_ = await errorBody(res);
  const code = body_?.error ?? null;
  if (res.status === 403 && code === 'CSRF' && !retried) {
    await fetch('/api/csrf', { credentials: 'same-origin' });
    return request(method, path, body, true);
  }
  throw new ApiError(res.status, code, body_ ?? undefined);
}

export async function getMe(): Promise<Me> {
  return (await request('GET', '/api/me')).json();
}

export async function login(username: string, password: string): Promise<Me> {
  return (await request('POST', '/api/login', { username, password })).json();
}

export async function logout(): Promise<void> {
  await request('POST', '/api/logout');
}

// ---------- Facturare (C-002) ----------

export type VatRate = { code: string; label: string; percent: number };
export type FormData = { series: { id: number; name: string }[]; vatRates: VatRate[]; today: string; defaultUnit: string };

export type ClientType = 'PJ' | 'PFA' | 'PF';
export type Client = {
  id: number; type: ClientType; name: string; cif: string | null; regCom: string | null; cnp: string | null;
  address: string; city: string; countyCode: string; email: string | null; active: boolean;
};
export type ClientPage = { items: Client[]; total: number; page: number; pageSize: number };
export type NewClient = {
  clientType: ClientType; name: string; cif?: string; regCom?: string; cnp?: string;
  address: string; city: string; countyCode: string; email?: string;
};
export type Product = { id: number; name: string; unit: string; grossUnitPrice: number; vatRateCode: string; active: boolean };
export type ListedProduct = Product & { vatPercent: number };
export type ProductPage = { items: ListedProduct[]; total: number; page: number; pageSize: number };
/** Prețul pleacă ca text (fără rotunjire în JavaScript); active doar la editare. */
export type NewProduct = { name: string; unit: string; grossUnitPrice: string; vatRateCode: string; active?: boolean };

/** Valorile zecimale pleacă ca text, exact cum au fost scrise (fără rotunjire în JavaScript). */
export type LineRequest = {
  productId: number | null; name: string; unit: string; quantity: string; grossUnitPrice: string;
  discountPercent: string; vatRateCode: string;
};
export type Currency = 'RON' | 'EUR' | 'USD';
/** currency lipsă = RON (C-002). */
export type InvoiceRequest = {
  seriesId: number; clientId: number | null; issueDate: string; dueDate: string | null; lines: LineRequest[]; currency?: Currency;
};

/** Cursul BNR al facturii (D-008, D-061); fallback = „curs de rezervă”, expectedDate = ziua bancară căutată. */
export type ExchangeRate = { currency: string; rate: number; rateDate: string; fallback: boolean; expectedDate?: string };

export type Preview = {
  lines: { grossAmount: number; netAmount: number; vatAmount: number; unitPrice: number }[];
  vat: { vatRateCode: string; label: string; percent: number; taxableAmount: number; vatAmount: number }[];
  netTotal: number; vatTotal: number; total: number; legalNotes: string[];
  exchangeRate: ExchangeRate | null; netTotalRon: number; vatTotalRon: number; totalRon: number;
};

/** Statusul din listă și de pe pagina facturii (A1); STORNO pe un storno. */
export type InvoiceStatus = 'PLATITA' | 'PARTIAL' | 'RESTANTA' | 'STORNATA' | 'NEINCASATA' | 'STORNO';

export type InvoiceListItem = {
  id: number; docType: string; number: string; issueDate: string; dueDate: string; clientName: string; total: number; currency: string;
  status: InvoiceStatus; remaining: number | null;
};
export type InvoicePage = { items: InvoiceListItem[]; total: number; page: number; pageSize: number };

export type Party = {
  type: ClientType | null; name: string; cif: string | null; regCom: string | null; cnp: string | null;
  address: string; city: string; countyCode: string; iban: string | null; bank: string | null;
};
export type InvoiceView = {
  id: number; docType: string; number: string; issueDate: string; dueDate: string; currency: string;
  client: Party; supplier: Party;
  lines: {
    position: number; name: string; unit: string; quantity: number; unitPrice: number; grossUnitPrice: number;
    discountPercent: number; vatRateCode: string; vatPercent: number; netAmount: number; vatAmount: number;
  }[];
  vatSummary: { vatRateCode: string; vatPercent: number; taxableAmount: number; vatAmount: number }[];
  netTotal: number; vatTotal: number; total: number; legalNotes: string[]; issuedBy: string;
  exchangeRate: ExchangeRate | null; netTotalRon: number; vatTotalRon: number; totalRon: number;
  status: InvoiceStatus; remaining: number | null; stornoAllowed: boolean;
  originalInvoice: { id: number; number: string } | null;
  stornos: StornoRef[];
  payments: { id: number; paidOn: string; method: PaymentMethod; receiptNumber: string | null; amount: number }[];
};

export type StornoRef = { id: number; number: string; issueDate: string; total: number };
export type PaymentMethod = 'NUMERAR' | 'TRANSFER';

/** Linia facturii de stornat (D-059): remaining are semnul liniei; remainingNet/Vat = ce a rămas din valoare. */
export type StornoFormLine = {
  lineId: number; position: number; name: string; unit: string; quantity: number; stornoed: number; remaining: number;
  grossUnitPrice: number; discountPercent: number; vatRateCode: string; vatPercent: number; remainingNet: number; remainingVat: number;
};
export type StornoForm = {
  invoiceId: number; number: string; clientName: string; seriesName: string; today: string;
  lines: StornoFormLine[]; stornos: StornoRef[];
};
export type StornoRequest = { issueDate: string; lines: { lineId: number; quantity: string }[] };

export type PaymentRequest = { paidOn: string; amount: string; method: PaymentMethod };
export type PaymentListItem = {
  id: number; paidOn: string; invoiceId: number; invoiceNumber: string; clientName: string; method: PaymentMethod;
  receiptNumber: string | null; amount: number; currency: string;
};
export type ClientBalance = {
  clientId: number; name: string; cif: string | null; currency: string;
  invoiced: number; storno: number; paid: number; balance: number; overdue: number;
};

/** Cursurile BNR pe o zi, în lei pentru o unitate (C-002). */
export type DayRates = { date: string; EUR: number | null; USD: number | null };
/** Ultima încercare de import; message = codul erorii. */
export type LastImport = {
  at: string; trigger: 'AUTO' | 'MANUAL'; status: 'OK' | 'ERROR'; imported: number; latestDate: string | null; message: string | null;
};
export type ExchangeRates = { rates: DayRates[]; lastImport: LastImport | null };

/** Erorile 422 și 409 au în ApiError.detail câmpul („field”) sau cota („vatRateCode”). */
async function send<T>(method: string, path: string, body?: unknown): Promise<T> {
  return (await request(method, path, body)).json();
}

const qs = (params: Record<string, string | number | undefined>) =>
  new URLSearchParams(Object.entries(params).filter(([, v]) => v !== undefined && v !== '').map(([k, v]) => [k, String(v)])).toString();

export const getInvoiceForm = () => send<FormData>('GET', '/api/invoice-form');
export const searchClients = (q: string) => send<Client[]>('GET', `/api/clients?${qs({ q })}`);
export const createClient = (c: NewClient) => send<Client>('POST', '/api/clients', c);
export const listClients = (f: { q?: string; inactive?: boolean; page?: number }) =>
  send<ClientPage>('GET', `/api/clients/list?${qs({ q: f.q, inactive: f.inactive ? 'true' : undefined, page: f.page })}`);
export const getClient = (id: string) => send<Client>('GET', `/api/clients/${encodeURIComponent(id)}`);
export const updateClient = (id: number, c: NewClient) => send<Client>('PUT', `/api/clients/${id}`, c);
export const setClientActive = (id: number, active: boolean) =>
  send<Client>('POST', `/api/clients/${id}/${active ? 'activate' : 'deactivate'}`);
export const listProducts = (f: { q?: string; inactive?: boolean; page?: number }) =>
  send<ProductPage>('GET', `/api/products/list?${qs({ q: f.q, inactive: f.inactive ? 'true' : undefined, page: f.page })}`);
export const createProduct = (p: NewProduct) => send<Product>('POST', '/api/products', p);
export const updateProduct = (id: number, p: NewProduct) => send<Product>('PUT', `/api/products/${id}`, p);
export const searchProducts = (q: string) => send<Product[]>('GET', `/api/products?${qs({ q })}`);
export const previewInvoice = (r: InvoiceRequest) => send<Preview>('POST', '/api/invoices/preview', r);
export const issueInvoice = (r: InvoiceRequest) => send<{ id: number; number: string }>('POST', '/api/invoices', r);
export const listInvoices = (f: { q?: string; from?: string; to?: string; clientId?: number; page?: number }) =>
  send<InvoicePage>('GET', `/api/invoices?${qs(f)}`);
export const getInvoice = (id: string) => send<InvoiceView>('GET', `/api/invoices/${encodeURIComponent(id)}`);
export const getStornoForm = (id: string) => send<StornoForm>('GET', `/api/invoices/${encodeURIComponent(id)}/storno-form`);
export const issueStorno = (id: string, r: StornoRequest) =>
  send<{ id: number; number: string }>('POST', `/api/invoices/${encodeURIComponent(id)}/storno`, r);
export const registerPayment = (id: number, r: PaymentRequest) =>
  send<{ id: number; receiptNumber: string | null }>('POST', `/api/invoices/${id}/payments`, r);
export const getReminders = (id: number) => send<ReminderState>('GET', `/api/invoices/${id}/reminders`);
export const sendReminder = (id: number) => send<ReminderRow>('POST', `/api/invoices/${id}/reminders`);
export const listPayments = (f: { q?: string; from?: string; to?: string }) => send<PaymentListItem[]>('GET', `/api/payments?${qs(f)}`);
export const getExchangeRates = () => send<ExchangeRates>('GET', '/api/exchange-rates?days=30');
export const importExchangeRates = () => send<{ imported: number; latestDate: string | null }>('POST', '/api/exchange-rates/import');
export const listBalances = (q?: string, clientId?: number) =>
  send<ClientBalance[]>('GET', `/api/clients/balances?${qs({ q, clientId })}`);

/**
 * Descarcă un fișier de la /api (XML-ul e-Factura sau arhiva ZIP, C-002) și îl salvează în browser
 * cu numele dat de server. Erorile HTTP devin ApiError, ca la celelalte cereri.
 */
export async function downloadFile(path: string, fallbackName: string): Promise<void> {
  const res = await fetch(path, { credentials: 'same-origin', headers: { Accept: '*/*' } });
  if (!res.ok) {
    const body = await errorBody(res);
    throw new ApiError(res.status, body?.error ?? null, body ?? undefined);
  }
  const url = URL.createObjectURL(await res.blob());
  const a = document.createElement('a');
  a.href = url;
  a.download = fileNameFrom(res.headers.get('Content-Disposition'), fallbackName);
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

// ---------- Utilizatori (C-001, D-066, D-067) ----------

/** lastLoginAt, lockedUntil: moment ISO sau null; lockedUntil doar cât blocarea e în vigoare. */
export type User = {
  id: number; username: string; fullName: string; role: Role; active: boolean;
  lastLoginAt: string | null; lockedUntil: string | null;
};
export type NewUser = { username: string; fullName: string; role: Role; password: string };
export type UserAction = 'deactivate' | 'activate' | 'unlock';

export const listUsers = () => send<User[]>('GET', '/api/users');
export const createUser = (u: NewUser) => send<User>('POST', '/api/users', u);
export const userAction = (id: number, action: UserAction) => send<User>('POST', `/api/users/${id}/${action}`);
export const changeUserRole = (id: number, role: Role) => send<User>('PUT', `/api/users/${id}/role`, { role });
export async function changeOwnPassword(currentPassword: string, newPassword: string): Promise<void> {
  await request('POST', '/api/me/password', { currentPassword, newPassword });
}
