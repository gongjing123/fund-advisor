(function () {
  var api = window.FundAdvisorApi;
  var state = { sectors: null, loading: false, error: '' };

  function $(id) { return document.getElementById(id); }

  function esc(text) {
    return String(text == null ? '' : text)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  function fmtSignedPct(x) {
    if (x == null) return '-';
    var n = Number(x);
    if (!isFinite(n)) return '-';
    return (n >= 0 ? '+' : '') + n.toFixed(2) + '%';
  }

  function colorClassForNumber(x) {
    if (x == null) return '';
    var n = Number(x);
    if (!isFinite(n)) return '';
    if (n > 0) return 'text-up';
    if (n < 0) return 'text-down';
    return '';
  }

  function fmtDateTime(isoStr) {
    if (!isoStr) return '-';
    try { return new Date(isoStr).toLocaleString('zh-CN'); } catch (e) { return String(isoStr); }
  }

  function setCurrentUsername(name) {
    var el = $('current-username');
    if (el) el.textContent = name || '未登录';
  }

  async function ensureAuthed() {
    try {
      var user = await api.apiFetch('/api/auth/me', { method: 'GET' });
      setCurrentUsername(user && user.username ? user.username : '未登录');
      return true;
    } catch (e) {
      if (e.status === 401) window.location.href = '/login';
      return false;
    }
  }

  async function refreshSectors() {
    state.loading = true;
    state.error = '';
    var statusEl = $('sectors-status');
    var tableEl = $('sectors-table');
    if (statusEl) { statusEl.className = 'muted status-line'; statusEl.textContent = '加载中...'; }
    if (tableEl) tableEl.innerHTML = '';
    try {
      state.sectors = await api.apiFetch('/api/market/sectors', { method: 'GET' });
    } catch (e) {
      state.error = e.message || '加载失败';
    }
    state.loading = false;
    renderSectors();
  }

  function renderSectors() {
    var statusEl = $('sectors-status');
    var tableEl = $('sectors-table');
    if (!tableEl) return;

    if (state.error) {
      if (statusEl) { statusEl.className = 'error status-line'; statusEl.textContent = '加载失败：' + state.error; }
      return;
    }

    var data = state.sectors;
    var items = (data && data.items) ? data.items : [];

    if (statusEl) {
      statusEl.className = 'muted status-line';
      statusEl.textContent = data && data.updated_at ? '更新时间：' + fmtDateTime(data.updated_at) : '';
    }

    if (!items.length) {
      tableEl.innerHTML = '<div class="muted">暂无板块数据。</div>';
      return;
    }

    var rows = items.map(function (item, idx) {
      var groupLabel = item.group === 'commodity_futures' ? '商品期货' : item.group === 'cn_sector' ? 'A股板块' : '海外指数';
      var cls = colorClassForNumber(item.changePct);
      var riseText = item.consecutiveRiseDays != null
        ? String(item.consecutiveRiseDays)
        : '<span class="muted">-</span>';
      return '<tr>'
        + '<td class="num">' + (idx + 1) + '</td>'
        + '<td><div class="strong">' + esc(item.name) + '</div><div class="muted">' + esc(item.code) + '</div></td>'
        + '<td>' + esc(groupLabel) + '</td>'
        + '<td class="num ' + esc(cls) + '">' + esc(fmtSignedPct(item.changePct)) + '</td>'
        + '<td class="num">' + riseText + '</td>'
        + '</tr>';
    }).join('');

    tableEl.innerHTML = '<table class="table">'
      + '<thead><tr>'
      + '<th class="num">#</th>'
      + '<th>板块</th>'
      + '<th>分类</th>'
      + '<th class="num">涨跌幅</th>'
      + '<th class="num">连涨天数</th>'
      + '</tr></thead>'
      + '<tbody>' + rows + '</tbody>'
      + '</table>';
  }

  async function init() {
    var authed = await ensureAuthed();
    if (!authed) return;
    refreshSectors();
  }

  var refreshBtn = $('btn-refresh-sectors');
  if (refreshBtn) refreshBtn.addEventListener('click', function () { refreshSectors(); });
  var logoutBtn = $('btn-logout');
  if (logoutBtn) logoutBtn.addEventListener('click', function () { api.clearToken(); window.location.href = '/login'; });

  init();
})();
