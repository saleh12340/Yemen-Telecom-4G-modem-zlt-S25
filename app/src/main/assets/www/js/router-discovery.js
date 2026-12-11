class RouterDiscovery {
  getSecurityManager() {
    return (typeof globalThis !== 'undefined' && globalThis.securityManager) || null;
  }

  getNetworkInfo() {
    const sec = this.getSecurityManager();
    const defaultInfo = {
      connectedToWifi: false,
      wifiNetworkAvailable: false,
      wifiConnected: false,
      mobileDataAvailable: false,
      defaultActiveNetwork: 'none',
      routerWifiNetworkSelected: false,
      routerRequestNetworkBindingStatus: 'default_unbound',
      routerGateway: '192.168.0.1',
      localRouterReachability: false,
      suggestedGateway: '192.168.0.1',
      gatewayIp: '',
      ssid: '',
      localIp: ''
    };
    if (!sec || !sec.hasNativeBridge()) {
      return defaultInfo;
    }
    try {
      const raw = globalThis.AndroidRouterBridge.getNetworkInfo();
      return Object.assign({}, defaultInfo, JSON.parse(raw));
    } catch (_e) {
      return defaultInfo;
    }
  }

  probeRouter(ip) {
    const sec = this.getSecurityManager();
    const cleanIp = (ip || '').trim();
    if (!sec || !sec.isValidPrivateIp(cleanIp)) {
      return {
        reachable: false,
        errorCode: 'INVALID_IP',
        error: 'عنوان IP غير صالح. أدخل عنوان بوابة محلية مثل 192.168.0.1'
      };
    }
    if (!sec.hasNativeBridge()) {
      return {
        reachable: false,
        errorCode: 'NO_BRIDGE',
        error: 'الجسر البرمجي المحلي غير متاح خارج تطبيق أندرويد.'
      };
    }
    try {
      const raw = globalThis.AndroidRouterBridge.probeRouter(cleanIp);
      return JSON.parse(raw);
    } catch (_e) {
      return {
        reachable: false,
        errorCode: 'PROBE_PARSE_ERROR',
        error: 'تعذر تحليل نتيجة فحص الراوتر على الشبكة المحلية.'
      };
    }
  }

  discoverAndProbe(manualIp = '') {
    const sec = this.getSecurityManager();
    const net = this.getNetworkInfo();
    const candidates = [];
    if (manualIp && sec && sec.isValidPrivateIp(manualIp)) {
      candidates.push(manualIp.trim());
    }
    if (net.gatewayIp && !candidates.includes(net.gatewayIp)) {
      candidates.push(net.gatewayIp);
    }
    if (net.suggestedGateway && !candidates.includes(net.suggestedGateway)) {
      candidates.push(net.suggestedGateway);
    }
    for (const fallback of ['192.168.0.1', '192.168.1.1']) {
      if (!candidates.includes(fallback)) candidates.push(fallback);
    }

    let primaryFailure = null;

    for (const candidate of candidates) {
      const probe = this.probeRouter(candidate);
      if (probe.sslSelfSigned || probe.sslCertMismatch) {
        return {
          found: true,
          sslSelfSigned: Boolean(probe.sslSelfSigned),
          sslCertMismatch: Boolean(probe.sslCertMismatch),
          ip: candidate,
          scheme: 'https',
          port: probe.port || -1,
          certFingerprint: probe.certFingerprint || '',
          certSubject: probe.certSubject || '',
          errorCode: probe.errorCode || 'SSL_SELF_SIGNED',
          error: probe.error || 'الراوتر يستخدم شهادة HTTPS محلية غير موثقة.',
          network: net,
          probe
        };
      }
      if (probe.reachable) {
        return {
          found: true,
          ip: candidate,
          scheme: probe.scheme || 'http',
          port: probe.port || -1,
          apiType: probe.apiType || 'zlt_goform',
          apiEndpointGet: probe.apiEndpointGet || '',
          apiEndpointPost: probe.apiEndpointPost || '',
          authRequired: Boolean(probe.authRequired),
          network: net,
          probe
        };
      }
      if (!primaryFailure) {
        primaryFailure = probe;
      }
    }

    return {
      found: false,
      ip: net.gatewayIp || net.suggestedGateway || manualIp || '192.168.0.1',
      network: net,
      errorCode: primaryFailure?.errorCode || (net.connectedToWifi ? 'UNREACHABLE' : 'NO_WIFI'),
      error: primaryFailure?.error || (net.connectedToWifi
        ? 'تم الاتصال بشبكة Wi-Fi ولكن صفحة إدارة ZLT S25 لم تستجب على البوابة المكتشفة.'
        : 'الهاتف غير متصل بشبكة Wi-Fi. يرجى الاتصال بشبكة راوتر ZLT S25 أولاً.')
    };
  }
}

const routerDiscoveryInstance = new RouterDiscovery();
if (typeof globalThis !== 'undefined') {
  globalThis.routerDiscovery = routerDiscoveryInstance;
}
if (typeof module !== 'undefined' && module.exports) {
  module.exports = { RouterDiscovery };
}
