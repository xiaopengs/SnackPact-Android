(function () {
  'use strict';

  var $ = function (sel) { return document.querySelector(sel); };
  var DAY = 86400000;
  var UNDO_WINDOW = 10 * 60 * 1000;

  // ---------- helpers ----------
  function pad(n) { return String(n).padStart(2, '0'); }
  function ymd(date) {
    return date.getFullYear() + '-' + pad(date.getMonth() + 1) + '-' + pad(date.getDate());
  }
  function todayMMDD() {
    var d = new Date();
    return pad(d.getMonth() + 1) + '-' + pad(d.getDate());
  }
  function ymdhm(ts) {
    var d = new Date(ts);
    return pad(d.getMonth() + 1) + '-' + pad(d.getDate()) + ' ' + pad(d.getHours()) + ':' + pad(d.getMinutes());
  }
  function monthKey() {
    var d = new Date();
    return d.getFullYear() + '-' + pad(d.getMonth() + 1);
  }
  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function isValidDate(y, m, d) {
    if (m < 1 || m > 12 || d < 1 || d > 31) return false;
    var dt = new Date(y, m - 1, d);
    return dt.getFullYear() === y && dt.getMonth() === m - 1 && dt.getDate() === d;
  }
  function dayDiff(ts) {
    var a = new Date(ts); a.setHours(0, 0, 0, 0);
    var b = new Date(); b.setHours(0, 0, 0, 0);
    return Math.max(0, Math.round((b - a) / DAY));
  }

  // ---------- state ----------
  function seedWeights() {
    var t = Date.now();
    var rows = [
      [6, 64.2, '夜宵前基线'],
      [5, 63.8, ''],
      [4, 63.5, ''],
      [3, 63.1, '戒夜宵第 3 天'],
      [2, 62.8, ''],
      [1, 62.4, '轻了！']
    ];
    return rows.map(function (r) {
      return { date: ymd(new Date(t - r[0] * DAY)), kg: r[1], note: r[2] };
    });
  }

  function seedState() {
    return {
      screen: 'dashboard',
      authStep: 'login',
      bound: true,
      me: { nickname: '阿哲', inviteCode: 'SNACK-8842' },
      partner: '小橘',
      quota: { total: 4, used: 2, threshold: 0.8, reminder: true },
      logs: [],
      weights: seedWeights(),
      historyFilter: 'all',
      sheet: null,
      dialog: null,
      checkinNote: '',
      weightForm: { kg: '', date: '', note: '' },
      sendingOtp: false,
      submitting: false
    };
  }

  var state = seedState();

  function applyScenario(name, doRender) {
    var t = Date.now();
    var mineNotes = [
      { n: '泡面加蛋', d: 3 },
      { n: '烧烤拼盘', d: 6 },
      { n: '炸鸡啤酒', d: 8 }
    ];
    var partnerNotes = [
      { n: '芝士火鸡面', d: 1 },
      { n: '关东煮', d: 4 },
      { n: '小龙虾', d: 7 }
    ];
    if (name === 'unbound') {
      state.bound = false;
      state.partner = null;
      state.quota.total = 4;
      state.quota.used = 2;
      state.logs = buildLogs(2, mineNotes, partnerNotes, t);
      if (doRender) render();
      return;
    }
    var used = name === 'warning' ? 3 : name === 'exceeded' ? 5 : 2;
    state.bound = true;
    state.partner = '小橘';
    state.quota.total = 4;
    state.quota.used = used;
    state.logs = buildLogs(used, mineNotes, partnerNotes, t);
    if (doRender) render();
  }

  function buildLogs(used, mineNotes, partnerNotes, t) {
    var mineCount = Math.ceil(used / 2);
    var partnerCount = used - mineCount;
    var logs = [];
    for (var i = 0; i < mineCount; i++) {
      logs.push({
        id: 'm' + i, mine: true, author: '阿哲', note: mineNotes[i % mineNotes.length].n,
        ts: t - mineNotes[i % mineNotes.length].d * DAY - 1800000, undone: false
      });
    }
    for (var j = 0; j < partnerCount; j++) {
      logs.push({
        id: 'p' + j, mine: false, author: '小橘', note: partnerNotes[j % partnerNotes.length].n,
        ts: t - partnerNotes[j % partnerNotes.length].d * DAY - 3600000, undone: false
      });
    }
    logs.sort(function (a, b) { return b.ts - a.ts; });
    return logs;
  }

  // ---------- domain rules (mirrors core:domain) ----------
  function quotaStatus(q) {
    var used = Math.max(0, q.used);
    if (q.total <= 0 || used >= q.total) return 'exceeded';
    var remaining = q.total - used;
    if (remaining <= 1) return 'warning';
    if (isFinite(q.threshold) && q.threshold < 1 && used / q.total >= q.threshold) return 'warning';
    return 'normal';
  }

  function activeLogs() {
    if (!state.bound) return [];
    return state.logs.filter(function (l) { return !l.undone; }).sort(function (a, b) { return b.ts - a.ts; });
  }

  function isUndoable(log) {
    return !!(log && log.mine && !log.undone && log.ts > 0 && Date.now() - log.ts <= UNDO_WINDOW);
  }

  function currentStreak() {
    var logs = activeLogs().filter(function (l) { return l.mine; });
    if (!logs.length) return 0;
    return dayDiff(logs[0].ts);
  }

  function computeBadges(weights) {
    if (!weights.length) return [];
    var sorted = weights.slice().sort(function (a, b) { return a.date.localeCompare(b.date); });
    var lost = sorted[0].kg - sorted[sorted.length - 1].kg;
    return [
      { title: '初次记录', sub: '已解锁 · 共 ' + sorted.length + ' 条', unlocked: true },
      { title: '初见轻盈', sub: '减重超 1 kg', unlocked: lost >= 1 },
      { title: '稳步下降', sub: '减重超 3 kg', unlocked: lost >= 3 },
      { title: '长期坚持', sub: '累计记录 ≥ 10 条', unlocked: sorted.length >= 10 }
    ];
  }

  // ---------- shared render fragments ----------
  function ringSvg(remaining, total, st) {
    var r = 70, c = 2 * Math.PI * r;
    var frac = total <= 0 ? 0 : Math.max(0, Math.min(1, remaining / total));
    var color = st === 'normal' ? '#059669' : st === 'warning' ? '#F59E0B' : '#EF4444';
    var arc = (c * frac).toFixed(2);
    var arcCircle = frac > 0
      ? '<circle class="ring-arc" cx="90" cy="90" r="' + r + '" fill="none" stroke="' + color + '" stroke-width="14" ' +
        'stroke-linecap="round" stroke-dasharray="' + arc + ' ' + c.toFixed(2) + '" transform="rotate(-90 90 90)"/>'
      : '';
    return '<svg class="ring-svg" viewBox="0 0 180 180" aria-hidden="true">' +
      '<circle cx="90" cy="90" r="' + r + '" fill="none" stroke="#E2E8F0" stroke-width="14"/>' +
      arcCircle +
      '</svg>';
  }

  function alertBanner(st, q) {
    if (st === 'normal') return '';
    var remaining = Math.max(0, q.total - q.used);
    var exceeded = Math.max(0, q.used - q.total);
    var title, desc;
    if (st === 'exceeded') {
      title = exceeded > 0 ? '本月共享夜宵额度已超限 ' + exceeded + ' 次！' : '本月共享夜宵额度已用完！';
      desc = '继续打卡将触发超限警示并向搭档推送提醒。';
    } else {
      title = '本月仅剩 ' + remaining + ' 次共享额度';
      desc = '已接近月度红线，请和搭档一起守住最后的机会！';
    }
    return '<div class="banner ' + (st === 'exceeded' ? 'banner-rose' : 'banner-amber') + '">' +
      '<div class="banner-title">' + title + '</div>' +
      '<div class="banner-desc">' + desc + '</div></div>';
  }

  function logRow(log, withUndo) {
    var initial = log.mine ? '我' : String(log.author || '搭').replace(/\s/g, '').charAt(0) || '搭';
    var right = (withUndo && isUndoable(log))
      ? '<button class="undo-btn" type="button" data-action="undo" data-id="' + esc(log.id) + '">撤回</button>'
      : '<span class="log-cost">-1 次</span>';
    return '<div class="log-row">' +
      '<div class="avatar ' + (log.mine ? 'avatar-me' : 'avatar-partner') + '">' + esc(initial) + '</div>' +
      '<div class="log-main"><div class="log-note">' + esc(log.note) + '</div>' +
      '<div class="log-meta">' + esc(log.author) + ' · ' + ymdhm(log.ts) + '</div></div>' +
      right + '</div>';
  }

  // ---------- screen renderers ----------
  function dashboardHtml() {
    var q = state.quota;
    var bound = state.bound;
    var st = bound ? quotaStatus(q) : 'normal';
    var logs = activeLogs();
    var myCount = logs.filter(function (l) { return l.mine; }).length;
    var partnerCount = logs.filter(function (l) { return !l.mine; }).length;
    var remaining = bound ? Math.max(0, q.total - q.used) : 0;
    var total = bound ? q.total : 0;
    var latestWeight = state.weights.length ? state.weights[state.weights.length - 1].kg : null;
    var btnClass = st === 'warning' ? 'btn-amber' : st === 'exceeded' ? 'btn-rose' : 'btn-primary';
    var btnText = st === 'exceeded' ? '超限夜宵打卡（需确认）' : '夜宵打卡（扣减 1 次额度）';
    var partnerName = state.partner || '搭档';

    var html = '';
    html += '<header class="top"><div>' +
      '<h1>' + (bound ? esc(state.me.nickname + ' & ' + partnerName) : '未绑定搭档') + '</h1>' +
      '<p class="sub">' + (bound ? monthKey() + ' · 实时共享配额' : '前往「设置」绑定搭档后开启共享配额') + '</p>' +
      '</div><div class="chip">连续自律 ' + (bound ? currentStreak() : 0) + ' 天</div></header>';

    html += alertBanner(st, q);

    html += '<div class="card quota-card">' +
      '<div class="ring-wrap">' + ringSvg(remaining, total, st) +
      '<div class="ring-center"><div class="ring-label">剩余可用</div>' +
      '<div class="ring-value"><b>' + remaining + '</b><span>/ ' + total + ' 次</span></div>' +
      '<div class="ring-break">我 ' + myCount + ' 次 · 搭档 ' + partnerCount + ' 次</div></div></div>' +
      '<button class="btn ' + btnClass + '" type="button" data-action="open-checkin"' + (bound ? '' : ' disabled') + '>' + btnText + '</button>' +
      (bound ? '<button class="btn-outline" type="button" data-action="simulate-partner">模拟搭档「' + esc(partnerName) + '」实时打卡</button>' : '') +
      '</div>';

    html += '<div class="quick-row">' +
      '<button class="quick" type="button" data-goto="weight"><b>记体重</b><span>' +
      (latestWeight != null ? '当前 ' + latestWeight.toFixed(1) + ' kg' : '暂无记录') + '</span></button>' +
      '<button class="quick" type="button" data-action="encourage"><b>鼓励' + esc(partnerName) + '</b><span>发送早睡提醒</span></button>' +
      '</div>';

    html += '<div class="sec-head"><h2>最近夜宵动态</h2>' +
      '<button class="link-btn" type="button" data-goto="history">查看全部 →</button></div>';

    if (logs.length) {
      html += '<div class="log-list">' + logs.slice(0, 3).map(function (l) { return logRow(l, true); }).join('') + '</div>';
    } else {
      html += '<div class="empty">' + (bound ? '暂无打卡记录，保持自律中 💪' : '绑定搭档后即可同步双方的夜宵打卡记录') + '</div>';
    }
    return html;
  }

  function historyHtml() {
    var q = state.quota;
    var bound = state.bound;
    var logs = activeLogs();
    var filter = state.historyFilter || 'all';
    var filtered = logs.filter(function (l) {
      if (filter === 'me') return l.mine;
      if (filter === 'partner') return !l.mine;
      return true;
    });
    var partnerName = state.partner || '搭档';

    var html = '<div class="page-head"><div>' +
      '<h1>打卡历史记录</h1>' +
      '<p>支持本人短时误触撤回，同步恢复共享额度</p>' +
      '</div></div>';

    html += '<div class="chips">' +
      '<button class="chip-filter ' + (filter === 'all' ? 'active' : '') + '" type="button" data-action="filter" data-filter="all">全部</button>' +
      '<button class="chip-filter ' + (filter === 'me' ? 'active' : '') + '" type="button" data-action="filter" data-filter="me">我的</button>' +
      '<button class="chip-filter ' + (filter === 'partner' ? 'active' : '') + '" type="button" data-action="filter" data-filter="partner">' + esc(partnerName) + '</button>' +
      '</div>';

    html += '<div class="card summary-row"><span>本月累计消耗</span>' +
      '<b>' + logs.length + ' / ' + (bound ? q.total : 0) + ' 次</b></div>';

    if (filtered.length) {
      html += '<div class="log-list">' + filtered.map(function (l) { return logRow(l, true); }).join('') + '</div>';
    } else {
      html += '<div class="empty">' + (bound ? '暂无打卡记录，保持自律中 💪' : '绑定搭档后即可同步双方的夜宵打卡记录') + '</div>';
    }
    return html;
  }

  function weightChart(weights) {
    var W = 326, H = 164, left = 30, right = 10, top = 12, bottom = 24;
    var ws = weights.map(function (w) { return w.kg; });
    var lo = Math.min.apply(null, ws) - 0.5;
    var hi = Math.max.apply(null, ws) + 0.5;
    var range = Math.max(0.5, hi - lo);
    function x(i) { return left + (W - left - right) * i / (weights.length - 1); }
    function y(v) { return top + (H - top - bottom) * (1 - (v - lo) / range); }
    var pts = weights.map(function (w, i) { return [x(i), y(w.kg)]; });
    var line = pts.map(function (p) { return p[0].toFixed(1) + ',' + p[1].toFixed(1); }).join(' ');
    var area = 'M ' + pts[0][0].toFixed(1) + ',' + (H - bottom) + ' ' +
      pts.map(function (p) { return 'L ' + p[0].toFixed(1) + ',' + p[1].toFixed(1); }).join(' ') +
      ' L ' + pts[pts.length - 1][0].toFixed(1) + ',' + (H - bottom) + ' Z';
    var grid = [0, 0.5, 1].map(function (f) {
      var gy = top + (H - top - bottom) * f;
      var val = hi - range * f;
      return '<line x1="' + left + '" y1="' + gy.toFixed(1) + '" x2="' + (W - right) + '" y2="' + gy.toFixed(1) +
        '" stroke="#E2E8F0" stroke-width="1" stroke-dasharray="3 4"/>' +
        '<text x="' + (left - 6) + '" y="' + (gy + 3).toFixed(1) + '" text-anchor="end" font-size="9" fill="#94A3B8">' + val.toFixed(1) + '</text>';
    }).join('');
    var dots = pts.map(function (p, i) {
      return '<circle cx="' + p[0].toFixed(1) + '" cy="' + p[1].toFixed(1) + '" r="' + (i === pts.length - 1 ? 4.5 : 3.2) +
        '" fill="#059669" stroke="#fff" stroke-width="1.5"/>';
    }).join('');
    var firstLabel = weights[0].date.slice(5);
    var lastLabel = weights[weights.length - 1].date.slice(5);
    return '<svg viewBox="0 0 ' + W + ' ' + H + '" width="100%" role="img" aria-label="近期体重变化趋势">' +
      '<defs><linearGradient id="wgrad" x1="0" y1="0" x2="0" y2="1">' +
      '<stop offset="0" stop-color="#059669" stop-opacity=".18"/><stop offset="1" stop-color="#059669" stop-opacity="0"/></linearGradient></defs>' +
      grid +
      '<path d="' + area + '" fill="url(#wgrad)"/>' +
      '<polyline points="' + line + '" fill="none" stroke="#059669" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>' +
      dots +
      '<text x="' + left + '" y="' + (H - 6) + '" font-size="9" fill="#94A3B8">' + firstLabel + '</text>' +
      '<text x="' + (W - right) + '" y="' + (H - 6) + '" font-size="9" fill="#94A3B8" text-anchor="end">' + lastLabel + '</text>' +
      '</svg>';
  }

  function weightHtml() {
    var weights = state.weights.slice().sort(function (a, b) { return a.date.localeCompare(b.date); });
    var latest = weights.length ? weights[weights.length - 1].kg : null;
    var delta = weights.length ? weights[weights.length - 1].kg - weights[0].kg : null;
    var deltaColor = (delta == null || delta <= 0) ? 'var(--emerald)' : 'var(--rose)';
    var badges = computeBadges(weights);
    var recent = weights.slice(-5).reverse();

    var html = '<div class="page-head"><div>' +
      '<h1>体重与激励</h1><p>夜宵减少与体重趋势对比追踪</p></div>' +
      '<button class="btn btn-primary btn-sm" type="button" data-action="open-weight-sheet">+ 记体重</button>' +
      '</div>';

    html += '<div class="stats">' +
      '<div class="stat"><span>最新体重</span><b>' + (latest != null ? latest.toFixed(1) + ' kg' : '暂无记录') + '</b></div>' +
      '<div class="stat"><span>阶段变化</span><b style="color:' + deltaColor + '">' +
      (delta != null ? (delta >= 0 ? '+' : '') + delta.toFixed(1) + ' kg' : '--') + '</b></div>' +
      '</div>';

    html += '<div class="card card-pad">' +
      '<h2 class="card-title">近期体重变化趋势 (kg)</h2>' +
      (weights.length >= 2
        ? weightChart(weights)
        : '<div class="empty" style="padding:0 0 8px">至少记录 2 条体重后展示趋势曲线</div>') +
      '</div>';

    html += '<div class="card card-pad">' +
      '<h2 class="card-title">近期体重记录</h2>' +
      (recent.length
        ? recent.map(function (w) {
            return '<div class="record-row"><span class="date">' + w.date.slice(5) + '</span>' +
              '<b>' + w.kg.toFixed(1) + ' kg' + (w.note ? ' · ' + esc(w.note) : '') + '</b></div>';
          }).join('')
        : '<div class="empty" style="padding:8px 0">暂无记录，点击右上角「+ 记体重」开始追踪</div>') +
      '</div>';

    html += '<div class="card card-pad">' +
      '<h2 class="card-title">自律里程碑徽章</h2>' +
      (badges.length
        ? badges.map(function (b) {
            return '<div class="badge ' + (b.unlocked ? 'on' : '') + '"><b>' + b.title + '</b><span>' + b.sub + '</span></div>';
          }).join('')
        : '<div class="empty" style="padding:8px 0">记录体重后解锁自律徽章</div>') +
      '</div>';

    return html;
  }

  function settingsHtml() {
    var bound = state.bound;
    var html = '<div class="page-head"><h1>搭档与配额设置</h1></div>';

    html += '<div class="card card-pad">' +
      '<div class="setting-row"><div>' +
      (bound
        ? '<b style="font-size:15px">搭档：' + esc(state.partner) + '</b>' +
          '<span style="color:var(--emerald);font-weight:600">已双向绑定 · 实时同步中</span>'
        : '<b style="font-size:15px">尚未绑定搭档</b><span>绑定后即可共享月度配额</span>') +
      '</div>' +
      (bound ? '<button class="text-btn" style="color:var(--rose)" type="button" data-action="open-unbind">解绑</button>' : '') +
      '</div>' +
      '<div style="font-size:12px;color:var(--muted);margin-top:10px">我的邀请码：' + esc(state.me.inviteCode) + '</div>' +
      '</div>';

    html += '<div class="card card-pad" style="display:flex;flex-direction:column;gap:16px">' +
      '<div class="setting-row"><div><b>每月共享夜宵总额度</b><span>修改后实时同步给搭档</span></div>' +
      '<div class="stepper">' +
      '<button class="step-btn" type="button" data-action="quota-minus" aria-label="减少额度">-</button>' +
      '<b>' + state.quota.total + '</b>' +
      '<button class="step-btn" type="button" data-action="quota-plus" aria-label="增加额度">+</button>' +
      '</div></div>' +
      '<div class="setting-row"><div><b>夜间防破戒提醒（21:30）</b><span>WorkManager 每日温和推送</span></div>' +
      '<button class="switch ' + (state.quota.reminder ? 'on' : '') + '" type="button" role="switch" aria-checked="' +
      state.quota.reminder + '" data-action="toggle-reminder" aria-label="夜间防破戒提醒"></button>' +
      '</div></div>';

    html += '<div style="height:4px"></div>';
    html += '<button class="btn btn-dark" style="height:46px" type="button" data-action="open-auth">' +
      (bound ? '切换账号 / 预览登录流程' : '去绑定搭档') + '</button>';
    return html;
  }

  // ---------- overlays ----------
  function renderOverlays() {
    var sheet = state.sheet;
    var hasSheet = !!sheet;
    $('#scrim').hidden = !hasSheet && !state.dialog;
    $('#sheet-checkin').hidden = sheet !== 'checkin';
    $('#sheet-weight').hidden = sheet !== 'weight';
    $('#dialog-unbind').hidden = state.dialog !== 'unbind';

    if (sheet === 'checkin') {
      var st = quotaStatus(state.quota);
      $('#checkin-warn').hidden = st !== 'exceeded';
      $('#btn-checkin-confirm').textContent = st === 'exceeded'
        ? '确认超限打卡（额度已用完）'
        : '确认打卡并扣减 1 次额度';
    }
    if (state.dialog === 'unbind') {
      $('#unbind-msg').textContent = '解绑后将不再与「' + (state.partner || '搭档') + '」共享本月夜宵配额与实时状态同步。';
    }
  }

  function render() {
    var screens = ['auth', 'dashboard', 'history', 'weight', 'settings'];
    screens.forEach(function (s) {
      $('#screen-' + s).hidden = state.screen !== s;
    });
    $('#auth-login').hidden = state.authStep !== 'login';
    $('#auth-bind').hidden = state.authStep !== 'bind';
    $('#tabbar').hidden = state.screen === 'auth';

    document.querySelectorAll('.tab').forEach(function (t) {
      t.classList.toggle('active', t.getAttribute('data-goto') === state.screen);
    });

    if (state.screen === 'dashboard') $('#screen-dashboard').innerHTML = dashboardHtml();
    if (state.screen === 'history') $('#screen-history').innerHTML = historyHtml();
    if (state.screen === 'weight') $('#screen-weight').innerHTML = weightHtml();
    if (state.screen === 'settings') $('#screen-settings').innerHTML = settingsHtml();

    renderOverlays();
    postState();
  }

  // ---------- toast ----------
  var toastTimer = null;
  function toast(msg) {
    var el = $('#toast');
    el.textContent = msg;
    el.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { el.classList.remove('show'); }, 2600);
  }

  // ---------- auth ----------
  function showError(sel, msg) {
    var el = $(sel);
    if (!msg) { el.hidden = true; el.textContent = ''; return; }
    el.textContent = msg;
    el.hidden = false;
  }

  function sendOtp() {
    var phone = $('#in-phone').value.replace(/\D/g, '');
    if (!/^1\d{10}$/.test(phone)) {
      showError('#login-error', '请输入正确的 11 位手机号');
      return;
    }
    showError('#login-error', '');
    var btn = $('#btn-send-otp');
    if (state.sendingOtp) return;
    state.sendingOtp = true;
    btn.disabled = true;
    btn.textContent = '发送中…';
    setTimeout(function () {
      state.sendingOtp = false;
      btn.disabled = false;
      btn.textContent = '获取验证码';
      toast('验证码已发送，请查收短信');
    }, 700);
  }

  function submitLogin() {
    var phone = $('#in-phone').value.replace(/\D/g, '');
    var otp = $('#in-otp').value.trim();
    if (!/^1\d{10}$/.test(phone)) {
      showError('#login-error', '请输入正确的 11 位手机号');
      return;
    }
    if (!/^\d{6}$/.test(otp)) {
      showError('#login-error', '请输入 6 位短信验证码');
      return;
    }
    showError('#login-error', '');
    if (state.submitting) return;
    state.submitting = true;
    var btn = $('#btn-login');
    btn.disabled = true;
    btn.textContent = '登录中...';
    setTimeout(function () {
      state.submitting = false;
      btn.disabled = false;
      btn.textContent = '登录并绑定搭档';
      state.authStep = 'bind';
      showError('#bind-error', '');
      render();
    }, 450);
  }

  function submitBind() {
    var invite = $('#in-invite').value.trim();
    if (!invite) {
      showError('#bind-error', '请输入搭档邀请码');
      return;
    }
    if (invite.toUpperCase() === state.me.inviteCode.toUpperCase()) {
      showError('#bind-error', '不能绑定自己的邀请码，请向搭档索取');
      return;
    }
    showError('#bind-error', '');
    state.bound = true;
    state.partner = '小橘';
    if (!activeLogs().length) {
      applyScenario('normal', false);
    }
    state.authStep = 'login';
    state.screen = 'dashboard';
    render();
    toast('已成功绑定搭档「小橘」');
  }

  // ---------- actions ----------
  function openAuth() {
    state.screen = 'auth';
    state.authStep = 'login';
    showError('#login-error', '');
    showError('#bind-error', '');
    render();
  }

  function closeSheet() {
    state.sheet = null;
    state.checkinNote = '';
    $('#in-checkin-note').value = '';
    render();
  }

  function confirmCheckIn() {
    if (!state.bound) {
      toast('请先在设置页绑定搭档，再开始共享打卡');
      return;
    }
    var note = ($('#in-checkin-note').value || '').trim() || '夜宵打卡';
    state.logs.push({
      id: 'l' + Date.now(),
      mine: true,
      author: state.me.nickname,
      note: note,
      ts: Date.now(),
      undone: false
    });
    state.quota.used += 1;
    state.sheet = null;
    state.checkinNote = '';
    $('#in-checkin-note').value = '';
    render();
    toast('打卡成功，已同步至搭档（可短时撤回）');
  }

  function simulatePartner() {
    if (!state.bound) {
      toast('请先在设置页绑定搭档，再开始共享打卡');
      return;
    }
    state.logs.push({
      id: 'p' + Date.now(),
      mine: false,
      author: state.partner || '搭档',
      note: '芝士火鸡面（模拟搭档同步）',
      ts: Date.now(),
      undone: false
    });
    state.quota.used += 1;
    render();
    toast('实时同步：' + (state.partner || '搭档') + ' 刚刚打卡了夜宵（额度 -1）');
  }

  function undoLog(id) {
    var log = state.logs.filter(function (l) { return l.id === id; })[0];
    if (!log || !isUndoable(log)) {
      toast('该记录不可撤回、已删除或已超过 10 分钟撤回时限');
      return;
    }
    log.undone = true;
    state.quota.used = Math.max(0, state.quota.used - 1);
    render();
    toast('已撤回打卡，共享额度恢复 +1');
  }

  function openWeightSheet() {
    state.weightForm = { kg: '', date: todayMMDD(), note: '' };
    $('#in-w-kg').value = '';
    $('#in-w-date').value = todayMMDD();
    $('#in-w-note').value = '';
    state.sheet = 'weight';
    render();
  }

  function submitWeight() {
    var kg = parseFloat(state.weightForm.kg);
    var dateRaw = (state.weightForm.date || '').trim();
    var note = (state.weightForm.note || '').trim();
    if (!isFinite(kg) || kg < 20 || kg > 250) {
      toast('体重需在 20 ~ 250 kg 之间');
      return;
    }
    if (note.length > 100) {
      toast('备注最多 100 个字符');
      return;
    }
    var iso;
    var m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(dateRaw);
    if (m) {
      if (!isValidDate(+m[1], +m[2], +m[3])) { toast('日期不合法，请检查后重试'); return; }
      iso = dateRaw;
    } else {
      m = /^(\d{1,2})-(\d{1,2})$/.exec(dateRaw);
      if (!m) { toast('日期格式应为 MM-DD 或 YYYY-MM-DD'); return; }
      var y = new Date().getFullYear();
      if (!isValidDate(y, +m[1], +m[2])) { toast('日期不合法，请检查后重试'); return; }
      iso = y + '-' + pad(+m[1]) + '-' + pad(+m[2]);
    }
    state.weights.push({ date: iso, kg: kg, note: note });
    state.weights.sort(function (a, b) { return a.date.localeCompare(b.date); });
    state.sheet = null;
    state.weightForm = { kg: '', date: '', note: '' };
    render();
    toast('已记录体重 ' + kg.toFixed(1) + ' kg');
  }

  function adjustQuota(delta) {
    if (!state.bound) { toast('请先绑定搭档，再调整共享额度'); return; }
    var next = state.quota.total + delta;
    if (next < state.quota.used) {
      toast('本月已使用 ' + state.quota.used + ' 次，总额度不能低于已用次数');
      return;
    }
    if (next < 1 || next > 30) {
      toast('月度共享额度需在 1 ~ 30 次之间');
      return;
    }
    state.quota.total = next;
    render();
    toast('月度共享额度已更新为 ' + next + ' 次');
  }

  function toggleReminder() {
    if (!state.bound) { toast('请先绑定搭档，再设置夜间提醒'); return; }
    state.quota.reminder = !state.quota.reminder;
    render();
    toast(state.quota.reminder ? '已开启每日 21:30 防破戒提醒' : '已关闭夜间防破戒提醒');
  }

  function confirmUnbind() {
    var partner = state.partner || '搭档';
    state.bound = false;
    state.partner = null;
    state.dialog = null;
    state.screen = state.screen === 'auth' ? 'dashboard' : state.screen;
    render();
    toast('已解除与「' + partner + '」的绑定');
  }

  function handleAction(action, dataset) {
    switch (action) {
      case 'open-checkin':
        state.sheet = 'checkin';
        render();
        break;
      case 'simulate-partner': simulatePartner(); break;
      case 'encourage':
        toast(state.partner ? '已向「' + state.partner + '」发送早睡鼓励 ✨' : '绑定搭档后才能发送鼓励，请先前往设置页绑定');
        break;
      case 'undo': undoLog(dataset.id); break;
      case 'filter':
        state.historyFilter = dataset.filter || 'all';
        render();
        break;
      case 'open-weight-sheet': openWeightSheet(); break;
      case 'quota-minus': adjustQuota(-1); break;
      case 'quota-plus': adjustQuota(1); break;
      case 'toggle-reminder': toggleReminder(); break;
      case 'open-unbind':
        state.dialog = 'unbind';
        render();
        break;
      case 'open-auth': openAuth(); break;
      default: break;
    }
  }

  function go(screen) {
    if (screen === 'bind') {
      state.screen = 'auth';
      state.authStep = 'bind';
    } else if (['auth', 'dashboard', 'history', 'weight', 'settings'].indexOf(screen) >= 0) {
      state.screen = screen;
      if (screen === 'auth') state.authStep = 'login';
    }
    state.sheet = null;
    state.dialog = null;
    render();
    var el = $('#screen-' + state.screen);
    if (el) el.scrollTop = 0;
  }

  // ---------- state bridge ----------
  function summary() {
    var q = state.quota;
    return {
      screen: state.screen,
      authStep: state.authStep,
      bound: state.bound,
      partner: state.partner,
      total: state.bound ? q.total : 0,
      used: state.bound ? q.used : 0,
      remaining: state.bound ? Math.max(0, q.total - q.used) : 0,
      status: state.bound ? quotaStatus(q) : 'normal',
      streak: state.bound ? currentStreak() : 0,
      logs: activeLogs().length,
      reminder: q.reminder,
      weights: state.weights.length
    };
  }

  function postState() {
    if (window.parent && window.parent !== window) {
      try {
        window.parent.postMessage({ type: 'snackpact-state', state: summary() }, '*');
      } catch (e) { /* ignore */ }
    }
  }

  // ---------- events ----------
  $('#btn-send-otp').addEventListener('click', sendOtp);
  $('#btn-login').addEventListener('click', submitLogin);
  $('#btn-bind').addEventListener('click', submitBind);
  $('#btn-back-login').addEventListener('click', function () {
    state.authStep = 'login';
    showError('#login-error', '');
    render();
  });
  $('#btn-skip').addEventListener('click', function () {
    state.screen = 'dashboard';
    render();
  });
  $('#btn-checkin-confirm').addEventListener('click', confirmCheckIn);
  $('#btn-weight-save').addEventListener('click', submitWeight);
  $('#btn-unbind-cancel').addEventListener('click', function () {
    state.dialog = null;
    render();
  });
  $('#btn-unbind-confirm').addEventListener('click', confirmUnbind);

  document.addEventListener('click', function (e) {
    var goto = e.target.closest('[data-goto]');
    if (goto) {
      go(goto.getAttribute('data-goto'));
      return;
    }
    var act = e.target.closest('[data-action]');
    if (act) {
      handleAction(act.getAttribute('data-action'), {
        id: act.getAttribute('data-id'),
        filter: act.getAttribute('data-filter')
      });
      return;
    }
    if (e.target.id === 'scrim') closeSheet();
  });

  document.addEventListener('input', function (e) {
    var t = e.target;
    if (t.id === 'in-checkin-note') state.checkinNote = t.value;
    var wf = t.getAttribute && t.getAttribute('data-wform');
    if (wf) state.weightForm[wf] = t.value;
  });

  document.addEventListener('keydown', function (e) {
    if (e.key !== 'Escape') return;
    if (state.dialog) { state.dialog = null; render(); }
    else if (state.sheet) closeSheet();
  });

  // ---------- boot ----------
  var params = new URLSearchParams(location.search);
  var qScreen = params.get('screen');
  if (qScreen === 'bind') {
    state.screen = 'auth';
    state.authStep = 'bind';
  } else if (qScreen && ['auth', 'dashboard', 'history', 'weight', 'settings'].indexOf(qScreen) >= 0) {
    state.screen = qScreen;
    if (qScreen === 'auth') state.authStep = 'login';
  }
  var qScenario = params.get('scenario');
  applyScenario(qScenario || 'normal', false);
  if (params.get('dialog') === 'unbind') state.dialog = 'unbind';
  if (params.get('sheet') === 'checkin') state.sheet = 'checkin';
  if (params.get('sheet') === 'weight') {
    state.sheet = 'weight';
    state.weightForm.date = todayMMDD();
    $('#in-w-date').value = todayMMDD();
  }
  render();

  window.snackpact = {
    goto: go,
    setScenario: function (name) { applyScenario(name, true); },
    reset: function () {
      state = seedState();
      applyScenario('normal', false);
      render();
    },
    getState: summary
  };
})();
