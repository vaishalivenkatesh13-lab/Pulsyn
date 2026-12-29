(function () {
  const host = window.location.hostname;
  const isLocal = host === 'localhost' || host === '127.0.0.1' || host === '';
  // Production deployments can override this by setting window.PULSYN_API_BASE
  // before config.js loads, or by replacing the default below with your Railway URL.
  const defaultProdUrl = window.location.origin;
  const savedOverride = localStorage.getItem('pulsyn_api_base');
  const apiBase = (window.PULSYN_API_BASE || savedOverride || (isLocal ? 'http://localhost:8080' : defaultProdUrl)).replace(/\/+$/, '');
  const wsBase = apiBase.replace(/^http/i, 'ws');

  window.PULSYN_CONFIG = {
    BRAND_NAME: 'Pulsyn',
    TAGLINE: 'Every connection has a pulse.',
    API_BASE: apiBase,
    WS_URL: wsBase + '/ws/live'
  };
})();
