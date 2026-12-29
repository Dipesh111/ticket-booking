import '@fontsource/anek-latin/latin-400.css';
import '@fontsource/anek-latin/latin-600.css';
import '@fontsource/anek-latin/latin-700.css';
import '@fontsource/anek-latin/latin-800.css';
import './styles.css';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter, Link, Route, Routes } from 'react-router';
import { Login, Register } from './pages/account';
import { BookingPage, Checkout, MyBookings } from './pages/bookings';
import { EventPage, Home, SeatsPage } from './pages/events';
import { Admin, Gate, Organiser } from './pages/staff';
import { TestTools } from './pages/testtools';
import { AppProvider, Guard, Layout, Title } from './ui';

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <BrowserRouter>
      <AppProvider>
        <Routes>
          <Route element={<Layout />}>
            <Route index element={<Home />} />
            <Route path="events/:id" element={<EventPage />} />
            <Route path="shows/:id/seats" element={<SeatsPage />} />
            <Route path="login" element={<Login />} />
            <Route path="register" element={<Register />} />
            <Route path="test-tools" element={<TestTools />} />
            <Route element={<Guard />}>
              <Route path="checkout/:id" element={<Checkout />} />
              <Route path="bookings" element={<MyBookings />} />
              <Route path="bookings/:id" element={<BookingPage />} />
            </Route>
            <Route element={<Guard roles={['ORGANISER']} />}><Route path="organiser" element={<Organiser />} /></Route>
            <Route element={<Guard roles={['ADMIN']} />}><Route path="admin" element={<Admin />} /></Route>
            <Route element={<Guard roles={['GATE', 'ADMIN']} />}><Route path="gate" element={<Gate />} /></Route>
            <Route path="*" element={<main className="wrap narrow"><Title>Page not found</Title><p>Check the address, or start again from the events.</p><Link to="/">Go to events</Link></main>} />
          </Route>
        </Routes>
      </AppProvider>
    </BrowserRouter>
  </StrictMode>,
);
