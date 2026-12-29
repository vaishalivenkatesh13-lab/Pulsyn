(function () {
  const ICONS = {
    dashboard: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="7" height="9" rx="1"/><rect x="14" y="3" width="7" height="5" rx="1"/><rect x="14" y="12" width="7" height="9" rx="1"/><rect x="3" y="16" width="7" height="5" rx="1"/></svg>',
    activity: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polyline points="22 12 18 12 15 21 9 3 6 12 2 12"/></svg>',
    target: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><circle cx="12" cy="12" r="6"/><circle cx="12" cy="12" r="2"/></svg>',
    pin: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 10c0 7-9 13-9 13s-9-6-9-13a9 9 0 0 1 18 0z"/><circle cx="12" cy="10" r="3"/></svg>',
    cpu: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="4" width="16" height="16" rx="2"/><rect x="9" y="9" width="6" height="6"/><line x1="9" y1="1" x2="9" y2="4"/><line x1="15" y1="1" x2="15" y2="4"/><line x1="9" y1="20" x2="9" y2="23"/><line x1="15" y1="20" x2="15" y2="23"/></svg>',
    alert: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>',
    file: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="16" y1="13" x2="8" y2="13"/><line x1="16" y1="17" x2="8" y2="17"/></svg>',
    settings: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"/></svg>',
    logout: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" width="16" height="16"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/></svg>',
    menu: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" width="18" height="18"><line x1="3" y1="6" x2="21" y2="6"/><line x1="3" y1="12" x2="21" y2="12"/><line x1="3" y1="18" x2="21" y2="18"/></svg>'
  };

  function esc(str) {
    if (str === null || str === undefined) return '';
    return String(str).replace(/[&<>"']/g, c => ({
      '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
    }[c]));
  }

  function badge(value, label) {
    const raw = (value || 'UNKNOWN').toString();
    const cls = raw.toLowerCase();
    const text = label || raw.replace(/_/g, ' ');
    return `<span class="badge badge-${esc(cls)}"><span class="badge-dot"></span>${esc(text)}</span>`;
  }

  function fmtDate(iso) {
    if (!iso) return '—';
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return '—';
    return d.toLocaleString(undefined, { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit', second: '2-digit' });
  }

  function fmtRelative(iso) {
    if (!iso) return 'Never';
    const diff = Math.round((Date.now() - new Date(iso).getTime()) / 1000);
    if (diff < 5) return 'Just now';
    if (diff < 60) return diff + 's ago';
    if (diff < 3600) return Math.round(diff / 60) + 'm ago';
    if (diff < 86400) return Math.round(diff / 3600) + 'h ago';
    return Math.round(diff / 86400) + 'd ago';
  }

  function fmtDuration(sec) {
    if (sec === null || sec === undefined) return '—';
    sec = Math.max(0, Math.round(Number(sec)));
    const h = Math.floor(sec / 3600);
    const m = Math.floor((sec % 3600) / 60);
    const s = sec % 60;
    if (h > 0) return `${h}h ${m}m ${s}s`;
    if (m > 0) return `${m}m ${s}s`;
    return `${s}s`;
  }

  function fmtMs(val) {
    if (val === null || val === undefined) return '—';
    return Number(val).toFixed(1) + ' ms';
  }

  function toast(message, type = 'info') {
    let root = document.getElementById('toast-root');
    if (!root) {
      root = document.createElement('div');
      root.id = 'toast-root';
      document.body.appendChild(root);
    }
    const el = document.createElement('div');
    el.className = 'toast ' + type;
    el.textContent = message;
    root.appendChild(el);
    setTimeout(() => { el.style.opacity = '0'; setTimeout(() => el.remove(), 220); }, 4200);
  }

  function openModal({ title, bodyHtml, footerHtml = '' }) {
    closeModal();
    const wrap = document.createElement('div');
    wrap.id = 'active-modal';
    wrap.className = 'modal-backdrop';
    wrap.innerHTML = `
      <div class="modal-box" role="dialog" aria-modal="true">
        <div class="modal-header">
          <h3>${esc(title)}</h3>
          <button class="btn btn-ghost btn-sm" id="modal-close-btn" aria-label="Close">✕</button>
        </div>
        <div class="modal-body">${bodyHtml}</div>
        ${footerHtml ? `<div class="modal-footer">${footerHtml}</div>` : ''}
      </div>`;
    document.body.appendChild(wrap);
    wrap.addEventListener('click', (e) => { if (e.target === wrap) closeModal(); });
    document.getElementById('modal-close-btn').onclick = closeModal;
    return wrap;
  }

  function closeModal() {
    const existing = document.getElementById('active-modal');
    if (existing) existing.remove();
  }

  function renderShell(activeKey, pageTitle, rightActionsHtml = '') {
    if (!window.PulsynAPI.requireAuth()) return false;
    const user = window.PulsynAPI.getUser() || {};

    const nav = [
      { section: 'Operations', items: [
        { key: 'dashboard', label: 'Dashboard', href: 'dashboard.html', icon: ICONS.dashboard },
        { key: 'monitoring', label: 'Live Monitoring', href: 'monitoring.html', icon: ICONS.activity },
        { key: 'incidents', label: 'Incidents', href: 'incidents.html', icon: ICONS.alert },
        { key: 'reports', label: 'Reports', href: 'reports.html', icon: ICONS.file }
      ]},
      { section: 'Infrastructure', items: [
        { key: 'targets', label: 'Network Targets', href: 'targets.html', icon: ICONS.target },
        { key: 'locations', label: 'Locations & Branches', href: 'locations.html', icon: ICONS.pin },
        { key: 'agents', label: 'Monitoring Agents', href: 'agents.html', icon: ICONS.cpu }
      ]},
      { section: 'Administration', items: [
        { key: 'settings', label: 'Settings', href: 'settings.html', icon: ICONS.settings }
      ]}
    ];

    const navHtml = nav.map(group => `
      <div class="nav-section-label">${esc(group.section)}</div>
      ${group.items.map(it => `
        <a class="nav-link ${it.key === activeKey ? 'active' : ''}" href="${it.href}">
          ${it.icon}<span>${esc(it.label)}</span>
        </a>
      `).join('')}
    `).join('');

    const shellMount = document.getElementById('app-shell');
    const contentNode = document.getElementById('page-content');
    if (!shellMount) return true;

    shellMount.innerHTML = `
      <aside class="sidebar" id="sidebar">
        <a class="sidebar-brand" href="dashboard.html">
          <img src="assets/logo.svg" alt="Pulsyn logo" />
          <div>
            <span class="brand-name">Pulsyn</span>
            <span class="brand-tag">Every connection has a pulse.</span>
          </div>
        </a>
        <nav class="sidebar-nav">${navHtml}</nav>
        <div class="sidebar-footer">
          <div class="user-chip">
            <div class="user-chip-name">${esc(user.fullName || 'Account')}</div>
            <div class="user-chip-org">${esc(user.organisationName || '')}</div>
          </div>
          <button class="btn btn-ghost btn-sm" id="logout-btn" title="Sign out">${ICONS.logout}</button>
        </div>
      </aside>
      <div class="app-main">
        <header class="topbar">
          <div class="topbar-left">
            <button class="mobile-menu-btn" id="mobile-menu-btn" aria-label="Menu">${ICONS.menu}</button>
            <h1 class="topbar-title">${esc(pageTitle)}</h1>
          </div>
          <div class="topbar-right">
            <div class="ws-pill" title="Real-time WebSocket stream">
              <span class="ws-dot" id="ws-status-dot"></span>
              <span id="ws-status-label">Connecting...</span>
            </div>
            ${rightActionsHtml}
          </div>
        </header>
        <main class="page-content" id="page-content-host"></main>
      </div>
    `;

    const host = document.getElementById('page-content-host');
    if (contentNode && host) {
      contentNode.classList.remove('hidden');
      host.appendChild(contentNode);
    }

    document.getElementById('logout-btn').onclick = () => window.PulsynAPI.logout();
    document.getElementById('mobile-menu-btn').onclick = () => {
      document.getElementById('sidebar').classList.toggle('open');
    };

    window.PulsynWS.connect();
    return true;
  }

  window.PulsynUI = { esc, badge, fmtDate, fmtRelative, fmtDuration, fmtMs, toast, openModal, closeModal, renderShell };
})();
