(function () {
  var api = window.FundAdvisorApi;
  if (!api) return;

  var SIM_RUN_STORAGE_KEY = 'fund-advisor-active-sim-run';
  var SNAPSHOT_CACHE_TTL_MS = 15000;
  var state = {
    activeRunId: '',
    simPollToken: 0,
    simDashboard: null,
    positionObserver: null,
    simRefreshTimer: null,
    simPreview: null,
    simPreviewLoading: false,
    simConfirmLoading: false,
    snapshots: null,
    snapshotsLoadedAt: 0,
    snapshotsPromise: null,
    reviewYesterday: null,
    reviewLoading: false
  };

  function $(id) {
    return document.getElementById(id);
  }

  function hasEl(id) {
    return !!$(id);
  }

  function hasAnyEl(ids) {
    return Array.isArray(ids) && ids.some(function (id) { return hasEl(id); });
  }

  function findAttrTarget(target, attr) {
    var node = target;
    while (node && node !== document) {
      if (node.getAttribute && node.getAttribute(attr) != null) {
        return node;
      }
      node = node.parentNode;
    }
    return null;
  }

  function esc(text) {
    return String(text == null ? '' : text)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function fmtNum(x, digits) {
    if (x == null || x === '') return '-';
    var n = Number(x);
    if (!isFinite(n)) return String(x);
    return n.toFixed(typeof digits === 'number' ? digits : 2).replace(/0+$/, '').replace(/\.$/, '');
  }

  function fmtSignedNum(x, digits) {
    if (x == null || x === '') return '-';
    var n = Number(x);
    if (!isFinite(n)) return String(x);
    return (n > 0 ? '+' : '') + fmtNum(n, digits);
  }

  function fmtPct(x) {
    if (x == null || x === '') return '-';
    var n = Number(x);
    if (!isFinite(n)) return String(x);
    return n.toFixed(2) + '%';
  }

  function fmtSignedPct(x) {
    if (x == null || x === '') return '-';
    var n = Number(x);
    if (!isFinite(n)) return String(x);
    return (n > 0 ? '+' : '') + n.toFixed(2) + '%';
  }

  function fmtDateTime(value) {
    if (!value) return '-';
    var d = new Date(value);
    if (isNaN(d.getTime())) return String(value);
    return d.toLocaleString('zh-CN');
  }

  function todayText() {
    var now = new Date();
    var year = now.getFullYear();
    var month = String(now.getMonth() + 1).padStart(2, '0');
    var day = String(now.getDate()).padStart(2, '0');
    return year + '-' + month + '-' + day;
  }

  function delay(ms) {
    return new Promise(function (resolve) {
      setTimeout(resolve, ms);
    });
  }

  function assetTypeLabel(assetType) {
    if (assetType === 'cn_fund') return '中国基金';
    if (assetType === 'cn_etf') return '中国 ETF';
    if (assetType === 'us_etf') return '美股 ETF';
    return assetType || '-';
  }

  function colorClassForNumber(value) {
    if (value == null || value === '') return '';
    var n = Number(value);
    if (!isFinite(n) || n === 0) return '';
    return n > 0 ? 'is-positive' : 'is-negative';
  }

  function ensureAuthedOrRedirect() {
    if (!api.getToken()) {
      window.location.href = '/login';
      return false;
    }
    return true;
  }

  function setTone(el, tone) {
    if (!el) return;
    if (tone === true || tone === 'error') {
      el.className = 'error status-line';
      return;
    }
    if (tone === 'success') {
      el.className = 'success status-line';
      return;
    }
    el.className = 'muted status-line';
  }

  function setReviewStatus(text, tone) {
    var el = $('review-status');
    if (!el) return;
    el.textContent = text || '';
    setTone(el, tone);
  }

  function setSimStatus(text, tone) {
    var el = $('sim-status');
    if (!el) return;
    el.textContent = text || '';
    setTone(el, tone);
  }

  function setPositionActionStatus(text, tone) {
    var el = $('position-action-status');
    if (!el) return;
    el.textContent = text || '';
    if (tone === true || tone === 'error') {
      el.className = 'error';
      return;
    }
    if (tone === 'success') {
      el.className = 'success';
      return;
    }
    el.className = 'muted';
  }

  function setButtonBusy(id, busy, idleText, busyText) {
    var btn = $(id);
    if (!btn) return;
    btn.disabled = !!busy;
    btn.textContent = busy ? (busyText || idleText || '') : (idleText || btn.textContent || '');
  }

  function setSimPreviewStatus(text, tone) {
    var el = $('sim-preview-status');
    if (!el) return;
    el.textContent = text || '';
    if (tone === true || tone === 'error') {
      el.className = 'error';
      return;
    }
    if (tone === 'success') {
      el.className = 'success';
      return;
    }
    el.className = 'muted';
  }

  function clearSimPreviewState() {
    state.simPreview = null;
    state.simConfirmLoading = false;
    setSimPreviewStatus('', false);
    setButtonBusy('btn-sim-preview-confirm', false, '确认执行', '确认执行中...');
  }

  function closeSimPreviewModal() {
    var modal = $('sim-preview-modal');
    if (!modal) return;
    modal.hidden = true;
    clearSimPreviewState();
  }

  function getPositionActionForm() {
    return $('form-position-action');
  }

  function getStoredSimRunId() {
    try {
      return sessionStorage.getItem(SIM_RUN_STORAGE_KEY) || '';
    } catch (e) {
      return '';
    }
  }

  function storeSimRunId(runId) {
    try {
      if (!runId) {
        sessionStorage.removeItem(SIM_RUN_STORAGE_KEY);
        return;
      }
      sessionStorage.setItem(SIM_RUN_STORAGE_KEY, String(runId));
    } catch (e) {
    }
  }

  function clearStoredSimRunId() {
    try {
      sessionStorage.removeItem(SIM_RUN_STORAGE_KEY);
    } catch (e) {
    }
  }

  function triggerMainRefresh() {
    state.snapshotsLoadedAt = 0;
    state.snapshots = null;
    if (hasEl('positions')) {
      var btn = $('btn-refresh');
      if (btn && btn.click) {
        btn.click();
      }
    }
  }

  async function refreshReviewPanel() {
    if (!hasAnyEl(['btn-review-yesterday', 'review-status', 'review-yesterday'])) {
      return null;
    }
    return loadYesterdayReview();
  }

  async function refreshSimPanel() {
    if (!hasAnyEl(['sim-status', 'sim-overview', 'sim-performance', 'sim-stage-stats', 'sim-holding-compare', 'sim-latest-run', 'sim-trades'])) {
      return null;
    }
    stopSimPolling();
    setSimStatus('正在刷新模拟盘...', false);
    var dashboard = await loadSimDashboard({ preserveStatus: true });
    if (!dashboard) {
      return null;
    }
    var latestRun = normalizeDashboardLatestRun(dashboard);
    if (latestRun && (latestRun.status === 'queued' || latestRun.status === 'running')) {
      resumeSimRun(normalizeRunId(latestRun), { silent: true });
    } else if (latestRun) {
      setSimStatus('最新状态：' + formatRunStatus(latestRun.status) + ' / ' + (latestRun.progress || '-'), getRunTone(latestRun.status));
    } else {
      setSimStatus('模拟盘已刷新。', 'success');
    }
    return dashboard;
  }

  function normalizeRunId(run) {
    return run && (run.run_id != null ? run.run_id : run.runId);
  }

  function normalizeDashboardLatestRun(dashboard) {
    if (!dashboard) return null;
    return dashboard.latest_run || dashboard.latestRun || null;
  }

  function stopSimPolling() {
    state.simPollToken += 1;
    state.activeRunId = '';
    clearStoredSimRunId();
  }

  function formatActionLabel(action) {
    if (action === 'BUY') return '加仓';
    if (action === 'SELL') return '减仓';
    if (action === 'CLOSE') return '清仓';
    if (action === 'HOLD') return '观望';
    return action || '-';
  }

  function formatRunStatus(status) {
    if (status === 'queued') return '排队中';
    if (status === 'running') return '执行中';
    if (status === 'completed') return '已完成';
    if (status === 'failed') return '已失败';
    return status || '-';
  }

  function getRunTone(status) {
    if (status === 'failed') return 'error';
    if (status === 'completed') return 'success';
    return false;
  }

  function renderEmptyState(message, actionText) {
    return '<div class="empty-state">' +
      '<div class="empty-state-title">' + esc(message || '暂无数据') + '</div>' +
      (actionText ? '<div class="muted">' + esc(actionText) + '</div>' : '') +
      '</div>';
  }

  function renderSimpleChart(points) {
    if (!Array.isArray(points) || !points.length) {
      return renderEmptyState('暂无收益曲线', '初始化并运行一次 AI 模拟盘后，这里会展示资产变化。');
    }
    var width = 720;
    var height = 240;
    var padding = 28;
    var values = points.map(function (item) { return Number(item.asset); }).filter(function (n) { return isFinite(n); });
    if (!values.length) {
      return renderEmptyState('暂无收益曲线', '初始化并运行一次 AI 模拟盘后，这里会展示资产变化。');
    }
    var min = Math.min.apply(null, values);
    var max = Math.max.apply(null, values);
    if (min === max) {
      min -= 1;
      max += 1;
    }
    var usableWidth = width - padding * 2;
    var usableHeight = height - padding * 2;
    var coords = points.map(function (item, index) {
      var ratioX = points.length <= 1 ? 0.5 : index / (points.length - 1);
      var ratioY = (Number(item.asset) - min) / (max - min);
      return {
        x: padding + usableWidth * ratioX,
        y: height - padding - usableHeight * ratioY,
        label: item.label,
        value: item.asset
      };
    });
    var first = coords[0];
    var middle = coords[Math.floor((coords.length - 1) / 2)];
    var last = coords[coords.length - 1];
    var labels = [first, middle, last].filter(function (item, index, arr) {
      return arr.findIndex(function (candidate) { return candidate.label === item.label; }) === index;
    });
    return '' +
      '<div class="sim-chart-wrap">' +
      '<svg class="sim-chart" viewBox="0 0 ' + width + ' ' + height + '" role="img" aria-label="模拟盘收益曲线">' +
      '<line class="sim-grid-line" x1="' + padding + '" y1="' + padding + '" x2="' + (width - padding) + '" y2="' + padding + '"></line>' +
      '<line class="sim-grid-line" x1="' + padding + '" y1="' + (height / 2).toFixed(2) + '" x2="' + (width - padding) + '" y2="' + (height / 2).toFixed(2) + '"></line>' +
      '<line class="sim-grid-line" x1="' + padding + '" y1="' + (height - padding) + '" x2="' + (width - padding) + '" y2="' + (height - padding) + '"></line>' +
      '<polyline class="sim-line" points="' + esc(coords.map(function (item) { return item.x.toFixed(2) + ',' + item.y.toFixed(2); }).join(' ')) + '"></polyline>' +
      coords.map(function (item, index) {
        return '<circle class="sim-point' + (index === coords.length - 1 ? ' is-last' : '') + '" cx="' + item.x.toFixed(2) + '" cy="' + item.y.toFixed(2) + '" r="' + (index === coords.length - 1 ? '4.5' : '3') + '"></circle>';
      }).join('') +
      labels.map(function (item, index) {
        var anchor = index === 0 ? 'start' : (index === labels.length - 1 ? 'end' : 'middle');
        return '<text class="sim-chart-label" x="' + item.x.toFixed(2) + '" y="' + (height - 6) + '" text-anchor="' + anchor + '">' + esc(item.label || '-') + '</text>';
      }).join('') +
      '<text class="sim-chart-value" x="' + (width - padding) + '" y="' + (padding - 6) + '" text-anchor="end">' + esc(fmtNum(max, 2)) + '</text>' +
      '<text class="sim-chart-value" x="' + (width - padding) + '" y="' + ((height / 2) - 6).toFixed(2) + '" text-anchor="end">' + esc(fmtNum((max + min) / 2, 2)) + '</text>' +
      '<text class="sim-chart-value" x="' + (width - padding) + '" y="' + (height - padding - 6) + '" text-anchor="end">' + esc(fmtNum(min, 2)) + '</text>' +
      '</svg>' +
      '</div>';
  }

  function renderPositionActionTrades(trades) {
    var el = $('position-action-trades');
    if (!el) return;
    if (!Array.isArray(trades) || !trades.length) {
      el.innerHTML = '<div class="muted">暂无交易流水。</div>';
      return;
    }
    var rows = trades.map(function (item) {
      return '<tr>' +
        '<td>' + esc(item.trade_date || item.tradeDate || '-') + '</td>' +
        '<td>' + esc(item.effective_date || item.effectiveDate || '-') + '</td>' +
        '<td>' + esc(item.status || '-') + '</td>' +
        '<td>' + esc(formatActionLabel(item.action)) + '</td>' +
        '<td class="num">' + esc(fmtNum(item.units, 4)) + '</td>' +
        '<td class="num">' + esc(fmtNum(item.price, 4)) + '</td>' +
        '<td class="num">' + esc(fmtNum(item.amount, 2)) + '</td>' +
        '<td>' + esc(item.notes || '-') + '</td>' +
        '<td>' + esc(fmtDateTime(item.created_at || item.createdAt)) + '</td>' +
        '</tr>';
    }).join('');
    el.innerHTML = '<table class="table compact-table">' +
      '<thead><tr><th>提交日</th><th>生效日</th><th>状态</th><th>动作</th><th class="num">份额</th><th class="num">价格</th><th class="num">金额</th><th>备注</th><th>时间</th></tr></thead>' +
      '<tbody>' + rows + '</tbody></table>';
  }

  async function fetchPositions() {
    var data = await api.apiFetch('/api/positions', { method: 'GET' });
    return Array.isArray(data) ? data : [];
  }

  async function fetchSnapshots(options) {
    var opts = options || {};
    var force = !!opts.force;
    var now = Date.now();
    if (!force && state.snapshots && (now - state.snapshotsLoadedAt) < SNAPSHOT_CACHE_TTL_MS) {
      return state.snapshots;
    }
    if (!force && state.snapshotsPromise) {
      return state.snapshotsPromise;
    }
    state.snapshotsPromise = api.apiFetch('/api/market/snapshots', { method: 'GET' }).then(function (data) {
      state.snapshots = data && Array.isArray(data.items) ? data.items : [];
      state.snapshotsLoadedAt = Date.now();
      return state.snapshots;
    }).finally(function () {
      state.snapshotsPromise = null;
    });
    return state.snapshotsPromise;
  }

  async function loadPositionTrades(positionId) {
    var trades = await api.apiFetch('/api/positions/' + encodeURIComponent(String(positionId)) + '/trades', { method: 'GET' });
    renderPositionActionTrades(Array.isArray(trades) ? trades : []);
  }

  function closePositionActionModal() {
    var modal = $('position-action-modal');
    if (!modal) return;
    modal.hidden = true;
    state.positionActionPositionId = null;
    setPositionActionStatus('', false);
  }

  function syncPositionActionForm() {
    var form = getPositionActionForm();
    if (!form) return;
    var action = String(form.elements.namedItem('action').value || 'BUY');
    var unitsInput = form.elements.namedItem('units');
    if (action === 'CLOSE') {
      unitsInput.value = '';
      unitsInput.disabled = true;
      unitsInput.placeholder = '清仓时自动按全部份额卖出';
    } else {
      unitsInput.disabled = false;
      unitsInput.placeholder = '请输入本次操作份额';
    }
  }

  async function suggestPositionActionPrice(positionId) {
    var form = getPositionActionForm();
    if (!form) return;
    try {
      var snapshots = await fetchSnapshots();
      var snapshot = snapshots.find(function (item) { return String(item.position_id) === String(positionId); });
      var value = snapshot && snapshot.latest_price_or_nav != null ? Number(snapshot.latest_price_or_nav) : 0;
      var latestNav = snapshot && snapshot.last_nav != null ? Number(snapshot.last_nav) : (snapshot && snapshot.lastNav != null ? Number(snapshot.lastNav) : null);
      var pricingUsable = !!(snapshot && (snapshot.pricing_usable_for_trade === true || snapshot.pricingUsableForTrade === true));
      var valueLabel = snapshot && (snapshot.display_value_label || snapshot.displayValueLabel) ? (snapshot.display_value_label || snapshot.displayValueLabel) : '当前价格';
      var latestNavLabel = latestNav != null ? ('；最新净值/上一收盘参考：' + fmtNum(latestNav, 4)) : '';
      var sourceLabel = snapshot && (snapshot.data_source_label || snapshot.dataSourceLabel) ? (snapshot.data_source_label || snapshot.dataSourceLabel) : '';
      var disclaimer = snapshot && (snapshot.data_disclaimer || snapshot.dataDisclaimer) ? (snapshot.data_disclaimer || snapshot.dataDisclaimer) : '';
      var detail = [valueLabel, sourceLabel].filter(function (item) { return !!item; }).join(' / ');
      if (pricingUsable && value > 0 && !String(form.elements.namedItem('price').value || '').trim()) {
        form.elements.namedItem('price').value = String(value);
        setPositionActionStatus((detail ? ('已自动带入参考价：' + detail) : '已自动带入参考价') + latestNavLabel, false);
        return;
      }
      if (snapshot && !pricingUsable) {
        setPositionActionStatus((detail ? ('当前仅有“' + detail + '”') : '当前价格口径') + '，不适合直接成交，请手动输入真实成交价格。' + (disclaimer ? ' ' + disclaimer : ''), true);
        return;
      }
      setPositionActionStatus('', false);
    } catch (e) {
    }
  }

  async function openPositionActionModal(positionId) {
    if (!ensureAuthedOrRedirect()) return;
    setPositionActionStatus('加载持仓中...', false);
    try {
      var positions = await fetchPositions();
      var position = positions.find(function (item) { return String(item.id) === String(positionId); });
      if (!position) {
        throw new Error('未找到持仓记录');
      }
      state.positionActionPositionId = position.id;
      var modal = $('position-action-modal');
      var form = getPositionActionForm();
      var target = $('position-action-target');
      if (!modal || !form || !target) return;
      form.reset();
      form.elements.namedItem('position_id').value = String(position.id);
      form.elements.namedItem('action').value = 'BUY';
      form.elements.namedItem('trade_date').value = todayText();
      target.innerHTML = '' +
        '<div class="position-action-summary">' +
        '<div><span class="strong">' + esc(position.name || '-') + '</span>（' + esc(position.code || '-') + '）</div>' +
        '<div class="muted">' + esc(assetTypeLabel(position.asset_type)) + ' / ' + esc(position.market || '-') + ' / ' + esc(position.currency || '-') + '</div>' +
        '<div class="muted">当前份额：' + esc(fmtNum(position.units, 4)) + ' / 成本：' + esc(fmtNum(position.avg_cost, 4)) + '</div>' +
        '</div>';
      syncPositionActionForm();
      modal.hidden = false;
      setPositionActionStatus('加载交易流水中...', false);
      await Promise.all([loadPositionTrades(position.id), suggestPositionActionPrice(position.id)]);
      if (!$('position-action-status') || !$('position-action-status').textContent) {
        setPositionActionStatus('', false);
      }
    } catch (e) {
      setPositionActionStatus(e && e.message ? e.message : '加载失败', true);
    }
  }

  async function submitPositionAction() {
    if (!ensureAuthedOrRedirect()) return;
    var form = getPositionActionForm();
    if (!form) return;
    var positionId = String(form.elements.namedItem('position_id').value || '').trim();
    var action = String(form.elements.namedItem('action').value || '').trim();
    var units = String(form.elements.namedItem('units').value || '').trim();
    var price = String(form.elements.namedItem('price').value || '').trim();
    var tradeDate = String(form.elements.namedItem('trade_date').value || '').trim();
    var notes = String(form.elements.namedItem('notes').value || '').trim();
    if (!positionId) {
      setPositionActionStatus('缺少持仓信息', true);
      return;
    }
    if (!price) {
      setPositionActionStatus('请输入价格或净值', true);
      return;
    }
    if (action !== 'CLOSE' && !units) {
      setPositionActionStatus('请输入操作份额', true);
      return;
    }
    var payload = {
      action: action,
      price: Number(price),
      trade_date: tradeDate || null,
      notes: notes || null
    };
    if (action !== 'CLOSE') {
      payload.units = Number(units);
    }
    try {
      setPositionActionStatus('提交中...', false);
      await api.apiFetch('/api/positions/' + encodeURIComponent(positionId) + '/actions', {
        method: 'POST',
        body: JSON.stringify(payload)
      });
      setPositionActionStatus('已提交，将于次日生效（T+1）', 'success');
      await loadPositionTrades(positionId);
      triggerMainRefresh();
      scheduleSimRefresh(800);
    } catch (e) {
      setPositionActionStatus(e && e.message ? e.message : '提交失败', true);
    }
  }

  function decoratePositionRows() {
    var container = $('positions');
    if (!container) return;
    Array.prototype.forEach.call(container.querySelectorAll('tr[data-position-row-id]'), function (row) {
      var cell = row.querySelector('.actions-cell');
      if (!cell) return;
      if (cell.querySelector('[data-integrated-action="position-action"]')) return;
      var id = row.getAttribute('data-position-row-id');
      var btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'btn btn-secondary btn-sm';
      btn.setAttribute('data-integrated-action', 'position-action');
      btn.setAttribute('data-id', id);
      btn.textContent = '加/减仓';
      cell.insertBefore(btn, cell.firstChild);
    });
  }

  function reviewWinnerLabel(winner) {
    if (winner === 'human') return '你更优';
    if (winner === 'ai') return 'AI 更优';
    if (winner === 'tie') return '平局';
    if (winner === 'not_comparable') return '暂不可比';
    if (winner === 'human_only') return '仅你操作';
    if (winner === 'ai_only') return '仅 AI 操作';
    if (winner === 'none') return '暂无结论';
    return winner || '-';
  }

  function reviewToneClass(winner) {
    if (winner === 'human') return 'is-positive';
    if (winner === 'ai') return 'is-negative';
    if (winner === 'tie') return 'is-muted';
    if (winner === 'human_only' || winner === 'ai_only') return 'is-warning';
    if (winner === 'not_comparable' || winner === 'none') return 'is-muted';
    return '';
  }

  function renderReviewSummaryCard(title, summary) {
    if (!summary) {
      return '<div class="sim-stat-card"><div class="sim-stat-title">' + esc(title) + '</div><div class="sim-stat-helper">暂无数据</div></div>';
    }
    var tradeCount = summary.trade_count != null ? summary.trade_count : summary.tradeCount || 0;
    var comparableCount = summary.comparable_count != null ? summary.comparable_count : summary.comparableCount || 0;
    var betterCount = summary.better_count != null ? summary.better_count : summary.betterCount || 0;
    var worseCount = summary.worse_count != null ? summary.worse_count : summary.worseCount || 0;
    var flatCount = summary.flat_count != null ? summary.flat_count : summary.flatCount || 0;
    return '<div class="sim-stat-card">' +
      '<div class="sim-stat-title">' + esc(title) + '</div>' +
      '<div class="sim-stat-value">' + esc(fmtSignedPct(summary.score)) + '</div>' +
      '<div class="sim-stat-helper">动作数 ' + esc(String(tradeCount)) +
      ' / 可比 ' + esc(String(comparableCount)) +
      ' / 胜出 ' + esc(String(betterCount)) +
      ' / 落后 ' + esc(String(worseCount)) +
      ' / 持平 ' + esc(String(flatCount)) + '</div>' +
      '</div>';
  }

  function renderReviewRows(items, mode) {
    if (!Array.isArray(items) || !items.length) {
      return '<div class="muted review-empty">暂无数据。</div>';
    }
    var rows = items.map(function (item) {
      var toneClass = reviewToneClass(item.winner);
      return '<tr>' +
        '<td><div class="strong">' + esc(item.name || '-') + '</div><div class="muted">' + esc(item.code || '-') + '</div></td>' +
        '<td>' + esc(formatActionLabel(item.human_action || item.humanAction || '-')) + '</td>' +
        '<td class="num">' + esc(fmtNum(item.human_trade_price != null ? item.human_trade_price : item.humanTradePrice, 4)) + '</td>' +
        '<td class="num ' + esc(colorClassForNumber(item.human_score_pct != null ? item.human_score_pct : item.humanScorePct)) + '">' + esc(fmtSignedPct(item.human_score_pct != null ? item.human_score_pct : item.humanScorePct)) + '</td>' +
        '<td>' + esc(formatActionLabel(item.ai_action || item.aiAction || '-')) + '</td>' +
        '<td class="num">' + esc(fmtNum(item.ai_trade_price != null ? item.ai_trade_price : item.aiTradePrice, 4)) + '</td>' +
        '<td class="num ' + esc(colorClassForNumber(item.ai_score_pct != null ? item.ai_score_pct : item.aiScorePct)) + '">' + esc(fmtSignedPct(item.ai_score_pct != null ? item.ai_score_pct : item.aiScorePct)) + '</td>' +
        '<td><span class="pill review-result-pill ' + esc(toneClass) + '">' + esc(reviewWinnerLabel(item.winner)) + '</span></td>' +
        '<td>' + esc(item.comment || '-') + '</td>' +
        '</tr>';
    }).join('');
    if (mode === 'single') {
      return '<table class="table compact-table review-table">' +
        '<thead><tr><th>标的</th><th>人类动作</th><th class="num">人类价格</th><th class="num">人类得分</th><th>AI 动作</th><th class="num">AI 价格</th><th class="num">AI 得分</th><th>结论</th><th>说明</th></tr></thead>' +
        '<tbody>' + rows + '</tbody></table>';
    }
    return '<table class="table compact-table review-table">' +
      '<thead><tr><th>标的</th><th>人类动作</th><th class="num">人类价格</th><th class="num">人类得分</th><th>AI 动作</th><th class="num">AI 价格</th><th class="num">AI 得分</th><th>结论</th><th>说明</th></tr></thead>' +
      '<tbody>' + rows + '</tbody></table>';
  }

  function renderReviewPanel(review) {
    var el = $('review-yesterday');
    if (!el) return;
    if (!review) {
      el.innerHTML = renderEmptyState('还没有复盘结果', '点击“复盘昨日操作”后，这里会显示你和 AI 昨天的操作对比。');
      return;
    }
    var compareItems = review.item_comparisons || review.itemComparisons || [];
    var humanOnlyItems = review.human_only_items || review.humanOnlyItems || [];
    var aiOnlyItems = review.ai_only_items || review.aiOnlyItems || [];
    el.innerHTML = '' +
      '<div class="review-panel">' +
      '<div class="review-summary-banner ' + esc(reviewToneClass(review.winner)) + '">' +
      '<div class="review-summary-head">' +
      '<div class="strong">结论：' + esc(reviewWinnerLabel(review.winner)) + '</div>' +
      '<div class="muted">复盘日期：' + esc(review.review_date || review.reviewDate || '-') + '</div>' +
      '</div>' +
      '<div class="muted">' + esc(review.summary_text || review.summaryText || '') + '</div>' +
      '</div>' +
      '<div class="sim-overview-grid review-summary-grid">' +
      renderReviewSummaryCard('你的昨日动作', review.human_summary || review.humanSummary) +
      renderReviewSummaryCard('AI 昨日动作', review.ai_summary || review.aiSummary) +
      '</div>' +
      '<div class="review-section review-compare-section">' +
      '<div class="subsection-head"><h3>可比较标的</h3><div class="muted">共 ' + esc(String(compareItems.length)) + ' 项</div></div>' +
      '<div class="table-wrap review-table-wrap">' + renderReviewRows(compareItems, 'compare') + '</div>' +
      '</div>' +
      '<div class="split-grid inner-gap review-split-grid">' +
      '<section class="sim-panel review-side-panel"><div class="subsection-head"><h3>仅你操作</h3><div class="muted">共 ' + esc(String(humanOnlyItems.length)) + ' 项</div></div><div class="table-wrap review-table-wrap">' + renderReviewRows(humanOnlyItems, 'single') + '</div></section>' +
      '<section class="sim-panel review-side-panel"><div class="subsection-head"><h3>仅 AI 操作</h3><div class="muted">共 ' + esc(String(aiOnlyItems.length)) + ' 项</div></div><div class="table-wrap review-table-wrap">' + renderReviewRows(aiOnlyItems, 'single') + '</div></section>' +
      '</div>' +
      '</div>';
  }

  async function loadYesterdayReview() {
    if (!ensureAuthedOrRedirect()) return null;
    try {
      state.reviewLoading = true;
      setButtonBusy('btn-review-yesterday', true, '复盘昨日操作', '复盘中...');
      setReviewStatus('正在分析昨天你和 AI 的操作...', false);
      var review = await api.apiFetch('/api/review/yesterday-human-vs-ai', { method: 'GET' });
      state.reviewYesterday = review || null;
      renderReviewPanel(state.reviewYesterday);
      setReviewStatus('复盘完成。', 'success');
      return state.reviewYesterday;
    } catch (e) {
      state.reviewYesterday = null;
      renderReviewPanel(null);
      setReviewStatus(e && e.message ? e.message : '复盘失败', true);
      return null;
    } finally {
      state.reviewLoading = false;
      setButtonBusy('btn-review-yesterday', false, '复盘昨日操作', '复盘中...');
    }
  }

  function renderSimOverview(dashboard) {
    var el = $('sim-overview');
    if (!el) return;
    if (!dashboard) {
      el.innerHTML = renderEmptyState('模拟盘尚未初始化', '点击上方“初始化模拟盘”，系统会以你当前真实持仓为基础建立 AI 账户：超过 10000 元则按比例压缩到上限，低于 10000 元则按真实持仓投入并保留剩余现金。');
      return;
    }
    var initialPrincipal = Number(dashboard.initial_principal != null ? dashboard.initial_principal : dashboard.initialPrincipal) || 0;
    var startingAsset = Number(dashboard.starting_asset != null ? dashboard.starting_asset : dashboard.startingAsset) || 0;
    var latestAsset = Number(dashboard.latest_asset != null ? dashboard.latest_asset : dashboard.latestAsset) || 0;
    var cashBalance = Number(dashboard.cash_balance != null ? dashboard.cash_balance : dashboard.cashBalance) || 0;
    var marketValue = Number(dashboard.market_value != null ? dashboard.market_value : dashboard.marketValue) || 0;
    var holdingProfit = Number(dashboard.holding_profit != null ? dashboard.holding_profit : dashboard.holdingProfit);
    if (!isFinite(holdingProfit)) holdingProfit = initialPrincipal > 0 ? (marketValue - initialPrincipal) : 0;
    var holdingReturnPct = Number(dashboard.holding_return_pct != null ? dashboard.holding_return_pct : dashboard.holdingReturnPct);
    if (!isFinite(holdingReturnPct)) holdingReturnPct = initialPrincipal > 0 ? (holdingProfit * 100 / initialPrincipal) : 0;
    var accountProfit = Number(dashboard.account_profit != null ? dashboard.account_profit : dashboard.accountProfit);
    if (!isFinite(accountProfit)) accountProfit = initialPrincipal > 0 ? (latestAsset - initialPrincipal) : 0;
    var accountReturnPct = Number(dashboard.account_return_pct != null ? dashboard.account_return_pct : dashboard.accountReturnPct);
    if (!isFinite(accountReturnPct)) accountReturnPct = initialPrincipal > 0 ? (accountProfit * 100 / initialPrincipal) : 0;
    var cards = [
      { title: '初始投入本金', value: fmtNum(initialPrincipal, 2), helper: '初始化时按真实持仓镜像进入 AI 账户的本金' },
      { title: '当前总资产', value: fmtNum(latestAsset, 2), helper: '现金 + 持仓市值', className: colorClassForNumber(accountProfit) },
      { title: '现金余额', value: fmtNum(cashBalance, 2), helper: '可用于下一次买入的现金' },
      { title: '持仓市值', value: fmtNum(marketValue, 2), helper: '按实时净值 / 价格估算' },
      { title: '持仓浮盈亏', value: fmtSignedNum(holdingProfit, 2), helper: '持仓市值 - 初始投入本金，与首页真实持仓口径对齐', className: colorClassForNumber(holdingProfit) },
      { title: '持仓收益率', value: fmtSignedPct(holdingReturnPct), helper: '按初始投入本金计算的持仓收益率', className: colorClassForNumber(holdingReturnPct) },
      { title: '账户总收益', value: fmtSignedNum(accountProfit, 2), helper: '持仓市值 - 初始投入本金（不含现金余额）', className: colorClassForNumber(accountProfit) },
      { title: '账户总收益率', value: fmtSignedPct(accountReturnPct), helper: '按初始投入本金计算，不包含现金余额', className: colorClassForNumber(accountReturnPct) },
      { title: '账户约束上限', value: '10000', helper: '这是 AI 模拟账户可使用的总本金上限，不等于实际投入本金' }
    ];
    el.innerHTML = '<div class="sim-overview-grid">' + cards.map(function (card) {
      return '<div class="sim-stat-card ' + esc(card.className || '') + '">' +
        '<div class="sim-stat-title">' + esc(card.title) + '</div>' +
        '<div class="sim-stat-value">' + esc(card.value) + '</div>' +
        '<div class="sim-stat-helper">' + esc(card.helper) + '</div>' +
        '</div>';
    }).join('') + '</div>';
  }

  function renderSimPerformance(dashboard) {
    var el = $('sim-performance');
    if (!el) return;
    var points = dashboard && Array.isArray(dashboard.performance) ? dashboard.performance : [];
    el.innerHTML = renderSimpleChart(points);
  }

  function renderSimStageStats(dashboard) {
    var el = $('sim-stage-stats');
    if (!el) return;
    var items = dashboard && Array.isArray(dashboard.stage_stats) ? dashboard.stage_stats : [];
    if (!items.length) {
      el.innerHTML = renderEmptyState('暂无阶段统计', '完成一次模拟运行后，这里会显示 7 / 30 / 90 天和累计统计。');
      return;
    }
    el.innerHTML = '<div class="sim-stage-grid">' + items.map(function (item) {
      return '<div class="sim-stage-card">' +
        '<div class="sim-stage-label">' + esc(item.label || '-') + '</div>' +
        '<div class="sim-stage-profit ' + esc(colorClassForNumber(item.profit)) + '">' + esc(fmtSignedNum(item.profit, 2)) + '</div>' +
        '<div class="sim-stage-return ' + esc(colorClassForNumber(item.return_pct || item.returnPct)) + '">' + esc(fmtSignedPct(item.return_pct != null ? item.return_pct : item.returnPct)) + '</div>' +
        '</div>';
    }).join('') + '</div>';
  }

  function renderSimHoldingCompare(dashboard) {
    var el = $('sim-holding-compare');
    if (!el) return;
    var items = dashboard && Array.isArray(dashboard.holding_compare) ? dashboard.holding_compare : [];
    if (!items.length) {
      el.innerHTML = renderEmptyState('暂无持仓对比', '初始化模拟盘后，这里会比较真实持仓和 AI 模拟持仓。');
      return;
    }
    var rows = items.map(function (item) {
      var realAmount = Number(item.real_amount != null ? item.real_amount : item.realAmount) || 0;
      var simAmount = Number(item.sim_amount != null ? item.sim_amount : item.simAmount) || 0;
      var diff = simAmount - realAmount;
      return '<tr>' +
        '<td><div class="strong">' + esc(item.name || '-') + '</div><div class="muted">' + esc(item.code || '-') + '</div></td>' +
        '<td class="num">' + esc(fmtNum(item.real_units != null ? item.real_units : item.realUnits, 4)) + '</td>' +
        '<td class="num">' + esc(fmtNum(realAmount, 2)) + '</td>' +
        '<td class="num">' + esc(fmtNum(item.sim_units != null ? item.sim_units : item.simUnits, 4)) + '</td>' +
        '<td class="num">' + esc(fmtNum(simAmount, 2)) + '</td>' +
        '<td class="num ' + esc(colorClassForNumber(diff)) + '">' + esc(fmtSignedNum(diff, 2)) + '</td>' +
        '</tr>';
    }).join('');
    el.innerHTML = '<table class="table compact-table">' +
      '<thead><tr><th>标的</th><th class="num">真实份额</th><th class="num">真实金额</th><th class="num">模拟份额</th><th class="num">模拟金额</th><th class="num">金额差</th></tr></thead>' +
      '<tbody>' + rows + '</tbody></table>';
  }

  function renderDecisionActions(result) {
    var actions = result && Array.isArray(result.actions) ? result.actions : [];
    if (!actions.length) {
      return '<div class="muted">暂无动作明细。</div>';
    }
    return '<div class="sim-action-list">' + actions.map(function (item) {
      return '<div class="sim-action-item">' +
        '<div class="sim-action-head">' +
        '<div><span class="strong">' + esc(item.name || item.code || '-') + '</span> <span class="muted">' + esc(item.code || '-') + '</span></div>' +
        '<span class="pill">' + esc(formatActionLabel(item.action)) + ' / ' + esc(item.status || '-') + '</span>' +
        '</div>' +
        '<div class="sim-action-meta">' +
        '<span>计划金额：' + esc(fmtNum(item.amount, 2)) + '</span>' +
        '<span>执行金额：' + esc(fmtNum(item.executed_amount != null ? item.executed_amount : item.executedAmount, 2)) + '</span>' +
        '<span>执行份额：' + esc(fmtNum(item.executed_units != null ? item.executed_units : item.executedUnits, 4)) + '</span>' +
        '</div>' +
        '<div class="muted">' + esc(item.reason || '-') + '</div>' +
        '</div>';
    }).join('') + '</div>';
  }

  function renderDecisionBasisList(items, emptyText) {
    if (!Array.isArray(items) || !items.length) {
      return '<div class="muted">' + esc(emptyText || '暂无内容。') + '</div>';
    }
    return '<ul class="sim-preview-list">' + items.map(function (item) {
      return '<li>' + esc(item || '-') + '</li>';
    }).join('') + '</ul>';
  }

  function renderPreviewDecisionActions(result) {
    var actions = result && Array.isArray(result.actions) ? result.actions : [];
    if (!actions.length) {
      return '<div class="muted">暂无拟执行动作。</div>';
    }
    return '<div class="sim-preview-actions">' + actions.map(function (item) {
      return '<div class="sim-preview-action-item">' +
        '<div class="sim-preview-action-head">' +
        '<div>' +
        '<div class="strong">' + esc(item.name || item.code || '-') + '</div>' +
        '<div class="muted">' + esc(item.code || '-') + ' / ' + esc(assetTypeLabel(item.assetType || item.asset_type)) + '</div>' +
        '</div>' +
        '<div class="sim-preview-action-side">' +
        '<span class="pill">' + esc(formatActionLabel(item.action)) + '</span>' +
        (item.priority != null ? '<span class="pill">优先级 ' + esc(String(item.priority)) + '</span>' : '') +
        '</div>' +
        '</div>' +
        '<div class="sim-preview-action-meta">' +
        '<span>计划金额：' + esc(fmtNum(item.amount, 2)) + '</span>' +
        '<span>状态：' + esc(item.status || 'pending') + '</span>' +
        '</div>' +
        '<div class="muted">' + esc(item.reason || '-') + '</div>' +
        '</div>';
    }).join('') + '</div>';
  }

  function renderSimPreviewModal(preview) {
    var body = $('sim-preview-body');
    if (!body) return;
    if (!preview) {
      body.innerHTML = '<div class="muted">暂无预览内容。</div>';
      return;
    }
    var result = preview.result || {};
    body.innerHTML = '' +
      '<div class="sim-preview-summary-grid">' +
      '<div class="sim-preview-stat"><div class="sim-preview-stat-title">生成时间</div><div class="sim-preview-stat-value">' + esc(fmtDateTime(preview.generated_at || preview.generatedAt)) + '</div></div>' +
      '<div class="sim-preview-stat"><div class="sim-preview-stat-title">起始资产</div><div class="sim-preview-stat-value">' + esc(fmtNum(preview.starting_asset != null ? preview.starting_asset : preview.startingAsset, 2)) + '</div></div>' +
      '<div class="sim-preview-stat"><div class="sim-preview-stat-title">现金余额</div><div class="sim-preview-stat-value">' + esc(fmtNum(preview.cash_balance != null ? preview.cash_balance : preview.cashBalance, 2)) + '</div></div>' +
      '<div class="sim-preview-stat"><div class="sim-preview-stat-title">持仓市值</div><div class="sim-preview-stat-value">' + esc(fmtNum(preview.market_value != null ? preview.market_value : preview.marketValue, 2)) + '</div></div>' +
      '</div>' +
      '<div class="sim-preview-section">' +
      '<div class="sim-preview-section-title">AI 对当前模拟盘的判断</div>' +
      '<div class="sim-preview-overview">' + esc(result.portfolio_view || result.portfolioView || '暂无组合观点。') + '</div>' +
      '</div>' +
      ((result.risk_warning || result.riskWarning) ? ('<div class="sim-preview-warning">风险提示：' + esc(result.risk_warning || result.riskWarning) + '</div>') : '') +
      '<div class="sim-preview-split-grid">' +
      '<div class="sim-preview-section">' +
      '<div class="sim-preview-section-title">决策依据</div>' +
      renderDecisionBasisList(result.decision_basis || result.decisionBasis, '暂无决策依据。') +
      '</div>' +
      '<div class="sim-preview-section">' +
      '<div class="sim-preview-section-title">数据质量说明</div>' +
      renderDecisionBasisList(result.data_quality_notes || result.dataQualityNotes, '暂无额外说明。') +
      '</div>' +
      '</div>' +
      '<div class="sim-preview-section">' +
      '<div class="sim-preview-section-title">本次拟执行动作</div>' +
      renderPreviewDecisionActions(result) +
      '</div>';
  }

  function renderLatestRun(run) {
    var el = $('sim-latest-run');
    if (!el) return;
    if (!run) {
      el.innerHTML = renderEmptyState('暂无运行记录', '初始化模拟盘后，点击“执行今日模拟”开始生成 AI 操作。');
      return;
    }
    var status = run.status || '-';
    var result = run.result || null;
    el.innerHTML = '<div class="sim-run-card">' +
      '<div class="sim-run-head">' +
      '<div>' +
      '<div class="strong">运行状态：' + esc(formatRunStatus(status)) + '</div>' +
      '<div class="muted">运行日期：' + esc(run.run_date || run.runDate || '-') + ' / 更新时间：' + esc(fmtDateTime(run.updated_at || run.updatedAt)) + '</div>' +
      '</div>' +
      '<span class="pill sim-run-pill sim-run-' + esc(status) + '">' + esc(formatRunStatus(status)) + '</span>' +
      '</div>' +
      '<div class="sim-run-meta">' +
      '<span>起始资产：' + esc(fmtNum(run.starting_asset != null ? run.starting_asset : run.startingAsset, 2)) + '</span>' +
      '<span>结束资产：' + esc(fmtNum(run.ending_asset != null ? run.ending_asset : run.endingAsset, 2)) + '</span>' +
      '<span>现金：' + esc(fmtNum(run.cash_balance != null ? run.cash_balance : run.cashBalance, 2)) + '</span>' +
      '<span>持仓：' + esc(fmtNum(run.market_value != null ? run.market_value : run.marketValue, 2)) + '</span>' +
      '</div>' +
      '<div class="sim-run-progress">' + esc(run.progress || '-') + '</div>' +
      ((run.error || '').trim() ? '<div class="error">' + esc(run.error) + '</div>' : '') +
      (result ? ('<div class="hr"></div>' +
        '<div class="muted sim-run-provider">' + esc((result.provider || 'rules') + (result.provider_detail || result.providerDetail ? (' / ' + (result.provider_detail || result.providerDetail)) : '')) + '</div>' +
        (result.portfolio_view || result.portfolioView ? '<div class="sim-run-overview">' + esc(result.portfolio_view || result.portfolioView) + '</div>' : '') +
        renderDecisionActions(result)) : '<div class="muted">等待运行结果...</div>') +
      '</div>';
  }

  function renderSimTrades(dashboard) {
    var el = $('sim-trades');
    if (!el) return;
    var items = dashboard && Array.isArray(dashboard.trades) ? dashboard.trades : [];
    if (!items.length) {
      el.innerHTML = renderEmptyState('暂无模拟流水', '执行一次 AI 模拟盘后，这里会展示买卖流水。');
      return;
    }
    var rows = items.map(function (item) {
      return '<tr>' +
        '<td>' + esc(item.trade_date || item.tradeDate || '-') + '</td>' +
        '<td>' + esc(item.effective_date || item.effectiveDate || '-') + '</td>' +
        '<td>' + esc(item.status || '-') + '</td>' +
        '<td>' + esc(formatActionLabel(item.action)) + '</td>' +
        '<td><div class="strong">' + esc(item.name || '-') + '</div><div class="muted">' + esc(item.code || '-') + '</div></td>' +
        '<td class="num">' + esc(fmtNum(item.price, 4)) + '</td>' +
        '<td class="num">' + esc(fmtNum(item.units, 4)) + '</td>' +
        '<td class="num">' + esc(fmtNum(item.amount, 2)) + '</td>' +
        '<td>' + esc(item.reason || '-') + '</td>' +
        '</tr>';
    }).join('');
    el.innerHTML = '<table class="table compact-table">' +
      '<thead><tr><th>提交日</th><th>生效日</th><th>状态</th><th>动作</th><th>标的</th><th class="num">价格</th><th class="num">份额</th><th class="num">金额</th><th>原因</th></tr></thead>' +
      '<tbody>' + rows + '</tbody></table>';
  }

  function renderSimDashboard(dashboard) {
    renderSimOverview(dashboard);
    renderSimPerformance(dashboard);
    renderSimStageStats(dashboard);
    renderSimHoldingCompare(dashboard);
    renderLatestRun(normalizeDashboardLatestRun(dashboard));
    renderSimTrades(dashboard);
  }

  async function loadSimDashboard(options) {
    options = options || {};
    if (!ensureAuthedOrRedirect()) return null;
    try {
      var dashboard = await api.apiFetch('/api/sim/dashboard', { method: 'GET' });
      state.simDashboard = dashboard || null;
      renderSimDashboard(state.simDashboard);
      if (!options.preserveStatus) {
        var latestRun = normalizeDashboardLatestRun(state.simDashboard);
        if (latestRun) {
          setSimStatus('最新状态：' + formatRunStatus(latestRun.status) + ' / ' + (latestRun.progress || '-'), getRunTone(latestRun.status));
        } else {
          setSimStatus('模拟盘已初始化，等待首次运行。', false);
        }
      }
      var latest = normalizeDashboardLatestRun(state.simDashboard);
      if (latest && (latest.status === 'queued' || latest.status === 'running')) {
        resumeSimRun(normalizeRunId(latest), { silent: true });
      }
      return state.simDashboard;
    } catch (e) {
      state.simDashboard = null;
      renderSimDashboard(null);
      var message = e && e.message ? e.message : '加载模拟盘失败';
      if ((e && e.status === 404) || /not initialized/i.test(message) || /未初始化/.test(message)) {
        setSimStatus('模拟盘尚未初始化。点击“初始化模拟盘”开始。', false);
        return null;
      }
      setSimStatus(message, true);
      return null;
    }
  }

  async function resumeSimRun(runId, options) {
    options = options || {};
    if (!runId || !ensureAuthedOrRedirect()) {
      stopSimPolling();
      return;
    }
    stopSimPolling();
    state.activeRunId = String(runId);
    storeSimRunId(runId);
    var token = state.simPollToken;
    if (!options.silent) {
      setSimStatus('正在获取模拟运行状态...', false);
    }
    while (state.simPollToken === token && state.activeRunId === String(runId)) {
      try {
        var run = await api.apiFetch('/api/sim/runs/' + encodeURIComponent(String(runId)), { method: 'GET' });
        state.simDashboard = state.simDashboard || {};
        state.simDashboard.latest_run = run;
        renderLatestRun(run);
        setSimStatus('模拟盘：' + formatRunStatus(run.status) + ' / ' + (run.progress || '-'), getRunTone(run.status));
        if (run.status === 'completed' || run.status === 'failed') {
          stopSimPolling();
          await loadSimDashboard({ preserveStatus: true });
          if (run.status === 'completed') {
            setSimStatus((run.progress || 'AI 模拟操盘已完成。'), 'success');
          } else {
            setSimStatus(run.error || 'AI 模拟操盘失败。', true);
          }
          return;
        }
      } catch (e) {
        setSimStatus(e && e.message ? e.message : '获取运行状态失败', true);
        return;
      }
      await delay(1500);
    }
  }

  async function initSimAccount() {
    if (!ensureAuthedOrRedirect()) return;
    if (!window.confirm('确认按当前真实持仓重建 AI 模拟盘吗？这会覆盖现有模拟盘数据。')) {
      return;
    }
    try {
      setSimStatus('初始化模拟盘中...', false);
      stopSimPolling();
      var initResult = await api.apiFetch('/api/sim/init', { method: 'POST' });
      await loadSimDashboard({ preserveStatus: true });
      var investedPrincipal = Number(initResult && (initResult.initial_principal != null ? initResult.initial_principal : initResult.initialPrincipal)) || 0;
      var cashBalance = Number(initResult && (initResult.cash_balance != null ? initResult.cash_balance : initResult.cashBalance)) || 0;
      setSimStatus('模拟盘已初始化：投入本金 ' + fmtNum(investedPrincipal, 2) + '，保留现金 ' + fmtNum(cashBalance, 2) + '。', 'success');
    } catch (e) {
      setSimStatus(e && e.message ? e.message : '初始化失败', true);
    }
  }

  async function resetSimAccount() {
    if (!ensureAuthedOrRedirect()) return;
    if (state.simPreviewLoading || state.simConfirmLoading) {
      return;
    }
    if (!window.confirm('确认重置 AI 模拟账户吗？这会清空模拟账户、持仓、历史运行和交易流水。')) {
      return;
    }
    try {
      setButtonBusy('btn-sim-reset', true, '重置账户', '重置中...');
      setSimStatus('正在重置 AI 模拟账户...', false);
      stopSimPolling();
      closeSimPreviewModal();
      await api.apiFetch('/api/sim/reset', { method: 'POST' });
      await loadSimDashboard({ preserveStatus: true });
      setSimStatus('AI 模拟账户已重置。', 'success');
    } catch (e) {
      setSimStatus(e && e.message ? e.message : '重置失败', true);
    } finally {
      setButtonBusy('btn-sim-reset', false, '重置账户', '重置中...');
    }
  }

  async function runSimOnce() {
    if (!ensureAuthedOrRedirect()) return;
    if (state.simPreviewLoading || state.simConfirmLoading) {
      return;
    }
    try {
      state.simPreviewLoading = true;
      setButtonBusy('btn-sim-run', true, '执行今日模拟', '生成预览中...');
      setSimStatus('正在生成本次模拟预览...', false);
      var preview = await api.apiFetch('/api/sim/run', { method: 'POST' });
      if (!preview || !(preview.preview_id != null ? preview.preview_id : preview.previewId)) {
        throw new Error('未拿到模拟预览 ID');
      }
      state.simPreview = preview;
      renderSimPreviewModal(preview);
      setSimPreviewStatus('请先审核本次拟执行动作。确认后将提交交易为待生效（T+1），不会立即影响模拟持仓与资产。', false);
      var modal = $('sim-preview-modal');
      if (modal) {
        modal.hidden = false;
      }
      setSimStatus('已生成本次模拟预览，请确认后执行。', false);
    } catch (e) {
      setSimStatus(e && e.message ? e.message : '生成模拟预览失败', true);
    } finally {
      state.simPreviewLoading = false;
      setButtonBusy('btn-sim-run', false, '执行今日模拟', '生成预览中...');
    }
  }

  async function confirmSimPreview() {
    if (!ensureAuthedOrRedirect()) return;
    if (state.simConfirmLoading) return;
    var preview = state.simPreview;
    var previewId = preview && (preview.preview_id != null ? preview.preview_id : preview.previewId);
    if (!previewId) {
      setSimPreviewStatus('预览已失效，请重新生成。', true);
      return;
    }
    try {
      state.simConfirmLoading = true;
      setButtonBusy('btn-sim-preview-confirm', true, '确认执行', '确认执行中...');
      setSimPreviewStatus('正在提交确认执行...', false);
      var result = await api.apiFetch('/api/sim/run/confirm', {
        method: 'POST',
        body: JSON.stringify({ preview_id: previewId })
      });
      var runId = result && (result.run_id != null ? result.run_id : result.runId);
      if (!runId) {
        throw new Error('未拿到模拟任务 ID');
      }
      closeSimPreviewModal();
      setSimStatus('已确认执行：交易已提交为待生效（T+1）。正在启动模拟任务...', false);
      await resumeSimRun(runId, { silent: true });
    } catch (e) {
      state.simConfirmLoading = false;
      setButtonBusy('btn-sim-preview-confirm', false, '确认执行', '确认执行中...');
      setSimPreviewStatus(e && e.message ? e.message : '确认执行失败', true);
    }
  }

  function scheduleSimRefresh(delayMs) {
    if (!hasAnyEl(['sim-overview', 'sim-performance', 'sim-stage-stats', 'sim-holding-compare', 'sim-latest-run', 'sim-trades', 'sim-status'])) {
      return;
    }
    if (state.simRefreshTimer) {
      clearTimeout(state.simRefreshTimer);
    }
    state.simRefreshTimer = setTimeout(function () {
      loadSimDashboard({ preserveStatus: true });
    }, typeof delayMs === 'number' ? delayMs : 600);
  }

  function bindPositionActionUi() {
    var positionsEl = $('positions');
    if (!positionsEl) return;
    decoratePositionRows();
    if (state.positionObserver) {
      state.positionObserver.disconnect();
    }
    state.positionObserver = new MutationObserver(function () {
      decoratePositionRows();
      scheduleSimRefresh(900);
    });
    state.positionObserver.observe(positionsEl, { childList: true, subtree: true });

    positionsEl.addEventListener('click', function (e) {
      var target = findAttrTarget(e.target, 'data-integrated-action');
      if (!target) return;
      var action = target.getAttribute('data-integrated-action');
      var id = target.getAttribute('data-id');
      if (action === 'position-action' && id) {
        openPositionActionModal(id);
      }
    });

    var form = getPositionActionForm();
    if (form) {
      form.addEventListener('submit', function (e) {
        e.preventDefault();
        submitPositionAction();
      });
      form.elements.namedItem('action').addEventListener('change', syncPositionActionForm);
    }

    if ($('btn-close-position-action-modal')) {
      $('btn-close-position-action-modal').addEventListener('click', closePositionActionModal);
    }
    if ($('btn-cancel-position-action')) {
      $('btn-cancel-position-action').addEventListener('click', closePositionActionModal);
    }
    if ($('position-action-modal')) {
      $('position-action-modal').addEventListener('click', function (e) {
        if (e.target === $('position-action-modal')) {
          closePositionActionModal();
        }
      });
    }
  }

  function bindSimUi() {
    var hasReviewUi = hasAnyEl(['btn-review-yesterday', 'review-status', 'review-yesterday']);
    var hasSimUi = hasAnyEl(['btn-sim-init', 'btn-sim-reset', 'btn-sim-run', 'sim-status', 'sim-overview', 'sim-performance', 'sim-stage-stats', 'sim-holding-compare', 'sim-latest-run', 'sim-trades', 'sim-preview-modal']);
    if ($('btn-review-yesterday')) {
      $('btn-review-yesterday').addEventListener('click', loadYesterdayReview);
    }
    if ($('btn-sim-init')) {
      $('btn-sim-init').addEventListener('click', initSimAccount);
    }
    if ($('btn-sim-reset')) {
      $('btn-sim-reset').addEventListener('click', resetSimAccount);
    }
    if ($('btn-sim-run')) {
      $('btn-sim-run').addEventListener('click', runSimOnce);
    }
    if ($('btn-close-sim-preview-modal')) {
      $('btn-close-sim-preview-modal').addEventListener('click', closeSimPreviewModal);
    }
    if ($('btn-cancel-sim-preview')) {
      $('btn-cancel-sim-preview').addEventListener('click', closeSimPreviewModal);
    }
    if ($('btn-sim-preview-confirm')) {
      $('btn-sim-preview-confirm').addEventListener('click', confirmSimPreview);
    }
    if ($('sim-preview-modal')) {
      $('sim-preview-modal').addEventListener('click', function (e) {
        if (state.simConfirmLoading) return;
        if (e.target === $('sim-preview-modal')) {
          closeSimPreviewModal();
        }
      });
    }
    if ($('btn-refresh') && hasSimUi) {
      $('btn-refresh').addEventListener('click', function () {
        refreshSimPanel().catch(function (e) {
          setSimStatus(e && e.message ? e.message : '刷新模拟盘失败', true);
        });
      });
    }
    if ($('btn-refresh') && hasReviewUi && !hasSimUi) {
      $('btn-refresh').addEventListener('click', function () {
        refreshReviewPanel().catch(function (e) {
          setReviewStatus(e && e.message ? e.message : '刷新复盘失败', true);
        });
      });
    }
    if ($('btn-logout') && hasSimUi) {
      $('btn-logout').addEventListener('click', function () {
        stopSimPolling();
      });
    }
    if (hasSimUi) {
      document.addEventListener('visibilitychange', function () {
        if (!document.hidden) {
          scheduleSimRefresh(500);
        }
      });
      window.addEventListener('beforeunload', function () {
        if (state.positionObserver) {
          state.positionObserver.disconnect();
        }
      });
    }
    if (hasReviewUi && !state.reviewYesterday) {
      renderReviewPanel(null);
      setReviewStatus('点击“复盘昨日操作”后查看结果。', false);
    }
  }

  function bindEscapeKey() {
    document.addEventListener('keydown', function (e) {
      if (e.key !== 'Escape') return;
      if ($('position-action-modal') && !$('position-action-modal').hidden) {
        closePositionActionModal();
        return;
      }
      if ($('sim-preview-modal') && !$('sim-preview-modal').hidden && !state.simConfirmLoading) {
        closeSimPreviewModal();
      }
    });
  }

  function init() {
    var hasPositionUi = hasAnyEl(['positions', 'position-action-modal', 'form-position-action']);
    var hasSimUi = hasAnyEl(['btn-sim-init', 'btn-sim-reset', 'btn-sim-run', 'sim-status', 'sim-overview', 'sim-performance', 'sim-stage-stats', 'sim-holding-compare', 'sim-latest-run', 'sim-trades', 'sim-preview-modal']);
    bindPositionActionUi();
    bindSimUi();
    bindEscapeKey();
    if (hasPositionUi) {
      syncPositionActionForm();
    }
    if (!hasSimUi) {
      return;
    }
    renderSimDashboard(null);
    var storedRunId = getStoredSimRunId();
    if (storedRunId) {
      resumeSimRun(storedRunId, { silent: true });
    }
    loadSimDashboard({ preserveStatus: true }).then(function (dashboard) {
      if (!storedRunId) {
        var latestRun = normalizeDashboardLatestRun(dashboard);
        if (latestRun && (latestRun.status === 'queued' || latestRun.status === 'running')) {
          resumeSimRun(normalizeRunId(latestRun), { silent: true });
        }
      }
    });
  }

  init();
})();
