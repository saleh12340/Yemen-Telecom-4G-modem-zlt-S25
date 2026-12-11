class RouterDiscovery {
  getNetworkInfo() {
    if (!window.securityManager.hasNativeBridge()) {
      return {
        connectedToWifi: false,
        suggestedGateway: '192.168.0.1',
        gatewayIp: '',
        ssid: '',
        localIp: ''
      };
    }
    try {
      const raw = window.AndroidRouterBridge.getNetworkInfo();
      return JSON.parse(raw);
    } catch (_e) {
      return {
        connectedToWifi: false,
        suggestedGateway: '',
        gatewayIp: '',
        ssid: '',
        localIp: ''
      };
    }
  }

  probeRouter(ip) {
    const cleanIp = (ip || '').trim();
    if (!window.securityManager.isValidPrivateIp(cleanIp)) {
      return {
        reachable: false,
        error: 'عنوان IP غير صالح. أدخل عنوان بوابة محلية مثل 192.168.0.1'
      };
    }
    if (!window.securityManager.hasNativeBridge()) {
      return {
        reachable: false,
        error: 'الجسر البرمجي المحلي غير متاح خارج تطبيق أندرويد.'
      };
    }
    try {
      const raw = window.AndroidRouterBridge.probeRouter(cleanIp);
      return JSON.parse(raw);
    } catch (_e) {
      return {
        reachable: false,
        error: 'تعذر فحص الراوتر على الشبكة المحلية.'
      };
    }
  }

  discoverAndProbe(manualIp = '') {
    const net = this.getNetworkInfo();
    const candidates = [];
    if (manualIp && window.securityManager.isValidPrivateIp(manualIp)) {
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

    for (const candidate of candidates) {
      const probe = this.probeRouter(candidate);
      if (probe.reachable) {
        return {
          found: true,
          ip: candidate,
          scheme: probe.scheme || 'http',
          apiType: probe.apiType || 'zlt_goform',
          network: net,
          probe
        };
      }
    }

    return {
      found: false,
      ip: net.gatewayIp || net.suggestedGateway || manualIp || '192.168.0.1',
      network: net,
      error: net.connectedToWifi
        ? 'تم الاتصال بشبكة Wi-Fi ولكن صفحة إدارة ZLT S25 لم تستجب على البوابة المكتشفة.'
        : 'الهاتف غير متصل بشبكة Wi-Fi. يرجى الاتصال بشبكة راوتر ZLT S25 أولاً.'
    };
  }
}

window.routerDiscovery = new RouterDiscovery();
