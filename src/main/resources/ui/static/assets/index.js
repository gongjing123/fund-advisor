(function () {
  var api = window.FundAdvisorApi;
  var state = {
    user: null,
    positions: [],
    snapshots: [],
    simDashboard: null,
    dailyLeaders: { gainers: [], losers: [], updated_at: null },
    dailyLeadersLoaded: false,
    fundLeadersModalOpen: false,
    bottomCandidates: { items: [], updated_at: null, ai_enabled: false, rules_only: true, message: '' },
    bottomCandidatesLoaded: false,
    bottomCandidatesModalOpen: false,
    news: { market_news: [], position_news: [] },
    latestAdvice: null,
    adviceHistory: [],
    adviceTrace: null,
    activeAdviceTaskId: '',
    advicePollToken: 0,
    activeSimRunId: '',
    simPollToken: 0,
    editingPositionId: null,
    positionActionPositionId: null,
    positionActionTrades: [],
    positionSortKey: 'day_change_pct',
    positionSortOrder: 'desc',
    trendModalMode: null,
    trendModalPositionId: null,
    trendModalTab: 'intraday',
    trendHistoryRange: '1y',
    trendHistoryPage: 1,
    trendHistoryPageSize: 20,
    dailyPnlRange: '1y',
    dailyPnlPage: 1,
    dailyPnlPageSize: 20,
    trendByCode: {},
    trendLoadingByCode: {},
    trendErrorByCode: {},
    trendFetchedAtByCode: {},
    positionDailyPnlById: {},
    positionDailyPnlLoadingById: {},
    positionDailyPnlErrorById: {},
    portfolioDailyPnl: null,
    portfolioDailyPnlLoading: false,
    portfolioDailyPnlError: '',
    trendRefreshTimer: null,
    panelErrors: {
      snapshots: '',
      dailyLeaders: '',
      news: '',
      latestAdvice: '',
      history: '',
      sim: '',
      bottomCandidates: ''
    },
    dashboardRefreshTimer: null,
    dashboardRefreshInFlight: false,
    sectorOverview: { items: [], updated_at: null },
    sectorOverviewLoaded: false
  };

  var ADVICE_TASK_STORAGE_KEY = 'fund-advisor-active-advice-task';
  var SIM_RUN_STORAGE_KEY = 'fund-advisor-active-sim-run';

  function $(id) {
    return document.getElementById(id);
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

  function hasEl(id) {
    return !!$(id);
  }

  function hasDashboardSurface() {
    return hasEl('summary-grid') || hasEl('positions') || hasEl('news') || hasEl('advice-trace') || hasEl('advice-latest') || hasEl('advice-history');
  }

  function getDashboardRequestKeys() {
    var keys = ['user'];
    if (hasEl('summary-grid') || hasEl('positions')) {
      keys.push('positions', 'snapshots');
    }
    if (hasEl('news')) {
      keys.push('news');
    }
    if (hasEl('advice-latest') || hasEl('advice-trace')) {
      keys.push('latestAdvice');
    }
    if (hasEl('advice-history')) {
      keys.push('history');
    }
    return keys;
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
    var fixed = n.toFixed(typeof digits === 'number' ? digits : 2);
    return fixed.replace(/0+$/, '').replace(/\.$/, '');
  }

  function fmtTrendValue(x) {
    if (x == null || x === '') return '-';
    var n = Number(x);
    if (!isFinite(n)) return String(x);
    return n.toFixed(4).replace(/0+$/, '').replace(/\.$/, '');
  }

  function fmtSignedNum(x, digits) {
    if (x == null || x === '') return '-';
    var n = Number(x);
    if (!isFinite(n)) return String(x);
    var prefix = n > 0 ? '+' : '';
    return prefix + fmtNum(n, digits);
  }

  function fmtSignedPct(x) {
    if (x == null || x === '') return '-';
    var n = Number(x);
    if (!isFinite(n)) return String(x);
    var prefix = n > 0 ? '+' : '';
    return prefix + n.toFixed(2) + '%';
  }

  function fmtPct(x) {
    if (x == null || x === '') return '-';
    var n = Number(x);
    if (!isFinite(n)) return String(x);
    return n.toFixed(2) + '%';
  }

  function fmtDateTime(value) {
    if (!value) return '-';
    var d = new Date(value);
    if (isNaN(d.getTime())) return esc(value);
    return d.toLocaleString('zh-CN');
  }

  function fmtDate(value) {
    if (!value) return '';
    return String(value).slice(0, 10);
  }

  function assetTypeLabel(assetType) {
    if (assetType === 'cn_fund') return '中国基金';
    if (assetType === 'cn_etf') return '中国 ETF';
    if (assetType === 'us_etf') return '美股 ETF';
    return assetType || '-';
  }

  function getSnapshotField(snapshot, snakeKey, camelKey) {
    if (!snapshot) return null;
    if (snapshot[snakeKey] != null && snapshot[snakeKey] !== '') return snapshot[snakeKey];
    if (camelKey && snapshot[camelKey] != null && snapshot[camelKey] !== '') return snapshot[camelKey];
    return null;
  }

  function getSnapshotValueType(snapshot) {
    return getSnapshotField(snapshot, 'value_type', 'valueType') || '';
  }

  function getSnapshotChangeType(snapshot) {
    return getSnapshotField(snapshot, 'change_type', 'changeType') || '';
  }

  function getSnapshotDisplayValueLabel(snapshot) {
    return getSnapshotField(snapshot, 'display_value_label', 'displayValueLabel') || '价格/净值';
  }

  function getSnapshotDisplayChangeLabel(snapshot) {
    return getSnapshotField(snapshot, 'display_change_label', 'displayChangeLabel') || '当日涨跌';
  }

  function getSnapshotDataSourceLabel(snapshot) {
    return getSnapshotField(snapshot, 'data_source_label', 'dataSourceLabel') || getSnapshotField(snapshot, 'data_source', 'dataSource') || '-';
  }

  function getSnapshotDataDisclaimer(snapshot) {
    return getSnapshotField(snapshot, 'data_disclaimer', 'dataDisclaimer') || '';
  }

  function getSnapshotDataQuality(snapshot) {
    return getSnapshotField(snapshot, 'data_quality', 'dataQuality') || '';
  }

  function getDataQualityLabel(quality) {
    switch (quality) {
      case 'realtime': return '实时行情';
      case 'estimate_reliable': return '估值可靠';
      case 'estimate_single': return '估值参考';
      case 'stale': return '历史净值';
      case 'fallback': return '兜底值';
      default: return '';
    }
  }

  function getDataQualityColor(quality) {
    switch (quality) {
      case 'realtime': return '#16a34a';
      case 'estimate_reliable': return '#2563eb';
      case 'estimate_single': return '#d97706';
      case 'stale': return '#9ca3af';
      case 'fallback': return '#dc2626';
      default: return '#9ca3af';
    }
  }

  function getSnapshotReferenceDate(snapshot) {
    return getSnapshotField(snapshot, 'reference_date', 'referenceDate') || '';
  }

  function isSnapshotPossiblyDelayed(snapshot) {
    return !!getSnapshotField(snapshot, 'possibly_delayed', 'possiblyDelayed');
  }

  function isSnapshotPricingUsableForTrade(snapshot) {
    return !!getSnapshotField(snapshot, 'pricing_usable_for_trade', 'pricingUsableForTrade');
  }

  function isSnapshotFallback(snapshot) {
    return getSnapshotValueType(snapshot) === 'fallback_cost' || String(getSnapshotField(snapshot, 'data_source', 'dataSource') || '').toLowerCase() === 'fallback';
  }

  function isSnapshotOfficialNavOnly(snapshot) {
    return getSnapshotValueType(snapshot) === 'official_nav';
  }

  function getSnapshotValueReferenceText(snapshot) {
    var reference = getSnapshotReferenceDate(snapshot);
    if (!reference) return '';
    var valueType = getSnapshotValueType(snapshot);
    if (valueType === 'estimate_nav') return '估值时间 ' + reference;
    if (valueType === 'official_nav') return '净值日期 ' + fmtDate(reference);
    return '参考时间 ' + reference;
  }

  function getSnapshotLastNavValue(snapshot) {
    return getSnapshotField(snapshot, 'last_nav', 'lastNav');
  }

  function getSnapshotLastNavDate(snapshot) {
    return getSnapshotField(snapshot, 'last_nav_date', 'lastNavDate') || getSnapshotReferenceDate(snapshot) || '';
  }

  function getSnapshotLastNavChangePct(snapshot) {
    return getSnapshotField(snapshot, 'last_nav_change_pct', 'lastNavChangePct');
  }

  function getSnapshotLastNavDateText(snapshot) {
    var date = getSnapshotLastNavDate(snapshot);
    return date ? ('净值日期 ' + fmtDate(date)) : '暂无净值日期';
  }

  function getSnapshotLastNavChangeText(snapshot) {
    var changePct = getSnapshotLastNavChangePct(snapshot);
    if (changePct == null || changePct === '') return '暂无涨幅参考';
    return '涨幅 ' + fmtSignedPct(changePct);
  }

  function getSnapshotLastNavMetaText(snapshot) {
    return [getSnapshotLastNavDateText(snapshot), getSnapshotLastNavChangeText(snapshot)].join(' / ');
  }

  function getSnapshotValueMetaText(snapshot) {
    if (!snapshot) return '暂无最新快照';
    var parts = [];
    var valueLabel = getSnapshotDisplayValueLabel(snapshot);
    var referenceText = getSnapshotValueReferenceText(snapshot);
    if (valueLabel) parts.push(valueLabel);
    if (referenceText) parts.push(referenceText);
    return parts.join(' / ') || '暂无最新快照';
  }

  function getSnapshotChangeMetaText(snapshot) {
    if (!snapshot) return '暂无当日参考';
    var label = getSnapshotDisplayChangeLabel(snapshot);
    if (label) return label;
    if (isSnapshotOfficialNavOnly(snapshot)) return '暂无当日涨跌';
    if (isSnapshotFallback(snapshot)) return '系统兜底';
    return '暂无当日参考';
  }

  function getSnapshotProfitMetaText(snapshot) {
    if (!snapshot) return '暂无当日参考';
    var changeType = getSnapshotChangeType(snapshot);
    if (changeType === 'estimate_change') return '按盘中估值口径，累计收益按最近正式净值';
    if (changeType === 'market_change') return '按当日行情口径';
    if (isSnapshotOfficialNavOnly(snapshot)) return '仅有上一净值';
    if (isSnapshotFallback(snapshot)) return '仅为兜底显示';
    return '暂无当日参考';
  }

  function getSnapshotSourceMetaText(snapshot) {
    if (!snapshot) return '暂无快照';
    var parts = [];
    if (isSnapshotPossiblyDelayed(snapshot)) parts.push('可能延迟');
    if (!isSnapshotPricingUsableForTrade(snapshot)) parts.push('不可直接成交');
    var updatedAt = getSnapshotField(snapshot, 'updated_at', 'updatedAt');
    if (updatedAt) parts.push('更新 ' + fmtDateTime(updatedAt));
    return parts.join(' / ') || '-';
  }

  function renderDataQualityBadge(quality) {
    if (!quality) return '';
    var label = getDataQualityLabel(quality);
    var color = getDataQualityColor(quality);
    return '<span style="display:inline-block;padding:1px 6px;border-radius:3px;font-size:11px;color:#fff;background:' + esc(color) + ';vertical-align:middle;margin-left:4px;">' + esc(label) + '</span>';
  }

  function renderSemanticPill(text, tone) {
    if (!text) return '';
    return '<span class="pill semantic-pill' + (tone ? ' ' + tone : '') + '">' + esc(text) + '</span>';
  }

  function renderSnapshotSemanticPills(snapshot) {
    if (!snapshot) return '';
    var pills = [];
    var valueLabel = getSnapshotDisplayValueLabel(snapshot);
    if (valueLabel) {
      pills.push(renderSemanticPill(valueLabel, isSnapshotPricingUsableForTrade(snapshot) ? 'is-info' : 'is-warning'));
    }
    if (isSnapshotPossiblyDelayed(snapshot)) {
      pills.push(renderSemanticPill('可能延迟', 'is-warning'));
    }
    if (!isSnapshotPricingUsableForTrade(snapshot)) {
      pills.push(renderSemanticPill('不可直接成交', isSnapshotFallback(snapshot) ? 'is-danger' : 'is-warning'));
    }
    if (isSnapshotFallback(snapshot)) {
      pills.push(renderSemanticPill('系统兜底', 'is-danger'));
    }
    return pills.join('');
  }

  function getRecordedAmount(position) {
    if (!position) return null;
    if (position.recorded_amount != null) return Number(position.recorded_amount);
    if (position.recordedAmount != null) return Number(position.recordedAmount);
    if (position.amount != null) return Number(position.amount);
    return null;
  }

  function getLatestSnapshotUpdatedAt() {
    var summary = getDashboardSummary();
    return summary.latestSnapshotUpdatedAt;
  }

  function providerLabel(provider) {
    return provider === 'llm' ? '模型建议' : '规则兜底';
  }

  function getSnapshotMap() {
    var snapshotMap = {};
    (Array.isArray(state.snapshots) ? state.snapshots : []).forEach(function (item) {
      if (item && item.position_id != null) {
        snapshotMap[String(item.position_id)] = item;
      }
    });
    return snapshotMap;
  }

  function getPositionSnapshot(positionId) {
    if (positionId == null) return null;
    return getSnapshotMap()[String(positionId)] || null;
  }

  function getLiveAmount(position, snapshot) {
    if (snapshot && snapshot.position_amount != null) {
      return Number(snapshot.position_amount);
    }
    var recordedAmount = getRecordedAmount(position);
    if (recordedAmount != null) {
      return recordedAmount;
    }
    return (Number(position && position.units) || 0) * (Number(position && position.avg_cost) || 0);
  }

  function getPositionPnl(position, snapshot) {
    var liveAmount = getLiveAmount(position, snapshot);
    var recordedAmount = getRecordedAmount(position);
    if (liveAmount != null && recordedAmount != null) {
      return Math.round((liveAmount - recordedAmount) * 100) / 100;
    }
    if (snapshot && snapshot.position_pnl != null) {
      return Number(snapshot.position_pnl);
    }
    return null;
  }

  function getPositionReturnPct(position, snapshot) {
    var pnl = getPositionPnl(position, snapshot);
    var recordedAmount = getRecordedAmount(position);
    if (pnl != null && recordedAmount != null && recordedAmount !== 0) {
      return Math.round((pnl * 10000) / recordedAmount) / 100;
    }
    if (snapshot && snapshot.position_return_pct != null) {
      return Number(snapshot.position_return_pct);
    }
    return null;
  }

  function getDashboardSummary() {
    var snapshots = Array.isArray(state.snapshots) ? state.snapshots : [];
    var positions = Array.isArray(state.positions) ? state.positions : [];
    var snapshotMap = getSnapshotMap();
    var latestSnapshotUpdatedAt = '';
    var latestSnapshotTime = -1;
    var totalAmount = 0;
    var totalPnl = 0;
    var totalDayProfit = 0;
    var totalRecordedAmount = 0;
    var positiveCount = 0;
    var negativeCount = 0;
    var fallbackCount = 0;
    var officialNavOnlyCount = 0;
    var delayedQuoteCount = 0;
    var nonTradablePricingCount = 0;
    var missingDayChangeCount = 0;
    snapshots.forEach(function (item) {
      if (!item) return;
      var updatedAt = item.updated_at || item.updatedAt;
      if (updatedAt) {
        var time = new Date(updatedAt).getTime();
        if (!isNaN(time) && time > latestSnapshotTime) {
          latestSnapshotTime = time;
          latestSnapshotUpdatedAt = updatedAt;
        }
      }
      totalDayProfit += Number(item.day_profit) || 0;
      if (Number(item.day_change_pct) > 0) positiveCount += 1;
      if (Number(item.day_change_pct) < 0) negativeCount += 1;
      if (item.day_change_pct == null || item.day_change_pct === '') missingDayChangeCount += 1;
      if (isSnapshotFallback(item)) fallbackCount += 1;
      if (isSnapshotOfficialNavOnly(item)) officialNavOnlyCount += 1;
      if (isSnapshotPossiblyDelayed(item)) delayedQuoteCount += 1;
      if (!isSnapshotPricingUsableForTrade(item)) nonTradablePricingCount += 1;
    });
    positions.forEach(function (item) {
      var snapshot = snapshotMap[String(item.id)] || null;
      totalAmount += Number(getLiveAmount(item, snapshot)) || 0;
      totalPnl += Number(getPositionPnl(item, snapshot)) || 0;
      totalRecordedAmount += getRecordedAmount(item) || 0;
    });
    var panelErrorEntries = Object.keys(state.panelErrors || {}).filter(function (key) {
      return !!state.panelErrors[key];
    }).map(function (key) {
      return { key: key, message: state.panelErrors[key] };
    });
    return {
      positions: positions,
      snapshots: snapshots,
      snapshotMap: snapshotMap,
      latestSnapshotUpdatedAt: latestSnapshotUpdatedAt,
      totalAmount: totalAmount,
      totalPnl: totalPnl,
      totalDayProfit: totalDayProfit,
      totalRecordedAmount: totalRecordedAmount,
      positiveCount: positiveCount,
      negativeCount: negativeCount,
      fallbackCount: fallbackCount,
      officialNavOnlyCount: officialNavOnlyCount,
      delayedQuoteCount: delayedQuoteCount,
      nonTradablePricingCount: nonTradablePricingCount,
      missingDayChangeCount: missingDayChangeCount,
      panelErrorEntries: panelErrorEntries
    };
  }

  function renderDashboardStatus() {
    var el = $('dashboard-status');
    if (!el) return;
    var summary = getDashboardSummary();
    var stateItems = [];
    stateItems.push('页面会自动刷新最新行情与建议状态。');
    stateItems.push(summary.latestSnapshotUpdatedAt ? ('最新快照时间：' + fmtDateTime(summary.latestSnapshotUpdatedAt) + '。') : '最新快照时间暂不可用。');
    stateItems.push('记录投入金额用于保留录入时金额；当日收益参考会按盘中估值或当日行情展示，持仓市值与浮盈亏等累计指标会优先按正式净值/可成交价格口径计算。');
    if (summary.officialNavOnlyCount > 0) {
      stateItems.push('当前有 ' + summary.officialNavOnlyCount + ' 个中国基金仅拿到上一净值，不展示盘中涨跌参考。');
    }
    if (summary.delayedQuoteCount > 0) {
      stateItems.push('当前有 ' + summary.delayedQuoteCount + ' 个美股 ETF 使用最新报价口径，页面展示时可能存在延迟。');
    }
    if (summary.fallbackCount > 0) {
      stateItems.push('当前有 ' + summary.fallbackCount + ' 个持仓使用系统兜底值，相关数值与建议会更保守。');
    }
    if (summary.nonTradablePricingCount > 0) {
      stateItems.push('当前有 ' + summary.nonTradablePricingCount + ' 个持仓快照不适合直接成交，交易动作需要手动确认真实价格。');
    }
    var errorItems = summary.panelErrorEntries.map(function (item) {
      var labelMap = {
        snapshots: '行情',
        dailyLeaders: '榜单',
        news: '新闻',
        latestAdvice: '最新建议',
        history: '历史建议'
      };
      return (labelMap[item.key] || item.key) + '：' + item.message;
    });
    var hasWarning = summary.fallbackCount > 0 || summary.officialNavOnlyCount > 0 || summary.delayedQuoteCount > 0 || summary.nonTradablePricingCount > 0;
    var statusCardClass = 'dashboard-status-card' + (hasWarning ? ' is-warning' : '');
    var errorCardClass = 'dashboard-status-card' + (errorItems.length ? ' is-error' : '');
    el.innerHTML = '' +
      '<div class="' + statusCardClass + '">' +
      '<div class="dashboard-status-title">数据状态</div>' +
      '<ul class="dashboard-status-list">' + stateItems.map(function (item) { return '<li>' + esc(item) + '</li>'; }).join('') + '</ul>' +
      '</div>' +
      '<div class="' + errorCardClass + '">' +
      '<div class="dashboard-status-title">局部加载状态</div>' +
      (errorItems.length
        ? '<ul class="dashboard-status-list">' + errorItems.map(function (item) { return '<li>' + esc(item) + '</li>'; }).join('') + '</ul>'
        : '<div class="muted">当前各面板加载正常。</div>') +
      '</div>';
  }

  function providerHint(provider, detail) {
    if (detail) {
      return detail;
    }
    return provider === 'llm' ? '已使用模型生成本次建议' : '模型不可用时自动降级到规则引擎';
  }

  function sentimentLabel(sentiment) {
    if (sentiment === 'bullish') return '偏多';
    if (sentiment === 'bearish') return '偏空';
    return '中性';
  }

  function colorClassForNumber(value) {
    if (value == null || value === '') return '';
    var n = Number(value);
    if (!isFinite(n) || n === 0) return '';
    return n > 0 ? 'is-positive' : 'is-negative';
  }

  function setCurrentUsername(name) {
    var el = $('current-username');
    if (el) {
      el.textContent = name || '未登录';
    }
  }

  function setCreateStatus(text, tone) {
    var el = $('create-status');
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

  function setAdviceStatus(text, isError) {
    var el = $('advice-status');
    if (!el) return;
    el.textContent = text || '';
    el.className = isError ? 'error status-line' : 'muted status-line';
  }

  function resetAdviceTrace() {
    state.adviceTrace = null;
    renderAdviceTrace();
  }

  function normalizeAdviceTrace(task) {
    if (!task) return null;
    return {
      taskId: task.task_id || task.taskId || '',
      status: task.status || '',
      progress: task.progress || '',
      stage: task.stage || '',
      latestText: task.latest_text || task.latestText || '',
      streamSeq: task.stream_seq == null ? null : Number(task.stream_seq),
      streamDone: !!(task.stream_done || task.streamDone),
      streamTruncated: !!(task.stream_truncated || task.streamTruncated),
      updatedAt: task.updated_at || task.updatedAt || '',
      error: task.error || ''
    };
  }

  function adviceStageLabel(stage) {
    if (stage === 'queued') return '排队中';
    if (stage === 'loading_positions') return '加载持仓';
    if (stage === 'loading_news') return '加载新闻';
    if (stage === 'building_candidates') return '生成候选池';
    if (stage === 'calling_llm') return '调用模型';
    if (stage === 'retrying_llm') return '模型重试中';
    if (stage === 'parsing_result') return '整理结果';
    if (stage === 'rule_fallback') return '规则兜底';
    if (stage === 'completed') return '已完成';
    if (stage === 'failed') return '失败';
    return stage || '处理中';
  }

  function adviceStageClass(stage, status) {
    if (status === 'failed' || stage === 'failed') return 'is-failed';
    if (stage === 'completed' || status === 'completed') return 'is-done';
    if (stage === 'retrying_llm') return 'is-retrying';
    if (stage === 'rule_fallback') return 'is-fallback';
    if (stage === 'calling_llm' || stage === 'parsing_result') return 'is-active';
    return 'is-pending';
  }

  function renderAdviceTrace() {
    var el = $('advice-trace');
    if (!el) return;
    var trace = state.adviceTrace;
    if (!trace) {
      el.innerHTML = '<div class="muted">点击“生成建议”后，这里会显示后端阶段和模型实时返回的可见内容。</div>';
      el.className = 'advice-trace';
      return;
    }

    var meta = [];
    if (trace.progress) {
      meta.push('<span class="muted">' + esc(trace.progress) + '</span>');
    }
    if (trace.updatedAt) {
      meta.push('<span class="muted">更新时间：' + esc(fmtDateTime(trace.updatedAt)) + '</span>');
    }
    if (trace.streamDone) {
      meta.push('<span class="muted">流式输出已结束</span>');
    }

    var notes = [];
    if (trace.streamTruncated) {
      notes.push('<div class="muted advice-trace-note">内容较长，当前仅保留最近一部分实时文本。</div>');
    }
    if (trace.status === 'failed' && trace.error) {
      notes.push('<div class="error advice-trace-note">失败原因：' + esc(trace.error) + '</div>');
    }

    el.className = 'advice-trace';
    el.innerHTML = '' +
      '<div class="advice-trace-head">' +
      '<div class="advice-trace-title-row">' +
      '<h3>LLM 调用过程</h3>' +
      '<span class="pill advice-stage-pill ' + esc(adviceStageClass(trace.stage, trace.status)) + '">' + esc(adviceStageLabel(trace.stage)) + '</span>' +
      '</div>' +
      '<div class="advice-trace-meta">' + meta.join('') + '</div>' +
      '</div>' +
      '<div class="advice-trace-pre">' + esc(trace.latestText || '等待模型返回可见内容...') + '</div>' +
      notes.join('');
  }

  function updateAdviceTrace(task, options) {
    options = options || {};
    var normalized = normalizeAdviceTrace(task);
    if (!normalized) {
      if (!options.keepIfMissing) {
        resetAdviceTrace();
      }
      return;
    }
    var current = state.adviceTrace;
    var seqChanged = !current || current.streamSeq !== normalized.streamSeq;
    var stageChanged = !current || current.stage !== normalized.stage || current.status !== normalized.status || current.progress !== normalized.progress;
    var doneChanged = !current || current.streamDone !== normalized.streamDone || current.streamTruncated !== normalized.streamTruncated || current.error !== normalized.error;
    state.adviceTrace = normalized;
    if (seqChanged || stageChanged || doneChanged || options.forceRender) {
      renderAdviceTrace();
    }
  }

  function stopAdvicePolling() {
    state.advicePollToken += 1;
    state.activeAdviceTaskId = '';
    clearStoredAdviceTaskId();
  }

  function isAdvicePollingActive(token, taskId) {
    return state.advicePollToken === token && state.activeAdviceTaskId === taskId;
  }

  function storeAdviceTaskId(taskId) {
    try {
      if (!taskId) {
        sessionStorage.removeItem(ADVICE_TASK_STORAGE_KEY);
        return;
      }
      sessionStorage.setItem(ADVICE_TASK_STORAGE_KEY, String(taskId));
    } catch (e) {
    }
  }

  function getStoredAdviceTaskId() {
    try {
      return sessionStorage.getItem(ADVICE_TASK_STORAGE_KEY) || '';
    } catch (e) {
      return '';
    }
  }

  function clearStoredAdviceTaskId() {
    try {
      sessionStorage.removeItem(ADVICE_TASK_STORAGE_KEY);
    } catch (e) {
    }
  }

  async function resumeAdviceTask(taskId, options) {
    options = options || {};
    if (!taskId || !ensureAuthedOrRedirect()) {
      stopAdvicePolling();
      return;
    }
    stopAdvicePolling();
    state.activeAdviceTaskId = taskId;
    storeAdviceTaskId(taskId);
    var pollToken = state.advicePollToken;
    if (!options.silent) {
      setAdviceStatus('正在获取任务状态...', false);
    }
    while (isAdvicePollingActive(pollToken, taskId)) {
      try {
        var task = await api.apiFetch('/api/advice/task/' + encodeURIComponent(taskId), { method: 'GET' });
        if (!isAdvicePollingActive(pollToken, taskId)) {
          return;
        }
        updateAdviceTrace(task, { forceRender: !options.silent });
        setAdviceStatus((task.status || '') + ' - ' + (task.progress || ''), task.status === 'failed');
        if (task.status === 'completed') {
          state.latestAdvice = task.result || null;
          renderAdviceLatest();
          setAdviceStatus(task.progress || '已完成', false);
          stopAdvicePolling();
          await refreshAdvicePanels();
          return;
        }
        if (task.status === 'failed') {
          setAdviceStatus(task.error || '建议生成失败', true);
          stopAdvicePolling();
          return;
        }
      } catch (e) {
        if (!isAdvicePollingActive(pollToken, taskId)) {
          return;
        }
        setAdviceStatus(e && e.message ? e.message : '任务状态获取失败', true);
        return;
      }
      await new Promise(function (resolve) { setTimeout(resolve, 1200); });
    }
  }

  function setFundEstimateStatus(text, isError) {
    var el = $('fund-estimate-status');
    if (!el) return;
    el.textContent = text || '';
    el.className = isError ? 'error status-line' : 'muted status-line';
  }

  function ensureAuthedOrRedirect() {
    if (!api.getToken()) {
      window.location.href = '/login';
      return false;
    }
    return true;
  }

  function getPositionForm() {
    return $('form-position');
  }

  function updatePositionIdentityView(identity, options) {
    options = options || {};
    var form = getPositionForm();
    var el = $('position-identity');
    if (!form || !el) return;

    var assetType = identity && identity.assetType ? identity.assetType : '';
    var market = identity && identity.market ? identity.market : '';
    var currency = identity && identity.currency ? identity.currency : '';
    var code = identity && identity.code ? identity.code : '';
    var name = identity && identity.name ? identity.name : '';

    form.elements.namedItem('asset_type').value = assetType;
    form.elements.namedItem('market').value = market;
    form.elements.namedItem('currency').value = currency;
    form.elements.namedItem('resolved_code').value = code;
    form.elements.namedItem('resolved_name').value = name;

    if (identity && identity.found && assetType) {
      el.className = 'position-identity success full-width';
      el.textContent = '已识别：' + assetTypeLabel(assetType) + ' / ' + (market || '-') + ' / ' + (currency || '-') + (name ? ' / ' + name : '');
      return;
    }

    if (options.errorText) {
      el.className = 'position-identity error full-width';
      el.textContent = options.errorText;
      return;
    }

    el.className = 'position-identity muted full-width';
    el.textContent = options.emptyText || '输入代码后自动识别基金 / ETF 类型';
  }

  function focusPositionCodeInput() {
    var form = getPositionForm();
    if (!form) return;
    var input = form.elements.namedItem('code');
    if (input && input.focus) {
      setTimeout(function () {
        input.focus();
      }, 0);
    }
  }

  function openPositionModal() {
    var modal = $('position-modal');
    if (!modal) return;
    modal.hidden = false;
    focusPositionCodeInput();
  }

  function closePositionModal(options) {
    options = options || {};
    var modal = $('position-modal');
    if (!modal) return;
    modal.hidden = true;
    if (!options.keepState) {
      resetPositionForm();
    }
  }

  function resetPositionForm(options) {
    options = options || {};
    var form = getPositionForm();
    if (!form) return;
    form.reset();
    form.elements.namedItem('position_id').value = '';
    form.elements.namedItem('asset_type').value = '';
    form.elements.namedItem('market').value = '';
    form.elements.namedItem('currency').value = '';
    form.elements.namedItem('resolved_code').value = '';
    form.elements.namedItem('resolved_name').value = '';
    $('position-form-title').textContent = '新增持仓';
    $('position-meta').textContent = '输入代码后系统会自动识别资产类型、市场和币种；列表中的持仓市值会按最新快照口径更新。';
    $('btn-save-position').textContent = '新增持仓';
    state.editingPositionId = null;
    if (!options.keepStatus) {
      setCreateStatus('', false);
    }
    updatePositionIdentityView(null, { emptyText: '输入代码后自动识别基金 / ETF 类型' });
  }

  function setPositionForm(position) {
    var form = getPositionForm();
    if (!form || !position) return;
    form.elements.namedItem('position_id').value = position.id == null ? '' : String(position.id);
    form.elements.namedItem('asset_type').value = position.asset_type || '';
    form.elements.namedItem('market').value = position.market || '';
    form.elements.namedItem('currency').value = position.currency || '';
    form.elements.namedItem('resolved_code').value = position.code || '';
    form.elements.namedItem('resolved_name').value = position.name || '';
    form.elements.namedItem('code').value = position.code || '';
    form.elements.namedItem('name').value = position.name || '';
    form.elements.namedItem('units').value = position.units == null ? '' : String(position.units);
    form.elements.namedItem('avg_cost').value = position.avg_cost == null ? '' : String(position.avg_cost);
    form.elements.namedItem('amount').value = position.recorded_amount == null ? (position.amount == null ? '' : String(position.amount)) : String(position.recorded_amount);
    form.elements.namedItem('last_buy_date').value = fmtDate(position.last_buy_date);
    form.elements.namedItem('notes').value = position.notes || '';
    $('position-form-title').textContent = '编辑持仓';
    $('position-meta').textContent = '正在编辑 ' + (position.name || position.code || '持仓') + '；持仓市值会随最新快照变化，这里只修改基础持仓信息。';
    $('btn-save-position').textContent = '保存修改';
    state.editingPositionId = position.id;
    setCreateStatus('', false);
    updatePositionIdentityView({
      assetType: position.asset_type,
      market: position.market,
      currency: position.currency,
      code: position.code,
      name: position.name,
      found: true
    });
    openPositionModal();
  }

  function getPositionResolveInput(form) {
    var rawCode = String(form.elements.namedItem('code').value || '').trim();
    var code = rawCode.replace(/\s+/g, '');
    return {
      code: code,
      shouldResolve: /^\d{6}$/.test(code) || /^[A-Za-z][A-Za-z0-9._-]{0,31}$/.test(code)
    };
  }

  function formatTrendDate(value, mode) {
    if (!value) return '-';
    var text = String(value);
    if (mode === 'intraday') {
      if (/^\d{2}:\d{2}/.test(text)) return text.slice(0, 5);
      if (text.length >= 16 && text.charAt(10) === ' ') return text.slice(11, 16);
      return text.slice(-5);
    }
    return text.length >= 10 ? text.slice(5, 10) : text;
  }

  function formatTrendTooltipDate(point, mode) {
    if (!point) return '-';
    if (point.time) {
      return String(point.date || '-') + ' ' + String(point.time).slice(0, 5);
    }
    return mode === 'intraday' ? formatTrendDate(point.date, 'intraday') : String(point.date || '-');
  }

  function buildTrendPath(points, width, height, padding, options) {
    options = options || {};
    var values = points.map(function (point) { return Number(point.value); }).filter(function (value) { return isFinite(value); });
    var baselineValue = Number(options.baselineValue);
    if (isFinite(baselineValue)) {
      values.push(baselineValue);
    }
    var min = values.length ? Math.min.apply(null, values) : 0;
    var max = values.length ? Math.max.apply(null, values) : 0;
    if (!isFinite(min) || !isFinite(max)) {
      min = 0;
      max = 0;
    }
    if (min === max) {
      min -= 1;
      max += 1;
    }
    var chartWidth = width - padding * 2;
    var chartHeight = height - padding * 2;
    var timestamps = points.map(function (point, index) {
      var ts = Number(point && point.timestamp_ms);
      return isFinite(ts) ? ts : index;
    });
    var minTs = Math.min.apply(null, timestamps);
    var maxTs = Math.max.apply(null, timestamps);
    if (!isFinite(minTs) || !isFinite(maxTs) || minTs === maxTs) {
      minTs = 0;
      maxTs = points.length === 1 ? 1 : points.length - 1;
      timestamps = points.map(function (_, index) { return index; });
    }
    var domainMinTs = Number(options.fixedMinTs);
    var domainMaxTs = Number(options.fixedMaxTs);
    if (!isFinite(domainMinTs) || !isFinite(domainMaxTs) || domainMinTs === domainMaxTs) {
      domainMinTs = minTs;
      domainMaxTs = maxTs;
    }
    var coords = points.map(function (point, index) {
      var ratioX = (timestamps[index] - domainMinTs) / (domainMaxTs - domainMinTs);
      if (!isFinite(ratioX)) {
        ratioX = 0;
      }
      if (ratioX < 0) ratioX = 0;
      if (ratioX > 1) ratioX = 1;
      var ratioY = (Number(point.value) - min) / (max - min);
      return {
        x: padding + chartWidth * ratioX,
        y: height - padding - chartHeight * ratioY,
        point: point
      };
    });
    var baselineY = null;
    if (isFinite(baselineValue)) {
      var baselineRatioY = (baselineValue - min) / (max - min);
      baselineY = height - padding - chartHeight * baselineRatioY;
    }
    return {
      min: min,
      max: max,
      minTs: domainMinTs,
      maxTs: domainMaxTs,
      coords: coords,
      baselineValue: isFinite(baselineValue) ? baselineValue : null,
      baselineY: baselineY,
      polyline: coords.map(function (coord) {
        return coord.x.toFixed(2) + ',' + coord.y.toFixed(2);
      }).join(' ')
    };
  }

  function buildTrendTooltip(point, mode) {
    if (!point) return '';
    if (mode === 'history') {
      return formatTrendTooltipDate(point, mode) + ' / 净值 ' + fmtTrendValue(point.value) + (point.estimated ? '（今日预估）' : '');
    }
    return formatTrendTooltipDate(point, mode) + ' / ' + fmtTrendValue(point.value) + (point.estimated ? '（今日预估）' : '');
  }

  function getTrendTooltipTitle(mode, point) {
    if (mode === 'history') {
      return point && point.estimated ? '预估净值' : '净值';
    }
    return point && point.estimated ? '预估净值' : '净值';
  }

  function getTrendMarketStatusLabel(status) {
    if (status === 'trading') return '交易中';
    if (status === 'holiday') return '休市';
    return '已收盘';
  }

  function getTrendMarketStatusClass(status) {
    if (status === 'trading') return 'is-trading';
    if (status === 'holiday') return 'is-holiday';
    return 'is-closed';
  }

  function getIntradayNoteText(status) {
    if (status === 'trading') {
      return '当前交易中，展示今日盘中估值采样曲线，并自动刷新最新估值点。';
    }
    if (status === 'holiday') {
      return '当前为休市日，仅当今天存在采样数据时才会展示盘中曲线。';
    }
    return '当前已收盘，展示今天留存的完整估值轨迹。';
  }

  function getEmptyIntradayText(status) {
    if (status === 'trading') {
      return '当前交易中，但今天还未积累到足够采样点，请稍后刷新再看。';
    }
    if (status === 'holiday') {
      return '当前为休市日，今天没有盘中估值采样。';
    }
    return '当前已收盘，今天没有可展示的盘中估值采样。';
  }

  function buildIntradayAxisMeta(trend, points) {
    var tradeDate = trend && (trend.trade_date || trend.tradeDate);
    if (!tradeDate && Array.isArray(points) && points.length && points[0] && points[0].date) {
      tradeDate = String(points[0].date);
    }
    if (!tradeDate || !/^\d{4}-\d{2}-\d{2}$/.test(tradeDate)) {
      return null;
    }
    function toTimestamp(timeText) {
      return new Date(tradeDate + 'T' + timeText + ':00').getTime();
    }
    var startTs = toTimestamp('09:30');
    var endTs = toTimestamp('15:00');
    return {
      fixedMinTs: startTs,
      fixedMaxTs: endTs,
      xMarkers: [
        { label: '09:30', timestampMs: startTs },
        { label: '11:30', timestampMs: toTimestamp('11:30') },
        { label: '13:00', timestampMs: toTimestamp('13:00') },
        { label: '15:00', timestampMs: endTs }
      ]
    };
  }

  function buildTrendLineSegments(coords, baselineValue) {
    if (!Array.isArray(coords) || coords.length < 2) return [];
    var hasBaseline = isFinite(Number(baselineValue));
    return coords.slice(0, -1).map(function (coord, index) {
      var next = coords[index + 1];
      var currentValue = Number(coord.point && coord.point.value);
      var nextValue = Number(next.point && next.point.value);
      var tone = 'flat';
      if (hasBaseline && isFinite(currentValue) && isFinite(nextValue)) {
        if (currentValue >= baselineValue && nextValue >= baselineValue) {
          tone = 'up';
        } else if (currentValue <= baselineValue && nextValue <= baselineValue) {
          tone = 'down';
        } else {
          tone = nextValue >= currentValue ? 'up' : 'down';
        }
      } else if (isFinite(currentValue) && isFinite(nextValue)) {
        if (nextValue > currentValue) {
          tone = 'up';
        } else if (nextValue < currentValue) {
          tone = 'down';
        }
      }
      return {
        x1: coord.x,
        y1: coord.y,
        x2: next.x,
        y2: next.y,
        tone: tone
      };
    });
  }

  function getTrendField(trend, snakeKey, camelKey) {
    if (!trend) return null;
    if (trend[snakeKey] != null && trend[snakeKey] !== '') return trend[snakeKey];
    if (camelKey && trend[camelKey] != null && trend[camelKey] !== '') return trend[camelKey];
    return null;
  }

  function getLastTrendPoint(points) {
    if (!Array.isArray(points) || !points.length) return null;
    return points[points.length - 1];
  }

  function getIntradayTrendBaselineValue(trend, points) {
    var baseline = Number(getTrendField(trend, 'last_nav', 'lastNav'));
    if (isFinite(baseline)) return baseline;
    var firstPoint = Array.isArray(points) && points.length ? Number(points[0] && points[0].value) : NaN;
    return isFinite(firstPoint) ? firstPoint : null;
  }

  function buildTrendHoverPayload(points, chart, mode) {
    if (!chart || !Array.isArray(chart.coords) || !chart.coords.length) {
      return '[]';
    }
    return JSON.stringify(chart.coords.map(function (coord) {
      return {
        x: Number(coord.x.toFixed(2)),
        y: Number(coord.y.toFixed(2)),
        date: coord.point && coord.point.date ? coord.point.date : '',
        time: coord.point && coord.point.time ? String(coord.point.time).slice(0, 5) : '',
        estimated: !!(coord.point && coord.point.estimated),
        label: getTrendTooltipTitle(mode, coord.point),
        value: fmtTrendValue(coord.point && coord.point.value)
      };
    }));
  }

  function calcReturnByOffset(points, offset) {
    if (!Array.isArray(points) || points.length <= 1 || !isFinite(offset) || offset <= 0 || points.length <= offset) return null;
    var latestIndex = points.length - 1;
    var baseIndex = latestIndex - offset;
    var latest = Number(points[latestIndex] && points[latestIndex].value);
    var base = Number(points[baseIndex] && points[baseIndex].value);
    if (!isFinite(latest) || !isFinite(base) || base === 0) return null;
    return ((latest / base) - 1) * 100;
  }

  function buildTrendReturnCards(points) {
    return [
      { label: '近1周', value: calcReturnByOffset(points, Math.min(5, points.length - 1)) },
      { label: '近1月', value: calcReturnByOffset(points, Math.min(21, points.length - 1)) },
      { label: '近3月', value: calcReturnByOffset(points, Math.min(63, points.length - 1)) },
      { label: '近1年', value: calcReturnByOffset(points, Math.min(252, points.length - 1)) }
    ];
  }

  function buildTrendHistoryTableRows(points) {
    if (!Array.isArray(points) || !points.length) return [];
    return points.map(function (point, index, arr) {
      var changePct = null;
      if (index > 0) {
        var prev = Number(arr[index - 1] && arr[index - 1].value);
        var current = Number(point.value);
        if (isFinite(prev) && isFinite(current) && prev !== 0) {
          changePct = ((current / prev) - 1) * 100;
        }
      }
      return {
        date: point.date || '-',
        value: point.value,
        estimated: !!point.estimated,
        changePct: changePct
      };
    }).reverse();
  }

  function paginateTrendHistoryRows(rows, page, pageSize) {
    var list = Array.isArray(rows) ? rows : [];
    var size = Number(pageSize);
    if (!isFinite(size) || size <= 0) {
      size = 20;
    }
    var totalItems = list.length;
    var totalPages = Math.max(1, Math.ceil(totalItems / size));
    var currentPage = Number(page);
    if (!isFinite(currentPage) || currentPage <= 0) {
      currentPage = 1;
    }
    if (currentPage > totalPages) {
      currentPage = totalPages;
    }
    var start = (currentPage - 1) * size;
    return {
      items: list.slice(start, start + size),
      page: currentPage,
      pageSize: size,
      totalItems: totalItems,
      totalPages: totalPages
    };
  }

  function getTrendModalPosition() {
    return state.positions.find(function (item) { return String(item.id) === String(state.trendModalPositionId); }) || null;
  }

  function filterTrendPointsByRange(points, range) {
    if (!Array.isArray(points) || !points.length) return [];
    var limits = {
      '1m': 22,
      '3m': 66,
      '6m': 132,
      '1y': 260,
      'all': 0
    };
    var limit = limits.hasOwnProperty(range) ? limits[range] : limits['1y'];
    if (!limit || points.length <= limit) {
      return points.slice();
    }
    return points.slice(points.length - limit);
  }

  function openSiblingTrend(step) {
    var cnFunds = state.positions.filter(function (item) { return item.asset_type === 'cn_fund'; });
    if (!cnFunds.length) return;
    var currentIndex = cnFunds.findIndex(function (item) { return String(item.id) === String(state.trendModalPositionId); });
    if (currentIndex < 0) return;
    var nextIndex = currentIndex + step;
    if (nextIndex < 0 || nextIndex >= cnFunds.length) return;
    var next = cnFunds[nextIndex];
    stopTrendRefreshTimer();
    state.trendModalPositionId = next.id;
    state.trendModalTab = 'intraday';
    state.trendHistoryPage = 1;
    renderTrendModal();
    startTrendRefreshTimer();
    loadTrendForPosition(next, { force: false });
  }

  function renderTrendChart(points, options) {
    options = options || {};
    if (!Array.isArray(points) || !points.length) {
      return '<div class="muted">暂无走势数据。</div>';
    }
    var width = 760;
    var height = 260;
    var padding = 22;
    var axisMeta = options.axisMeta || null;
    var chartOptions = {};
    if (axisMeta) {
      Object.keys(axisMeta).forEach(function (key) {
        chartOptions[key] = axisMeta[key];
      });
    }
    if (options.baselineValue != null && options.baselineValue !== '') {
      chartOptions.baselineValue = options.baselineValue;
    }
    var chart = buildTrendPath(points, width, height, padding, chartOptions);
    var segments = buildTrendLineSegments(chart.coords, chart.baselineValue);
    var estimatedPoints = chart.coords.filter(function (coord) { return coord.point && coord.point.estimated; });
    var accentPoints = options.mode === 'intraday'
      ? (chart.coords.length ? [chart.coords[chart.coords.length - 1]] : [])
      : estimatedPoints;
    var hoverPayload = buildTrendHoverPayload(points, chart, options.mode);
    var markerDefs = Array.isArray(axisMeta && axisMeta.xMarkers) ? axisMeta.xMarkers : [];
    var xLabels = '';
    if (markerDefs.length) {
      xLabels = markerDefs.map(function (marker, index) {
        var markerTs = Number(marker.timestampMs);
        if (!isFinite(markerTs) || chart.maxTs === chart.minTs) return '';
        var ratioX = (markerTs - chart.minTs) / (chart.maxTs - chart.minTs);
        if (!isFinite(ratioX)) return '';
        if (ratioX < 0) ratioX = 0;
        if (ratioX > 1) ratioX = 1;
        var x = padding + (width - padding * 2) * ratioX;
        var anchor = index === 0 ? 'start' : (index === markerDefs.length - 1 ? 'end' : 'middle');
        return '<line class="trend-grid trend-grid-vertical" x1="' + x.toFixed(2) + '" y1="' + padding + '" x2="' + x.toFixed(2) + '" y2="' + (height - padding) + '"></line>' +
          '<text class="trend-axis-text" x="' + x.toFixed(2) + '" y="' + (height - 4) + '" text-anchor="' + anchor + '">' + esc(marker.label || '') + '</text>';
      }).join('');
    } else {
      var labelCoords = [];
      if (chart.coords.length === 1) {
        labelCoords = [chart.coords[0]];
      } else if (chart.coords.length === 2) {
        labelCoords = [chart.coords[0], chart.coords[1]];
      } else {
        labelCoords = [chart.coords[0], chart.coords[Math.floor((chart.coords.length - 1) / 2)], chart.coords[chart.coords.length - 1]];
      }
      xLabels = labelCoords.map(function (coord, index) {
        var anchor = index === 0 ? 'start' : (index === labelCoords.length - 1 ? 'end' : 'middle');
        var value = options.mode === 'intraday'
          ? (coord.point && coord.point.time ? coord.point.time : coord.point && coord.point.date)
          : (coord.point && coord.point.date);
        return '<text class="trend-axis-text" x="' + coord.x.toFixed(2) + '" y="' + (height - 4) + '" text-anchor="' + anchor + '">' + esc(formatTrendDate(value, options.mode)) + '</text>';
      }).join('');
    }

    var yTop = chart.max;
    var yBottom = chart.min;
    var yMid = roundTrendValue((chart.max + chart.min) / 2);
    var formatter = fmtTrendValue;
    var baselineLine = chart.baselineY == null
      ? ''
      : '<line class="trend-baseline" x1="' + padding + '" y1="' + chart.baselineY.toFixed(2) + '" x2="' + (width - padding) + '" y2="' + chart.baselineY.toFixed(2) + '"></line>' +
        '<text class="trend-baseline-label" x="' + padding + '" y="' + Math.max(chart.baselineY - 6, 12).toFixed(2) + '" text-anchor="start">基准线 ' + esc(formatter(chart.baselineValue)) + '</text>';

    return '' +
      '<div class="trend-chart-wrap" data-trend-hover-points="' + esc(hoverPayload) + '">' +
      '<div class="trend-chart-tooltip" hidden></div>' +
      '<svg class="trend-chart" viewBox="0 0 ' + width + ' ' + height + '" role="img" aria-label="基金走势详情">' +
      '<line class="trend-grid" x1="' + padding + '" y1="' + padding + '" x2="' + (width - padding) + '" y2="' + padding + '"></line>' +
      '<line class="trend-grid" x1="' + padding + '" y1="' + (height / 2).toFixed(2) + '" x2="' + (width - padding) + '" y2="' + (height / 2).toFixed(2) + '"></line>' +
      '<line class="trend-grid" x1="' + padding + '" y1="' + (height - padding) + '" x2="' + (width - padding) + '" y2="' + (height - padding) + '"></line>' +
      xLabels +
      baselineLine +
      segments.map(function (segment) {
        return '<line class="trend-line-segment is-' + segment.tone + '" x1="' + segment.x1.toFixed(2) + '" y1="' + segment.y1.toFixed(2) + '" x2="' + segment.x2.toFixed(2) + '" y2="' + segment.y2.toFixed(2) + '"></line>';
      }).join('') +
      '<polyline class="trend-line trend-line-ghost" points="' + esc(chart.polyline) + '"></polyline>' +
      chart.coords.map(function (coord, index) {
        var tooltip = buildTrendTooltip(coord.point, options.mode);
        var isAccent = options.mode === 'intraday'
          ? index === chart.coords.length - 1
          : !!coord.point.estimated;
        return '<g class="trend-point-group">' +
          '<title>' + esc(tooltip) + '</title>' +
          '<circle class="trend-point' + (isAccent ? ' is-estimated' : '') + '" cx="' + coord.x.toFixed(2) + '" cy="' + coord.y.toFixed(2) + '" r="' + (isAccent ? '4.5' : '3') + '"></circle>' +
          '</g>';
      }).join('') +
      accentPoints.map(function (coord) {
        return '<circle class="trend-point-outline" cx="' + coord.x.toFixed(2) + '" cy="' + coord.y.toFixed(2) + '" r="7"></circle>';
      }).join('') +
      '<rect class="trend-hover-hitbox" x="0" y="0" width="' + width + '" height="' + height + '" fill="transparent"></rect>' +
      '<text class="trend-axis-text" x="' + (width - padding) + '" y="' + (padding - 4) + '" text-anchor="end">' + esc(formatter(yTop)) + '</text>' +
      '<text class="trend-axis-text" x="' + (width - padding) + '" y="' + ((height / 2) - 4).toFixed(2) + '" text-anchor="end">' + esc(formatter(yMid)) + '</text>' +
      '<text class="trend-axis-text" x="' + (width - padding) + '" y="' + (height - padding - 4) + '" text-anchor="end">' + esc(formatter(yBottom)) + '</text>' +
      '</svg>' +
      '</div>';
  }

  function renderTrendModal() {
    var modal = $('trend-modal');
    var body = $('trend-modal-body');
    var subtitle = $('trend-modal-subtitle');
    if (!modal || !body || !subtitle) return;

    if (!state.trendModalPositionId && state.trendModalMode !== 'portfolio') {
      modal.hidden = true;
      body.innerHTML = '';
      subtitle.textContent = '';
      return;
    }

    var position = state.trendModalMode === 'portfolio' ? null : getTrendModalPosition();
    if (state.trendModalMode !== 'portfolio' && !position) {
      modal.hidden = true;
      body.innerHTML = '';
      subtitle.textContent = '';
      return;
    }

    modal.hidden = false;
    if (state.trendModalMode === 'portfolio') {
      subtitle.textContent = '组合收益明细';
    } else {
      state.trendModalMode = 'position';
      subtitle.textContent = (position.name || position.code || '') + ' / ' + assetTypeLabel(position.asset_type);
    }

    var code = position ? (position.code || '') : '';
    var trend = position ? state.trendByCode[code] : null;
    var loading = position ? !!state.trendLoadingByCode[code] : false;
    var error = position ? (state.trendErrorByCode[code] || '') : '';
    var summary = getDashboardSummary();
    var snapshot = position ? (summary.snapshotMap[String(position.id)] || null) : null;
    var cnFunds = state.positions.filter(function (item) { return item.asset_type === 'cn_fund'; });
    var currentIndex = position ? cnFunds.findIndex(function (item) { return String(item.id) === String(position.id); }) : -1;
    var canPrev = position && currentIndex > 0;
    var canNext = position && currentIndex >= 0 && currentIndex < cnFunds.length - 1;
    var amount = position ? getLiveAmount(position, snapshot) : null;
    var pnl = position ? getPositionPnl(position, snapshot) : null;
    var returnPct = position ? getPositionReturnPct(position, snapshot) : null;
    var intradayPoints = Array.isArray(trend && trend.intraday_points) ? trend.intraday_points : [];
    var intradayAvailable = !!(trend && (trend.intraday_available || trend.intradayAvailable));
    var historyPoints = filterTrendPointsByRange(trend && trend.history_points, state.trendHistoryRange);
    var historyTableRows = buildTrendHistoryTableRows(historyPoints);
    var pagedHistory = paginateTrendHistoryRows(historyTableRows, state.trendHistoryPage, state.trendHistoryPageSize);
    var trendUpdatedAt = position && state.trendFetchedAtByCode[code] ? new Date(state.trendFetchedAtByCode[code]).toLocaleString('zh-CN') : '';
    var marketStatus = getTrendField(trend, 'market_status', 'marketStatus') || 'closed';
    var marketStatusLabel = getTrendMarketStatusLabel(marketStatus);
    var estimateTime = getTrendField(trend, 'estimate_time', 'estimateTime');
    var estimateNav = getTrendField(trend, 'estimate_nav', 'estimateNav');
    var lastNav = getTrendField(trend, 'last_nav', 'lastNav');
    var lastNavDate = getTrendField(trend, 'last_nav_date', 'lastNavDate');
    var estimateChangePct = getTrendField(trend, 'estimate_change_pct', 'estimateChangePct');
    var intradaySampleCount = getTrendField(trend, 'intraday_sample_count', 'intradaySampleCount');
    var tradeDate = getTrendField(trend, 'trade_date', 'tradeDate');
    var latestIntradayPoint = getLastTrendPoint(intradayPoints);
    var intradayAxisMeta = buildIntradayAxisMeta(trend, intradayPoints);
    var latestPointTime = latestIntradayPoint ? formatTrendTooltipDate(latestIntradayPoint, 'intraday') : '-';
    state.trendHistoryPage = pagedHistory.page;
    var snapshotValueReferenceText = snapshot ? getSnapshotValueReferenceText(snapshot) : '';
    var snapshotSourceMetaText = snapshot ? getSnapshotSourceMetaText(snapshot) : '';
    var snapshotDataDisclaimer = snapshot ? getSnapshotDataDisclaimer(snapshot) : '';

    var content = '' +
      '<div class="trend-modal-toolbar">' +
      '<div class="actions-row compact">' +
      (state.trendModalMode === 'portfolio' ? '' : ('<button class="btn btn-secondary btn-sm" type="button" data-trend-nav="prev"' + (canPrev ? '' : ' disabled') + '>上一个基金</button>' +
      '<button class="btn btn-secondary btn-sm" type="button" data-trend-nav="next"' + (canNext ? '' : ' disabled') + '>下一个基金</button>' +
      '<button class="btn btn-secondary btn-sm" type="button" data-trend-refresh="1">刷新走势</button>')) +
      '</div>' +
      '<div class="muted trend-toolbar-meta">' + (state.trendModalMode === 'portfolio' ? '' : (esc((currentIndex + 1) + ' / ' + cnFunds.length) + (trendUpdatedAt ? (' / 更新于 ' + trendUpdatedAt) : ''))) + '</div>' +
      '</div>' +
      '<div class="trend-modal-info">';

    if (state.trendModalMode === 'portfolio') {
      var dashboardSummary = getDashboardSummary();
      content += '<div class="trend-info-grid">' +
        '<div class="trend-info-card"><div class="muted">组合持仓市值</div><div class="strong">' + esc(fmtNum(dashboardSummary.totalAmount, 2)) + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">记录投入金额</div><div class="strong">' + esc(fmtNum(dashboardSummary.totalRecordedAmount, 2)) + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">总浮盈亏</div><div class="strong ' + esc(colorClassForNumber(dashboardSummary.totalPnl)) + '">' + esc(fmtSignedNum(dashboardSummary.totalPnl, 2)) + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">当日收益参考</div><div class="strong ' + esc(colorClassForNumber(dashboardSummary.totalDayProfit)) + '">' + esc(fmtSignedNum(dashboardSummary.totalDayProfit, 2)) + '</div></div>' +
        '</div>' +
        '<div class="muted modal-section-note">组合收益明细按当前所有持仓可精确重建的交集区间汇总，历史每日收益均以当日官方净值 / 收盘价为准，不包含盘中预估波动。</div>' +
        '</div>';
    } else {
      content += '<div class="trend-info-grid">' +
        '<div class="trend-info-card"><div class="muted">基金代码</div><div class="strong">' + esc(code || '-') + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">基金名称</div><div class="strong">' + esc((trend && trend.name) || position.name || code || '-') + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">盘中涨跌参考</div><div class="strong ' + esc(colorClassForNumber(estimateChangePct)) + '">' + esc(fmtSignedPct(estimateChangePct)) + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">盘中估值时间</div><div class="strong">' + esc(estimateTime || '-') + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">持仓成本</div><div class="strong">' + esc(fmtNum(position.avg_cost, 4)) + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">持仓份额</div><div class="strong">' + esc(fmtNum(position.units, 2)) + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">当前持仓市值</div><div class="strong">' + esc(fmtNum(amount, 2)) + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">记录投入金额</div><div class="strong">' + esc(fmtNum(position.recorded_amount == null ? position.amount : position.recorded_amount, 2)) + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">' + esc(getSnapshotDisplayValueLabel(snapshot)) + '</div><div class="strong">' + esc(fmtNum(snapshot && snapshot.latest_price_or_nav, 4)) + '</div><div class="muted">' + esc(snapshotValueReferenceText || '-') + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">最新净值</div><div class="strong">' + esc(fmtNum(getSnapshotLastNavValue(snapshot), 4)) + '</div><div class="muted">' + esc(getSnapshotLastNavMetaText(snapshot)) + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">总浮盈亏</div><div class="strong ' + esc(colorClassForNumber(pnl)) + '">' + esc(fmtSignedNum(pnl, 2)) + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">持仓收益率</div><div class="strong ' + esc(colorClassForNumber(returnPct)) + '">' + esc(fmtSignedPct(returnPct)) + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">当日收益参考</div><div class="strong ' + esc(colorClassForNumber(snapshot && snapshot.day_profit)) + '">' + esc(fmtSignedNum(snapshot && snapshot.day_profit, 2)) + '</div><div class="muted">' + esc(getSnapshotProfitMetaText(snapshot)) + '</div></div>' +
        '<div class="trend-info-card"><div class="muted">数据来源</div><div class="strong">' + esc(getSnapshotDataSourceLabel(snapshot)) + ' ' + renderDataQualityBadge(getSnapshotDataQuality(snapshot)) + '</div><div class="muted">' + esc(snapshotSourceMetaText || '-') + '</div></div>' +
        '</div>' +
        (snapshot ? '<div class="muted modal-section-note">' + renderSnapshotSemanticPills(snapshot) + (snapshotDataDisclaimer ? '<span class="trend-disclaimer-text">' + esc(snapshotDataDisclaimer) + '</span>' : '') + '</div>' : '') +
        '</div>';
    }

    content += '<div class="trend-tabs">' +
      (state.trendModalMode === 'portfolio' ? '' : ('<button class="tab-btn' + (state.trendModalTab === 'intraday' ? ' is-active' : '') + '" type="button" data-trend-tab="intraday">当日估值走势</button>' +
      '<button class="tab-btn' + (state.trendModalTab === 'history' ? ' is-active' : '') + '" type="button" data-trend-tab="history">历史净值和涨幅</button>')) +
      '<button class="tab-btn' + (state.trendModalTab === 'daily_pnl' ? ' is-active' : '') + '" type="button" data-trend-tab="daily_pnl">收益明细</button>' +
      '</div>' +
      '<div class="trend-tab-panel">';

    if (state.trendModalTab === 'intraday') {
      if (loading && !trend) {
        content += '<div class="muted">估值走势加载中...</div>';
      } else if (!trend || (!Array.isArray(trend.intraday_points) && !Array.isArray(trend.history_points))) {
        content += '<div class="muted">暂无走势数据。</div>';
      } else {
        content += '<div class="trend-panel-head">' +
          '<div>' +
          '<div class="strong">当日估值走势</div>' +
          '<div class="muted">' + esc(getIntradayNoteText(marketStatus)) + '</div>' +
          '</div>' +
          '<div class="trend-panel-meta">' +
          '<span class="pill trend-status-pill ' + esc(getTrendMarketStatusClass(marketStatus)) + '">' + esc(marketStatusLabel) + '</span>' +
          '<span class="pill">交易日 ' + esc(tradeDate || '-') + '</span>' +
          '<span class="pill">采样点 ' + esc(intradaySampleCount == null || intradaySampleCount === '' ? String(intradayPoints.length) : String(intradaySampleCount)) + '</span>' +
          '</div>' +
          '</div>';
        if (error) {
          content += '<div class="muted modal-section-note">刷新失败，当前展示上次成功加载的数据。</div>';
        }
        content += '<div class="trend-latest-summary">' +
          '<div class="trend-latest-card"><div class="muted">最新估值</div><div class="strong">' + esc(fmtTrendValue(estimateNav != null && estimateNav !== '' ? estimateNav : latestIntradayPoint && latestIntradayPoint.value)) + '</div></div>' +
          '<div class="trend-latest-card"><div class="muted">最新时间</div><div class="strong">' + esc(estimateTime || latestPointTime) + '</div></div>' +
          '<div class="trend-latest-card"><div class="muted">最新涨跌幅</div><div class="strong ' + esc(colorClassForNumber(estimateChangePct)) + '">' + esc(fmtSignedPct(estimateChangePct)) + '</div></div>' +
          '<div class="trend-latest-card"><div class="muted">最新净值</div><div class="strong">' + esc(fmtTrendValue(lastNav)) + '</div><div class="muted">' + esc(lastNavDate ? ('净值日期 ' + fmtDate(lastNavDate)) : '暂无净值日期') + '</div><div class="muted">上一交易日收盘口径</div></div>' +
          '</div>';
        if (!intradayAvailable || !intradayPoints.length) {
          content += '<div class="muted modal-section-note">' + esc(getEmptyIntradayText(marketStatus)) + '</div>';
        } else {
          content += renderTrendChart(intradayPoints, { mode: 'intraday', axisMeta: intradayAxisMeta, baselineValue: getIntradayTrendBaselineValue(trend, intradayPoints) }) +
            '<div class="trend-legend muted"><span class="trend-legend-dot"></span> 今日估值采样 <span class="trend-legend-dot trend-legend-dot-estimated"></span> 最新估值点 <span style="display:inline-block;width:28px;height:3px;background:#ef4444;border-radius:2px;vertical-align:middle;"></span> 涨 <span style="display:inline-block;width:28px;height:3px;background:#22c55e;border-radius:2px;vertical-align:middle;"></span> 跌</div>';
        }
      }
    } else if (state.trendModalTab === 'history') {
      if (!trend || (!Array.isArray(trend.history_points) && !Array.isArray(trend.intraday_points))) {
        if (error) {
          content += '<div class="muted modal-section-note">刷新失败，当前展示上次成功加载的数据。</div>';
        }
        content += '<div class="muted">暂无走势数据。</div>';
      } else {
        if (error) {
          content += '<div class="muted modal-section-note">刷新失败，当前展示上次成功加载的数据。</div>';
        }
        var returnCards = buildTrendReturnCards(historyPoints).map(function (item) {
          return '<div class="trend-info-card"><div class="muted">' + esc(item.label) + '</div><div class="strong ' + esc(colorClassForNumber(item.value)) + '">' + esc(fmtSignedPct(item.value)) + '</div></div>';
        }).join('');
        var rangeButtons = [
          { key: '1m', label: '近1月' },
          { key: '3m', label: '近3月' },
          { key: '6m', label: '近6月' },
          { key: '1y', label: '近1年' },
          { key: 'all', label: '全部' }
        ].map(function (item) {
          return '<button class="tab-btn' + (state.trendHistoryRange === item.key ? ' is-active' : '') + '" type="button" data-history-range="' + item.key + '">' + esc(item.label) + '</button>';
        }).join('');
        var historyRows = pagedHistory.items.map(function (row) {
          return '<tr>' +
            '<td>' + esc(row.date) + '</td>' +
            '<td class="num">' + esc(fmtTrendValue(row.value)) + '</td>' +
            '<td class="num ' + esc(colorClassForNumber(row.changePct)) + '">' + esc(fmtSignedPct(row.changePct)) + '</td>' +
            '<td>' + esc(row.estimated ? '今日预估' : '历史净值') + '</td>' +
            '</tr>';
        }).join('');
        var pageSizeOptions = [10, 20, 50, 100].map(function (size) {
          return '<button class="tab-btn' + (pagedHistory.pageSize === size ? ' is-active' : '') + '" type="button" data-history-page-size="' + size + '">' + esc(size + '条/页') + '</button>';
        }).join('');
        var pagerSummary = '第 ' + pagedHistory.page + ' / ' + pagedHistory.totalPages + ' 页，共 ' + pagedHistory.totalItems + ' 条';
        content += '<div class="trend-tabs range-tabs">' + rangeButtons + '</div>' +
          '<div class="trend-return-grid">' + returnCards + '</div>' +
          '<div class="trend-history-toolbar">' +
          '<div class="muted">历史表格按时间倒序展示；数据较多时可分页查看。</div>' +
          '<div class="trend-tabs trend-page-size-tabs">' + pageSizeOptions + '</div>' +
          '</div>' +
          renderTrendChart(historyPoints, { mode: 'history' }) +
          '<div class="table-wrap trend-history-table-wrap">' +
          '<table class="table trend-history-table">' +
          '<thead><tr><th>日期</th><th class="num">净值</th><th class="num">日涨跌幅</th><th>类型</th></tr></thead>' +
          '<tbody>' + historyRows + '</tbody>' +
          '</table>' +
          '</div>' +
          '<div class="trend-history-pager">' +
          '<div class="muted">' + esc(pagerSummary) + '</div>' +
          '<div class="actions-row compact">' +
          '<button class="btn btn-secondary btn-sm" type="button" data-history-page="prev"' + (pagedHistory.page > 1 ? '' : ' disabled') + '>上一页</button>' +
          '<button class="btn btn-secondary btn-sm" type="button" data-history-page="next"' + (pagedHistory.page < pagedHistory.totalPages ? '' : ' disabled') + '>下一页</button>' +
          '</div>' +
          '</div>';
      }
    } else if (state.trendModalTab === 'daily_pnl') {
      if (state.trendModalMode === 'portfolio') {
        var portfolio = state.portfolioDailyPnl;
        var portfolioLoading = !!state.portfolioDailyPnlLoading;
        var portfolioError = state.portfolioDailyPnlError || '';
        if (portfolioLoading && !portfolio) {
          content += '<div class="muted">组合收益明细加载中...</div>';
        } else if (portfolioError) {
          content += '<div class="muted">组合收益明细加载失败：' + esc(portfolioError) + '</div>';
        } else if (!portfolio || !Array.isArray(portfolio.rows) || !portfolio.rows.length || !portfolio.accurate_from && !portfolio.accurateFrom) {
          content += '<div class="muted">当前暂未找到可精确重建的组合收益明细区间。</div>';
          var portfolioEmptyNote = portfolio && (portfolio.range_note || portfolio.rangeNote) ? (portfolio.range_note || portfolio.rangeNote) : '';
          if (portfolioEmptyNote) {
            content += '<div class="muted modal-section-note">' + esc(portfolioEmptyNote) + '</div>';
          }
        } else {
          var pAccurateFrom = portfolio.accurate_from || portfolio.accurateFrom;
          var pAccurateTo = portfolio.accurate_to || portfolio.accurateTo;
          var pRangeNote = portfolio.range_note || portfolio.rangeNote || '';
          var pSeriesPoints = Array.isArray(portfolio.series) ? portfolio.series.map(function (point) {
            return {
              date: point.date,
              value: point.value
            };
          }) : [];
          var pAllRows = Array.isArray(portfolio.rows) ? portfolio.rows.slice() : [];
          var pTotalItems = pAllRows.length;
          var pPageSize = state.dailyPnlPageSize || 20;
          var pTotalPages = pTotalItems > 0 ? Math.ceil(pTotalItems / pPageSize) : 1;
          var pPage = state.dailyPnlPage || 1;
          if (pPage < 1) pPage = 1;
          if (pPage > pTotalPages) pPage = pTotalPages;
          state.dailyPnlPage = pPage;
          var pStartIndex = (pPage - 1) * pPageSize;
          var pPageItems = pAllRows.slice(pStartIndex, pStartIndex + pPageSize);
          var pTableRows = pPageItems.map(function (row) {
            var date = row.date || '';
            var dailyPnl = row.daily_pnl != null ? row.daily_pnl : row.dailyPnl;
            return '<tr>' +
              '<td>' + esc(fmtDate(date)) + '</td>' +
              '<td class="num ' + esc(colorClassForNumber(dailyPnl)) + '">' + esc(fmtNum(dailyPnl, 2)) + '</td>' +
              '</tr>';
          }).join('');
          var pPageSizeOptions = [10, 20, 50, 100].map(function (size) {
            return '<button class="tab-btn' + (pPageSize === size ? ' is-active' : '') + '" type="button" data-daily-pnl-page-size="' + size + '">' + esc(size + '条/页') + '</button>';
          }).join('');
          var pPagerSummary = '第 ' + pPage + ' / ' + pTotalPages + ' 页，共 ' + pTotalItems + ' 条';
          content += '<div class="trend-panel-head">' +
            '<div>' +
            '<div class="strong">组合收益明细</div>' +
            '<div class="muted">仅展示当前所有持仓都可精确重建的日度组合收益区间。</div>' +
            '</div>' +
            '<div class="trend-panel-meta">' +
            '<span class="pill">区间 ' + esc(fmtDate(pAccurateFrom)) + ' ~ ' + esc(fmtDate(pAccurateTo)) + '</span>' +
            '</div>' +
            '</div>';
          if (pRangeNote) {
            content += '<div class="muted modal-section-note">' + esc(pRangeNote) + '</div>';
          }
          content += renderTrendChart(pSeriesPoints, { mode: 'history', baselineValue: 0 }) +
            '<div class="trend-history-toolbar">' +
            '<div class="muted">表格按日期倒序展示每日组合盈亏；数据较多时可分页查看。</div>' +
            '<div class="trend-tabs trend-page-size-tabs">' + pPageSizeOptions + '</div>' +
            '</div>' +
            '<div class="table-wrap trend-history-table-wrap">' +
            '<table class="table trend-history-table">' +
            '<thead><tr><th>日期</th><th class="num">日收益</th></tr></thead>' +
            '<tbody>' + pTableRows + '</tbody>' +
            '</table>' +
            '</div>' +
            '<div class="trend-history-pager">' +
            '<div class="muted">' + esc(pPagerSummary) + '</div>' +
            '<div class="actions-row compact">' +
            '<button class="btn btn-secondary btn-sm" type="button" data-daily-pnl-page="prev"' + (pPage > 1 ? '' : ' disabled') + '>上一页</button>' +
            '<button class="btn btn-secondary btn-sm" type="button" data-daily-pnl-page="next"' + (pPage < pTotalPages ? '' : ' disabled') + '>下一页</button>' +
            '</div>' +
            '</div>';
        }
      } else {
        var positionId = state.trendModalPositionId;
        var key = positionId == null ? '' : String(positionId);
        var pnl = key ? state.positionDailyPnlById[key] : null;
        var pnlLoading = key ? !!state.positionDailyPnlLoadingById[key] : false;
        var pnlError = key ? (state.positionDailyPnlErrorById[key] || '') : '';
        if (!positionId) {
          content += '<div class="muted">当前未选中持仓，无法展示收益明细。</div>';
        } else if (pnlLoading && !pnl) {
          content += '<div class="muted">收益明细加载中...</div>';
        } else if (pnlError) {
          content += '<div class="muted">收益明细加载失败：' + esc(pnlError) + '</div>';
        } else if (!pnl || !Array.isArray(pnl.rows) || !pnl.rows.length || !pnl.accurate_from && !pnl.accurateFrom) {
          content += '<div class="muted">当前暂未找到可精确重建的收益明细区间。</div>';
          var emptyNote = pnl && (pnl.range_note || pnl.rangeNote) ? (pnl.range_note || pnl.rangeNote) : '';
          if (emptyNote) {
            content += '<div class="muted modal-section-note">' + esc(emptyNote) + '</div>';
          }
        } else {
          var accurateFrom = pnl.accurate_from || pnl.accurateFrom;
          var accurateTo = pnl.accurate_to || pnl.accurateTo;
          var rangeNote = pnl.range_note || pnl.rangeNote || '';
          var seriesPoints = Array.isArray(pnl.series) ? pnl.series.map(function (point) {
            return {
              date: point.date,
              value: point.value
            };
          }) : [];
          var allRows = Array.isArray(pnl.rows) ? pnl.rows.slice() : [];
          var totalItems = allRows.length;
          var pageSize = state.dailyPnlPageSize || 20;
          var totalPages = totalItems > 0 ? Math.ceil(totalItems / pageSize) : 1;
          var page = state.dailyPnlPage || 1;
          if (page < 1) page = 1;
          if (page > totalPages) page = totalPages;
          state.dailyPnlPage = page;
          var startIndex = (page - 1) * pageSize;
          var pageItems = allRows.slice(startIndex, startIndex + pageSize);
          var tableRows = pageItems.map(function (row) {
            var date = row.date || '';
            var dailyPnl = row.daily_pnl != null ? row.daily_pnl : row.dailyPnl;
            var units = row.units;
            var currentValue = row.current_value != null ? row.current_value : row.currentValue;
            var previousValue = row.previous_value != null ? row.previous_value : row.previousValue;
            return '<tr>' +
              '<td>' + esc(fmtDate(date)) + '</td>' +
              '<td class="num ' + esc(colorClassForNumber(dailyPnl)) + '">' + esc(fmtNum(dailyPnl, 2)) + '</td>' +
              '<td class="num">' + esc(fmtNum(units, 4)) + '</td>' +
              '<td class="num">' + esc(fmtNum(currentValue, 2)) + '</td>' +
              '<td class="num">' + esc(fmtNum(previousValue, 2)) + '</td>' +
              '</tr>';
          }).join('');
          var pageSizeOptions = [10, 20, 50, 100].map(function (size) {
            return '<button class="tab-btn' + (pageSize === size ? ' is-active' : '') + '" type="button" data-daily-pnl-page-size="' + size + '">' + esc(size + '条/页') + '</button>';
          }).join('');
          var pagerSummary = '第 ' + page + ' / ' + totalPages + ' 页，共 ' + totalItems + ' 条';
          content += '<div class="trend-panel-head">' +
            '<div>' +
            '<div class="strong">收益明细</div>' +
            '<div class="muted">仅展示可由当前持仓与历史交易精确重建的日度收益区间。</div>' +
            '</div>' +
            '<div class="trend-panel-meta">' +
            '<span class="pill">区间 ' + esc(fmtDate(accurateFrom)) + ' ~ ' + esc(fmtDate(accurateTo)) + '</span>' +
            '</div>' +
            '</div>';
          if (rangeNote) {
            content += '<div class="muted modal-section-note">' + esc(rangeNote) + '</div>';
          }
          content += renderTrendChart(seriesPoints, { mode: 'history', baselineValue: 0 }) +
            '<div class="trend-history-toolbar">' +
            '<div class="muted">表格按日期倒序展示每日盈亏；数据较多时可分页查看。</div>' +
            '<div class="trend-tabs trend-page-size-tabs">' + pageSizeOptions + '</div>' +
            '</div>' +
            '<div class="table-wrap trend-history-table-wrap">' +
            '<table class="table trend-history-table">' +
            '<thead><tr><th>日期</th><th class="num">日收益</th><th class="num">份额</th><th class="num">当日市值</th><th class="num">上一日市值</th></tr></thead>' +
            '<tbody>' + tableRows + '</tbody>' +
            '</table>' +
            '</div>' +
            '<div class="trend-history-pager">' +
            '<div class="muted">' + esc(pagerSummary) + '</div>' +
            '<div class="actions-row compact">' +
            '<button class="btn btn-secondary btn-sm" type="button" data-daily-pnl-page="prev"' + (page > 1 ? '' : ' disabled') + '>上一页</button>' +
            '<button class="btn btn-secondary btn-sm" type="button" data-daily-pnl-page="next"' + (page < totalPages ? '' : ' disabled') + '>下一页</button>' +
            '</div>' +
            '</div>';
        }
      }
    }

    content += '</div>';
    body.innerHTML = content;
  }

  function stopTrendRefreshTimer() {
    if (state.trendRefreshTimer) {
      clearInterval(state.trendRefreshTimer);
      state.trendRefreshTimer = null;
    }
  }

  function shouldAutoRefreshTrend() {
    if (!state.trendModalPositionId || state.trendModalTab !== 'intraday') return false;
    var position = getTrendModalPosition();
    if (!position || !position.code) return false;
    var trend = state.trendByCode[position.code];
    if (!trend) return true;
    return trend.market_status === 'trading';
  }

  function startTrendRefreshTimer() {
    stopTrendRefreshTimer();
    if (!shouldAutoRefreshTrend()) return;
    state.trendRefreshTimer = setInterval(function () {
      var position = getTrendModalPosition();
      if (!position) return;
      loadTrendForPosition(position, { force: true, silent: true });
    }, 60000);
  }

  function compareValues(a, b, order) {
    var direction = order === 'asc' ? 1 : -1;
    var aNum = Number(a);
    var bNum = Number(b);
    var aIsNum = a != null && a !== '' && isFinite(aNum);
    var bIsNum = b != null && b !== '' && isFinite(bNum);
    if (aIsNum || bIsNum) {
      if (!aIsNum && !bIsNum) return 0;
      if (!aIsNum) return 1;
      if (!bIsNum) return -1;
      if (aNum === bNum) return 0;
      return aNum > bNum ? direction : -direction;
    }
    var aText = String(a == null ? '' : a).trim();
    var bText = String(b == null ? '' : b).trim();
    if (!aText && !bText) return 0;
    if (!aText) return 1;
    if (!bText) return -1;
    var compared = aText.localeCompare(bText, 'zh-CN');
    if (compared === 0) return 0;
    return compared > 0 ? direction : -direction;
  }

  function getPositionSortValue(item, key) {
    var snapshot = item && item.snapshot;
    var position = item && item.position;
    if (key === 'units') return position && position.units;
    if (key === 'avg_cost') return position && position.avg_cost;
    if (key === 'latest_price_or_nav') return snapshot && snapshot.latest_price_or_nav;
    if (key === 'last_nav') return getSnapshotLastNavValue(snapshot);
    if (key === 'day_change_pct') return snapshot && snapshot.day_change_pct;
    if (key === 'day_profit') return snapshot && snapshot.day_profit;
    if (key === 'recorded_amount') return getRecordedAmount(position);
    if (key === 'position_amount') return getLiveAmount(position, snapshot);
    if (key === 'position_return_pct') return getPositionReturnPct(position, snapshot);
    if (key === 'position_pnl') return getPositionPnl(position, snapshot);
    if (key === 'sector_board') return snapshot && snapshot.sector_board;
    return null;
  }

  function getSortedPositionItems(snapshotMap) {
    return state.positions.map(function (p) {
      return {
        position: p,
        snapshot: snapshotMap[String(p.id)] || null
      };
    }).sort(function (left, right) {
      if (!state.positionSortKey) {
        return 0;
      }
      var compared = compareValues(
        getPositionSortValue(left, state.positionSortKey),
        getPositionSortValue(right, state.positionSortKey),
        state.positionSortOrder
      );
      if (compared !== 0) {
        return compared;
      }
      return compareValues(left.position && left.position.name, right.position && right.position.name, 'asc');
    });
  }

  function sortIndicator(key) {
    if (state.positionSortKey !== key) return '';
    return state.positionSortOrder === 'asc' ? ' ↑' : ' ↓';
  }

  function renderSortableHeader(label, key, numeric) {
    var cls = numeric ? ' class="num sortable-header"' : ' class="sortable-header"';
    var active = state.positionSortKey === key ? ' is-active' : '';
    return '<th' + cls + '><button type="button" class="sort-btn' + active + '" data-position-sort="' + key + '">' + esc(label + sortIndicator(key)) + '</button></th>';
  }

  function updateTrendChartTooltip(event) {
    var target = event && event.target ? event.target : null;
    var wrap = findAttrTarget(target, 'data-trend-hover-points');
    var body = $('trend-modal-body');
    if (!wrap) {
      if (body) {
        Array.prototype.forEach.call(body.querySelectorAll('.trend-chart-tooltip'), function (tooltip) {
          tooltip.hidden = true;
        });
      }
      return;
    }
    var svg = wrap.querySelector('.trend-chart');
    var tooltip = wrap.querySelector('.trend-chart-tooltip');
    if (!svg || !tooltip) return;
    var payload = wrap.getAttribute('data-trend-hover-points') || '[]';
    var points;
    try {
      points = JSON.parse(payload);
    } catch (e) {
      points = [];
    }
    if (!Array.isArray(points) || !points.length) {
      tooltip.hidden = true;
      return;
    }
    var rect = svg.getBoundingClientRect();
    if (!rect.width || !rect.height) {
      tooltip.hidden = true;
      return;
    }
    var x = (event.clientX - rect.left) * (760 / rect.width);
    var y = (event.clientY - rect.top) * (260 / rect.height);
    var nearest = null;
    var best = Infinity;
    points.forEach(function (point) {
      var dx = point.x - x;
      var dy = point.y - y;
      var dist = Math.sqrt(dx * dx + dy * dy);
      if (dist < best) {
        best = dist;
        nearest = point;
      }
    });
    if (!nearest || best > 40) {
      tooltip.hidden = true;
      return;
    }
    var titleText = (nearest.date || '-');
    if (nearest.time) {
      titleText += ' ' + String(nearest.time).slice(0, 5);
    }
    tooltip.hidden = false;
    tooltip.innerHTML = '<div class="strong">' + esc(titleText) + (nearest.estimated ? ' <span class="pill trend-tooltip-pill">今日预估</span>' : '') + '</div>' +
      '<div class="muted">' + esc(nearest.label || '数值') + '</div>' +
      '<div class="strong">' + esc(nearest.value || '-') + '</div>';
    var left = Math.min(Math.max(event.clientX - rect.left + 14, 8), Math.max(rect.width - 168, 8));
    var top = Math.min(Math.max(event.clientY - rect.top + 14, 8), Math.max(rect.height - 76, 8));
    tooltip.style.left = left + 'px';
    tooltip.style.top = top + 'px';
  }

  function hideTrendChartTooltip(event) {
    var target = event && event.target ? event.target : null;
    var wrap = findAttrTarget(target, 'data-trend-hover-points');
    if (!wrap) return;
    var tooltip = wrap.querySelector('.trend-chart-tooltip');
    if (tooltip) {
      tooltip.hidden = true;
    }
  }

  function roundTrendValue(value) {
    return Math.round(Number(value || 0) * 10000) / 10000;
  }

  function renderSummary() {
    var el = $('summary-grid');
    if (!el) return;
    var summary = getDashboardSummary();
    var cards = [
      { key: 'positionCount', title: '持仓数量', value: String(summary.positions.length), helper: '已录入基金 / ETF 数量' },
      { key: 'totalAmount', title: '持仓市值', value: fmtNum(summary.totalAmount, 2), helper: summary.latestSnapshotUpdatedAt ? ('按最新净值/累计收益口径计算，更新于 ' + fmtDateTime(summary.latestSnapshotUpdatedAt)) : '按最新净值/累计收益口径计算，不含盘中预估涨跌' },
      { key: 'recordedAmount', title: '记录投入金额', value: fmtNum(summary.totalRecordedAmount, 2), helper: '按录入时保存的投入金额汇总，不会随行情自动变化' },
      { key: 'dayProfit', title: '当日收益参考', value: fmtNum(summary.totalDayProfit, 2), helper: '仅作盘中参考，不参与持仓市值和累计浮盈亏', className: colorClassForNumber(summary.totalDayProfit) },
      { key: 'totalPnl', title: '总浮盈亏', value: fmtNum(summary.totalPnl, 2), helper: '持仓市值 - 记录投入金额，不包含盘中预估涨跌', className: colorClassForNumber(summary.totalPnl) },
      { key: 'dataSemantics', title: '数据语义分布', value: '官方净值 ' + summary.officialNavOnlyCount + ' / 延迟报价 ' + summary.delayedQuoteCount, helper: summary.fallbackCount > 0 ? ('另有 ' + summary.fallbackCount + ' 个持仓使用系统兜底值') : '页面会区分估值、官方净值、实时价格与延迟报价' }
    ];
    el.innerHTML = cards.map(function (card) {
      var extra = '';
      if (card.key === 'totalPnl') {
        extra = '<div class="summary-actions"><button class="btn btn-secondary btn-sm" type="button" data-action="open-portfolio-daily-pnl">收益明细</button></div>';
      }
      return '' +
        '<div class="summary-card ' + esc(card.className || '') + '">' +
        '<div class="summary-title">' + esc(card.title) + '</div>' +
        '<div class="summary-value">' + esc(card.value) + '</div>' +
        '<div class="summary-helper">' + esc(card.helper) + '</div>' +
        extra +
        '</div>';
    }).join('');
  }

  function renderLeaderRows(items) {
    if (!Array.isArray(items) || !items.length) {
      return '<div class="muted">暂无数据。</div>';
    }
    var rows = items.map(function (item) {
      return '' +
        '<tr>' +
        '<td class="num">' + esc(item.rank) + '</td>' +
        '<td><div class="strong">' + esc(item.name || '-') + '</div><div class="muted">' + esc(item.code || '-') + '</div></td>' +
        '<td>' + esc(item.asset_tag || item.assetTag || '-') + '</td>' +
        '<td class="num">' + esc(fmtNum(item.latest_price, 4)) + '</td>' +
        '<td class="num ' + esc(colorClassForNumber(item.change_pct)) + '">' + esc(fmtSignedPct(item.change_pct)) + '</td>' +
        '<td>' + esc(item.trade_date || '-') + '</td>' +
        '</tr>';
    }).join('');
    return '' +
      '<table class="table leader-table">' +
      '<thead><tr><th class="num">#</th><th>基金</th><th>类型</th><th class="num">估值/现价</th><th class="num">当日涨跌幅</th><th>时间</th></tr></thead>' +
      '<tbody>' + rows + '</tbody>' +
      '</table>';
  }

  function renderDailyLeaders() {
    var gainersEl = $('daily-gainers');
    var losersEl = $('daily-losers');
    var statusEl = $('daily-leaders-status');
    if (!gainersEl || !losersEl || !statusEl) return;
    if (state.panelErrors.dailyLeaders) {
      statusEl.className = 'error status-line';
      statusEl.textContent = '市场榜单加载失败：' + state.panelErrors.dailyLeaders;
    } else {
      statusEl.className = 'muted status-line';
      statusEl.textContent = state.dailyLeaders && state.dailyLeaders.updated_at ? ('更新时间：' + fmtDateTime(state.dailyLeaders.updated_at)) : '';
    }
    var data = state.dailyLeaders || { gainers: [], losers: [] };
    gainersEl.innerHTML = renderLeaderRows(data.gainers || []);
    losersEl.innerHTML = renderLeaderRows(data.losers || []);
  }

  function openFundLeadersModal() {
    if (!ensureAuthedOrRedirect()) return;
    state.fundLeadersModalOpen = true;
    $('fund-leaders-modal').hidden = false;
    if (!state.dailyLeadersLoaded) {
      refreshDailyLeaders();
    } else {
      renderDailyLeaders();
    }
  }

  function closeFundLeadersModal() {
    state.fundLeadersModalOpen = false;
    $('fund-leaders-modal').hidden = true;
  }

  async function refreshDailyLeaders() {
    state.panelErrors.dailyLeaders = '';
    var statusEl = $('daily-leaders-status');
    var gainersEl = $('daily-gainers');
    var losersEl = $('daily-losers');
    if (statusEl) {
      statusEl.className = 'muted status-line';
      statusEl.textContent = '加载中...';
    }
    if (gainersEl) gainersEl.innerHTML = '<div class="muted">加载中...</div>';
    if (losersEl) losersEl.innerHTML = '<div class="muted">加载中...</div>';
    try {
      var data = await api.apiFetch('/api/market/daily-leaders', { method: 'GET' });
      state.dailyLeaders = data || { gainers: [], losers: [], updated_at: null };
      state.dailyLeadersLoaded = true;
    } catch (e) {
      state.dailyLeaders = { gainers: [], losers: [], updated_at: null };
      state.panelErrors.dailyLeaders = e && e.message ? e.message : '加载失败';
    }
    renderDailyLeaders();
  }

  function renderBottomCandidates() {
    var statusEl = $('bottom-candidates-status');
    var tableEl = $('bottom-candidates-table');
    if (!statusEl || !tableEl) return;

    var data = state.bottomCandidates || { items: [], updated_at: null, ai_enabled: false, rules_only: true, message: '' };
    var items = Array.isArray(data.items) ? data.items : [];

    // 只展示有 AI 结论的候选（过滤掉 rulesOnly=true 的条目）
    items = items.filter(function (item) {
      var rulesOnly = !!(item.rules_only != null ? item.rules_only : item.rulesOnly);
      var aiVerdict = item.ai_verdict || item.aiVerdict || '';
      return !rulesOnly && aiVerdict;
    });

    if (state.panelErrors.bottomCandidates) {
      statusEl.className = 'error status-line';
      statusEl.textContent = '抄底候选加载失败：' + state.panelErrors.bottomCandidates;
    } else {
      statusEl.className = 'muted status-line';
      var parts = [];
      if (data.updated_at) parts.push('更新时间：' + fmtDateTime(data.updated_at));
      if (data.message) {
        parts.push(data.message);
      }
      statusEl.textContent = parts.join(' ｜ ');
    }

    if (!items.length) {
      tableEl.innerHTML = '<div class="muted">当前暂无 AI 抄底候选。</div>';
      return;
    }

    var rows = items.map(function (item, idx) {
      var rank = item.rank != null ? item.rank : (idx + 1);
      var code = item.code || '';
      var name = item.name || '';
      var market = item.market || 'CN';
      var assetTag = item.asset_tag || item.assetTag || '';
      var latestPrice = fmtNum(item.latest_price != null ? item.latest_price : item.latestPrice, 4);
      var estimateTime = item.estimate_time || item.estimateTime || '';
      var consecutiveDownDays = item.consecutive_down_days != null ? item.consecutive_down_days : item.consecutiveDownDays;
      var drop10d = item.drop10d != null ? item.drop10d : item.drop_10d;
      var drop20d = item.drop20d != null ? item.drop20d : item.drop_20d;
      var downScore = item.down_score != null ? item.down_score : item.downScore;
      var bullishNewsCount = item.bullish_news_count != null ? item.bullish_news_count : item.bullishNewsCount;
      var policyNewsCount = item.policy_news_count != null ? item.policy_news_count : item.policyNewsCount;
      var aiScore = item.ai_score != null ? item.ai_score : item.aiScore;
      var aiVerdict = item.ai_verdict || item.aiVerdict || '';
      var aiReason = item.ai_reason || item.aiReason || '';
      var newsSummary = item.news_summary || item.newsSummary || '';
      var rulesOnly = !!(item.rules_only != null ? item.rules_only : item.rulesOnly);

      var aiVerdictText = aiVerdict || '未给出结论';
      var aiClass = aiScore != null ? colorClassForNumber(aiScore - 50) : '';

      var newsParts = [];
      if (bullishNewsCount != null) newsParts.push('利好新闻：' + String(bullishNewsCount));
      if (policyNewsCount != null) newsParts.push('政策新闻：' + String(policyNewsCount));
      if (newsSummary) newsParts.push(newsSummary);

      return '' +
        '<tr>' +
        '<td class="num">' + esc(rank) + '</td>' +
        '<td><div class="strong">' + esc(name || code) + '</div><div class="muted">' + esc(code) + ' / ' + esc(assetTag || market) + '</div></td>' +
        '<td class="num">' + esc(latestPrice) + '</td>' +
        '<td>' + esc(estimateTime || '-') + '</td>' +
        '<td class="num">' + esc(consecutiveDownDays != null ? String(consecutiveDownDays) : '-') + '</td>' +
        '<td class="num">' + esc(drop10d != null ? fmtSignedPct(drop10d) : '-') + '</td>' +
        '<td class="num">' + esc(drop20d != null ? fmtSignedPct(drop20d) : '-') + '</td>' +
        '<td class="num">' + esc(downScore != null ? fmtNum(downScore, 2) : '-') + '</td>' +
        '<td>' + esc(newsParts.join('；')) + '</td>' +
        '<td class="num ' + esc(aiClass) + '"><div>' + esc(aiScore != null ? fmtNum(aiScore, 0) : '-') + '</div><div class="muted">' + esc(aiVerdictText) + '</div></td>' +
        '<td>' + esc(aiReason || '-') + '</td>' +
        '</tr>';
    }).join('');

    tableEl.innerHTML = '' +
      '<table class="table bottom-candidates-table">' +
      '<thead><tr>' +
      '<th class="num">#</th>' +
      '<th>基金</th>' +
      '<th class="num">估值/现价</th>' +
      '<th>时间</th>' +
      '<th class="num">连跌天数</th>' +
      '<th class="num">近 10 日跌幅</th>' +
      '<th class="num">近 20 日跌幅</th>' +
      '<th class="num">下跌评分</th>' +
      '<th>相关新闻</th>' +
      '<th class="num">AI 评分/结论</th>' +
      '<th>AI 主要理由</th>' +
      '</tr></thead>' +
      '<tbody>' + rows + '</tbody>' +
      '</table>';
  }

  function openBottomCandidatesModal() {
    if (!ensureAuthedOrRedirect()) return;
    state.bottomCandidatesModalOpen = true;
    var modal = $('bottom-candidates-modal');
    if (modal) modal.hidden = false;
    if (!state.bottomCandidatesLoaded) {
      refreshBottomCandidates();
    } else {
      renderBottomCandidates();
    }
  }

  function closeBottomCandidatesModal() {
    state.bottomCandidatesModalOpen = false;
    var modal = $('bottom-candidates-modal');
    if (modal) modal.hidden = true;
  }

  async function refreshBottomCandidates() {
    state.panelErrors.bottomCandidates = '';
    var statusEl = $('bottom-candidates-status');
    var tableEl = $('bottom-candidates-table');
    if (statusEl) {
      statusEl.className = 'muted status-line';
      statusEl.textContent = '加载中...';
    }
    if (tableEl) {
      tableEl.innerHTML = '<div class="muted">加载中...</div>';
    }
    try {
      var data = await api.apiFetch('/api/market/bottom-candidates', { method: 'GET' });
      state.bottomCandidates = data || { items: [], updated_at: null, ai_enabled: false, rules_only: true, message: '' };
      state.bottomCandidatesLoaded = true;
    } catch (e) {
      state.bottomCandidates = { items: [], updated_at: null, ai_enabled: false, rules_only: true, message: '' };
      state.panelErrors.bottomCandidates = e && e.message ? e.message : '加载失败';
    }
    renderBottomCandidates();
  }
  function renderPositions() {
    var el = $('positions');
    if (!el) return;
    if (!Array.isArray(state.positions) || state.positions.length === 0) {
      el.innerHTML = '<div class="muted">暂无持仓，请点击“新增持仓”。</div>';
      return;
    }

    var summary = getDashboardSummary();
    var snapshotMap = summary.snapshotMap;
    var sortedItems = getSortedPositionItems(snapshotMap);
    var rows = sortedItems.map(function (entry) {
      var p = entry.position;
      var snapshot = entry.snapshot;
      var trendButton = p.asset_type === 'cn_fund'
        ? '<button class="btn btn-secondary btn-sm" data-action="toggle-trend" data-id="' + esc(p.id) + '">估值详情</button>'
        : '';
      var sector = (snapshot && snapshot.sector_board) || p.sector_board || '-';
      var sectorChangePct = p.sector_board_change_pct != null ? p.sector_board_change_pct : p.sectorBoardChangePct;
      var recordedAmount = getRecordedAmount(p);
      var liveAmount = getLiveAmount(p, snapshot);
      var positionPnl = getPositionPnl(p, snapshot);
      var positionReturnPct = getPositionReturnPct(p, snapshot);
      var lastNavValue = getSnapshotLastNavValue(snapshot);
      var lastNavDateText = getSnapshotLastNavDateText(snapshot);
      var lastNavChangeText = getSnapshotLastNavChangeText(snapshot);
      var lastNavChangeClass = colorClassForNumber(getSnapshotLastNavChangePct(snapshot));
      var mainRow = '' +
        '<tr data-position-row-id="' + esc(p.id) + '" data-position-code="' + esc(p.code || '') + '">' +
        '<td><div class="strong">' + esc(p.name) + '</div><div class="muted">' + esc(p.code) + ' / ' + esc(assetTypeLabel(p.asset_type)) + '</div></td>' +
        '<td><div>' + esc((p.market || '-') + ' / ' + (p.currency || '-')) + '</div></td>' +
        '<td><div>' + esc(sector) + '</div>' + (sectorChangePct != null ? '<div class="' + esc(colorClassForNumber(sectorChangePct)) + '">' + esc(fmtSignedPct(sectorChangePct)) + '</div>' : '') + '</td>' +
        '<td class="num">' + esc(fmtNum(p.units, 2)) + '</td>' +
        '<td class="num">' + esc(fmtNum(p.avg_cost, 4)) + '</td>' +
        '<td class="num"><div>' + esc(fmtNum(snapshot ? snapshot.latest_price_or_nav : null, 4)) + '</div><div class="muted">' + esc(getSnapshotValueMetaText(snapshot)) + '</div></td>' +
        '<td class="num"><div>' + esc(fmtNum(lastNavValue, 4)) + '</div><div class="muted">' + esc(lastNavDateText) + '</div><div class="muted ' + esc(lastNavChangeClass) + '">' + esc(lastNavChangeText) + '</div></td>' +
        '<td class="num ' + esc(colorClassForNumber(snapshot && snapshot.day_change_pct)) + '"><div>' + esc(fmtPct(snapshot && snapshot.day_change_pct)) + '</div><div class="muted">' + esc(getSnapshotChangeMetaText(snapshot)) + '</div></td>' +
        '<td class="num ' + esc(colorClassForNumber(snapshot && snapshot.day_profit)) + '"><div>' + esc(fmtNum(snapshot && snapshot.day_profit, 2)) + '</div><div class="muted">' + esc(getSnapshotProfitMetaText(snapshot)) + '</div></td>' +
        '<td class="num">' + esc(fmtNum(recordedAmount, 2)) + '</td>' +
        '<td class="num">' + esc(fmtNum(liveAmount, 2)) + '</td>' +
        '<td class="num ' + esc(colorClassForNumber(positionPnl)) + '">' + esc(fmtNum(positionPnl, 2)) + '</td>' +
        '<td class="num ' + esc(colorClassForNumber(positionReturnPct)) + '">' + esc(fmtPct(positionReturnPct)) + '</td>' +
        '<td><div>' + esc(getSnapshotDataSourceLabel(snapshot)) + ' ' + renderDataQualityBadge(getSnapshotDataQuality(snapshot)) + '</div><div class="muted">' + esc(getSnapshotSourceMetaText(snapshot)) + '</div><div class="semantic-pill-row">' + renderSnapshotSemanticPills(snapshot) + '</div></td>' +
        '<td><div>' + esc(p.last_buy_date || '-') + '</div><div class="muted">' + esc(p.notes || '-') + '</div></td>' +
        '<td class="actions-cell">' +
        trendButton +
        '<button class="btn btn-secondary btn-sm" data-action="edit" data-id="' + esc(p.id) + '">编辑</button>' +
        '<button class="btn btn-danger btn-sm" data-action="delete" data-id="' + esc(p.id) + '">删除</button>' +
        '</td>' +
        '</tr>';
      return mainRow;
    }).join('');

    var errorRow = state.panelErrors.snapshots
      ? '<div class="muted table-note">部分行情快照加载失败：' + esc(state.panelErrors.snapshots) + '</div>'
      : '';
    var autoRefreshNote = '<div class="muted table-note">说明：记录投入金额为你录入时保存的金额；列表会区分预估净值、上一净值、实时价格、延迟报价和系统兜底值。新增“最新净值”列统一表示上一交易日收盘口径的净值/收盘值，并附带日期和涨幅参考。中国基金若显示盘中预估净值，则当日涨跌参考/当日收益参考按预估口径展示，持仓市值/总浮盈亏/收益率按最近正式净值口径计算。' +
      (summary.latestSnapshotUpdatedAt ? (' 最新快照时间：' + esc(fmtDateTime(summary.latestSnapshotUpdatedAt)) + '。') : '') +
      (summary.officialNavOnlyCount > 0 ? (' 当前有 ' + esc(String(summary.officialNavOnlyCount)) + ' 个中国基金仅展示上一净值。') : '') +
      (summary.fallbackCount > 0 ? (' 当前有 ' + esc(String(summary.fallbackCount)) + ' 个持仓使用系统兜底值。') : '') + '</div>';

    el.innerHTML = errorRow +
      autoRefreshNote +
      '<table class="table merged-position-table">' +
      '<thead><tr>' +
      '<th>标的</th><th>市场/币种</th><th>关联板块</th>' + renderSortableHeader('份额', 'units', true) + renderSortableHeader('成本', 'avg_cost', true) +
      renderSortableHeader('价格/净值', 'latest_price_or_nav', true) + renderSortableHeader('最新净值', 'last_nav', true) + renderSortableHeader('当日涨跌参考', 'day_change_pct', true) + renderSortableHeader('当日收益参考', 'day_profit', true) +
      renderSortableHeader('记录投入金额', 'recorded_amount', true) + renderSortableHeader('持仓市值', 'position_amount', true) + renderSortableHeader('总浮盈亏', 'position_pnl', true) + renderSortableHeader('收益率', 'position_return_pct', true) +
      '<th>来源 / 语义</th><th>备注</th><th>操作</th>' +
      '</tr></thead>' +
      '<tbody>' + rows + '</tbody>' +
      '</table>';
  }

  function renderSnapshots() {
    var el = $('snapshots');
    if (!el) return;
    el.innerHTML = '';
  }

  function renderNewsSection(title, items) {
    if (!Array.isArray(items) || !items.length) {
      return '<div class="news-section"><h3>' + esc(title) + '</h3><div class="muted">暂无新闻。</div></div>';
    }
    return '' +
      '<div class="news-section">' +
      '<h3>' + esc(title) + '</h3>' +
      items.map(function (item, index) {
        var relatedCodes = Array.isArray(item.related_codes) ? item.related_codes : [];
        var link = item.url ? '<a href="' + esc(item.url) + '" target="_blank" rel="noopener noreferrer">查看原文</a>' : '';
        return '' +
          '<div class="news-card' + (index === items.length - 1 ? ' last' : '') + '">' +
          '<div class="news-head">' +
          '<div class="news-title">' + esc(item.title || '未命名新闻') + '</div>' +
          '<span class="pill">' + esc(sentimentLabel(item.sentiment)) + '</span>' +
          '</div>' +
          '<div class="news-summary">' + esc(item.summary || '暂无摘要') + '</div>' +
          '<div class="news-meta">' +
          '<span>' + esc(item.source || '-') + '</span>' +
          '<span>' + esc(fmtDateTime(item.published_at)) + '</span>' +
          (relatedCodes.length ? '<span>关联：' + esc(relatedCodes.join(' / ')) + '</span>' : '') +
          (link ? '<span>' + link + '</span>' : '') +
          '</div>' +
          '</div>';
      }).join('') +
      '</div>';
  }

  function renderNews() {
    var el = $('news');
    if (!el) return;
    if (state.panelErrors.news) {
      el.innerHTML = '<div class="error">新闻加载失败：' + esc(state.panelErrors.news) + '</div>';
      return;
    }
    var data = state.news || { market_news: [], position_news: [] };
    el.innerHTML = renderNewsSection('市场新闻', data.market_news || []) + renderNewsSection('持仓相关新闻', data.position_news || []);
  }

  function renderAdviceLatest() {
    var el = $('advice-latest');
    if (!el) return;
    if (state.panelErrors.latestAdvice) {
      el.innerHTML = '<div class="error">最新建议加载失败：' + esc(state.panelErrors.latestAdvice) + '</div>';
      return;
    }
    var result = state.latestAdvice;
    if (!result) {
      el.innerHTML = '<div class="muted">暂无建议结果。点击“生成建议”后，系统会结合持仓、行情和新闻生成两类建议。</div>';
      return;
    }

    var summary = getDashboardSummary();
    var holdingItems = Array.isArray(result.holding_advice) ? result.holding_advice : (Array.isArray(result.holdingAdvice) ? result.holdingAdvice : []);
    var candidateItems = Array.isArray(result.new_position_advice) ? result.new_position_advice : (Array.isArray(result.newPositionAdvice) ? result.newPositionAdvice : []);
    var decisionBasis = result.decision_basis || result.decisionBasis;
    var dataQualityNotes = result.data_quality_notes || result.dataQualityNotes;

    function renderPills(items, cls) {
      var list = Array.isArray(items) ? items.filter(function (item) { return !!item; }) : [];
      if (!list.length) return '';
      return '<div class="advice-tags">' + list.map(function (item) {
        return '<span class="advice-tag ' + esc(cls || '') + '">' + esc(item) + '</span>';
      }).join('') + '</div>';
    }

    function renderEvidence(items) {
      var list = Array.isArray(items) ? items.filter(function (item) { return !!item; }) : [];
      if (!list.length) return '';
      return '<ul class="advice-evidence-list">' + list.map(function (item) {
        return '<li>' + esc(item) + '</li>';
      }).join('') + '</ul>';
    }

    function renderMetricPill(label, value, extraClass) {
      if (value == null || value === '' || value === '-') return '';
      return '<span class="pill ' + esc(extraClass || '') + '">' + esc(label + '：' + value) + '</span>';
    }

    function renderHolding(items) {
      function classifyHoldingAction(action) {
        var a = String(action || '').trim();
        if (!a) return '不操作';
        if (a.indexOf('清仓') >= 0) return '清仓';
        if (a.indexOf('加仓') >= 0) return '加仓';
        if (a.indexOf('减仓') >= 0 || a.indexOf('控制仓位') >= 0) return '减仓';
        if (a === '继续持有' || a === '继续观察' || a === '暂不操作') return '不操作';
        return '不操作';
      }
      if (!items.length) return '<div class="muted">暂无持有建议。</div>';

      // 按今日操作分组排序：清仓 -> 减仓 -> 加仓 -> 不操作
      var sortedItems = items.slice().sort(function (a, b) {
        var orderMap = { '清仓': 0, '减仓': 1, '加仓': 2, '不操作': 3 };
        var aClass = classifyHoldingAction(a.action);
        var bClass = classifyHoldingAction(b.action);
        var aOrder = orderMap[aClass] != null ? orderMap[aClass] : 99;
        var bOrder = orderMap[bClass] != null ? orderMap[bClass] : 99;
        if (aOrder !== bOrder) return aOrder - bOrder;
        return 0;
      });

      return '<div class="advice-holding-grid">' + sortedItems.map(function (item) {
        var positionId = item.position_id != null ? item.position_id : item.positionId;
        var code = item.code || '';
        var position = positionId != null
          ? state.positions.find(function (p) { return String(p.id) === String(positionId); })
          : state.positions.find(function (p) { return String(p.code || '').toUpperCase() === String(code || '').toUpperCase(); });
        var snapshot = position ? summary.snapshotMap[String(position.id)] : null;
        var isFund = position && position.asset_type === 'cn_fund';
        var liveAmount = getLiveAmount(position, item);
        var positionReturnPct = getPositionReturnPct(position, item);
        var adviceDayChange = item.day_change_pct != null ? item.day_change_pct : item.dayChangePct;
        var snapshotDayChange = snapshot ? (snapshot.day_change_pct != null ? snapshot.day_change_pct : snapshot.dayChangePct) : null;
        var effectiveDayChange = snapshot ? snapshotDayChange : adviceDayChange;
        var metrics = '' +
          renderMetricPill('仓位', item.weight_pct != null || item.weightPct != null ? fmtPct(item.weight_pct != null ? item.weight_pct : item.weightPct) : null) +
          renderMetricPill('主题', item.sector_board || item.sectorBoard || '-') +
          renderMetricPill('今日涨跌', effectiveDayChange != null ? fmtSignedPct(effectiveDayChange) : null, colorClassForNumber(effectiveDayChange)) +
          renderMetricPill('持仓收益', positionReturnPct != null ? fmtSignedPct(positionReturnPct) : null, colorClassForNumber(positionReturnPct)) +
          renderMetricPill('持仓市值', liveAmount != null ? fmtNum(liveAmount, 2) : null);
        var actionText = item.action || '';
        var actionClass = classifyHoldingAction(actionText);
        var actions = '';
        if (position) {
          actions += '<button class="btn btn-secondary btn-sm" type="button" data-advice-focus-position="' + esc(position.id) + '">定位持仓</button>';
        }
        if (position && isFund) {
          actions += '<button class="btn btn-secondary btn-sm" type="button" data-advice-open-trend="' + esc(position.id) + '">查看走势</button>';
        }
        if (!actions && code) {
          actions += '<span class="advice-meta-note">暂未找到可联动的持仓记录。</span>';
        }
        return '' +
          '<div class="advice-item">' +
          '<div class="advice-item-head">' +
          '<div>' +
          '<div class="advice-item-title">' + esc(item.name || '-') + '（' + esc(code || '-') + '）</div>' +
          '<div class="advice-item-meta">动作：' + esc(actionText || '-') + ' / 今日操作：' + esc(actionClass) + ' / 状态：' + esc(item.status || '-') + '</div>' +
          '</div>' +
          (snapshot ? '<span class="pill">' + esc(getSnapshotDisplayValueLabel(snapshot)) + '</span>' : '') +
          '</div>' +
          '<div class="advice-metrics">' + metrics + '</div>' +
          '<div class="advice-item-body">理由：' + esc(item.rationale || '-') + '</div>' +
          renderEvidence(item.evidence) +
          '<div class="advice-item-risk">风险：' + esc(item.risk_warning || item.riskWarning || '-') + '</div>' +
          (actions ? '<div class="advice-item-actions">' + actions + '</div>' : '') +
          '</div>';
      }).join('') + '</div>';
    }

    function renderCandidates(items) {
      if (!items.length) return '<div class="muted">暂无新建仓建议。</div>';
      return items.map(function (item) {
        return '' +
          '<div class="advice-item">' +
          '<div class="advice-item-head">' +
          '<div>' +
          '<div class="advice-item-title">' + esc(item.name || '-') + '（' + esc(item.code || '-') + '）</div>' +
          '<div class="advice-item-meta">市场：' + esc(item.market || '-') + ' / 类型：' + esc(assetTypeLabel(item.asset_type || item.assetType || '-')) + ' / 分数：' + esc(fmtNum(item.score, 1)) + '</div>' +
          '</div>' +
          '</div>' +
          '<div class="advice-item-body">理由：' + esc(item.rationale || '-') + '</div>' +
          '<div class="advice-item-body">建议仓位：' + esc(item.suggested_position || item.suggestedPosition || '-') + '</div>' +
          renderPills(item.fit_tags || item.fitTags, 'advice-fit-tag') +
          renderEvidence(item.evidence) +
          '<div class="advice-item-risk">风险：' + esc(item.risk_warning || item.riskWarning || '-') + '</div>' +
          '</div>';
      }).join('');
    }

    function renderBulletList(title, items, emptyText) {
      var list = Array.isArray(items) ? items.filter(function (item) { return !!item; }) : [];
      return '' +
        '<div class="advice-side-card">' +
        '<div class="advice-side-title">' + esc(title) + '</div>' +
        (list.length
          ? '<ul class="advice-bullet-list">' + list.map(function (item) { return '<li>' + esc(item) + '</li>'; }).join('') + '</ul>'
          : '<div class="muted">' + esc(emptyText) + '</div>') +
        '</div>';
    }

    el.innerHTML = '' +
      '<div class="advice-card">' +
      '<div class="advice-overview">' + esc(result.overall_market_view || result.overallMarketView || '暂无总体观点') + '</div>' +
      '<div class="advice-meta-row">' +
      '<span class="pill provider-pill provider-' + esc(result.provider || 'rules') + '">' + esc(providerLabel(result.provider)) + '</span>' +
      '<span class="muted">' + esc(providerHint(result.provider, result.provider_detail || result.providerDetail)) + '</span>' +
      '<span class="muted">生成时间：' + esc(fmtDateTime(result.generated_at || result.generatedAt)) + '</span>' +
      '<span class="muted">快照：' + esc(summary.latestSnapshotUpdatedAt ? fmtDateTime(summary.latestSnapshotUpdatedAt) : '暂无') + '</span>' +
      (summary.officialNavOnlyCount > 0 ? '<span class="pill">官方净值 ' + esc(String(summary.officialNavOnlyCount)) + '</span>' : '') +
      (summary.delayedQuoteCount > 0 ? '<span class="pill">延迟报价 ' + esc(String(summary.delayedQuoteCount)) + '</span>' : '') +
      (summary.fallbackCount > 0 ? '<span class="pill">系统兜底 ' + esc(String(summary.fallbackCount)) + '</span>' : '') +
      '</div>' +
      '<div class="advice-quick-grid">' +
      renderBulletList('优先动作', result.priority_actions || result.priorityActions, '暂无优先动作。') +
      renderBulletList('组合诊断', result.portfolio_diagnosis || result.portfolioDiagnosis, '暂无组合诊断。') +
      renderBulletList('重点关注', result.watch_items || result.watchItems, '暂无重点关注事项。') +
      '</div>' +
      '<div class="advice-section-grid">' +
      renderBulletList('决策依据', decisionBasis, '暂无决策依据。') +
      renderBulletList('数据质量', dataQualityNotes, '暂无数据质量说明。') +
      '</div>' +
      '<div class="split-grid inner-gap">' +
      '<div><h3>已持有标的建议</h3>' + renderHolding(holdingItems) + '</div>' +
      '<div><h3>可新建仓建议</h3>' + renderCandidates(candidateItems) + '</div>' +
      '</div>' +
      '<div class="advice-risk-banner">风险提示：' + esc(result.risk_warning || result.riskWarning || '本结果仅供参考。') + '</div>' +
      '</div>';
  }

  function renderAdviceHistory() {
    var el = $('advice-history');
    if (!el) return;
    if (state.panelErrors.history) {
      el.innerHTML = '<div class="error">历史建议加载失败：' + esc(state.panelErrors.history) + '</div>';
      return;
    }
    var items = Array.isArray(state.adviceHistory) ? state.adviceHistory : [];
    if (!items.length) {
      el.innerHTML = '<div class="muted">暂无历史建议。</div>';
      return;
    }
    el.innerHTML = items.map(function (item) {
      return '' +
        '<div class="history-item">' +
        '<div class="history-item-head">' +
        '<div class="history-title">' + esc(item.overall_market_view || '历史建议记录') + '</div>' +
        '<span class="pill provider-pill provider-' + esc(item.provider || 'rules') + '">' + esc(providerLabel(item.provider)) + '</span>' +
        '</div>' +
        '<div class="muted">' + esc(providerHint(item.provider, item.provider_detail)) + '</div>' +
        '<div class="muted">' + esc(fmtDateTime(item.generated_at)) + ' / 已持有 ' + esc(item.holding_count) + ' 条 / 建仓 ' + esc(item.candidate_count) + ' 条</div>' +
        '</div>';
    }).join('');
  }

  // ── 板块总览 ──
  async function refreshSectorOverview() {
    var statusEl = $('sector-overview-status');
    var gridEl = $('sector-overview-grid');
    if (statusEl) {
      statusEl.className = 'muted status-line';
      statusEl.textContent = '板块数据加载中...';
    }
    if (gridEl) gridEl.innerHTML = '';
    try {
      var data = await api.apiFetch('/api/market/sectors', { method: 'GET' });
      state.sectorOverview = data || { items: [], updated_at: null };
      state.sectorOverviewLoaded = true;
    } catch (e) {
      state.sectorOverviewLoaded = true;
    }
    renderSectorOverview();
  }

  function renderSectorOverview() {
    var statusEl = $('sector-overview-status');
    var gridEl = $('sector-overview-grid');
    if (!gridEl) return;

    var data = state.sectorOverview;
    var items = (data && data.items) ? data.items : [];

    if (statusEl) {
      statusEl.className = 'muted status-line';
      statusEl.textContent = data && data.updated_at ? ('更新时间：' + fmtDateTime(data.updated_at)) : '';
    }

    if (!items.length) {
      gridEl.innerHTML = '<div class="muted">暂无板块数据。</div>';
      return;
    }

    // 优先展示 A 股板块，其次商品期货，最后海外指数
    var cnItems = items.filter(function (i) { return i.group === 'cn_sector'; });
    var otherItems = items.filter(function (i) { return i.group !== 'cn_sector'; });
    var topItems = cnItems.slice(0, 8);
    if (topItems.length < 8) {
      topItems = topItems.concat(otherItems.slice(0, 8 - topItems.length));
    }
    gridEl.innerHTML = '<div class="sector-grid-inner">' + topItems.map(function (item) {
      var cls = item.changePct != null ? colorClassForNumber(item.changePct) : '';
      var pct = item.changePct != null ? fmtSignedPct(item.changePct) : '-';
      var rise = item.consecutiveRiseDays != null ? ('连涨 ' + item.consecutiveRiseDays + ' 天') : '';
      return '<div class="sector-chip">'
        + '<div class="sector-chip-name">' + esc(item.name) + '</div>'
        + '<div class="sector-chip-change ' + esc(cls) + '">' + esc(pct) + '</div>'
        + (rise ? '<div class="sector-chip-rise">' + esc(rise) + '</div>' : '')
        + '</div>';
    }).join('') + '</div>';
  }

  function renderAll() {
    setCurrentUsername(state.user && state.user.username ? state.user.username : '未登录');
    renderSummary();
    renderDashboardStatus();
    renderPositions();
    renderSnapshots();
    renderNews();
    renderAdviceTrace();
    renderAdviceLatest();
    renderAdviceHistory();
    renderTrendModal();
    if (state.fundLeadersModalOpen) {
      renderDailyLeaders();
    }
  }

  function setSectionLoading() {
    if ($('summary-grid')) {
      $('summary-grid').innerHTML = '';
    }
    if ($('dashboard-status')) {
      $('dashboard-status').innerHTML = '';
    }
    if ($('positions')) {
      $('positions').innerHTML = '<div class="muted">加载中...</div>';
    }
    if ($('news')) {
      $('news').innerHTML = '<div class="muted">加载中...</div>';
    }
    if ($('advice-trace')) {
      $('advice-trace').innerHTML = '<div class="muted">加载中...</div>';
    }
    if ($('advice-latest')) {
      $('advice-latest').innerHTML = '<div class="muted">加载中...</div>';
    }
    if ($('advice-history')) {
      $('advice-history').innerHTML = '<div class="muted">加载中...</div>';
    }
  }

  async function loadFundEstimate() {
    if (!ensureAuthedOrRedirect()) return;
    var input = $('fund-estimate-code');
    var code = input ? String(input.value || '').trim().replace(/\s+/g, '') : '';
    var out = $('fund-estimate');
    if (out) out.innerHTML = '';
    if (!code) {
      setFundEstimateStatus('请输入基金代码', true);
      return;
    }
    setFundEstimateStatus('查询中...', false);
    try {
      var data = await api.apiFetch('/api/market/cn-fund/estimate?code=' + encodeURIComponent(code), { method: 'GET' });
      setFundEstimateStatus('', false);
      if (!out) return;
      out.innerHTML = '' +
        '<div><b>' + esc(data.name || '') + '</b>（' + esc(data.code || code) + '）</div>' +
        '<div class="muted">估值时间：' + esc(data.estimate_time || '') + '</div>' +
        '<div class="hr"></div>' +
        '<div>预估涨跌幅：<b class="' + esc(colorClassForNumber(data.estimate_change_pct)) + '">' + esc(fmtPct(data.estimate_change_pct)) + '</b></div>' +
        '<div>预估净值：' + esc(fmtNum(data.estimate_nav, 4)) + '</div>' +
        '<div>上一净值：' + esc(fmtNum(data.last_nav, 4)) + ' <span class="muted">(' + esc(data.last_nav_date || '') + ')</span></div>';
    } catch (e) {
      setFundEstimateStatus(e && e.message ? e.message : '查询失败', true);
      if (out) out.innerHTML = '';
    }
  }

  function buildPositionPayload(form) {
    var assetType = String(form.elements.namedItem('asset_type').value || '').trim();
    var market = String(form.elements.namedItem('market').value || '').trim();
    var currency = String(form.elements.namedItem('currency').value || '').trim();
    var resolvedCode = String(form.elements.namedItem('resolved_code').value || '').trim();
    var codeRaw = String(form.elements.namedItem('code').value || '').trim();
    var name = String(form.elements.namedItem('name').value || '').trim();
    var units = String(form.elements.namedItem('units').value || '').trim();
    var avgCost = String(form.elements.namedItem('avg_cost').value || '').trim();
    var recordedAmount = String(form.elements.namedItem('amount').value || '').trim();
    var lastBuyDate = String(form.elements.namedItem('last_buy_date').value || '').trim();
    var notes = String(form.elements.namedItem('notes').value || '').trim();
    var code = resolvedCode || codeRaw.replace(/\s+/g, '');
    if (!code || !units || !avgCost) {
      throw new Error('请填写必填项');
    }
    return {
      asset_type: assetType || null,
      market: market || null,
      code: code,
      name: name,
      currency: currency || null,
      units: Number(units),
      avg_cost: Number(avgCost),
      recorded_amount: recordedAmount ? Number(recordedAmount) : null,
      last_buy_date: lastBuyDate || null,
      notes: notes || null,
    };
  }

  async function resolvePosition(options) {
    options = options || {};
    if (!ensureAuthedOrRedirect()) return null;
    var form = getPositionForm();
    if (!form) return null;
    var input = getPositionResolveInput(form);
    if (!input.code) {
      updatePositionIdentityView(null, { emptyText: '请输入代码后再识别' });
      if (!options.silent) {
        setCreateStatus('请先输入代码', true);
      }
      return null;
    }
    if (!input.shouldResolve) {
      updatePositionIdentityView(null, { errorText: '请输入 6 位基金/ETF 代码或美股 ETF 代码' });
      if (!options.silent) {
        setCreateStatus('请输入有效代码后再识别', true);
      }
      return null;
    }
    setCreateStatus(options.silent ? '' : '识别中...', false);
    try {
      var data = await api.apiFetch('/api/positions/resolve?code=' + encodeURIComponent(input.code), { method: 'GET' });
      form.elements.namedItem('code').value = data.code || input.code;
      form.elements.namedItem('name').value = data && data.found ? (data.name || '') : '';
      updatePositionIdentityView({
        assetType: data.asset_type || data.assetType,
        market: data.market,
        currency: data.currency,
        code: data.code || input.code,
        name: data.name || '',
        found: !!data.found
      }, {
        errorText: data && data.message ? data.message : '未能自动识别'
      });
      if (!options.silent || (data && data.found)) {
        setCreateStatus(data.message || '已自动识别', data && data.found ? 'success' : false);
      }
      return data;
    } catch (e) {
      updatePositionIdentityView(null, { errorText: e && e.message ? e.message : '自动识别失败' });
      if (!options.silent) {
        setCreateStatus(e && e.message ? e.message : '自动识别失败', true);
      }
      return null;
    }
  }

  async function ensurePositionIdentity(form) {
    var assetType = String(form.elements.namedItem('asset_type').value || '').trim();
    var resolvedCode = String(form.elements.namedItem('resolved_code').value || '').trim();
    var currentCode = String(form.elements.namedItem('code').value || '').trim().replace(/\s+/g, '');
    if (assetType && resolvedCode && resolvedCode === currentCode) {
      return true;
    }
    var data = await resolvePosition();
    return !!(data && data.found && (data.asset_type || data.assetType));
  }

  async function loadTrendForPosition(position, options) {
    options = options || {};
    if (!position || position.asset_type !== 'cn_fund' || !position.code) {
      return;
    }
    var code = position.code;
    var fetchedAt = Number(state.trendFetchedAtByCode[code] || 0);
    var isFresh = fetchedAt && (Date.now() - fetchedAt < 60000);
    if (!options.force && (isFresh || state.trendLoadingByCode[code])) {
      return;
    }
    state.trendLoadingByCode[code] = true;
    state.trendErrorByCode[code] = '';
    if (!options.silent) {
      renderTrendModal();
    }
    try {
      var data = await api.apiFetch('/api/market/cn-fund/trend?code=' + encodeURIComponent(code), { method: 'GET' });
      state.trendByCode[code] = data || null;
      state.trendFetchedAtByCode[code] = Date.now();
    } catch (e) {
      state.trendErrorByCode[code] = e && e.message ? e.message : '加载失败';
    } finally {
      delete state.trendLoadingByCode[code];
      renderTrendModal();
    }
  }

  async function loadPositionDailyPnl(positionOrId, options) {
    options = options || {};
    var positionId = positionOrId && positionOrId.id != null ? positionOrId.id : positionOrId;
    if (!positionId) {
      return;
    }
    var key = String(positionId);
    if (!options.force && (state.positionDailyPnlById[key] || state.positionDailyPnlLoadingById[key])) {
      return;
    }
    state.positionDailyPnlLoadingById[key] = true;
    state.positionDailyPnlErrorById[key] = '';
    renderTrendModal();
    try {
      var data = await api.apiFetch('/api/positions/' + encodeURIComponent(String(positionId)) + '/daily-pnl', { method: 'GET' });
      state.positionDailyPnlById[key] = data || null;
    } catch (e) {
      state.positionDailyPnlErrorById[key] = e && e.message ? e.message : '加载失败';
    } finally {
      delete state.positionDailyPnlLoadingById[key];
      renderTrendModal();
    }
  }

  async function loadPortfolioDailyPnl(options) {
    options = options || {};
    if (!options.force && (state.portfolioDailyPnl || state.portfolioDailyPnlLoading)) {
      return;
    }
    state.portfolioDailyPnlLoading = true;
    state.portfolioDailyPnlError = '';
    renderTrendModal();
    try {
      var data = await api.apiFetch('/api/positions/daily-pnl/portfolio', { method: 'GET' });
      state.portfolioDailyPnl = data || null;
    } catch (e) {
      state.portfolioDailyPnlError = e && e.message ? e.message : '加载失败';
    } finally {
      state.portfolioDailyPnlLoading = false;
      renderTrendModal();
    }
  }

  function openPortfolioDailyPnl() {
    if (!ensureAuthedOrRedirect()) return;
    stopTrendRefreshTimer();
    state.trendModalMode = 'portfolio';
    state.trendModalPositionId = null;
    state.trendModalTab = 'daily_pnl';
    state.trendHistoryRange = '1y';
    state.trendHistoryPage = 1;
    state.trendHistoryPageSize = 20;
    state.dailyPnlRange = '1y';
    state.dailyPnlPage = 1;
    state.dailyPnlPageSize = 20;
    renderTrendModal();
    loadPortfolioDailyPnl({ force: false });
  }

  function closeTrendModal() {
    stopTrendRefreshTimer();
    state.trendModalMode = null;
    state.trendModalPositionId = null;
    state.trendModalTab = 'intraday';
    state.trendHistoryRange = '1y';
    state.trendHistoryPage = 1;
    state.trendHistoryPageSize = 20;
    state.dailyPnlRange = '1y';
    state.dailyPnlPage = 1;
    state.dailyPnlPageSize = 20;
    renderTrendModal();
  }

  function toggleTrend(positionId) {
    var position = state.positions.find(function (item) { return String(item.id) === String(positionId); });
    if (!position || position.asset_type !== 'cn_fund') {
      return;
    }
    stopTrendRefreshTimer();
    state.trendModalPositionId = position.id;
    state.trendModalTab = 'intraday';
    state.trendHistoryPage = 1;
    state.dailyPnlPage = 1;
    renderTrendModal();
    startTrendRefreshTimer();
    loadTrendForPosition(position, { force: false });
  }

  function stopDashboardAutoRefresh() {
    if (state.dashboardRefreshTimer) {
      clearInterval(state.dashboardRefreshTimer);
      state.dashboardRefreshTimer = null;
    }
  }

  function startDashboardAutoRefresh() {
    if (!hasDashboardSurface()) {
      return;
    }
    stopDashboardAutoRefresh();
    state.dashboardRefreshTimer = setInterval(function () {
      if (document.hidden || state.dashboardRefreshInFlight || !ensureAuthedOrRedirect() || !hasDashboardSurface()) {
        return;
      }
      state.dashboardRefreshInFlight = true;
      loadDashboard({ silent: true, preserveStatus: true }).catch(function () {
      }).finally(function () {
        state.dashboardRefreshInFlight = false;
      });
    }, 120000);
  }

  async function savePosition(form) {
    if (!ensureAuthedOrRedirect()) return;
    try {
      var hasIdentity = await ensurePositionIdentity(form);
      if (!hasIdentity) {
        throw new Error('请先输入可识别代码并完成自动识别');
      }
      var payload = buildPositionPayload(form);
      var positionId = String(form.elements.namedItem('position_id').value || '').trim();
      setCreateStatus(positionId ? '保存中...' : '提交中...', false);
      if (positionId) {
        await api.apiFetch('/api/positions/' + encodeURIComponent(positionId), {
          method: 'PUT',
          body: JSON.stringify(payload),
        });
        setCreateStatus('持仓已更新', 'success');
      } else {
        await api.apiFetch('/api/positions', {
          method: 'POST',
          body: JSON.stringify(payload),
        });
        setCreateStatus('持仓已新增', 'success');
      }
      await loadDashboard({ silent: true, preserveStatus: true });
      closePositionModal();
    } catch (e) {
      setCreateStatus(e && e.message ? e.message : '保存失败', true);
    }
  }

  async function deletePosition(id) {
    if (!ensureAuthedOrRedirect()) return;
    if (!id) return;
    var position = state.positions.find(function (item) { return String(item.id) === String(id); });
    var label = position ? (position.name + '（' + position.code + '）') : '该持仓';
    if (!confirm('确认删除 ' + label + ' 吗？')) return;
    try {
      await api.apiFetch('/api/positions/' + encodeURIComponent(String(id)), { method: 'DELETE' });
      if (String(state.editingPositionId) === String(id)) {
        closePositionModal();
      }
      await loadDashboard({ silent: true, preserveStatus: true });
    } catch (e) {
      alert(e && e.message ? e.message : '删除失败');
    }
  }

  async function loadDashboard(options) {
    options = options || {};
    if (!hasDashboardSurface()) {
      return;
    }
    if (!ensureAuthedOrRedirect()) return;
    if (!options.silent) {
      setSectionLoading();
    }
    if (!options.preserveStatus) {
      setAdviceStatus('', false);
    }

    var requestFactories = {
      user: function () { return api.apiFetch('/api/auth/me', { method: 'GET' }); },
      positions: function () { return api.apiFetch('/api/positions', { method: 'GET' }); },
      snapshots: function () { return api.apiFetch('/api/market/snapshots', { method: 'GET' }); },
      news: function () { return api.apiFetch('/api/news', { method: 'GET' }); },
      latestAdvice: function () { return api.apiFetch('/api/advice/latest', { method: 'GET' }); },
      history: function () { return api.apiFetch('/api/advice/history', { method: 'GET' }); }
    };
    var keys = getDashboardRequestKeys();

    if (keys.indexOf('snapshots') >= 0) {
      state.panelErrors.snapshots = '';
    }
    if (keys.indexOf('news') >= 0) {
      state.panelErrors.news = '';
    }
    if (keys.indexOf('latestAdvice') >= 0) {
      state.panelErrors.latestAdvice = '';
    }
    if (keys.indexOf('history') >= 0) {
      state.panelErrors.history = '';
    }

    var results = await Promise.allSettled(keys.map(function (key) { return requestFactories[key](); }));
    var fatalError = null;

    results.forEach(function (result, index) {
      var key = keys[index];
      if (result.status === 'fulfilled') {
        if (key === 'user') {
          state.user = result.value || null;
        } else if (key === 'positions') {
          state.positions = Array.isArray(result.value) ? result.value : [];
        } else if (key === 'snapshots') {
          state.snapshots = result.value && Array.isArray(result.value.items) ? result.value.items : [];
          if (state.trendModalPositionId) {
            var currentTrendPosition = getTrendModalPosition();
            if (currentTrendPosition && currentTrendPosition.asset_type === 'cn_fund') {
              loadTrendForPosition(currentTrendPosition, { force: true, silent: true });
            }
          }
        } else if (key === 'news') {
          state.news = result.value || { market_news: [], position_news: [] };
        } else if (key === 'latestAdvice') {
          state.latestAdvice = result.value && result.value.available ? (result.value.result || null) : null;
        } else if (key === 'history') {
          state.adviceHistory = result.value && Array.isArray(result.value.items) ? result.value.items : [];
        }
      } else {
        var message = result.reason && result.reason.message ? result.reason.message : '加载失败';
        if (key === 'user' || key === 'positions') {
          fatalError = message;
        } else if (key === 'snapshots') {
          state.snapshots = [];
          state.panelErrors.snapshots = message;
        } else if (key === 'news') {
          state.news = { market_news: [], position_news: [] };
          state.panelErrors.news = message;
        } else if (key === 'latestAdvice') {
          state.latestAdvice = null;
          state.panelErrors.latestAdvice = message;
        } else if (key === 'history') {
          state.adviceHistory = [];
          state.panelErrors.history = message;
        }
      }
    });

    if (keys.indexOf('positions') === -1 && !hasEl('positions')) {
      state.positions = Array.isArray(state.positions) ? state.positions : [];
    }
    if (keys.indexOf('snapshots') === -1 && !hasEl('summary-grid') && !hasEl('positions')) {
      state.snapshots = Array.isArray(state.snapshots) ? state.snapshots : [];
    }
    if (keys.indexOf('news') === -1 && !hasEl('news')) {
      state.news = hasEl('news') ? state.news : { market_news: [], position_news: [] };
    }
    if (keys.indexOf('latestAdvice') === -1 && !hasEl('advice-latest') && !hasEl('advice-trace')) {
      state.latestAdvice = hasEl('advice-latest') || hasEl('advice-trace') ? state.latestAdvice : null;
    }
    if (keys.indexOf('history') === -1 && !hasEl('advice-history')) {
      state.adviceHistory = hasEl('advice-history') ? state.adviceHistory : [];
    }

    if (fatalError) {
      if ($('positions')) {
        $('positions').innerHTML = '<div class="error">' + esc(fatalError) + '</div>';
      }
      setCurrentUsername('加载失败');
      throw new Error(fatalError);
    }

    renderAll();
    var activeTaskId = getStoredAdviceTaskId();
    if (activeTaskId && (hasEl('advice-latest') || hasEl('advice-trace') || hasEl('advice-history'))) {
      resumeAdviceTask(activeTaskId, { silent: true });
    }
  }

  async function generateAdvice() {
    if (!ensureAuthedOrRedirect()) return;
    stopAdvicePolling();
    resetAdviceTrace();
    setAdviceStatus('正在创建任务...', false);
    try {
      var start = await api.apiFetch('/api/advice/generate', { method: 'POST' });
      var taskId = start && start.task_id ? start.task_id : (start && start.taskId ? start.taskId : '');
      if (!taskId) {
        setAdviceStatus('未拿到 task_id', true);
        return;
      }
      await resumeAdviceTask(taskId, { silent: true });
    } catch (e) {
      setAdviceStatus(e && e.message ? e.message : '生成失败', true);
    }
  }

  async function refreshAdvicePanels() {
    state.panelErrors.latestAdvice = '';
    state.panelErrors.history = '';
    try {
      var latest = await api.apiFetch('/api/advice/latest', { method: 'GET' });
      state.latestAdvice = latest && latest.available ? (latest.result || null) : null;
    } catch (e) {
      state.latestAdvice = null;
      state.panelErrors.latestAdvice = e && e.message ? e.message : '加载失败';
    }
    try {
      var history = await api.apiFetch('/api/advice/history', { method: 'GET' });
      state.adviceHistory = history && Array.isArray(history.items) ? history.items : [];
    } catch (e) {
      state.adviceHistory = [];
      state.panelErrors.history = e && e.message ? e.message : '加载失败';
    }
    renderAdviceLatest();
    renderAdviceHistory();
  }

  function bind() {
    if (!api) return;
    if (hasEl('btn-logout')) {
      $('btn-logout').addEventListener('click', function () {
        api.clearToken();
        window.location.href = '/login';
      });
    }

    if (hasEl('btn-refresh') && hasDashboardSurface()) {
      $('btn-refresh').addEventListener('click', function () {
        loadDashboard({ silent: false, preserveStatus: true }).catch(function (e) {
          if (hasEl('advice-status')) {
            setAdviceStatus(e && e.message ? e.message : '刷新失败', true);
          }
        });
      });
    }

    document.addEventListener('visibilitychange', function () {
      if (!document.hidden && !state.dashboardRefreshInFlight && hasDashboardSurface()) {
        state.dashboardRefreshInFlight = true;
        loadDashboard({ silent: true, preserveStatus: true }).catch(function () {
        }).finally(function () {
          state.dashboardRefreshInFlight = false;
        });
      }
    });

    window.addEventListener('beforeunload', function () {
      stopDashboardAutoRefresh();
      stopTrendRefreshTimer();
    });

    if (hasEl('btn-open-fund-leaders')) {
      $('btn-open-fund-leaders').addEventListener('click', function () {
        openFundLeadersModal();
      });
    }

    if (hasEl('btn-open-bottom-candidates')) {
      $('btn-open-bottom-candidates').addEventListener('click', function () {
        openBottomCandidatesModal();
      });
    }

    if (hasEl('btn-close-fund-leaders-modal')) {
      $('btn-close-fund-leaders-modal').addEventListener('click', function () {
        closeFundLeadersModal();
      });
    }

    if (hasEl('btn-close-bottom-candidates-modal')) {
      $('btn-close-bottom-candidates-modal').addEventListener('click', function () {
        closeBottomCandidatesModal();
      });
    }

    if (hasEl('btn-generate-advice')) {
      $('btn-generate-advice').addEventListener('click', function () {
        generateAdvice();
      });
    }

    if (hasEl('btn-fund-estimate')) {
      $('btn-fund-estimate').addEventListener('click', function () {
        loadFundEstimate();
      });
    }

    if (hasEl('btn-add-position')) {
      $('btn-add-position').addEventListener('click', function () {
        resetPositionForm();
        openPositionModal();
      });
    }

    if (hasEl('btn-close-position-modal')) {
      $('btn-close-position-modal').addEventListener('click', function () {
        closePositionModal();
      });
    }

    if (hasEl('btn-resolve-position')) {
      $('btn-resolve-position').addEventListener('click', function () {
        resolvePosition();
      });
    }

    var positionForm = hasEl('form-position') ? getPositionForm() : null;
    var positionCodeInput = positionForm ? positionForm.elements.namedItem('code') : null;

    if (positionCodeInput) {
      positionCodeInput.addEventListener('blur', function () {
        resolvePosition({ silent: true });
      });

      positionCodeInput.addEventListener('input', function () {
        positionForm.elements.namedItem('asset_type').value = '';
        positionForm.elements.namedItem('market').value = '';
        positionForm.elements.namedItem('currency').value = '';
        positionForm.elements.namedItem('resolved_code').value = '';
        positionForm.elements.namedItem('resolved_name').value = '';
        updatePositionIdentityView(null, { emptyText: '输入代码后自动识别基金 / ETF 类型' });
        setCreateStatus('', false);
      });

      positionCodeInput.addEventListener('keydown', function (e) {
        if (e && e.key === 'Enter') {
          e.preventDefault();
          resolvePosition();
        }
      });
    }

    if (hasEl('btn-cancel-edit')) {
      $('btn-cancel-edit').addEventListener('click', function () {
        closePositionModal();
      });
    }

    if (hasEl('fund-estimate-code')) {
      $('fund-estimate-code').addEventListener('keydown', function (e) {
        if (e && e.key === 'Enter') {
          e.preventDefault();
          loadFundEstimate();
        }
      });
    }

    if (positionForm) {
      positionForm.addEventListener('submit', function (e) {
        e.preventDefault();
        savePosition(e.target);
      });
    }

    if (hasEl('advice-latest') && hasEl('positions')) {
      $('advice-latest').addEventListener('click', function (e) {
        var t = e.target;
        if (!t || !t.getAttribute) return;
        var focusId = t.getAttribute('data-advice-focus-position');
        if (focusId) {
          var row = $('positions').querySelector('[data-position-row-id="' + String(focusId).replace(/"/g, '') + '"]');
          if (row && row.scrollIntoView) {
            row.scrollIntoView({ behavior: 'smooth', block: 'center' });
          }
          return;
        }
        var trendId = t.getAttribute('data-advice-open-trend');
        if (trendId) {
          toggleTrend(trendId);
        }
      });
    }

    if (hasEl('positions')) {
      $('positions').addEventListener('click', function (e) {
        var t = e.target;
        if (!t || !t.getAttribute) return;
        var sortTarget = findAttrTarget(t, 'data-position-sort');
        if (sortTarget) {
          var sortKey = sortTarget.getAttribute('data-position-sort');
          if (state.positionSortKey === sortKey) {
            state.positionSortOrder = state.positionSortOrder === 'asc' ? 'desc' : 'asc';
          } else {
            state.positionSortKey = sortKey;
            state.positionSortOrder = 'desc';
          }
          renderPositions();
          return;
        }
        var action = t.getAttribute('data-action');
        var id = t.getAttribute('data-id');
        if (action === 'delete') {
          deletePosition(id);
        } else if (action === 'edit') {
          var position = state.positions.find(function (item) { return String(item.id) === String(id); });
          if (position) {
            setPositionForm(position);
          }
        } else if (action === 'toggle-trend') {
          toggleTrend(id);
        }
      });
    }

    if (hasEl('summary-grid')) {
      $('summary-grid').addEventListener('click', function (e) {
        var t = e.target;
        if (!t || !t.getAttribute) return;
        var action = t.getAttribute('data-action');
        if (action === 'open-portfolio-daily-pnl') {
          openPortfolioDailyPnl();
        }
      });
    }

    if (hasEl('btn-close-trend-modal')) {
      $('btn-close-trend-modal').addEventListener('click', function () {
        closeTrendModal();
      });
    }

    if (hasEl('trend-modal')) {
      $('trend-modal').addEventListener('click', function (e) {
        if (e.target === $('trend-modal')) {
          closeTrendModal();
        }
      });
    }

    if (hasEl('fund-leaders-modal')) {
      $('fund-leaders-modal').addEventListener('click', function (e) {
        if (e.target === $('fund-leaders-modal')) {
          closeFundLeadersModal();
        }
      });
    }

    if (hasEl('bottom-candidates-modal')) {
      $('bottom-candidates-modal').addEventListener('click', function (e) {
        if (e.target === $('bottom-candidates-modal')) {
          closeBottomCandidatesModal();
        }
      });
    }

    if (hasEl('position-modal')) {
      $('position-modal').addEventListener('click', function (e) {
        if (e.target === $('position-modal')) {
          closePositionModal();
        }
      });
    }

    if (hasEl('trend-modal-body')) {
      $('trend-modal-body').addEventListener('mousemove', function (e) {
        updateTrendChartTooltip(e);
      });

      $('trend-modal-body').addEventListener('mouseleave', function (e) {
        hideTrendChartTooltip(e);
      });

      $('trend-modal-body').addEventListener('click', function (e) {
        var t = e.target;
        if (!t || !t.getAttribute) return;
        var tab = t.getAttribute('data-trend-tab');
        if (tab) {
          state.trendModalTab = tab;
          if (tab === 'intraday') {
            startTrendRefreshTimer();
          } else {
            stopTrendRefreshTimer();
          }
          if (tab === 'daily_pnl') {
            state.dailyPnlPage = 1;
            if (state.trendModalMode === 'position') {
              var currentPosition = getTrendModalPosition();
              if (currentPosition) {
                loadPositionDailyPnl(currentPosition, { force: false });
              }
            } else if (state.trendModalMode === 'portfolio') {
              loadPortfolioDailyPnl({ force: false });
            }
          }
          renderTrendModal();
          return;
        }
        var range = t.getAttribute('data-history-range');
        if (range) {
          state.trendHistoryRange = range;
          state.trendHistoryPage = 1;
          renderTrendModal();
          return;
        }
        var pageSize = t.getAttribute('data-history-page-size');
        if (pageSize) {
          state.trendHistoryPageSize = Number(pageSize) || 20;
          state.trendHistoryPage = 1;
          renderTrendModal();
          return;
        }
        var pageAction = t.getAttribute('data-history-page');
        if (pageAction === 'prev') {
          state.trendHistoryPage = Math.max(1, state.trendHistoryPage - 1);
          renderTrendModal();
          return;
        }
        if (pageAction === 'next') {
          state.trendHistoryPage = state.trendHistoryPage + 1;
          renderTrendModal();
          return;
        }
        var refreshTrend = t.getAttribute('data-trend-refresh');
        if (refreshTrend) {
          var currentPosition = getTrendModalPosition();
          if (currentPosition) {
            loadTrendForPosition(currentPosition, { force: true });
          }
          return;
        }
        var pnlPageSize = t.getAttribute('data-daily-pnl-page-size');
        if (pnlPageSize) {
          state.dailyPnlPageSize = Number(pnlPageSize) || 20;
          state.dailyPnlPage = 1;
          renderTrendModal();
          return;
        }
        var pnlPageAction = t.getAttribute('data-daily-pnl-page');
        if (pnlPageAction === 'prev') {
          state.dailyPnlPage = Math.max(1, state.dailyPnlPage - 1);
          renderTrendModal();
          return;
        }
        if (pnlPageAction === 'next') {
          state.dailyPnlPage = state.dailyPnlPage + 1;
          renderTrendModal();
          return;
        }
        var nav = t.getAttribute('data-trend-nav');
        if (nav === 'prev') {
          openSiblingTrend(-1);
        } else if (nav === 'next') {
          openSiblingTrend(1);
        }
      });
    }

    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape') {
        if (hasEl('position-modal') && !$('position-modal').hidden) {
          closePositionModal();
          return;
        }
        if (state.fundLeadersModalOpen) {
          closeFundLeadersModal();
          return;
        }
        if (state.trendModalPositionId) {
          closeTrendModal();
          return;
        }
      }
      if (!state.trendModalPositionId) return;
      if (e.key === 'ArrowLeft') {
        openSiblingTrend(-1);
      } else if (e.key === 'ArrowRight') {
        openSiblingTrend(1);
      }
    });

    ensureAuthedOrRedirect();
    if (positionForm) {
      resetPositionForm();
    }
    startDashboardAutoRefresh();
    if (hasDashboardSurface()) {
      loadDashboard().catch(function (e) {
        if (hasEl('advice-status')) {
          setAdviceStatus(e && e.message ? e.message : '初始化失败', true);
        }
      });
    }
    if (hasEl('sector-overview-grid')) {
      refreshSectorOverview();
    }
  }

  bind();
})();
