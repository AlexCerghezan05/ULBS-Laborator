import { useEffect, type ReactNode } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router';
import { RequireAuth } from './auth';
import { HOME } from './safeRedirect';
import LoginPage from './pages/LoginPage';
import InvoiceListPage from './pages/InvoiceListPage';
import InvoiceFormPage from './pages/InvoiceFormPage';
import InvoiceViewPage from './pages/InvoiceViewPage';
import StornoFormPage from './pages/StornoFormPage';
import PaymentsPage from './pages/PaymentsPage';
import ClientBalancePage from './pages/ClientBalancePage';
import ExchangeRatesPage from './pages/ExchangeRatesPage';
import ReportsPage from './pages/ReportsPage';
import UsersPage from './pages/UsersPage';
import ClientListPage from './pages/ClientListPage';
import ClientPage from './pages/ClientPage';
import ProductListPage from './pages/ProductListPage';

// Rutele aplicației. Ecranele de după login stau în RequireAuth (DS-p21-app-shell).
export default function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/facturi" element={<RequireAuth><Titled title="Facturi"><InvoiceListPage /></Titled></RequireAuth>} />
        <Route path="/facturi/noua" element={<RequireAuth><Titled title="Factură nouă"><InvoiceFormPage /></Titled></RequireAuth>} />
        <Route path="/facturi/:id" element={<RequireAuth><Titled title="Factura"><InvoiceViewPage /></Titled></RequireAuth>} />
        <Route path="/facturi/:id/storno" element={<RequireAuth><Titled title="Storno"><StornoFormPage /></Titled></RequireAuth>} />
        <Route path="/clienti" element={<RequireAuth><Titled title="Clienți"><ClientListPage /></Titled></RequireAuth>} />
        <Route path="/clienti/:id" element={<RequireAuth><Titled title="Client"><ClientPage /></Titled></RequireAuth>} />
        <Route path="/produse" element={<RequireAuth><Titled title="Produse"><ProductListPage /></Titled></RequireAuth>} />
        <Route path="/incasari"element={<RequireAuth><Titled title="Încasări"><PaymentsPage /></Titled></RequireAuth>} />
        <Route path="/sold-clienti" element={<RequireAuth><Titled title="Sold clienți"><ClientBalancePage /></Titled></RequireAuth>} />
        <Route path="/cursuri-bnr" element={<RequireAuth><Titled title="Cursuri BNR"><ExchangeRatesPage /></Titled></RequireAuth>} />
        <Route path="/rapoarte" element={<RequireAuth><Titled title="Rapoarte"><ReportsPage /></Titled></RequireAuth>} />
        <Route path="/utilizatori" element={<RequireAuth><Titled title="Utilizatori"><UsersPage /></Titled></RequireAuth>} />
        <Route path="*" element={<Navigate to={HOME} replace />} />
      </Routes>
    </BrowserRouter>
  );
}

function Titled({ title, children }: { title: string; children: ReactNode }) {
  useEffect(() => {
    document.title = `${title} · Facturare`;
  }, [title]);
  return children;
}
