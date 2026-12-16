let currentSection = 'home';
let refreshTimer = null;
let confirmResolver = null;
let isRefreshingDashboard = false;
let pendingDashboardRefresh = false;

window.addEventListener('error', (event) => {
  const msg = event?.message || '';
  if (msg) {
    showToast('حدث خطأ غير متوقع في الواجهة: ' + msg);
  }
});

window.addEventListener('unhandledrejection', (event) => {
  const reason = event?.reason;
  const msg = (reason && reason.message) ? reason.message : String(reason || '');
  if (msg) {
    showToast('تعذر إكمال العملية: ' + msg);
  }
});

window.onWebViewLoadError = (msg) => {
  showToast(msg || 'تعذر تحميل بعض موارد الواجهة');
};

document.addEventListener('DOMContentLoaded', () => {
  initializeApp();
});

async function initializeApp() {
  try {
    const savedTheme = window.storageManager.get('theme', 'light');
    if (savedTheme === 'dark') {
      document.documentElement.setAttribute('data-theme', 'dark');
    }

    // Load encrypted active profile if present
    const activeProfile = window.securityManager.getActiveProfile();
    if (activeProfile && activeProfile.ip) {
      window.routerClient.setTarget(activeProfile.ip, activeProfile.scheme || 'http');
      const authIp = document.getElementById('auth-ip');
      const authUser = document.getElementById('auth-user');
      const authPass = document.getElementById('auth-pass');
      if (authIp) authIp.value = activeProfile.ip;
      if (authUser) authUser.value = activeProfile.username || 'admin';
      if (authPass && activeProfile.password) authPass.value = activeProfile.password;
    }

    setupNavigation();
    setupSettingsHandlers();
    setupInputHelpers();
    populateAppInfo();
    renderSavedProfiles();

    // Auto-discover network on launch if in Real Router Mode
    if (!window.routerClient.isSimulation) {
      const net = window.routerDiscovery.getNetworkInfo();
      if (net.gatewayIp) {
        window.routerClient.setTarget(net.gatewayIp, window.routerClient.scheme, null, window.routerClient.port);
      }
    }

    await refreshDashboardData();
    restartAutoRefresh();
  } catch (e) {
    showToast('تعذر تهيئة التطبيق بالكامل: ' + (e?.message || 'خطأ غير معروف'));
  }
}

function setupInputHelpers() {
  const numericInputIds = ['auth-ip', 'settings-ip-input', 'sms-to', 'usage-alert-gb'];
  numericInputIds.forEach((id) => {
    const el = document.getElementById(id);
    if (!el) return;
    el.addEventListener('input', () => {
      const normalized = window.securityManager.normalizeLatinDigits(el.value);
      if (normalized !== el.value) {
        el.value = normalized;
      }
    });
  });

  document.addEventListener('focusin', (event) => {
    const target = event.target;
    if (!target || !target.matches || !target.matches('input, select, textarea')) return;
    setTimeout(() => {
      try {
        target.scrollIntoView({ behavior: 'smooth', block: 'center' });
      } catch (_e) {
      }
    }, 180);
  });
}

function populateAppInfo() {
  if (window.securityManager.hasNativeBridge()) {
    try {
      const info = JSON.parse(window.AndroidRouterBridge.getAppInfo());
      const vEl = document.getElementById('app-version-label');
      const sdkEl = document.getElementById('app-android-sdk');
      if (vEl) vEl.innerText = `${info.versionName} (${info.versionCode})`;
      if (sdkEl) sdkEl.innerText = `Android API ${info.androidSdk} (${info.deviceModel})`;
    } catch (_e) {
    }
  }
  populateNetworkDiagnostics();
}

function populateNetworkDiagnostics() {
  const discovery = window.routerDiscovery;
  if (!discovery) return;
  const net = discovery.getNetworkInfo();

  const wifiEl = document.getElementById('diag-wifi-status');
  const mobEl = document.getElementById('diag-mobile-status');
  const defEl = document.getElementById('diag-default-net');
  const bindEl = document.getElementById('diag-binding-status');
  const gwEl = document.getElementById('diag-gateway-ip');
  const reachEl = document.getElementById('diag-reachability');

  if (wifiEl) {
    if (net.wifiConnected) {
      const label = window.securityManager.escapeHtml(net.ssid ? net.ssid : (net.localIp || 'Wi-Fi'));
      wifiEl.innerHTML = `<span class="badge success">متصل (${label})</span>`;
    } else if (net.wifiNetworkAvailable) {
      wifiEl.innerHTML = '<span class="badge warning">متوفرة (غير متصل)</span>';
    } else {
      wifiEl.innerHTML = '<span class="badge danger">غير متصل</span>';
    }
  }

  if (mobEl) {
    if (net.mobileDataAvailable) {
      mobEl.innerHTML = '<span class="badge success">مفعلة ومتوفرة (Cellular Active)</span>';
    } else {
      mobEl.innerHTML = '<span class="badge neutral">معطلة أو غير متوفرة</span>';
    }
  }

  if (defEl) {
    const netName = net.defaultActiveNetwork === 'cellular' ? 'بيانات الهاتف (Cellular)' :
                    net.defaultActiveNetwork === 'wifi' ? 'واي فاي (Wi-Fi)' :
                    (net.defaultActiveNetwork || 'غير محدد');
    defEl.innerText = netName;
  }

  if (bindEl) {
    if (net.routerRequestNetworkBindingStatus === 'wifi_network_bound') {
      bindEl.innerHTML = '<span class="badge success">مربوط بشبكة الواي فاي (Wi-Fi Network Bound)</span>';
    } else if (net.routerRequestNetworkBindingStatus === 'interface_socket_bound') {
      bindEl.innerHTML = '<span class="badge warning">مربوط بواجهة wlan0 المحلية</span>';
    } else {
      bindEl.innerHTML = '<span class="badge neutral">افتراضي (غير مقيد)</span>';
    }
  }

  if (gwEl) {
    gwEl.innerText = net.routerGateway || net.gatewayIp || net.suggestedGateway || '192.168.0.1';
  }

  if (reachEl) {
    if (net.localRouterReachability) {
      reachEl.innerHTML = '<span class="badge success">متاح وقابل للوصول (Reachable)</span>';
    } else {
      reachEl.innerHTML = '<span class="badge warning">غير مؤكد / جارٍ الفحص</span>';
    }
  }
}

window.exportFullDiagnostics = async () => {
  try {
    const snapshot = await window.routerClient.getDiagnosticSnapshot();
    const jsonStr = JSON.stringify(snapshot, null, 2);
    if (window.securityManager.hasNativeBridge() && typeof window.AndroidRouterBridge.exportBackupText === 'function') {
      const fileName = `zlt_s25_diagnostics_${new Date().toISOString().slice(0, 10)}.json`;
      window.AndroidRouterBridge.exportBackupText(fileName, jsonStr);
      showToast('تم فتح مشاركة التقرير التشخيصي للشبكة');
    } else {
      navigator.clipboard?.writeText(jsonStr);
      showToast('تم نسخ التقرير التشخيصي للحافظة');
    }
  } catch (e) {
    showToast('تعذر تصدير التقرير: ' + (e.message || 'خطأ'));
  }
};

function restartAutoRefresh() {
  if (refreshTimer) {
    clearInterval(refreshTimer);
    refreshTimer = null;
  }
  const intervalMs = Number(window.storageManager.get('refresh_interval', 10000));
  if (intervalMs > 0) {
    refreshTimer = setInterval(() => {
      if (currentSection === 'home') refreshDashboardData();
      else if (currentSection === 'signal') loadSignalAnalysis();
    }, intervalMs);
  }
}

function setupNavigation() {
  const navItems = document.querySelectorAll('.nav-item');
  navItems.forEach((item) => {
    item.addEventListener('click', () => {
      const target = item.getAttribute('data-target');
      switchSection(target);
    });
  });

  const themeBtn = document.getElementById('theme-toggle-btn');
  if (themeBtn) {
    themeBtn.addEventListener('click', () => {
      const isDark = document.documentElement.getAttribute('data-theme') === 'dark';
      const next = isDark ? 'light' : 'dark';
      if (next === 'dark') document.documentElement.setAttribute('data-theme', 'dark');
      else document.documentElement.removeAttribute('data-theme');
      window.storageManager.set('theme', next);
      if (currentSection === 'signal') loadSignalAnalysis();
      if (currentSection === 'usage') loadUsageData();
    });
  }
}

function switchSection(sectionId) {
  currentSection = sectionId;
  document.querySelectorAll('.nav-item').forEach((el) => el.classList.remove('active'));
  document.querySelectorAll('.section').forEach((el) => el.classList.remove('active'));

  const activeNav = document.querySelector(`.nav-item[data-target="${sectionId}"]`);
  const activeSec = document.getElementById(`sec-${sectionId}`);
  if (activeNav) {
    activeNav.classList.add('active');
    activeNav.scrollIntoView({ behavior: 'smooth', inline: 'center', block: 'nearest' });
  }
  if (activeSec) activeSec.classList.add('active');

  loadSectionData(sectionId);
}

async function loadSectionData(sectionId) {
  try {
    if (sectionId === 'home') await refreshDashboardData();
    else if (sectionId === 'lte') await loadLteData();
    else if (sectionId === 'wifi') await loadWifiData();
    else if (sectionId === 'devices') await window.loadDevicesData();
    else if (sectionId === 'signal') await loadSignalAnalysis();
    else if (sectionId === 'sms') await window.loadSmsData();
    else if (sectionId === 'usage') await loadUsageData();
    else if (sectionId === 'admin') await loadAdminData();
    else if (sectionId === 'settings') {
      renderSavedProfiles();
      populateNetworkDiagnostics();
    }
  } catch (e) {
    showToast('تعذر تحميل بيانات القسم: ' + (e?.message || 'خطأ في الاتصال'));
  }
}

function syncGatewaySettingsInputs() {
  const ipInput = document.getElementById('settings-ip-input');
  const authIp = document.getElementById('auth-ip');
  const schemeSelect = document.getElementById('settings-scheme-select');
  if (ipInput && document.activeElement !== ipInput) ipInput.value = window.routerClient.routerIp;
  if (authIp && document.activeElement !== authIp) authIp.value = window.routerClient.routerIp;
  if (schemeSelect) schemeSelect.value = window.routerClient.scheme;
}

function renderAuthDiagnosticsSummary() {
  const stageEl = document.getElementById('auth-stage-summary');
  const trustBox = document.getElementById('auth-ssl-trust-box');
  const fpEl = document.getElementById('auth-ssl-fingerprint');
  const net = window.routerDiscovery.getNetworkInfo();
  const probe = window.routerClient.lastProbe;
  const certInfo = window.routerClient.pendingCertInfo;

  if (trustBox && fpEl) {
    if (certInfo && certInfo.fingerprint) {
      trustBox.style.display = 'flex';
      fpEl.innerText = `SHA-256: ${certInfo.fingerprint}`;
    } else {
      trustBox.style.display = 'none';
    }
  }

  if (stageEl) {
    const wifiText = net.connectedToWifi ? `Wi-Fi OK (${net.gatewayIp || window.routerClient.routerIp})` : 'Wi-Fi غير متصل';
    const protoText = `${window.routerClient.scheme.toUpperCase()}${window.routerClient.port > 0 ? ':' + window.routerClient.port : ''}`;
    const apiText = window.routerClient.apiType || 'zlt_goform';
    const reachText = probe ? (probe.reachable ? 'Reachable' : (probe.errorCode || 'Unreachable')) : 'Not probed';
    stageEl.innerText = `${wifiText} | ${protoText} | API: ${apiText} | Probe: ${reachText}`;
  }
}

function updateConnectionUi(statusObj) {
  const badge = document.getElementById('connection-badge');
  const badgeText = document.getElementById('connection-badge-text');
  const banner = document.getElementById('global-status-banner');
  const gwPill = document.getElementById('home-gateway-pill');
  if (gwPill) gwPill.innerText = `${window.routerClient.scheme}://${window.routerClient.routerIp}`;
  syncGatewaySettingsInputs();

  if (window.routerClient.isSimulation) {
    badge.className = 'badge simulated';
    badgeText.innerText = 'وضع المحاكاة';
    banner.style.display = 'flex';
    banner.className = 'alert-banner warning';
    banner.innerHTML = `
      <span>التطبيق يعمل حالياً في <strong>وضع المحاكاة (بيانات مرجعية)</strong> ولا يعرض قراءات راوتر حقيقي.</span>
      <div class="alert-actions">
        <button class="btn btn-sm" type="button" onclick="window.switchToRealMode()">الاتصال بالراوتر الحقيقي</button>
      </div>
    `;
    return;
  }

  if (statusObj && statusObj.ok) {
    badge.className = 'badge connected';
    badgeText.innerText = 'راوتر حقيقي متصل';
    banner.style.display = 'none';
    return;
  }

  const errCode = statusObj?.errorCode || '';
  const safeErr = window.securityManager.escapeHtml(
    statusObj?.error || 'تعذر الاتصال براوتر ZLT S25 على الشبكة المحلية.'
  );

  if (statusObj?.sslSelfSigned) {
    badge.className = 'badge simulated';
    badgeText.innerText = 'شهادة HTTPS محلية';
    banner.style.display = 'flex';
    banner.className = 'alert-banner warning';
    banner.innerHTML = `
      <span>${safeErr}</span>
      <div class="alert-actions">
        <button class="btn btn-sm btn-warning" type="button" onclick="window.trustLocalRouterCert()">الوثوق بشهادة الراوتر والمتابعة</button>
        <button class="btn btn-sm btn-secondary" type="button" onclick="window.openAuthModal()">تفاصيل الشهادة</button>
      </div>
    `;
  } else if (statusObj?.authRequired || statusObj?.sessionExpired || errCode === 'AUTH_REQUIRED' || errCode === 'SESSION_EXPIRED') {
    badge.className = 'badge simulated';
    badgeText.innerText = statusObj?.sessionExpired ? 'انتهت الجلسة' : 'يتطلب تسجيل الدخول';
    banner.style.display = 'flex';
    banner.className = 'alert-banner warning';
    banner.innerHTML = `
      <span>${safeErr}</span>
      <div class="alert-actions">
        <button class="btn btn-sm" type="button" onclick="window.openAuthModal()">تسجيل الدخول الآن</button>
        <button class="btn btn-sm btn-secondary" type="button" onclick="window.manualRefresh()">تحديث</button>
      </div>
    `;
  } else if (statusObj?.unsupportedEndpoint || errCode === 'UNSUPPORTED_ENDPOINT' || errCode === 'ENDPOINT_NOT_FOUND') {
    badge.className = 'badge simulated';
    badgeText.innerText = 'واجهة ويب مختلفة';
    banner.style.display = 'flex';
    banner.className = 'alert-banner warning';
    banner.innerHTML = `
      <span>${safeErr}</span>
      <div class="alert-actions">
        <button class="btn btn-sm btn-secondary" type="button" onclick="window.viewConnectionDiagnostics()">عرض تقرير التشخيص</button>
        <button class="btn btn-sm" type="button" onclick="window.runAutoDiscovery(false)">إعادة الفحص</button>
      </div>
    `;
  } else {
    badge.className = 'badge disconnected';
    badgeText.innerText = errCode === 'TIMEOUT' ? 'انتهت المهلة' : 'غير متصل بالراوتر';
    banner.style.display = 'flex';
    banner.className = 'alert-banner danger';
    banner.innerHTML = `
      <span>${safeErr}</span>
      <div class="alert-actions">
        <button class="btn btn-sm" type="button" onclick="window.manualRefresh()">إعادة المحاولة</button>
        <button class="btn btn-sm btn-secondary" type="button" onclick="window.openAuthModal()">تسجيل الدخول / الاكتشاف</button>
        <button class="btn btn-sm btn-warning" type="button" onclick="window.enableSimulationMode()">تشغيل وضع المحاكاة</button>
      </div>
    `;
  }
}

async function refreshDashboardData() {
  if (isRefreshingDashboard) {
    pendingDashboardRefresh = true;
    return;
  }
  isRefreshingDashboard = true;
  try {
    const status = await window.routerClient.getStatus();
    updateConnectionUi(status);

    if (!status || !status.ok) {
      resetStaleRouterViews();
      return;
    }

    document.getElementById('stat-router-link').innerText = status.isSimulation ? 'محاكاة نشطة' : 'متصل بالبوابة';
    document.getElementById('stat-ipv4-status').innerText = status.ipv4Status;
    document.getElementById('stat-sim').innerText = status.simStatus;
    document.getElementById('stat-operator').innerText = status.operator;
    document.getElementById('stat-mode').innerText = status.networkMode;
    document.getElementById('stat-wan-ip').innerText = status.wanIp;
    document.getElementById('stat-dns').innerText = status.dns;
    document.getElementById('stat-uptime').innerText = status.uptime;
    document.getElementById('stat-firmware').innerText = status.firmware;
    document.getElementById('stat-antenna').innerText = status.antennaStatus;

    document.getElementById('stat-dl').innerText = status.downlinkRate;
    document.getElementById('stat-ul').innerText = status.uplinkRate;
    document.getElementById('stat-dl-total').innerText = window.routerClient.formatBytes(status.downlinkBytes);
    document.getElementById('stat-ul-total').innerText = window.routerClient.formatBytes(status.uplinkBytes);
    document.getElementById('stat-total-data').innerText = window.routerClient.formatBytes(status.totalBytes);

    const today = new Date().toISOString().slice(0, 10);
    const totalGb = (status.totalBytes || 0) / (1024 * 1024 * 1024);
    await window.storageManager.recordDailyUsage(today, totalGb);
  } catch (e) {
    updateConnectionUi({ ok: false, error: 'تعذر تحديث حالة الراوتر: ' + (e?.message || 'خطأ في الاستجابة') });
    resetStaleRouterViews();
  } finally {
    isRefreshingDashboard = false;
    if (pendingDashboardRefresh) {
      pendingDashboardRefresh = false;
      setTimeout(() => refreshDashboardData(), 150);
    }
  }
}

async function loadLteData() {
  try {
    const lte = await window.routerClient.getLteInfo();
    if (!lte || !lte.ok) {
      resetLteDom();
      showToast(lte?.error || 'تعذر قراءة بيانات LTE');
      return;
    }
    document.getElementById('lte-active-band-badge').innerText = lte.activeBand;
    document.getElementById('lte-band').innerText = lte.activeBand;
    document.getElementById('lte-configured-band').innerText = lte.configuredBand === 'auto' ? 'تلقائي' : `Band ${lte.configuredBand}`;
    document.getElementById('lte-rsrp').innerText = lte.rsrp !== '--' ? `${lte.rsrp} dBm` : '--';
    document.getElementById('lte-rsrq').innerText = lte.rsrq !== '--' ? `${lte.rsrq} dB` : '--';
    document.getElementById('lte-sinr').innerText = lte.sinr !== '--' ? `${lte.sinr} dB` : '--';
    document.getElementById('lte-rssi').innerText = lte.rssi !== '--' ? `${lte.rssi} dBm` : '--';
    document.getElementById('lte-cellid').innerText = lte.cellId;
    document.getElementById('lte-pci').innerText = lte.pci;
    document.getElementById('lte-mcs-cqi').innerText = `${lte.mcs} / ${lte.cqi}`;
    document.getElementById('lte-roaming').innerText = lte.roaming;

    document.getElementById('apn-name').value = lte.apnName || '';
    document.getElementById('apn-auth').value = lte.apnAuth || 'none';
    document.getElementById('volte-status-text').innerText = lte.volteStatus;
    const volteToggle = document.getElementById('volte-toggle');
    volteToggle.checked = Boolean(lte.volteEnabled);
    volteToggle.disabled = !lte.volteSupported;
  } catch (e) {
    resetLteDom();
    showToast('تعذر قراءة بيانات LTE: ' + (e?.message || 'خطأ'));
  }
}

async function loadWifiData() {
  try {
    const wifi = await window.routerClient.getWifiSettings();
    if (!wifi || !wifi.ok) {
      showToast(wifi?.error || 'تعذر جلب إعدادات Wi-Fi');
      return;
    }
    document.getElementById('wifi-enabled').checked = wifi.enabled;
    document.getElementById('wifi-broadcast').checked = wifi.broadcast;
    document.getElementById('wifi-ssid').value = wifi.ssid;
    document.getElementById('wifi-pass').value = wifi.password;
    document.getElementById('wifi-security').value = wifi.security;
    document.getElementById('wifi-channel').value = wifi.channel;
    document.getElementById('wifi-bandwidth').value = wifi.bandwidth;
  } catch (e) {
    showToast('تعذر جلب إعدادات Wi-Fi: ' + (e?.message || 'خطأ'));
  }
}

window.loadDevicesData = async () => {
  const listEl = document.getElementById('devices-list');
  const countEl = document.getElementById('device-count-badge');
  try {
    const res = await window.routerClient.getConnectedDevices();
    if (!res || !res.ok) {
      countEl.innerText = '0 / 32';
      listEl.innerHTML = `<p style="color:var(--text-muted); font-size:0.84rem;">${window.securityManager.escapeHtml(res?.error || 'تعذر جلب قائمة الأجهزة')}</p>`;
      return;
    }
    const devices = res.devices || [];
    countEl.innerText = `${devices.length} / 32`;
    if (devices.length === 0) {
      listEl.innerHTML = '<p style="color:var(--text-muted); font-size:0.84rem;">لا توجد أجهزة متصلة حالياً أو يتطلب تسجيل الدخول.</p>';
      return;
    }
    listEl.innerHTML = devices.map((d) => {
      const safeName = window.securityManager.escapeHtml(d.name);
      const safeIp = window.securityManager.escapeHtml(d.ip);
      const safeMac = window.securityManager.escapeHtml(d.mac);
      const safeType = window.securityManager.escapeHtml(d.type);
      const btnLabel = d.blocked ? 'إلغاء الحظر' : 'حظر';
      return `
        <div class="list-item">
          <div class="list-item-main">
            <h4>${safeName}</h4>
            <p class="ltr-num">${safeIp} • ${safeMac} • ${safeType}</p>
          </div>
          <button class="btn btn-sm ${d.blocked ? 'btn-warning' : 'btn-secondary'}" type="button"
            onclick="window.toggleDeviceBlock('${safeMac}', ${!d.blocked})">${btnLabel}</button>
        </div>
      `;
    }).join('');
  } catch (e) {
    countEl.innerText = '0 / 32';
    listEl.innerHTML = `<p style="color:var(--text-muted); font-size:0.84rem;">${window.securityManager.escapeHtml(e?.message || 'تعذر جلب قائمة الأجهزة')}</p>`;
  }
};

async function loadSignalAnalysis() {
  try {
    const lte = await window.routerClient.getLteInfo();
    if (!lte || !lte.ok) {
      ['sig-rsrp-val', 'sig-sinr-val', 'sig-cell-summary', 'sig-quality-eval', 'sig-stability-val'].forEach((id) => {
        const el = document.getElementById(id);
        if (el) el.innerText = '--';
      });
      document.getElementById('signal-recommendations').innerText = 'يرجى الاتصال بالراوتر أو تفعيل وضع المحاكاة لعرض التوصيات.';
      window.lightweightCharts.drawSignalChart(document.getElementById('signal-history-canvas'), []);
      return;
    }

    const rsrpNum = parseFloat(lte.rsrp);
    const sinrNum = parseFloat(lte.sinr);

    if (!Number.isNaN(rsrpNum) && !Number.isNaN(sinrNum)) {
      await window.storageManager.addSignalSample({
        rsrp: rsrpNum,
        sinr: sinrNum,
        rsrq: parseFloat(lte.rsrq) || -12,
        band: lte.activeBand
      });
    }

    document.getElementById('sig-rsrp-val').innerText = !Number.isNaN(rsrpNum) ? `${rsrpNum} dBm` : '--';
    document.getElementById('sig-sinr-val').innerText = !Number.isNaN(sinrNum) ? `${sinrNum} dB` : '--';
    document.getElementById('sig-cell-summary').innerText = `${lte.activeBand} | CID:${lte.cellId} | PCI:${lte.pci}`;

    let evalText = 'غير متاح';
    let evalColor = 'var(--text-muted)';
    if (!Number.isNaN(rsrpNum)) {
      if (rsrpNum >= -85 && sinrNum >= 13) { evalText = 'ممتاز'; evalColor = 'var(--success)'; }
      else if (rsrpNum >= -95 && sinrNum >= 5) { evalText = 'جيد'; evalColor = 'var(--primary)'; }
      else if (rsrpNum >= -105) { evalText = 'متوسط'; evalColor = 'var(--warning)'; }
      else { evalText = 'ضعيف'; evalColor = 'var(--danger)'; }
    }
    const evalEl = document.getElementById('sig-quality-eval');
    evalEl.innerText = evalText;
    evalEl.style.color = evalColor;

    const samples = await window.storageManager.getRecentSignalSamples(20);
    let stability = 'قيد القياس';
    if (samples.length >= 3) {
      const rsrps = samples.map((s) => s.rsrp);
      const spread = Math.max(...rsrps) - Math.min(...rsrps);
      stability = spread <= 4 ? 'مستقرة جداً' : spread <= 8 ? 'مستقرة' : 'متذبذبة';
    }
    document.getElementById('sig-stability-val').innerText = stability;

    const canvas = document.getElementById('signal-history-canvas');
    window.lightweightCharts.drawSignalChart(canvas, samples);

    const tips = [];
    if (!Number.isNaN(rsrpNum) && rsrpNum < -95) {
      tips.push('• قوة الإشارة RSRP أقل من -95 dBm: يُنصح بنقل الراوتر قرب نافذة أو مكان مرتفع بعيداً عن الجدران الخرسانية.');
    } else {
      tips.push('• قوة الإشارة RSRP جيدة، حافظ على موضع الراوتر بعيداً عن الأجهزة المعدنية.');
    }
    if (!Number.isNaN(sinrNum) && sinrNum < 8) {
      tips.push('• نسبة التشويش SINR منخفضة: جرّب تدوير الهوائيين الخارجيين بزاوية 45 درجة أو تعديل مكانهما لتحسين عزل التداخل.');
    } else {
      tips.push('• جودة SINR ممتازة، مما يدعم استقرار سرعة التحميل والرفع.');
    }
    const safeBand = window.securityManager.escapeHtml(lte.activeBand || '--');
    tips.push(`• النطاق الحالي: ${safeBand}. في حال بطء الشبكة يمكنك اختبار تثبيت تردد آخر مدعوم من تبويب الشبكة وLTE.`);
    document.getElementById('signal-recommendations').innerHTML = tips.join('<br>');
  } catch (e) {
    showToast('تعذر تحليل الإشارة: ' + (e?.message || 'خطأ'));
  }
}

window.loadSmsData = async () => {
  const smsEl = document.getElementById('sms-list');
  try {
    const res = await window.routerClient.getSmsList();
    if (!res || !res.ok) {
      smsEl.innerHTML = `<p style="color:var(--text-muted); font-size:0.84rem;">${window.securityManager.escapeHtml(res?.error || 'تعذر قراءة الرسائل')}</p>`;
      return;
    }
    const messages = res.messages || [];
    if (messages.length === 0) {
      smsEl.innerHTML = '<p style="color:var(--text-muted); font-size:0.84rem;">صندوق الوارد فارغ.</p>';
      return;
    }
    smsEl.innerHTML = messages.map((s) => {
      const sender = window.securityManager.escapeHtml(s.sender);
      const date = window.securityManager.escapeHtml(s.date);
      const content = window.securityManager.escapeHtml(s.content);
      const id = window.securityManager.escapeHtml(s.id);
      return `
        <div class="list-item">
          <div class="list-item-main">
            <h4>${sender} <span class="ltr-num" style="font-size:0.72rem; color:var(--text-muted); font-weight:400;">(${date})</span></h4>
            <p style="color:var(--text-main); margin-top:3px;">${content}</p>
          </div>
          <button class="icon-btn" type="button" aria-label="حذف الرسالة" onclick="window.deleteSmsMessage('${id}')">🗑</button>
        </div>
      `;
    }).join('');
  } catch (e) {
    smsEl.innerHTML = `<p style="color:var(--text-muted); font-size:0.84rem;">${window.securityManager.escapeHtml(e?.message || 'تعذر قراءة الرسائل')}</p>`;
  }
};

async function loadUsageData() {
  try {
    const status = await window.routerClient.getStatus();
    const totalGb = status && status.ok ? (status.totalBytes || 0) / (1024 * 1024 * 1024) : 0;
    const history = await window.storageManager.getUsageHistory(7);

    document.getElementById('usage-daily').innerText = status && status.ok ? `${totalGb.toFixed(2)} GB` : '--';
    const weeklySum = history.reduce((acc, row) => acc + (Number(row.totalGb) || 0), 0);
    document.getElementById('usage-weekly').innerText = history.length ? `${weeklySum.toFixed(2)} GB` : '--';
    document.getElementById('usage-monthly').innerText = status && status.ok ? window.routerClient.formatBytes(status.totalBytes) : '--';
    document.getElementById('usage-total').innerText = status && status.ok ? window.routerClient.formatBytes(status.totalBytes) : '--';

    const alertGb = Number(window.storageManager.get('usage_alert_gb', 100));
    document.getElementById('usage-alert-gb').value = alertGb;
    const alertStatusEl = document.getElementById('usage-alert-status');
    if (status && status.ok && totalGb >= alertGb) {
      alertStatusEl.innerText = `تنبيه: تجاوز الاستهلاك الحد المحدد (${alertGb} GB)!`;
      alertStatusEl.style.color = 'var(--danger)';
    } else {
      alertStatusEl.innerText = `سيتم تنبيهك عند وصول الاستهلاك إلى ${alertGb} GB.`;
      alertStatusEl.style.color = 'var(--text-muted)';
    }

    const canvas = document.getElementById('usage-history-canvas');
    window.lightweightCharts.drawUsageChart(canvas, history);
  } catch (e) {
    showToast('تعذر تحميل بيانات الاستهلاك: ' + (e?.message || 'خطأ'));
  }
}

async function loadAdminData() {
  try {
    const admin = await window.routerClient.getAdminInfo();
    if (!admin || !admin.ok) {
      ['admin-lan-ip', 'admin-netmask', 'admin-dhcp-range', 'admin-dns', 'admin-sec-flags'].forEach((id) => {
        const el = document.getElementById(id);
        if (el) el.innerText = '--';
      });
      return;
    }
    document.getElementById('admin-lan-ip').innerText = admin.lanIp;
    document.getElementById('admin-netmask').innerText = admin.netmask;
    document.getElementById('admin-dhcp-range').innerText = admin.dhcpRange;
    document.getElementById('admin-dns').innerText = admin.dns;
    document.getElementById('admin-sec-flags').innerText = admin.securityFlags;
  } catch (e) {
    showToast('تعذر تحميل بيانات الإدارة: ' + (e?.message || 'خطأ'));
  }
}

function setupSettingsHandlers() {
  const ipInput = document.getElementById('settings-ip-input');
  const simToggle = document.getElementById('settings-sim-toggle');
  const schemeSelect = document.getElementById('settings-scheme-select');
  const refreshSelect = document.getElementById('settings-refresh-select');

  if (ipInput) ipInput.value = window.routerClient.routerIp;
  if (simToggle) simToggle.checked = window.routerClient.isSimulation;
  if (schemeSelect) schemeSelect.value = window.routerClient.scheme;
  if (refreshSelect) refreshSelect.value = String(window.storageManager.get('refresh_interval', 10000));

  const saveBtn = document.getElementById('save-settings-btn');
  if (saveBtn) {
    saveBtn.addEventListener('click', async () => {
      const targetIp = window.securityManager.normalizeLatinDigits(ipInput.value || '').trim();
      ipInput.value = targetIp || '192.168.0.1';
      if (!simToggle.checked && !window.securityManager.isValidPrivateIp(targetIp)) {
        showToast('أدخل عنوان IP محلي صحيح مثل 192.168.0.1');
        return;
      }
      window.routerClient.setTarget(targetIp || '192.168.0.1', schemeSelect.value);
      window.routerClient.setMode(simToggle.checked);
      window.storageManager.set('refresh_interval', Number(refreshSelect.value));
      restartAutoRefresh();
      showToast('تم حفظ الإعدادات');
      await refreshDashboardData();
    });
  }
}

function renderSavedProfiles() {
  const container = document.getElementById('saved-profiles-list');
  if (!container) return;
  const profiles = window.securityManager.getSavedProfiles();
  if (!profiles || profiles.length === 0) {
    container.innerHTML = '<p style="font-size:0.8rem; color:var(--text-muted);">لا توجد ملفات اتصال محفوظة بعد.</p>';
    return;
  }
  container.innerHTML = profiles.map((p) => {
    const ip = window.securityManager.escapeHtml(p.ip);
    const user = window.securityManager.escapeHtml(p.username || 'admin');
    const ssid = window.securityManager.escapeHtml(p.ssidHint || 'شبكة محلية');
    return `
      <div class="list-item">
        <div class="list-item-main">
          <h4 class="ltr-num">${ip}</h4>
          <p>${user} • ${ssid}</p>
        </div>
        <div style="display:flex; gap:6px;">
          <button class="btn btn-sm btn-secondary" type="button" onclick="window.useSavedProfile('${ip}')">اتصال</button>
          <button class="icon-btn" type="button" onclick="window.deleteSavedProfile('${ip}')" aria-label="حذف الملف">🗑</button>
        </div>
      </div>
    `;
  }).join('');
}

/* Global Action Handlers */
window.manualRefresh = async () => {
  await loadSectionData(currentSection);
  showToast('تم تحديث البيانات');
};

function resetLteDom() {
  ['lte-band', 'lte-configured-band', 'lte-rsrp', 'lte-rsrq', 'lte-sinr', 'lte-rssi', 'lte-cellid', 'lte-pci', 'lte-mcs-cqi', 'lte-roaming', 'volte-status-text']
    .forEach((id) => {
      const el = document.getElementById(id);
      if (el) el.innerText = '--';
    });
  const badge = document.getElementById('lte-active-band-badge');
  if (badge) badge.innerText = 'Band --';
}

function resetStaleRouterViews() {
  ['stat-router-link', 'stat-ipv4-status', 'stat-sim', 'stat-operator', 'stat-mode', 'stat-wan-ip', 'stat-dns', 'stat-uptime', 'stat-firmware', 'stat-antenna', 'stat-dl', 'stat-ul', 'stat-dl-total', 'stat-ul-total', 'stat-total-data',
    'sig-rsrp-val', 'sig-sinr-val', 'sig-cell-summary', 'sig-quality-eval', 'sig-stability-val',
    'usage-daily', 'usage-weekly', 'usage-monthly', 'usage-total',
    'admin-lan-ip', 'admin-netmask', 'admin-dhcp-range', 'admin-dns', 'admin-sec-flags']
    .forEach((id) => {
      const el = document.getElementById(id);
      if (el) el.innerText = '--';
    });
  resetLteDom();
  const devList = document.getElementById('devices-list');
  if (devList) devList.innerHTML = '';
  const smsList = document.getElementById('sms-list');
  if (smsList) smsList.innerHTML = '';
}

window.switchToRealMode = async () => {
  resetStaleRouterViews();
  window.routerClient.setMode(false);
  const simToggle = document.getElementById('settings-sim-toggle');
  if (simToggle) simToggle.checked = false;
  await loadSectionData(currentSection);
};

window.enableSimulationMode = async () => {
  resetStaleRouterViews();
  window.routerClient.setMode(true);
  const simToggle = document.getElementById('settings-sim-toggle');
  if (simToggle) simToggle.checked = true;
  await loadSectionData(currentSection);
};

window.runAutoDiscovery = async (fromSettings) => {
  try {
    const manualRaw = document.getElementById(fromSettings ? 'settings-ip-input' : 'auth-ip')?.value || '';
    const manual = window.securityManager.normalizeLatinDigits(manualRaw).trim();
    const result = window.routerDiscovery.discoverAndProbe(manual);
    const statusEl = document.getElementById('auth-discovery-status');
    if (result.found) {
      window.routerClient.setTarget(
        result.ip,
        result.scheme || 'http',
        result.apiType || null,
        result.port || -1
      );
      window.routerClient.lastProbe = result.probe || null;
      if (result.sslSelfSigned || result.sslCertMismatch) {
        window.routerClient.pendingCertInfo = {
          ip: result.ip,
          fingerprint: result.certFingerprint || '',
          subject: result.certSubject || result.ip,
          mismatch: Boolean(result.sslCertMismatch)
        };
        if (statusEl) statusEl.innerText = result.error || 'الراوتر يستخدم شهادة HTTPS محلية غير موثقة.';
        showToast('تم العثور على الراوتر عبر HTTPS بشهادة محلية');
      } else {
        window.routerClient.pendingCertInfo = null;
        window.routerClient.probedTargetKey = `${result.ip}:${result.scheme || 'http'}:${result.port || -1}`;
        const apiLabel = result.apiType || 'zlt_goform';
        if (statusEl) {
          statusEl.innerText = `تم اكتشاف الراوتر على ${result.ip} (${(result.scheme || 'http').toUpperCase()} • ${apiLabel})`;
        }
        showToast(`تم اكتشاف البوابة: ${result.ip}`);
      }
      syncGatewaySettingsInputs();
      renderAuthDiagnosticsSummary();
      await refreshDashboardData();
    } else {
      if (result.ip) {
        document.getElementById('settings-ip-input').value = result.ip;
        document.getElementById('auth-ip').value = result.ip;
      }
      if (statusEl) statusEl.innerText = result.error || 'تعذر العثور على راوتر ZLT S25.';
      renderAuthDiagnosticsSummary();
      showToast(result.error || 'لم يتم اكتشاف الراوتر');
    }
  } catch (e) {
    showToast('تعذر إكمال الفحص التلقائي: ' + (e?.message || 'خطأ'));
  }
};

window.trustLocalRouterCert = async () => {
  const cert = window.routerClient.pendingCertInfo;
  if (!cert || !cert.fingerprint) {
    showToast('لا توجد شهادة محلية بانتظار الاعتماد.');
    return;
  }
  const ok = window.securityManager.trustRouterCertificate(cert.ip, cert.fingerprint);
  if (!ok) {
    showToast('تعذر حفظ بصمة الشهادة المحلية.');
    return;
  }
  window.routerClient.pendingCertInfo = null;
  window.routerClient.probedTargetKey = '';
  showToast('تم اعتماد شهادة الراوتر المحلي لهذا العنوان');
  await window.routerClient.ensureProbed(true);
  renderAuthDiagnosticsSummary();
  await refreshDashboardData();
};

window.viewConnectionDiagnostics = async () => {
  window.closeModal('auth-modal');
  switchSection('admin');
  await window.loadRouterLogs();
  const box = document.getElementById('router-logs-box');
  if (box) box.scrollIntoView({ behavior: 'smooth', block: 'center' });
};

window.openAuthModal = () => {
  document.getElementById('auth-ip').value = window.routerClient.routerIp;
  document.getElementById('auth-error-msg').style.display = 'none';
  document.getElementById('auth-logout-btn').style.display = window.routerClient.isAuthenticated ? 'inline-flex' : 'none';
  renderAuthDiagnosticsSummary();
  document.getElementById('auth-modal').classList.add('open');
};

window.closeModal = (id) => {
  document.getElementById(id)?.classList.remove('open');
};

window.togglePasswordVisibility = (inputId) => {
  const input = document.getElementById(inputId);
  if (input) input.type = input.type === 'password' ? 'text' : 'password';
};

window.submitRouterLogin = async () => {
  const ipEl = document.getElementById('auth-ip');
  const ip = window.securityManager.normalizeLatinDigits(ipEl.value || '').trim();
  ipEl.value = ip;
  const user = document.getElementById('auth-user').value.trim() || 'admin';
  const pass = document.getElementById('auth-pass').value;
  const remember = document.getElementById('auth-remember').checked;
  const errEl = document.getElementById('auth-error-msg');

  if (!window.securityManager.isValidPrivateIp(ip)) {
    errEl.innerText = 'أدخل عنوان IP محلي صحيح (مثل 192.168.0.1)';
    errEl.style.display = 'block';
    return;
  }

  window.routerClient.setMode(false);
  window.routerClient.setTarget(
    ip,
    document.getElementById('settings-scheme-select')?.value || window.routerClient.scheme,
    window.routerClient.apiType,
    window.routerClient.port
  );
  document.getElementById('settings-sim-toggle').checked = false;
  document.getElementById('settings-ip-input').value = ip;

  const btn = document.getElementById('auth-submit-btn');
  btn.disabled = true;
  btn.innerText = 'جاري الفحص والمصادقة...';
  errEl.style.display = 'none';

  try {
    const res = await window.routerClient.login(user, pass);
    renderAuthDiagnosticsSummary();

    if (res.ok) {
      const net = window.routerDiscovery.getNetworkInfo();
      window.securityManager.saveEncryptedProfile(ip, window.routerClient.scheme, user, pass, net.ssid || '', remember);
      renderSavedProfiles();
      syncGatewaySettingsInputs();
      window.closeModal('auth-modal');
      showToast('تم تسجيل الدخول بالراوتر بنجاح');
      await refreshDashboardData();
    } else {
      errEl.innerText = res.error || 'فشل تسجيل الدخول.';
      errEl.style.display = 'block';
    }
  } catch (e) {
    errEl.innerText = e?.message || 'حدث خطأ أثناء محاولة تسجيل الدخول.';
    errEl.style.display = 'block';
  } finally {
    btn.disabled = false;
    btn.innerText = 'تسجيل الدخول الحقيقي';
  }
};

window.logoutRouter = async () => {
  try {
    await window.routerClient.logout();
    window.closeModal('auth-modal');
    showToast('تم تسجيل الخروج بأمان');
    await refreshDashboardData();
  } catch (e) {
    showToast('تعذر تسجيل الخروج: ' + (e?.message || 'خطأ'));
  }
};

window.useSavedProfile = async (ip) => {
  try {
    const profiles = window.securityManager.getSavedProfiles();
    const found = profiles.find((p) => p.ip === ip);
    if (!found) return;
    window.routerClient.setTarget(found.ip, found.scheme || 'http');
    window.routerClient.setMode(false);
    document.getElementById('settings-ip-input').value = found.ip;
    document.getElementById('settings-sim-toggle').checked = false;
    if (found.password) {
      const res = await window.routerClient.login(found.username || 'admin', found.password);
      showToast(res.ok ? 'تمت إعادة الاتصال وتسجيل الدخول' : (res.error || 'تعذر تسجيل الدخول'));
    } else {
      window.openAuthModal();
    }
    await refreshDashboardData();
  } catch (e) {
    showToast('تعذر الاتصال بالملف المحفوظ: ' + (e?.message || 'خطأ'));
  }
};

window.deleteSavedProfile = (ip) => {
  window.securityManager.deleteProfile(ip);
  renderSavedProfiles();
  showToast('تم حذف ملف الاتصال');
};

window.applyLteSettings = async () => {
  const mode = document.getElementById('net-mode-select').value;
  const band = document.getElementById('band-select').value;
  const confirmed = await askConfirmation('قد ينقطع اتصال الإنترنت مؤقتاً أثناء تطبيق إعدادات الشبكة وتثبيت التردد. هل تريد المتابعة؟');
  if (!confirmed) return;
  try {
    const res = await window.routerClient.applyLteSettings(mode, band);
    showToast(res.ok ? (res.message || 'تم التطبيق') : (res.error || 'فشل تطبيق الإعدادات'));
    await loadLteData();
  } catch (e) {
    showToast('فشل تطبيق الإعدادات: ' + (e?.message || 'خطأ'));
  }
};

window.resetLteAuto = async () => {
  document.getElementById('net-mode-select').value = 'auto';
  document.getElementById('band-select').value = 'auto';
  try {
    const res = await window.routerClient.applyLteSettings('auto', 'auto');
    showToast(res.ok ? 'تمت إعادة الشبكة للوضع التلقائي' : (res.error || 'فشل التعديل'));
    await loadLteData();
  } catch (e) {
    showToast('فشل التعديل: ' + (e?.message || 'خطأ'));
  }
};

window.reconnectWan = async () => {
  try {
    const res = await window.routerClient.reconnectWan();
    showToast(res.ok ? 'تمت إعادة ربط الشبكة' : (res.error || 'فشلت إعادة الربط'));
    await refreshDashboardData();
  } catch (e) {
    showToast('فشلت إعادة الربط: ' + (e?.message || 'خطأ'));
  }
};

window.saveApnSettings = async () => {
  const apn = document.getElementById('apn-name').value.trim();
  const auth = document.getElementById('apn-auth').value;
  if (!apn) {
    showToast('أدخل اسم APN أولاً');
    return;
  }
  const confirmed = await askConfirmation(`هل تريد حفظ نقطة الوصول (${apn})؟ قد ينقطع الاتصال مؤقتاً.`);
  if (!confirmed) return;
  try {
    const res = await window.routerClient.saveApnSettings(apn, auth);
    showToast(res.ok ? (res.message || 'تم حفظ APN') : (res.error || 'فشل حفظ APN'));
  } catch (e) {
    showToast('فشل حفظ APN: ' + (e?.message || 'خطأ'));
  }
};

window.toggleVoLte = async (enabled) => {
  try {
    const res = await window.routerClient.toggleVoLte(enabled);
    showToast(res.ok ? 'تم تحديث إعداد VoLTE' : (res.error || 'ميزة VoLTE غير مدعومة أو مقفلة في الفيرموير'));
    await loadLteData();
  } catch (e) {
    showToast('تعذر تحديث إعداد VoLTE: ' + (e?.message || 'خطأ'));
  }
};

window.saveWifiSettings = async () => {
  const ssid = document.getElementById('wifi-ssid').value.trim();
  const password = document.getElementById('wifi-pass').value;
  const security = document.getElementById('wifi-security').value;
  if (!ssid || ssid.length > 32) {
    showToast('اسم الشبكة SSID غير صالح');
    return;
  }
  if (security !== 'OPEN' && password.length < 8) {
    showToast('كلمة مرور الواي فاي يجب أن تكون 8 أحرف على الأقل');
    return;
  }
  const confirmed = await askConfirmation('تعديل إعدادات Wi-Fi قد يفصل اتصال هاتفك بالراوتر لحين إعادة الاتصال بالاسم وكلمة المرور الجديدة. متابعة؟');
  if (!confirmed) return;
  try {
    const res = await window.routerClient.saveWifiSettings({
      enabled: document.getElementById('wifi-enabled').checked,
      broadcast: document.getElementById('wifi-broadcast').checked,
      ssid,
      password,
      security,
      channel: document.getElementById('wifi-channel').value,
      bandwidth: document.getElementById('wifi-bandwidth').value
    });
    showToast(res.ok ? (res.message || 'تم الحفظ') : (res.error || 'فشل حفظ إعدادات Wi-Fi'));
  } catch (e) {
    showToast('فشل حفظ إعدادات Wi-Fi: ' + (e?.message || 'خطأ'));
  }
};

window.toggleDeviceBlock = async (mac, block) => {
  const confirmed = await askConfirmation(block ? `هل تريد حظر الجهاز (${mac})؟` : `هل تريد إلغاء حظر الجهاز (${mac})؟`);
  if (!confirmed) return;
  try {
    const res = await window.routerClient.setDeviceBlock(mac, block);
    showToast(res.ok ? 'تم تحديث حالة الجهاز' : (res.error || 'الحظر غير مدعوم في هذا الفيرموير'));
    await window.loadDevicesData();
  } catch (e) {
    showToast('تعذر تحديث حالة الجهاز: ' + (e?.message || 'خطأ'));
  }
};

window.sendSmsMessage = async () => {
  const toEl = document.getElementById('sms-to');
  const to = window.securityManager.normalizeLatinDigits(toEl.value || '').trim();
  toEl.value = to;
  const body = document.getElementById('sms-body').value.trim();
  if (!to || !body) {
    showToast('أدخل رقم المستلم ونص الرسالة');
    return;
  }
  try {
    const res = await window.routerClient.sendSms(to, body);
    if (res.ok) {
      document.getElementById('sms-body').value = '';
      showToast('تم إرسال الرسالة');
      await window.loadSmsData();
    } else {
      showToast(res.error || 'فشل إرسال الرسالة');
    }
  } catch (e) {
    showToast('فشل إرسال الرسالة: ' + (e?.message || 'خطأ'));
  }
};

window.deleteSmsMessage = async (id) => {
  const confirmed = await askConfirmation('هل تريد حذف هذه الرسالة؟');
  if (!confirmed) return;
  try {
    const res = await window.routerClient.deleteSms(id);
    showToast(res.ok ? 'تم حذف الرسالة' : (res.error || 'فشل حذف الرسالة'));
    await window.loadSmsData();
  } catch (e) {
    showToast('فشل حذف الرسالة: ' + (e?.message || 'خطأ'));
  }
};

window.saveUsageAlert = () => {
  const alertEl = document.getElementById('usage-alert-gb');
  const normalized = window.securityManager.normalizeLatinDigits(alertEl.value || '');
  const val = Math.max(1, Number(normalized) || 100);
  alertEl.value = String(val);
  window.storageManager.set('usage_alert_gb', val);
  showToast('تم حفظ حد التنبيه');
  loadUsageData();
};

window.changeAdminPassword = async () => {
  const newPass = document.getElementById('admin-new-pass').value;
  if (!newPass || newPass.length < 4) {
    showToast('كلمة المرور يجب أن تكون 4 أحرف على الأقل');
    return;
  }
  const confirmed = await askConfirmation('هل أنت متأكد من تغيير كلمة مرور مسؤول الراوتر؟');
  if (!confirmed) return;
  try {
    const res = await window.routerClient.changeAdminPassword(newPass);
    if (res.ok) {
      document.getElementById('admin-new-pass').value = '';
      showToast('تم تغيير كلمة المرور بنجاح');
    } else {
      showToast(res.error || 'فشل تغيير كلمة المرور');
    }
  } catch (e) {
    showToast('فشل تغيير كلمة المرور: ' + (e?.message || 'خطأ'));
  }
};

window.exportRouterBackup = async () => {
  try {
    const snapshot = await window.routerClient.getDiagnosticSnapshot();
    const jsonText = JSON.stringify(snapshot, null, 2);
    if (window.securityManager.hasNativeBridge()) {
      const res = JSON.parse(window.AndroidRouterBridge.exportBackupText(`zlt_s25_backup_${Date.now()}.json`, jsonText));
      showToast(res.ok ? 'تم تجهيز ملف النسخة الاحتياطية للمشاركة والحفظ' : (res.error || 'فشل التصدير'));
    } else {
      showToast('تم إنشاء نسخة الإعدادات');
    }
  } catch (e) {
    showToast('فشل تصدير النسخة الاحتياطية: ' + (e?.message || 'خطأ'));
  }
};

window.loadRouterLogs = async () => {
  try {
    const box = document.getElementById('router-logs-box');
    const snapshot = await window.routerClient.getDiagnosticSnapshot();
    box.style.display = 'block';
    box.innerText = JSON.stringify(snapshot, null, 2);
  } catch (e) {
    showToast('تعذر جلب سجلات التشخيص: ' + (e?.message || 'خطأ'));
  }
};

window.triggerReboot = async () => {
  const confirmed = await askConfirmation('هل أنت متأكد من رغبتك في إعادة تشغيل راوتر ZLT S25؟ سينقطع الإنترنت لمدة دقيقة تقريباً.');
  if (!confirmed) return;
  try {
    const res = await window.routerClient.rebootRouter();
    showToast(res.ok ? 'تم إرسال أمر إعادة التشغيل بنجاح' : (res.error || 'تعذر إعادة التشغيل'));
  } catch (e) {
    showToast('تعذر إعادة التشغيل: ' + (e?.message || 'خطأ'));
  }
};

function askConfirmation(message) {
  return new Promise((resolve) => {
    confirmResolver = resolve;
    document.getElementById('confirm-message').innerText = message;
    document.getElementById('confirm-modal').classList.add('open');
  });
}

window.resolveConfirm = (accepted) => {
  document.getElementById('confirm-modal').classList.remove('open');
  if (confirmResolver) {
    const fn = confirmResolver;
    confirmResolver = null;
    fn(Boolean(accepted));
  }
};

/* Android Network & Hardware Back Integration */
window.onNetworkStateChanged = () => {
  try {
    if (!window.routerClient.isSimulation) {
      const net = window.routerDiscovery.getNetworkInfo();
      const targetGateway = net.gatewayIp || net.suggestedGateway;
      if (net.connectedToWifi && targetGateway) {
        window.routerClient.setTarget(
          targetGateway,
          window.routerClient.scheme,
          null,
          window.routerClient.port
        );
      }
      refreshDashboardData();
    }
    populateNetworkDiagnostics();
  } catch (_e) {
  }
};

window.handleNativeBack = () => {
  if (document.getElementById('confirm-modal')?.classList.contains('open')) {
    window.resolveConfirm(false);
    return true;
  }
  if (document.getElementById('auth-modal')?.classList.contains('open')) {
    window.closeModal('auth-modal');
    return true;
  }
  if (currentSection !== 'home') {
    switchSection('home');
    return true;
  }
  return false;
};

function showToast(message) {
  let toast = document.getElementById('app-toast');
  if (!toast) {
    toast = document.createElement('div');
    toast.id = 'app-toast';
    toast.className = 'toast';
    document.body.appendChild(toast);
  }
  toast.innerText = message;
  toast.classList.add('show');
  setTimeout(() => toast.classList.remove('show'), 3200);
}
