(function () {
  let socket = null;
  let retryDelay = 2000;
  let pingTimer = null;
  let closedByUser = false;
  const listeners = new Set();

  function updatePill(state, label) {
    const dot = document.getElementById('ws-status-dot');
    const txt = document.getElementById('ws-status-label');
    if (dot) {
      dot.className = 'ws-dot' + (state === 'live' ? ' live' : state === 'reconnecting' ? ' reconnecting' : '');
    }
    if (txt) txt.textContent = label;
  }

  function connect() {
    const token = window.PulsynAPI.getToken();
    if (!token || closedByUser) return;
    if (socket && (socket.readyState === WebSocket.OPEN || socket.readyState === WebSocket.CONNECTING)) return;

    const url = window.PULSYN_CONFIG.WS_URL + '?token=' + encodeURIComponent(token);
    updatePill('reconnecting', 'Connecting...');
    try {
      socket = new WebSocket(url);
    } catch {
      scheduleReconnect();
      return;
    }

    socket.onopen = () => {
      retryDelay = 2000;
      updatePill('live', 'Live stream');
      if (pingTimer) clearInterval(pingTimer);
      pingTimer = setInterval(() => {
        if (socket && socket.readyState === WebSocket.OPEN) socket.send('PING');
      }, 25000);
    };

    socket.onmessage = (evt) => {
      let msg;
      try { msg = JSON.parse(evt.data); } catch { return; }
      if (msg.type === 'PONG') return;
      if (msg.type === 'INCIDENT_OPENED' && msg.data) {
        window.PulsynUI.toast('Incident opened: ' + (msg.data.title || msg.data.incidentCode), 'error');
      } else if (msg.type === 'INCIDENT_RESOLVED' && msg.data) {
        window.PulsynUI.toast('Incident resolved: ' + (msg.data.targetName || msg.data.incidentCode), 'success');
      } else if (msg.type === 'AGENT_STATUS' && msg.data && msg.data.status === 'OFFLINE') {
        window.PulsynUI.toast('Agent offline: ' + msg.data.agentName, 'warn');
      }
      listeners.forEach(fn => {
        try { fn(msg); } catch (e) { console.error(e); }
      });
    };

    socket.onclose = () => {
      if (pingTimer) clearInterval(pingTimer);
      if (!closedByUser) {
        updatePill('reconnecting', 'Reconnecting...');
        scheduleReconnect();
      }
    };

    socket.onerror = () => {
      updatePill('offline', 'Offline');
    };
  }

  function scheduleReconnect() {
    setTimeout(connect, retryDelay);
    retryDelay = Math.min(20000, retryDelay * 1.5);
  }

  function subscribe(fn) {
    listeners.add(fn);
    return () => listeners.delete(fn);
  }

  function disconnect() {
    closedByUser = true;
    if (pingTimer) clearInterval(pingTimer);
    if (socket) socket.close();
  }

  window.PulsynWS = { connect, subscribe, disconnect };
})();
