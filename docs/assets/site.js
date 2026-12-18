(function () {
  'use strict';

  var frame = document.getElementById('protoFrame');
  var SCREEN_LABEL = {
    auth: '登录 OTP',
    bind: '绑定搭档',
    dashboard: '首页仪表盘',
    history: '打卡记录',
    weight: '体重与激励',
    settings: '搭档与设置'
  };
  var STATUS_LABEL = { normal: '正常', warning: '预警', exceeded: '超限' };
  var scenarioButtons = Array.prototype.slice.call(document.querySelectorAll('[data-scenario]'));

  function call(fn, arg) {
    var w = frame && frame.contentWindow;
    if (w && w.snackpact) {
      w.snackpact[fn](arg);
    }
  }

  function setActiveScenario(s) {
    scenarioButtons.forEach(function (b) {
      b.classList.toggle('active', b.getAttribute('data-scenario') === s);
    });
  }

  scenarioButtons.forEach(function (btn) {
    btn.addEventListener('click', function () {
      var s = btn.getAttribute('data-scenario');
      call('setScenario', s);
      setActiveScenario(s);
    });
  });

  Array.prototype.forEach.call(document.querySelectorAll('[data-goto-proto]'), function (btn) {
    btn.addEventListener('click', function () {
      call('goto', btn.getAttribute('data-goto-proto'));
    });
  });

  window.addEventListener('message', function (e) {
    if (!e.data || e.data.type !== 'snackpact-state') return;
    if (!frame || e.source !== frame.contentWindow) return;
    var st = e.data.state;
    var key = st.screen === 'auth' ? (st.authStep === 'bind' ? 'bind' : 'auth') : st.screen;

    var screenEl = document.getElementById('st-screen');
    if (screenEl) screenEl.textContent = SCREEN_LABEL[key] || st.screen || '—';

    var boundEl = document.getElementById('st-bound');
    if (boundEl) {
      boundEl.textContent = st.bound ? '已绑定' + (st.partner || '搭档') : '未绑定';
      boundEl.className = st.bound ? 'ok' : 'off';
    }

    var quotaEl = document.getElementById('st-quota');
    if (quotaEl) quotaEl.textContent = '已用 ' + st.used + ' / ' + st.total;

    var remainEl = document.getElementById('st-remain');
    if (remainEl) remainEl.textContent = st.remaining + ' 次';

    var statusEl = document.getElementById('st-status');
    if (statusEl) {
      statusEl.textContent = STATUS_LABEL[st.status] || st.status;
      statusEl.className = st.status === 'normal' ? 'ok' : st.status === 'warning' ? 'warn' : 'bad';
    }

    var streakEl = document.getElementById('st-streak');
    if (streakEl) streakEl.textContent = st.streak + ' 天';

    if (st.screen !== 'auth') {
      if (!st.bound) setActiveScenario('unbound');
      else setActiveScenario(st.status);
    }
  });
})();
