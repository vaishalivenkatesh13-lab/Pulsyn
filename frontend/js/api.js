(function () {
  const TOKEN_KEY = 'pulsyn_token';
  const USER_KEY = 'pulsyn_user';

  function getToken() { return localStorage.getItem(TOKEN_KEY); }
  function getUser() {
    try { return JSON.parse(localStorage.getItem(USER_KEY) || 'null'); } catch { return null; }
  }
  function saveSession(token, user) {
    localStorage.setItem(TOKEN_KEY, token);
    localStorage.setItem(USER_KEY, JSON.stringify(user));
  }
  function clearSession() {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(USER_KEY);
  }
  function requireAuth() {
    if (!getToken()) {
      window.location.replace('login.html');
      return false;
    }
    return true;
  }

  async function request(path, options = {}) {
    const headers = Object.assign({ 'Accept': 'application/json' }, options.headers || {});
    const token = getToken();
    if (token && !headers.Authorization) {
      headers.Authorization = 'Bearer ' + token;
    }
    if (options.body && typeof options.body !== 'string' && !headers['Content-Type']) {
      headers['Content-Type'] = 'application/json';
      options.body = JSON.stringify(options.body);
    }

    const url = window.PULSYN_CONFIG.API_BASE + path;
    let res;
    try {
      res = await fetch(url, { ...options, headers });
    } catch (err) {
      const e = new Error('Unable to reach Pulsyn backend at ' + window.PULSYN_CONFIG.API_BASE + '.');
      e.status = 0;
      throw e;
    }

    if (res.status === 401 && !path.startsWith('/api/auth/login') && !path.startsWith('/api/auth/register')) {
      clearSession();
      window.location.replace('login.html');
      throw new Error('Session expired. Please sign in again.');
    }

    if (res.status === 204) return null;
    const text = await res.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch { data = { message: text }; }

    if (!res.ok) {
      const err = new Error((data && data.message) || ('Request failed (HTTP ' + res.status + ')'));
      err.status = res.status;
      err.code = data && data.error;
      err.details = data && data.details;
      throw err;
    }
    return data;
  }

  window.PulsynAPI = {
    getToken, getUser, saveSession, clearSession, requireAuth, request,
    get: (p) => request(p, { method: 'GET' }),
    post: (p, body) => request(p, { method: 'POST', body }),
    put: (p, body) => request(p, { method: 'PUT', body }),
    del: (p) => request(p, { method: 'DELETE' }),
    logout: () => { clearSession(); window.location.href = 'login.html'; }
  };
})();
