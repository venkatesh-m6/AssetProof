import { useEffect, useState } from 'react';
import { NavLink, Outlet, useLocation } from 'react-router-dom';
import { useAuth, useCurrentUser } from '../features/auth/AuthContext';
import { can, ROLE_LABELS } from '../utils/permissions';
import type { Role } from '../types/api';

interface NavItem {
  to: string;
  label: string;
  icon: string;
  roles?: Role[];
  end?: boolean;
}

/** Navigation adapts to the role (SRS 12.4). */
const NAV: NavItem[] = [
  { to: '/', label: 'Dashboard', icon: '◧', end: true },
  { to: '/my-work', label: 'My work', icon: '✓', roles: ['TECHNICIAN'] },
  { to: '/work-orders', label: 'Work orders', icon: '☰', roles: ['ADMIN', 'MANAGER', 'VIEWER'] },
  { to: '/assets', label: 'Assets', icon: '⚙' },
  { to: '/schedules', label: 'Schedules', icon: '↻', roles: ['ADMIN', 'MANAGER', 'VIEWER'] },
  { to: '/locations', label: 'Locations', icon: '⌂', roles: ['ADMIN', 'MANAGER'] },
  { to: '/users', label: 'Users', icon: '☺', roles: ['ADMIN'] },
  { to: '/audit', label: 'Audit history', icon: '⎙', roles: ['ADMIN'] },
  { to: '/settings', label: 'Settings', icon: '⚑' },
];

export function AppLayout() {
  const user = useCurrentUser();
  const { logout } = useAuth();
  const [open, setOpen] = useState(false);
  const location = useLocation();

  useEffect(() => setOpen(false), [location.pathname]);

  const items = NAV.filter((n) => !n.roles || n.roles.includes(user.role));

  return (
    <div className={`app-shell${open ? ' nav-open' : ''}`}>
      <a href="#main" className="skip-link">
        Skip to content
      </a>
      <aside className="sidebar" aria-label="Main navigation">
        <div className="brand">
          <span className="brand-mark" aria-hidden="true">
            ▲
          </span>
          <div>
            <div className="brand-name">AssetProof</div>
            <div className="brand-org" title={user.organisationName}>
              {user.organisationName}
            </div>
          </div>
        </div>
        <nav>
          {items.map((item) => (
            <NavLink key={item.to} to={item.to} end={item.end} className={({ isActive }) => `nav-link${isActive ? ' active' : ''}`}>
              <span className="nav-icon" aria-hidden="true">
                {item.icon}
              </span>
              {item.label}
            </NavLink>
          ))}
        </nav>
        <div className="sidebar-footer">
          <div className="user-chip">
            <div className="avatar" aria-hidden="true">
              {user.fullName
                .split(' ')
                .map((p) => p[0])
                .slice(0, 2)
                .join('')
                .toUpperCase()}
            </div>
            <div className="user-meta">
              <div className="user-name">{user.fullName}</div>
              <div className="user-role">{ROLE_LABELS[user.role]}</div>
            </div>
          </div>
          <button type="button" className="btn btn-ghost btn-sm btn-block" onClick={() => void logout()}>
            Sign out
          </button>
        </div>
      </aside>
      <div className="main-column">
        <header className="topbar">
          <button type="button" className="menu-button" aria-label="Open navigation" aria-expanded={open} onClick={() => setOpen((o) => !o)}>
            ☰
          </button>
          <span className="topbar-title">AssetProof</span>
          {can(user, 'viewAudit') && <span className="topbar-hint">Admin</span>}
        </header>
        <main id="main" className="content" tabIndex={-1}>
          <Outlet />
        </main>
      </div>
      <div className="nav-scrim" onClick={() => setOpen(false)} aria-hidden="true" />
    </div>
  );
}
