class ZltSimulator {
  constructor() {
    this.state = {
      authenticated: true,
      wanConnected: true,
      networkMode: 'lte_only',
      configuredBand: '28',
      activeBand: '28 (700 MHz)',
      apnName: 'yementelecom',
      apnAuth: 'none',
      volteEnabled: true,
      wifiEnabled: true,
      wifiBroadcast: true,
      wifiSsid: 'ZLT_S25_Yemen_LTE',
      wifiPass: 'Yemen4G@2026',
      wifiSecurity: 'WPA2PSK',
      wifiChannel: '6',
      wifiBandwidth: '1',
      devices: [
        { name: 'هاتف Huawei P50', ip: '192.168.0.101', mac: 'A4:C1:38:52:90:11', type: 'Wi-Fi 2.4GHz', blocked: false },
        { name: 'Galaxy Tab S8', ip: '192.168.0.105', mac: '78:4F:1A:33:88:20', type: 'Wi-Fi 2.4GHz', blocked: false },
        { name: 'Smart TV LG', ip: '192.168.0.112', mac: 'CC:2D:E0:99:41:02', type: 'LAN Port 1', blocked: false },
        { name: 'MacBook Air', ip: '192.168.0.120', mac: '34:73:5A:11:00:99', type: 'Wi-Fi 2.4GHz', blocked: false }
      ],
      sms: [
        { id: '1', sender: 'Yemen Telecom', date: '2026-12-11 10:30', content: 'عزيزي المشترك، استهلكت 80% من باقة 4G المنزلية.', unread: false },
        { id: '2', sender: '123', date: '2026-12-10 14:15', content: 'رصيدك الحالي 2500 ريال يمني. الصلاحية حتى 30/12/2026.', unread: true }
      ]
    };
  }

  getStatus() {
    const dlKbps = 18500 + Math.floor(Math.random() * 6500);
    const ulKbps = 3400 + Math.floor(Math.random() * 1200);
    return {
      ok: true,
      isSimulation: true,
      routerConnected: true,
      ipv4Status: this.state.wanConnected ? 'متصل (Connected)' : 'غير متصل',
      simStatus: 'طبيعي (Normal)',
      operator: 'Yemen Telecom (421-02)',
      networkMode: 'LTE Cat 4',
      wanIp: this.state.wanConnected ? '10.142.68.12' : '--',
      dns: '8.8.8.8, 4.2.2.2',
      uptime: '3 أيام 14 ساعة 22 دقيقة',
      firmware: 'V3T/512M (ZLT S25)',
      antennaStatus: 'هوائيان خارجيان متصلان',
      downlinkRate: (dlKbps / 1000).toFixed(1) + ' Mbps',
      uplinkRate: (ulKbps / 1000).toFixed(1) + ' Mbps',
      downlinkBytes: 36.4 * 1024 * 1024 * 1024,
      uplinkBytes: 12.1 * 1024 * 1024 * 1024,
      totalBytes: 48.5 * 1024 * 1024 * 1024
    };
  }

  getLteInfo() {
    const rsrpVal = -84 - Math.floor(Math.random() * 4);
    const sinrVal = (14.5 + Math.random() * 2.5).toFixed(1);
    return {
      ok: true,
      isSimulation: true,
      activeBand: this.state.configuredBand === 'auto' ? 'Band 28 (700 MHz)' : `Band ${this.state.configuredBand}`,
      configuredBand: this.state.configuredBand,
      networkMode: this.state.networkMode,
      rsrp: String(rsrpVal),
      rsrq: '-10',
      sinr: String(sinrVal),
      rssi: '-65',
      cellId: '4839201',
      pci: '214',
      mcs: '28',
      cqi: '14',
      plmn: '42102',
      roaming: 'لا (محلي)',
      apnName: this.state.apnName,
      apnAuth: this.state.apnAuth,
      volteStatus: this.state.volteEnabled ? 'مسجل (Registered)' : 'معطل',
      volteEnabled: this.state.volteEnabled,
      volteSupported: true
    };
  }
}

class RouterClient {
  constructor() {
    const storage = this.getStorage();
    this.routerIp = storage ? storage.get('router_ip', '192.168.0.1') : '192.168.0.1';
    this.scheme = storage ? storage.get('router_scheme', 'http') : 'http';
    this.apiType = storage ? storage.get('router_api_type', 'zlt_goform') : 'zlt_goform';
    this.port = storage ? Number(storage.get('router_port', -1)) : -1;
    this.isSimulation = storage ? storage.get('is_simulation', false) : false;
    this.isAuthenticated = false;
    this.lastError = '';
    this.lastErrorCode = '';
    this.lastProbe = null;
    this.probedTargetKey = '';
    this.pendingCertInfo = null;
    this.lastLoginDebug = null;
    this.requiresAdAuth = false;
    this.simulator = new ZltSimulator();
  }

  getStorage() {
    return (typeof globalThis !== 'undefined' && globalThis.storageManager) || null;
  }

  getSecurity() {
    return (typeof globalThis !== 'undefined' && globalThis.securityManager) || null;
  }

  getDiscovery() {
    return (typeof globalThis !== 'undefined' && globalThis.routerDiscovery) || null;
  }

  setMode(isSim) {
    this.isSimulation = Boolean(isSim);
    const storage = this.getStorage();
    if (storage) storage.set('is_simulation', this.isSimulation);
    if (this.isSimulation) {
      this.lastError = '';
      this.lastErrorCode = '';
    }
  }

  setTarget(ip, scheme = 'http', apiType = null, port = -1) {
    const nextIp = (ip || '192.168.0.1').trim();
    const nextScheme = scheme === 'https' ? 'https' : 'http';
    const nextPort = Number.isInteger(port) && port > 0 && port <= 65535 ? port : -1;
    const ipChanged = nextIp !== this.routerIp;

    this.routerIp = nextIp;
    this.scheme = nextScheme;
    this.port = nextPort;
    if (apiType) {
      this.apiType = apiType;
    }

    if (ipChanged) {
      this.isAuthenticated = false;
      this.probedTargetKey = '';
      this.lastProbe = null;
      this.pendingCertInfo = null;
    }

    const storage = this.getStorage();
    if (storage) {
      storage.set('router_ip', this.routerIp);
      storage.set('router_scheme', this.scheme);
      storage.set('router_api_type', this.apiType);
      storage.set('router_port', this.port);
    }

    const sec = this.getSecurity();
    if (sec && sec.hasNativeBridge() && typeof globalThis.AndroidRouterBridge.setRouterPort === 'function') {
      try {
        globalThis.AndroidRouterBridge.setRouterPort(this.routerIp, this.port);
      } catch (_e) {
      }
    }
  }

  getEndpoints() {
    if (this.apiType === 'tozed_reqproc') {
      return {
        getPath: '/reqproc/proc_get',
        postPath: '/reqproc/proc_post'
      };
    }
    return {
      getPath: '/goform/goform_get_cmd_process',
      postPath: '/goform/goform_set_cmd_process'
    };
  }

  async ensureProbed(force = false) {
    const discovery = this.getDiscovery();
    const sec = this.getSecurity();
    if (!discovery || !sec || !sec.hasNativeBridge()) {
      return { ok: true, skipped: true };
    }
    const targetKey = `${this.routerIp}:${this.scheme}:${this.port}`;
    if (!force && this.probedTargetKey === targetKey && this.lastProbe) {
      return { ok: true, probe: this.lastProbe };
    }

    const probe = discovery.probeRouter(this.routerIp);
    this.lastProbe = probe;

    if (probe.sslSelfSigned || probe.sslCertMismatch) {
      this.pendingCertInfo = {
        ip: this.routerIp,
        fingerprint: probe.certFingerprint || '',
        subject: probe.certSubject || this.routerIp,
        issuer: probe.certIssuer || this.routerIp,
        mismatch: Boolean(probe.sslCertMismatch)
      };
      this.lastErrorCode = probe.errorCode || 'SSL_SELF_SIGNED';
      this.lastError = probe.error || 'الراوتر يستخدم شهادة HTTPS محلية غير موثقة.';
      return {
        ok: false,
        sslSelfSigned: Boolean(probe.sslSelfSigned),
        sslCertMismatch: Boolean(probe.sslCertMismatch),
        certFingerprint: probe.certFingerprint || '',
        certSubject: probe.certSubject || '',
        errorCode: this.lastErrorCode,
        error: this.lastError,
        probe
      };
    }

    if (!probe.reachable) {
      this.probedTargetKey = '';
      this.lastErrorCode = probe.errorCode || 'UNREACHABLE';
      this.lastError = probe.error || `تعذر الوصول إلى الراوتر (${this.routerIp})`;
      return {
        ok: false,
        offline: true,
        errorCode: this.lastErrorCode,
        error: this.lastError,
        probe
      };
    }

    this.pendingCertInfo = null;
    this.setTarget(
      this.routerIp,
      probe.scheme || this.scheme,
      probe.apiType || this.apiType,
      Number.isInteger(probe.port) ? probe.port : -1
    );
    this.probedTargetKey = `${this.routerIp}:${this.scheme}:${this.port}`;
    return { ok: true, probe };
  }

  async nativeRequest(method, path, body = null) {
    const sec = this.getSecurity();
    if (!sec || !sec.hasNativeBridge()) {
      return {
        ok: false,
        status: 0,
        errorCode: 'NO_BRIDGE',
        error: 'الاتصال المباشر يتطلب تشغيل التطبيق على هاتف أندرويد.'
      };
    }
    try {
      const raw = globalThis.AndroidRouterBridge.requestRouter(
        method,
        this.routerIp,
        this.scheme,
        path,
        body,
        null
      );
      return JSON.parse(raw);
    } catch (_e) {
      return {
        ok: false,
        status: 0,
        errorCode: 'PARSE_ERROR',
        error: 'استجابة غير صالحة من الجسر الشبكي.'
      };
    }
  }

  syncSchemeFromResponse(res) {
    if (res && res.effectiveScheme && (res.effectiveScheme === 'http' || res.effectiveScheme === 'https')) {
      const nextPort = Number.isInteger(res.effectivePort) ? res.effectivePort : this.port;
      if (res.effectiveScheme !== this.scheme || nextPort !== this.port) {
        this.setTarget(this.routerIp, res.effectiveScheme, this.apiType, nextPort);
      }
    }
  }

  buildUnsupportedEndpointError(probe = this.lastProbe) {
    const titlePart = probe && probe.htmlTitle ? ` (${probe.htmlTitle})` : '';
    const hints = probe && Array.isArray(probe.detectedHints) && probe.detectedHints.length
      ? ` المسارات المكتشفة: ${probe.detectedHints.join(', ')}`
      : '';
    return `واجهة الويب للراوتر متاحة${titlePart} على ${this.scheme}://${this.routerIp}، لكن لم تُكتشف نقطة تحكم متوافقة (/goform/ أو /reqproc/).${hints}`;
  }

  async goformGet(cmds, allowAutoProbeRetry = true) {
    const sec = this.getSecurity();
    if (sec && sec.hasNativeBridge() && !this.probedTargetKey) {
      const probed = await this.ensureProbed(false);
      if (!probed.ok) {
        return probed;
      }
    }

    if (this.apiType === 'web_html_only') {
      const msg = this.buildUnsupportedEndpointError();
      this.lastErrorCode = 'UNSUPPORTED_ENDPOINT';
      this.lastError = msg;
      return {
        ok: false,
        unsupportedEndpoint: true,
        errorCode: 'UNSUPPORTED_ENDPOINT',
        error: msg,
        probe: this.lastProbe
      };
    }

    const { getPath } = this.getEndpoints();
    const query = `${getPath}?isTest=false&cmd=${encodeURIComponent(cmds)}&multi_data=1&_=${Date.now()}`;
    const res = await this.nativeRequest('GET', query);
    this.syncSchemeFromResponse(res);

    if (!res.ok) {
      if (res.errorCode === 'SSL_SELF_SIGNED' || res.errorCode === 'SSL_CERT_MISMATCH') {
        this.pendingCertInfo = {
          ip: this.routerIp,
          fingerprint: res.certFingerprint || '',
          subject: res.certSubject || this.routerIp,
          mismatch: res.errorCode === 'SSL_CERT_MISMATCH'
        };
        this.lastErrorCode = res.errorCode;
        this.lastError = res.error;
        return {
          ok: false,
          sslSelfSigned: res.errorCode === 'SSL_SELF_SIGNED',
          sslCertMismatch: res.errorCode === 'SSL_CERT_MISMATCH',
          certFingerprint: res.certFingerprint || '',
          certSubject: res.certSubject || '',
          errorCode: res.errorCode,
          error: res.error
        };
      }

      if (res.status === 404 && allowAutoProbeRetry) {
        const previousEndpoint = `${this.scheme}:${this.apiType}`;
        const reprobe = await this.ensureProbed(true);
        if (!reprobe.ok) return reprobe;
        const nextEndpoint = `${this.scheme}:${this.apiType}`;
        if (nextEndpoint !== previousEndpoint && this.apiType !== 'web_html_only') {
          return this.goformGet(cmds, false);
        }
        const msg = this.apiType === 'web_html_only'
          ? this.buildUnsupportedEndpointError(this.lastProbe)
          : `الراوتر متاح، لكن المسار (${getPath}) غير مدعوم على هذا الفيرموير (HTTP 404).`;
        this.lastErrorCode = 'ENDPOINT_NOT_FOUND';
        this.lastError = msg;
        return {
          ok: false,
          unsupportedEndpoint: true,
          httpStatus: 404,
          errorCode: 'ENDPOINT_NOT_FOUND',
          error: msg
        };
      }

      if (res.status === 401 || res.status === 403 || res.errorCode === 'HTTP_AUTH_REQUIRED') {
        const wasAuthed = this.isAuthenticated;
        this.isAuthenticated = false;
        const code = wasAuthed ? 'SESSION_EXPIRED' : 'AUTH_REQUIRED';
        const msg = wasAuthed
          ? 'انتهت جلسة الإدارة في الراوتر. يرجى إعادة تسجيل الدخول.'
          : 'الراوتر متصل ويستجيب، لكنه يتطلب تسجيل الدخول بحساب الإدارة أولاً.';
        this.lastErrorCode = code;
        this.lastError = msg;
        return {
          ok: false,
          authRequired: true,
          sessionExpired: wasAuthed,
          httpStatus: res.status,
          errorCode: code,
          error: msg
        };
      }

      this.lastErrorCode = res.errorCode || (res.status === 0 ? 'UNREACHABLE' : 'HTTP_ERROR');
      this.lastError = res.error || (res.status > 0
        ? `رد الراوتر برمز خطأ HTTP ${res.status} على المسار ${getPath}.`
        : 'تعذر الوصول للراوتر على الشبكة المحلية.');
      return {
        ok: false,
        offline: res.status === 0,
        httpStatus: res.status,
        errorCode: this.lastErrorCode,
        error: this.lastError
      };
    }

    const trimmed = (res.body || '').trim();
    if (trimmed.startsWith('<')) {
      const wasAuthed = this.isAuthenticated;
      this.isAuthenticated = false;
      const code = wasAuthed ? 'SESSION_EXPIRED' : 'AUTH_REQUIRED';
      const msg = wasAuthed
        ? 'انتهت جلسة الإدارة وأعاد الراوتر صفحة تسجيل الدخول.'
        : 'الراوتر متصل، لكنه أعاد صفحة HTML بدلاً من بيانات الحالة. يرجى تسجيل الدخول.';
      this.lastErrorCode = code;
      this.lastError = msg;
      return {
        ok: false,
        authRequired: true,
        sessionExpired: wasAuthed,
        httpStatus: res.status,
        errorCode: code,
        error: msg
      };
    }

    try {
      const json = JSON.parse(trimmed || '{}');
      return { ok: true, data: json };
    } catch (_e) {
      this.lastErrorCode = 'INVALID_JSON';
      this.lastError = 'استجابة غير متوقعة من واجهة الراوتر (ليست JSON صالحاً).';
      return {
        ok: false,
        errorCode: 'INVALID_JSON',
        error: this.lastError
      };
    }
  }

  async goformSet(params, allowAutoProbeRetry = true) {
    const sec = this.getSecurity();
    if (sec && sec.hasNativeBridge() && !this.probedTargetKey) {
      const probed = await this.ensureProbed(false);
      if (!probed.ok) return probed;
    }

    if (this.apiType === 'web_html_only') {
      return {
        ok: false,
        unsupportedEndpoint: true,
        errorCode: 'UNSUPPORTED_ENDPOINT',
        error: this.buildUnsupportedEndpointError()
      };
    }

    const finalParams = Object.assign({}, params);
    if (this.requiresAdAuth && finalParams.goformId !== 'LOGIN' && !finalParams.AD) {
      const adPre = await this.goformGet('RD,wa_inner_version,cr_version', false);
      if (adPre.ok && adPre.data && adPre.data.RD) {
        const adVal = this.computeZteAdDigest(
          adPre.data.wa_inner_version,
          adPre.data.cr_version,
          adPre.data.RD,
          sec,
          this.lastProbe?.loginHints || []
        );
        if (adVal) finalParams.AD = adVal;
      }
    }

    const { postPath } = this.getEndpoints();
    const form = new URLSearchParams();
    form.append('isTest', 'false');
    Object.entries(finalParams).forEach(([k, v]) => {
      form.append(k, String(v));
    });

    const res = await this.nativeRequest('POST', postPath, form.toString());
    this.syncSchemeFromResponse(res);

    if (!res.ok) {
      if (res.status === 404 && allowAutoProbeRetry) {
        const previousEndpoint = `${this.scheme}:${this.apiType}`;
        const reprobe = await this.ensureProbed(true);
        if (!reprobe.ok) return reprobe;
        if (`${this.scheme}:${this.apiType}` !== previousEndpoint && this.apiType !== 'web_html_only') {
          return this.goformSet(params, false);
        }
      }
      if (res.status === 401 || res.status === 403 || res.errorCode === 'HTTP_AUTH_REQUIRED') {
        this.isAuthenticated = false;
        return {
          ok: false,
          authRequired: true,
          sessionExpired: true,
          httpStatus: res.status,
          errorCode: 'SESSION_EXPIRED',
          error: 'رفض الراوتر الأمر لعدم وجود جلسة مسجلة دخول أو انتهائها.'
        };
      }
      return {
        ok: false,
        offline: res.status === 0,
        httpStatus: res.status,
        errorCode: res.errorCode || 'HTTP_ERROR',
        error: res.error || `فشل إرسال الأمر إلى ${postPath} (HTTP ${res.status})`
      };
    }

    const trimmed = (res.body || '').trim();
    if (trimmed.startsWith('<')) {
      this.isAuthenticated = false;
      return {
        ok: false,
        sessionExpired: true,
        errorCode: 'SESSION_EXPIRED',
        error: 'أعاد الراوتر صفحة الويب بدلاً من نتيجة JSON. قد تكون الجلسة منتهية.'
      };
    }

    try {
      const json = JSON.parse(trimmed || '{}');
      const resultStr = String(json.result ?? '').toLowerCase();
      if (resultStr === '0' || resultStr === 'success' || json.success === true) {
        return { ok: true, data: json };
      }
      if (resultStr === '1') {
        return {
          ok: false,
          errorCode: 'ROUTER_REJECTED',
          rawResult: resultStr,
          error: 'رفض الراوتر التعديل أو كلمة المرور غير صحيحة (result=1).'
        };
      }
      if (resultStr === '3') {
        this.isAuthenticated = false;
        return {
          ok: false,
          sessionExpired: true,
          errorCode: 'SESSION_EXPIRED',
          rawResult: resultStr,
          error: 'انتهت جلسة الإدارة أو رمز التحقق (result=3). يرجى إعادة تسجيل الدخول.'
        };
      }
      if (resultStr === 'failure' || resultStr === '2' || resultStr === '4') {
        return {
          ok: false,
          errorCode: 'ROUTER_REJECTED',
          rawResult: resultStr,
          error: `رفض الراوتر العملية (${resultStr}).`
        };
      }
      return {
        ok: false,
        errorCode: 'UNKNOWN_RESULT',
        error: `نتيجة غير مؤكدة من الراوتر (${json.result || 'empty'})`
      };
    } catch (_e) {
      return {
        ok: false,
        errorCode: 'INVALID_JSON',
        error: 'تعذر قراءة رد الراوتر بعد إرسال التعديل.'
      };
    }
  }

  computeZteAdDigest(waVersion, crVersion, rdValue, sec, hints = []) {
    const rd = String(rdValue || '');
    const wa = String(waVersion || '');
    const cr = String(crVersion || '');
    if (!rd || (!wa && !cr) || !sec) return '';
    const preferUpper = hints.some((h) => /hexcase/i.test(h));
    if (sec.md5Hex) {
      const inner = sec.md5Hex(wa + cr);
      if (inner) {
        const normInner = preferUpper ? inner.toUpperCase() : inner.toLowerCase();
        const outer = sec.md5Hex(normInner + rd);
        return preferUpper ? outer.toUpperCase() : outer.toLowerCase();
      }
    }
    if (sec.sha256Hex) {
      const inner = sec.sha256Hex(wa + cr);
      if (!inner) return '';
      const normInner = preferUpper ? inner.toUpperCase() : inner.toLowerCase();
      const outer = sec.sha256Hex(normInner + rd);
      return preferUpper ? outer.toUpperCase() : outer.toLowerCase();
    }
    return '';
  }

  encodeLoginPassword(strategy, password, ldValue, sec) {
    const ld = String(ldValue || '');
    const b64 = sec ? sec.base64Encode(password) : password;
    const sha = (v) => (sec && sec.sha256Hex ? sec.sha256Hex(v) : '');
    const md5 = (v) => (sec && sec.md5Hex ? sec.md5Hex(v) : '');

    switch (strategy) {
      case 'sha256_double_upper': {
        const p = sha(password).toUpperCase();
        if (!p) return b64;
        return ld ? sha(p + ld).toUpperCase() : p;
      }
      case 'sha256_double_lower': {
        const p = sha(password).toLowerCase();
        if (!p) return b64;
        return ld ? sha(p + ld).toLowerCase() : p;
      }
      case 'sha256_single_upper': {
        const res = sha(ld ? (password + ld) : password);
        return res ? res.toUpperCase() : b64;
      }
      case 'sha256_single_lower': {
        const res = sha(ld ? (password + ld) : password);
        return res ? res.toLowerCase() : b64;
      }
      case 'md5_double_lower': {
        const m = md5(password).toLowerCase();
        if (!m) return b64;
        return ld ? md5(m + ld).toLowerCase() : m;
      }
      case 'md5_lower': {
        const m = md5(password);
        return m ? m.toLowerCase() : b64;
      }
      case 'plain':
        return password;
      case 'base64':
      default:
        return b64;
    }
  }

  buildLoginStrategyOrder(preData, loginHints = []) {
    const d = preData || {};
    const ld = String(d.LD || '');
    const shaFlag = String(d.WEB_ATTR_IF_SUPPORT_SHA256 || '');
    const hints = Array.isArray(loginHints) ? loginHints : [];

    const hintUpper = hints.some((h) => /touppercase|hexcase/i.test(h)) ||
      (ld.length >= 16 && /^[0-9A-F]+$/.test(ld) && /[A-F]/.test(ld));
    const hintMd5 = hints.some((h) => /md5/i.test(h));
    const hintB64 = hints.some((h) => /base64|btoa|encode64/i.test(h));
    const hintSha = shaFlag === '1' || shaFlag === '2' || ld.length > 0 || hints.some((h) => /sha256/i.test(h));

    const order = [];
    const pushUnique = (s) => {
      if (!order.includes(s)) order.push(s);
    };

    if (hintSha && ld) {
      if (hintUpper) {
        pushUnique('sha256_double_upper');
        pushUnique('sha256_double_lower');
      } else {
        pushUnique('sha256_double_lower');
        pushUnique('sha256_double_upper');
      }
      pushUnique(hintMd5 ? 'md5_double_lower' : 'base64');
    } else if (hintSha) {
      pushUnique(hintUpper ? 'sha256_single_upper' : 'sha256_single_lower');
      pushUnique(hintUpper ? 'sha256_single_lower' : 'sha256_single_upper');
      pushUnique('base64');
    } else if (hintMd5) {
      pushUnique(ld ? 'md5_double_lower' : 'md5_lower');
      pushUnique('base64');
      pushUnique('plain');
    } else if (hintB64) {
      pushUnique('base64');
      pushUnique('plain');
      pushUnique('sha256_double_upper');
    } else {
      pushUnique('base64');
      pushUnique('plain');
      pushUnique('sha256_single_upper');
    }

    return order.slice(0, 3);
  }

  async login(username, password) {
    if (this.isSimulation) {
      this.isAuthenticated = true;
      return { ok: true, isSimulation: true };
    }
    if (!password) {
      return { ok: false, errorCode: 'EMPTY_PASSWORD', error: 'يرجى إدخال كلمة مرور الإدارة.' };
    }

    // Step 1: Probe router protocol (HTTP/HTTPS, redirects, self-signed cert) & endpoint family (/goform vs /reqproc)
    const probed = await this.ensureProbed(true);
    if (!probed.ok) {
      return probed;
    }
    if (this.apiType === 'web_html_only') {
      return {
        ok: false,
        unsupportedEndpoint: true,
        errorCode: 'UNSUPPORTED_ENDPOINT',
        error: this.buildUnsupportedEndpointError(probed.probe),
        probe: probed.probe
      };
    }

    // Step 2: Query login challenges (LD, RD), SHA256 flag, and lockout counters
    let pre = await this.goformGet(
      'LD,RD,wa_inner_version,cr_version,WEB_ATTR_IF_SUPPORT_SHA256,loginfo,psw_fail_num_str,login_lock_time',
      false
    );
    if (!pre.ok && pre.offline) {
      return pre;
    }
    if (!pre.ok && (pre.sslSelfSigned || pre.sslCertMismatch || pre.unsupportedEndpoint)) {
      return pre;
    }

    let d = pre.ok ? (pre.data || {}) : {};
    const lockTimeInitial = Number(d.login_lock_time || 0);
    if (lockTimeInitial > 0) {
      return {
        ok: false,
        errorCode: 'AUTH_LOCKED',
        error: `الراوتر مقفل مؤقتاً للحماية بعد محاولات دخول متكررة. انتظر ${lockTimeInitial} ثانية ثم أعد المحاولة.`
      };
    }

    const sec = this.getSecurity();
    const loginHints = Array.isArray(this.lastProbe?.loginHints) ? this.lastProbe.loginHints : [];
    const loginSnippet = String(this.lastProbe?.loginSnippet || '');
    const strategies = this.buildLoginStrategyOrder(d, loginHints);
    const passwordField = loginHints.includes('login_pwd') ? 'login_pwd' : 'password';
    const includeAd = Boolean(d.RD) || loginHints.some((h) => /"AD"|'AD'|AD:/i.test(h));
    this.requiresAdAuth = Boolean(d.RD);

    const attemptsTried = [];
    let loginRes = null;

    for (let idx = 0; idx < strategies.length; idx++) {
      const strategy = strategies[idx];

      // Refresh LD/RD challenge before retry attempts so challenges are never stale
      if (idx > 0) {
        const refreshPre = await this.goformGet('LD,RD,login_lock_time,psw_fail_num_str', false);
        if (refreshPre.ok && refreshPre.data) {
          d = Object.assign({}, d, refreshPre.data);
          const lockNow = Number(d.login_lock_time || 0);
          if (lockNow > 0) {
            this.lastLoginDebug = {
              scheme: this.scheme,
              apiType: this.apiType,
              hadLd: Boolean(d.LD),
              ldLength: String(d.LD || '').length,
              hadRd: Boolean(d.RD),
              supportSha256Flag: String(d.WEB_ATTR_IF_SUPPORT_SHA256 || ''),
              attemptsTried,
              lastRawResult: loginRes?.rawResult || '5',
              loginLockTime: String(lockNow),
              loginHints,
              loginSnippet
            };
            return {
              ok: false,
              errorCode: 'AUTH_LOCKED',
              error: `الراوتر مقفل مؤقتاً للحماية (${lockNow} ثانية). تأكد من كلمة مرور الإدارة ثم انتظر انتهاء المهلة.`
            };
          }
        }
      }

      const encodedPass = this.encodeLoginPassword(strategy, password, d.LD || '', sec);
      attemptsTried.push(strategy);

      const payload = {
        goformId: 'LOGIN',
        username: username || 'admin',
        [passwordField]: encodedPass
      };

      if (includeAd && d.RD) {
        const adVal = this.computeZteAdDigest(d.wa_inner_version, d.cr_version, d.RD, sec, loginHints);
        if (adVal) {
          payload.AD = adVal;
        }
      }

      loginRes = await this.goformSet(payload, false);
      if (loginRes.ok || loginRes.offline) {
        break;
      }
      // Result '5' means temporary lockout; stop immediately
      if (loginRes.rawResult === '5') {
        break;
      }
    }

    let failCountAfter = String(d.psw_fail_num_str || '');
    let lockAfter = String(d.login_lock_time || '');
    if (loginRes && !loginRes.ok && !loginRes.offline) {
      const postCheck = await this.goformGet('psw_fail_num_str,login_lock_time', false);
      if (postCheck.ok && postCheck.data) {
        failCountAfter = String(postCheck.data.psw_fail_num_str ?? failCountAfter);
        lockAfter = String(postCheck.data.login_lock_time ?? lockAfter);
      }
    }

    this.lastLoginDebug = {
      scheme: this.scheme,
      apiType: this.apiType,
      hadLd: Boolean(d.LD),
      ldLength: String(d.LD || '').length,
      ldHasUpper: /[A-F]/.test(String(d.LD || '')),
      hadRd: Boolean(d.RD),
      supportSha256Flag: String(d.WEB_ATTR_IF_SUPPORT_SHA256 || ''),
      attemptsTried,
      lastRawResult: loginRes?.rawResult || (loginRes?.ok ? '0' : ''),
      pswFailNum: failCountAfter,
      loginLockTime: lockAfter,
      loginHints,
      loginSnippet
    };

    if (!loginRes || !loginRes.ok) {
      this.isAuthenticated = false;
      const failSuffix = Number(lockAfter) > 0
        ? ` (تم قفل الدخول مؤقتاً لمدة ${lockAfter} ثانية)`
        : (failCountAfter ? ` (عدد المحاولات المسجلة: ${failCountAfter})` : '');
      const reason = loginRes?.rawResult
        ? `رفض الراوتر تسجيل الدخول (رمز ${loginRes.rawResult})${failSuffix}. تأكد من كلمة مرور الإدارة.`
        : (loginRes?.error || 'فشل تسجيل الدخول. تأكد من كلمة المرور أو اسم المستخدم.');
      return {
        ok: false,
        errorCode: loginRes?.offline ? (loginRes.errorCode || 'UNREACHABLE') : 'AUTH_REJECTED',
        error: reason
      };
    }

    // Verify session state via loginfo read-back
    const verify = await this.goformGet('loginfo,wa_inner_version', false);
    const logVal = String(verify.data?.loginfo || '').toLowerCase();
    const explicitDenied = logVal === 'no' || logVal === 'false' || logVal === 'fail' || logVal === 'logout';
    if (!verify.ok || explicitDenied) {
      this.isAuthenticated = false;
      return {
        ok: false,
        errorCode: 'AUTH_REJECTED',
        error: 'أعاد الراوتر استجابة نجاح مبدئية لكن جلسة التحقق (loginfo) بقيت غير مفعلة. تأكد من كلمة المرور.'
      };
    }

    this.isAuthenticated = true;
    this.lastError = '';
    this.lastErrorCode = '';
    return {
      ok: true,
      scheme: this.scheme,
      apiType: this.apiType,
      verifiedLoginfo: verify.data?.loginfo || 'ok'
    };
  }

  async logout() {
    const sec = this.getSecurity();
    if (!this.isSimulation && sec && sec.hasNativeBridge()) {
      await this.goformSet({ goformId: 'LOGOUT' }, false).catch(() => {});
      globalThis.AndroidRouterBridge.clearSessionCookies(this.routerIp);
    }
    this.isAuthenticated = false;
    return { ok: true };
  }

  async getStatus() {
    if (this.isSimulation) {
      return this.simulator.getStatus();
    }

    const cmds = [
      'wa_inner_version', 'cr_version', 'hardware_version', 'model_name',
      'ppp_status', 'modem_main_state', 'network_type', 'network_provider',
      'wan_ipaddr', 'ipv4_dns1', 'ipv4_dns2', 'primary_dns',
      'realtime_tx_thrpt', 'realtime_rx_thrpt', 'realtime_tx_bytes', 'realtime_rx_bytes',
      'monthly_tx_bytes', 'monthly_rx_bytes', 'realtime_time', 'loginfo', 'ex_antenna_status'
    ].join(',');

    const res = await this.goformGet(cmds);
    if (!res.ok) {
      return res;
    }
    const d = res.data || {};
    const logVal = String(d.loginfo || '').toLowerCase();
    const loggedOutByField = logVal === 'no' || logVal === 'false' || logVal === 'fail' || logVal === 'logout';
    const hasAnyCoreField = Boolean(
      d.wa_inner_version || d.cr_version || d.hardware_version || d.model_name ||
      d.ppp_status || d.modem_main_state || d.network_type || d.wan_ipaddr
    );

    if (loggedOutByField || (!hasAnyCoreField && !this.isAuthenticated)) {
      const wasAuthed = this.isAuthenticated;
      this.isAuthenticated = false;
      return {
        ok: false,
        authRequired: true,
        sessionExpired: wasAuthed,
        errorCode: wasAuthed ? 'SESSION_EXPIRED' : 'AUTH_REQUIRED',
        error: wasAuthed
          ? 'انتهت جلسة الراوتر. يرجى إعادة تسجيل الدخول.'
          : 'الراوتر متصل، يرجى تسجيل الدخول بحساب الإدارة لعرض القراءات الحية.'
      };
    }

    const rxRate = Number(d.realtime_rx_thrpt || 0);
    const txRate = Number(d.realtime_tx_thrpt || 0);
    const dlBytes = Number(d.monthly_rx_bytes || d.realtime_rx_bytes || 0);
    const ulBytes = Number(d.monthly_tx_bytes || d.realtime_tx_bytes || 0);
    const connected = d.ppp_status === 'ppp_connected' || d.ppp_status === 'connected';

    return {
      ok: true,
      isSimulation: false,
      routerConnected: true,
      scheme: this.scheme,
      apiType: this.apiType,
      ipv4Status: connected ? 'متصل (Connected)' : (d.ppp_status || 'غير متاح في هذا الفيرموير'),
      simStatus: d.modem_main_state === 'modem_init_complete' || connected ? 'طبيعي' : (d.modem_main_state || 'غير متاح في هذا الفيرموير'),
      operator: d.network_provider || 'غير متاح في هذا الفيرموير',
      networkMode: d.network_type || 'غير متاح في هذا الفيرموير',
      wanIp: d.wan_ipaddr || '--',
      dns: [d.ipv4_dns1 || d.primary_dns, d.ipv4_dns2].filter(Boolean).join(', ') || '--',
      uptime: this.formatDuration(Number(d.realtime_time || 0)),
      firmware: [d.hardware_version, d.wa_inner_version || d.cr_version].filter(Boolean).join(' / ') || 'غير متاح',
      antennaStatus: d.ex_antenna_status || 'غير متاح في هذا الفيرموير',
      downlinkRate: this.formatRate(rxRate),
      uplinkRate: this.formatRate(txRate),
      downlinkBytes: dlBytes,
      uplinkBytes: ulBytes,
      totalBytes: dlBytes + ulBytes
    };
  }

  async getLteInfo() {
    if (this.isSimulation) {
      return this.simulator.getLteInfo();
    }
    const cmds = [
      'lte_band', 'lte_band_lock', 'net_select', 'rsrp', 'rsrq', 'sinr', 'rssi',
      'cell_id', 'pci', 'mcs', 'cqi', 'plmn', 'simcard_roam',
      'apn_config', 'apn_mode', 'volte_status', 'ims_reg_status'
    ].join(',');
    const res = await this.goformGet(cmds);
    if (!res.ok) return res;

    const d = res.data || {};
    return {
      ok: true,
      isSimulation: false,
      activeBand: d.lte_band || 'غير متاح',
      configuredBand: d.lte_band_lock || 'auto',
      networkMode: d.net_select || 'auto',
      rsrp: d.rsrp || '--',
      rsrq: d.rsrq || '--',
      sinr: d.sinr || '--',
      rssi: d.rssi || '--',
      cellId: d.cell_id || '--',
      pci: d.pci || '--',
      mcs: d.mcs || '--',
      cqi: d.cqi || '--',
      plmn: d.plmn || '--',
      roaming: d.simcard_roam === 'Home' ? 'لا (محلي)' : (d.simcard_roam || '--'),
      apnName: d.apn_config || '',
      apnAuth: d.apn_mode || 'none',
      volteStatus: d.ims_reg_status || d.volte_status || 'غير مدعوم في هذا الفيرموير',
      volteEnabled: d.volte_status === '1' || d.volte_status === 'on',
      volteSupported: Boolean(d.volte_status || d.ims_reg_status)
    };
  }

  async applyLteSettings(networkMode, band) {
    if (this.isSimulation) {
      this.simulator.state.networkMode = networkMode;
      this.simulator.state.configuredBand = band;
      return { ok: true, verified: true, message: 'تم تطبيق التغيير والتحقق منه (وضع المحاكاة).' };
    }
    const modeMap = { auto: 'WL_AND_GW', lte_only: 'Only_LTE', '3g_only': 'Only_WCDMA' };
    const expectedBearer = modeMap[networkMode] || 'WL_AND_GW';
    const setMode = await this.goformSet({
      goformId: 'SET_BEARER_PREFERENCE',
      BearerPreference: expectedBearer
    });
    let setBand = { ok: true };
    if (band) {
      setBand = await this.goformSet({
        goformId: 'BAND_SELECT',
        band: band === 'auto' ? '0' : band
      });
    }
    if (!setMode.ok && !setBand.ok) {
      return { ok: false, errorCode: setMode.errorCode || setBand.errorCode, error: setMode.error || setBand.error };
    }
    await new Promise((r) => setTimeout(r, 900));
    const readBack = await this.goformGet('net_select,lte_band,lte_band_lock');
    if (!readBack.ok) {
      return {
        ok: true,
        verified: false,
        message: 'تم إرسال الطلب، وتعذر إعادة القراءة فوراً (قد يكون الاتصال يعاد ربطه).'
      };
    }
    const rb = readBack.data || {};
    const expectedBandVal = band === 'auto' ? '0' : band;
    const modeMatched = !rb.net_select || rb.net_select === expectedBearer;
    const bandMatched = !band || !rb.lte_band_lock || rb.lte_band_lock === expectedBandVal || rb.lte_band === band;
    const verified = Boolean(modeMatched && bandMatched);
    return {
      ok: true,
      verified,
      readBackData: rb,
      message: verified
        ? `تم تطبيق التغيير وتأكيد المطابقة: النطاق ${rb.lte_band || band || '--'}`
        : `تم إرسال الأمر ولكن القيمة المقروءة (${rb.net_select || '--'} / ${rb.lte_band_lock || rb.lte_band || '--'}) لم تطابق الطلب — قد يكون الخيار مقفلاً في الفيرموير.`
    };
  }

  async reconnectWan() {
    if (this.isSimulation) {
      this.simulator.state.wanConnected = true;
      return { ok: true, message: 'تمت إعادة ربط اتصال LTE بنجاح.' };
    }
    await this.goformSet({ goformId: 'DISCONNECT_NETWORK' });
    await new Promise((r) => setTimeout(r, 800));
    return this.goformSet({ goformId: 'CONNECT_NETWORK' });
  }

  async saveApnSettings(apnName, authMode) {
    if (this.isSimulation) {
      this.simulator.state.apnName = apnName;
      this.simulator.state.apnAuth = authMode;
      return { ok: true, message: 'تم حفظ إعدادات APN (وضع المحاكاة).' };
    }
    const res = await this.goformSet({
      goformId: 'APN_PROC_EX',
      apn_mode: 'manual',
      profile_name: 'YemenTelecom',
      wan_apn: apnName,
      ppp_auth_mode: authMode
    });
    if (!res.ok) return res;
    await new Promise((r) => setTimeout(r, 700));
    const readBack = await this.goformGet('apn_config');
    const returnedApn = readBack.data?.apn_config || '';
    const matched = readBack.ok && returnedApn.includes(apnName);
    return {
      ok: true,
      verified: matched,
      message: matched
        ? 'تم حفظ APN وتأكيد تطابق القيمة من الراوتر.'
        : 'تم إرسال إعدادات APN، لكن تعذر تأكيد تطابقها عبر القراءة الفورية.'
    };
  }

  async toggleVoLte(enabled) {
    if (this.isSimulation) {
      this.simulator.state.volteEnabled = enabled;
      return { ok: true };
    }
    const res = await this.goformSet({
      goformId: 'SET_VOLTE_ENABLE',
      volte_enable: enabled ? '1' : '0'
    });
    if (!res.ok) return res;
    await new Promise((r) => setTimeout(r, 600));
    const readBack = await this.goformGet('volte_status,ims_reg_status');
    const rbState = readBack.data?.volte_status;
    const matched = readBack.ok && ((enabled && (rbState === '1' || rbState === 'on')) || (!enabled && (rbState === '0' || rbState === 'off')));
    return {
      ok: true,
      verified: matched,
      message: matched ? 'تم تحديث VoLTE وتأكيد الحالة.' : 'تم إرسال طلب VoLTE، تحقق من حالة الفيرموير.'
    };
  }

  async getWifiSettings() {
    if (this.isSimulation) {
      const s = this.simulator.state;
      return {
        ok: true,
        enabled: s.wifiEnabled,
        broadcast: s.wifiBroadcast,
        ssid: s.wifiSsid,
        password: s.wifiPass,
        security: s.wifiSecurity,
        channel: s.wifiChannel,
        bandwidth: s.wifiBandwidth
      };
    }
    const cmds = 'wifi_onoff,RadioOff,SSID1,WPAPSK1,AuthMode,Channel,HT_BW,HideSSID';
    const res = await this.goformGet(cmds);
    if (!res.ok) return res;
    const d = res.data || {};
    return {
      ok: true,
      enabled: d.RadioOff !== '1' && d.wifi_onoff !== '0',
      broadcast: d.HideSSID !== '1',
      ssid: d.SSID1 || '',
      password: d.WPAPSK1 || '',
      security: d.AuthMode || 'WPA2PSK',
      channel: d.Channel || '0',
      bandwidth: d.HT_BW || '0'
    };
  }

  async saveWifiSettings(cfg) {
    if (this.isSimulation) {
      Object.assign(this.simulator.state, {
        wifiEnabled: cfg.enabled,
        wifiBroadcast: cfg.broadcast,
        wifiSsid: cfg.ssid,
        wifiPass: cfg.password,
        wifiSecurity: cfg.security,
        wifiChannel: cfg.channel,
        wifiBandwidth: cfg.bandwidth
      });
      return { ok: true, message: 'تم حفظ إعدادات Wi-Fi والتحقق منها (وضع المحاكاة).' };
    }
    const res = await this.goformSet({
      goformId: 'SET_WIFI_INFO',
      wifiEnabled: cfg.enabled ? '1' : '0',
      SSID1: cfg.ssid,
      WPAPSK1: cfg.password,
      AuthMode: cfg.security,
      Channel: cfg.channel,
      HT_BW: cfg.bandwidth,
      HideSSID: cfg.broadcast ? '0' : '1'
    });
    if (!res.ok) return res;
    await new Promise((r) => setTimeout(r, 900));
    const verify = await this.getWifiSettings();
    const matched = verify.ok && verify.ssid === cfg.ssid;
    return {
      ok: true,
      verified: matched,
      message: matched
        ? 'تم حفظ إعدادات Wi-Fi وتأكيد مطابقة SSID من الراوتر.'
        : 'تم إرسال إعدادات Wi-Fi. قد ينقطع اتصال Wi-Fi مؤقتاً لإعادة البث.'
    };
  }

  async getConnectedDevices() {
    if (this.isSimulation) {
      return { ok: true, devices: this.simulator.state.devices };
    }
    const res = await this.goformGet('station_list,lan_station_list');
    if (!res.ok) return { ...res, devices: [] };
    const rawList = res.data.station_list;
    const devices = [];
    if (Array.isArray(rawList)) {
      rawList.forEach((item) => {
        devices.push({
          name: item.hostname || item.host_name || 'جهاز متصل',
          ip: item.ip_addr || item.ip || '--',
          mac: item.mac_addr || item.mac || '--',
          type: 'Wi-Fi 2.4GHz',
          blocked: false
        });
      });
    }
    return { ok: true, devices };
  }

  async setDeviceBlock(mac, block) {
    if (this.isSimulation) {
      const dev = this.simulator.state.devices.find((d) => d.mac === mac);
      if (dev) dev.blocked = block;
      return { ok: true };
    }
    return this.goformSet({
      goformId: 'SET_MAC_FILTER',
      mac_addr: mac,
      action: block ? 'block' : 'unblock'
    });
  }

  async getSmsList() {
    if (this.isSimulation) {
      return { ok: true, messages: this.simulator.state.sms };
    }
    if (this.apiType === 'web_html_only') {
      return { ok: false, errorCode: 'UNSUPPORTED_ENDPOINT', error: this.buildUnsupportedEndpointError(), messages: [] };
    }
    const { getPath } = this.getEndpoints();
    const path = `${getPath}?isTest=false&cmd=sms_data_total&page=0&data_per_page=20&mem_store=1&tags=10&order_by=order+by+id+desc&_=${Date.now()}`;
    const res = await this.nativeRequest('GET', path);
    this.syncSchemeFromResponse(res);
    if (!res.ok) {
      return { ok: false, errorCode: res.errorCode, error: res.error || 'تعذر قراءة الرسائل', messages: [] };
    }
    try {
      const json = JSON.parse(res.body || '{}');
      const list = Array.isArray(json.messages) ? json.messages : [];
      return {
        ok: true,
        messages: list.map((m) => ({
          id: String(m.id || ''),
          sender: m.number || 'غير معروف',
          date: m.date || '',
          content: this.decodeSmsContent(m.content || ''),
          unread: String(m.tag) === '1'
        }))
      };
    } catch (_e) {
      return { ok: false, errorCode: 'INVALID_JSON', error: 'تعذر قراءة صندوق الرسائل من الفيرموير.', messages: [] };
    }
  }

  async sendSms(number, content) {
    if (this.isSimulation) {
      this.simulator.state.sms.unshift({
        id: String(Date.now()),
        sender: `إلى: ${number}`,
        date: 'الآن',
        content,
        unread: false
      });
      return { ok: true };
    }
    return this.goformSet({
      goformId: 'SEND_SMS',
      Number: number,
      MessageBody: content,
      ID: '-1',
      encode_type: 'UNICODE'
    });
  }

  async deleteSms(id) {
    if (this.isSimulation) {
      this.simulator.state.sms = this.simulator.state.sms.filter((m) => m.id !== String(id));
      return { ok: true };
    }
    return this.goformSet({
      goformId: 'DELETE_SMS',
      msg_id: String(id)
    });
  }

  async getAdminInfo() {
    if (this.isSimulation) {
      return {
        ok: true,
        lanIp: '192.168.0.1',
        netmask: '255.255.255.0',
        dhcpRange: '192.168.0.100 - 192.168.0.200',
        dns: '8.8.8.8 / 4.2.2.2',
        securityFlags: 'Firewall: مفعل | DMZ: معطل | WPS: معطل'
      };
    }
    const cmds = 'lan_ipaddr,lan_netmask,dhcpStart,dhcpEnd,prefer_dns_manual,standby_dns_manual,firewall_enable,dmz_enable,wps_enable';
    const res = await this.goformGet(cmds);
    if (!res.ok) return res;
    const d = res.data || {};
    return {
      ok: true,
      lanIp: d.lan_ipaddr || this.routerIp,
      netmask: d.lan_netmask || '255.255.255.0',
      dhcpRange: d.dhcpStart && d.dhcpEnd ? `${d.dhcpStart} - ${d.dhcpEnd}` : 'غير متاح في هذا الفيرموير',
      dns: [d.prefer_dns_manual, d.standby_dns_manual].filter(Boolean).join(' / ') || 'تلقائي (ISP)',
      securityFlags: `Firewall: ${d.firewall_enable || '--'} | DMZ: ${d.dmz_enable || '--'} | WPS: ${d.wps_enable || '--'}`
    };
  }

  async changeAdminPassword(newPassword) {
    if (this.isSimulation) {
      return { ok: true, message: 'تم تحديث كلمة مرور المسؤول (وضع المحاكاة).' };
    }
    const sec = this.getSecurity();
    return this.goformSet({
      goformId: 'CHANGE_PASSWORD',
      newPassword: sec ? sec.base64Encode(newPassword) : newPassword
    });
  }

  async getDiagnosticSnapshot() {
    const discovery = this.getDiscovery();
    const net = discovery ? discovery.getNetworkInfo() : null;
    const probe = discovery && !this.isSimulation ? discovery.probeRouter(this.routerIp) : this.lastProbe;
    const status = await this.getStatus();
    const lte = await this.getLteInfo();
    const admin = await this.getAdminInfo();
    return {
      exportedAt: new Date().toISOString(),
      device: 'Yemen Telecom ZLT S25',
      gateway: `${this.scheme}://${this.routerIp}${this.port > 0 ? ':' + this.port : ''}`,
      apiType: this.apiType,
      mode: this.isSimulation ? 'simulation' : 'real_router',
      authenticated: this.isAuthenticated,
      networkInfo: net,
      probeResult: probe,
      lastLoginDebug: this.lastLoginDebug,
      status,
      lte,
      admin
    };
  }

  async rebootRouter() {
    if (this.isSimulation) {
      return { ok: true, message: 'تم إرسال أمر إعادة التشغيل (وضع المحاكاة).' };
    }
    return this.goformSet({ goformId: 'REBOOT_DEVICE' });
  }

  formatRate(bytesPerSec) {
    if (!bytesPerSec || Number.isNaN(bytesPerSec)) return '0 Kbps';
    const kbps = (bytesPerSec * 8) / 1000;
    if (kbps >= 1000) return (kbps / 1000).toFixed(2) + ' Mbps';
    return Math.round(kbps) + ' Kbps';
  }

  formatBytes(bytes) {
    if (!bytes || Number.isNaN(bytes)) return '0 MB';
    const gb = bytes / (1024 * 1024 * 1024);
    if (gb >= 1) return gb.toFixed(2) + ' GB';
    const mb = bytes / (1024 * 1024);
    return mb.toFixed(1) + ' MB';
  }

  formatDuration(sec) {
    if (!sec || Number.isNaN(sec)) return '--';
    const d = Math.floor(sec / 86400);
    const h = Math.floor((sec % 86400) / 3600);
    const m = Math.floor((sec % 3600) / 60);
    return `${d > 0 ? d + ' يوم ' : ''}${h} ساعة ${m} دقيقة`;
  }

  decodeSmsContent(hexOrText) {
    if (!hexOrText) return '';
    if (/^[0-9A-Fa-f]{8,}$/.test(hexOrText) && hexOrText.length % 4 === 0) {
      try {
        let out = '';
        for (let i = 0; i < hexOrText.length; i += 4) {
          out += String.fromCharCode(parseInt(hexOrText.slice(i, i + 4), 16));
        }
        return out;
      } catch (_e) {
        return hexOrText;
      }
    }
    return hexOrText;
  }
}

const routerClientInstance = new RouterClient();
if (typeof globalThis !== 'undefined') {
  globalThis.routerClient = routerClientInstance;
}
if (typeof module !== 'undefined' && module.exports) {
  module.exports = { RouterClient, ZltSimulator };
}
