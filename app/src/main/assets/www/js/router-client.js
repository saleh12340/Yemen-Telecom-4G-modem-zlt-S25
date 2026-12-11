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
    this.routerIp = window.storageManager.get('router_ip', '192.168.0.1');
    this.scheme = window.storageManager.get('router_scheme', 'http');
    this.isSimulation = window.storageManager.get('is_simulation', false);
    this.isAuthenticated = false;
    this.lastError = '';
    this.simulator = new ZltSimulator();
  }

  setMode(isSim) {
    this.isSimulation = Boolean(isSim);
    window.storageManager.set('is_simulation', this.isSimulation);
    if (this.isSimulation) {
      this.lastError = '';
    }
  }

  setTarget(ip, scheme = 'http') {
    this.routerIp = (ip || '192.168.0.1').trim();
    this.scheme = scheme === 'https' ? 'https' : 'http';
    window.storageManager.set('router_ip', this.routerIp);
    window.storageManager.set('router_scheme', this.scheme);
  }

  async nativeRequest(method, path, body = null) {
    if (!window.securityManager.hasNativeBridge()) {
      return {
        ok: false,
        status: 0,
        errorCode: 'NO_BRIDGE',
        error: 'الاتصال المباشر يتطلب تشغيل التطبيق على هاتف أندرويد.'
      };
    }
    try {
      const raw = window.AndroidRouterBridge.requestRouter(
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

  async goformGet(cmds) {
    const query = `/goform/goform_get_cmd_process?isTest=false&cmd=${encodeURIComponent(cmds)}&multi_data=1&_=${Date.now()}`;
    const res = await this.nativeRequest('GET', query);
    if (!res.ok) {
      this.lastError = res.error || 'تعذر الوصول للراوتر';
      return { ok: false, error: this.lastError, offline: res.status === 0 };
    }
    try {
      const json = JSON.parse(res.body || '{}');
      return { ok: true, data: json };
    } catch (_e) {
      return {
        ok: false,
        error: 'استجابة غير متوقعة من واجهة الراوتر (ليست JSON). قد تكون الجلسة منتهية.'
      };
    }
  }

  async goformSet(params) {
    const form = new URLSearchParams();
    form.append('isTest', 'false');
    Object.entries(params).forEach(([k, v]) => {
      form.append(k, String(v));
    });
    const res = await this.nativeRequest('POST', '/goform/goform_set_cmd_process', form.toString());
    if (!res.ok) {
      return { ok: false, error: res.error || 'فشل إرسال الأمر للراوتر' };
    }
    try {
      const json = JSON.parse(res.body || '{}');
      const resultStr = String(json.result ?? '').toLowerCase();
      if (resultStr === '0' || resultStr === 'success' || json.success === true) {
        return { ok: true, data: json };
      }
      if (resultStr === 'failure' || resultStr === '3' || resultStr === '4') {
        return { ok: false, sessionExpired: resultStr === '3', error: 'رفض الراوتر التعديل أو انتهت الجلسة.' };
      }
      return { ok: false, error: `نتيجة غير مؤكدة من الراوتر (${json.result || 'unknown'})` };
    } catch (_e) {
      return { ok: false, error: 'تعذر قراءة رد الراوتر بعد إرسال التعديل.' };
    }
  }

  async login(username, password) {
    if (this.isSimulation) {
      this.isAuthenticated = true;
      return { ok: true, isSimulation: true };
    }
    if (!password) {
      return { ok: false, error: 'يرجى إدخال كلمة مرور الإدارة.' };
    }

    // Step 1: Query login challenge (LD) and SHA256 support flag
    const pre = await this.goformGet('LD,wa_inner_version,WEB_ATTR_IF_SUPPORT_SHA256,loginfo');
    if (!pre.ok) {
      return { ok: false, error: pre.error };
    }

    const d = pre.data || {};
    const ld = d.LD || '';
    const supportsSha = String(d.WEB_ATTR_IF_SUPPORT_SHA256 || '') === '1' || ld.length > 0;

    let encodedPass = window.securityManager.base64Encode(password);
    if (supportsSha && ld) {
      const pHash = window.securityManager.sha256Hex(password);
      encodedPass = window.securityManager.sha256Hex(pHash + ld);
    }

    let loginRes = await this.goformSet({
      goformId: 'LOGIN',
      username: username || 'admin',
      password: encodedPass
    });

    // Fallback to Base64 if router returned failure on SHA-256
    if (!loginRes.ok && supportsSha) {
      const b64Pass = window.securityManager.base64Encode(password);
      loginRes = await this.goformSet({
        goformId: 'LOGIN',
        username: username || 'admin',
        password: b64Pass
      });
    }

    if (!loginRes.ok) {
      this.isAuthenticated = false;
      return { ok: false, error: 'فشل تسجيل الدخول. تأكد من كلمة المرور أو اسم المستخدم.' };
    }

    // Verify session state via loginfo read-back
    const verify = await this.goformGet('loginfo');
    const loggedIn = verify.ok && (verify.data.loginfo === 'ok' || verify.data.loginfo === '0' || verify.data.loginfo === '1');
    this.isAuthenticated = Boolean(loggedIn || loginRes.ok);
    this.lastError = '';
    return { ok: true, verifiedLoginfo: verify.data?.loginfo || '' };
  }

  async logout() {
    if (!this.isSimulation && window.securityManager.hasNativeBridge()) {
      await this.goformSet({ goformId: 'LOGOUT' }).catch(() => {});
      window.AndroidRouterBridge.clearSessionCookies(this.routerIp);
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
      return { ok: false, offline: res.offline, error: res.error };
    }
    const d = res.data;
    if (d.loginfo && d.loginfo !== 'ok' && d.loginfo !== '0' && d.loginfo !== '1') {
      this.isAuthenticated = false;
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
      ipv4Status: connected ? 'متصل (Connected)' : (d.ppp_status || 'غير متصل'),
      simStatus: d.modem_main_state === 'modem_init_complete' || connected ? 'طبيعي' : (d.modem_main_state || 'غير متاح'),
      operator: d.network_provider || 'غير متاح',
      networkMode: d.network_type || 'غير متاح',
      wanIp: d.wan_ipaddr || '--',
      dns: [d.ipv4_dns1 || d.primary_dns, d.ipv4_dns2].filter(Boolean).join(', ') || '--',
      uptime: this.formatDuration(Number(d.realtime_time || 0)),
      firmware: [d.hardware_version, d.wa_inner_version || d.cr_version].filter(Boolean).join(' / ') || 'غير متاح',
      antennaStatus: d.ex_antenna_status || 'حسب قراءة الفيرموير',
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
    if (!res.ok) return { ok: false, error: res.error };

    const d = res.data;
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
      volteStatus: d.ims_reg_status || d.volte_status || 'غير متاح في هذا الفيرموير',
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
      return { ok: false, error: setMode.error || setBand.error };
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
    if (!res.ok) return { ok: false, error: res.error };
    const d = res.data;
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
    if (!res.ok) return { ok: false, error: res.error, devices: [] };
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
    const path = `/goform/goform_get_cmd_process?isTest=false&cmd=sms_data_total&page=0&data_per_page=20&mem_store=1&tags=10&order_by=order+by+id+desc&_=${Date.now()}`;
    const res = await this.nativeRequest('GET', path);
    if (!res.ok) return { ok: false, error: res.error, messages: [] };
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
      return { ok: false, error: 'تعذر قراءة صندوق الرسائل من الفيرموير.', messages: [] };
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
    if (!res.ok) return { ok: false, error: res.error };
    const d = res.data;
    return {
      ok: true,
      lanIp: d.lan_ipaddr || this.routerIp,
      netmask: d.lan_netmask || '255.255.255.0',
      dhcpRange: d.dhcpStart && d.dhcpEnd ? `${d.dhcpStart} - ${d.dhcpEnd}` : 'غير متاح',
      dns: [d.prefer_dns_manual, d.standby_dns_manual].filter(Boolean).join(' / ') || 'تلقائي (ISP)',
      securityFlags: `Firewall: ${d.firewall_enable || '--'} | DMZ: ${d.dmz_enable || '--'} | WPS: ${d.wps_enable || '--'}`
    };
  }

  async changeAdminPassword(newPassword) {
    if (this.isSimulation) {
      return { ok: true, message: 'تم تحديث كلمة مرور المسؤول (وضع المحاكاة).' };
    }
    return this.goformSet({
      goformId: 'CHANGE_PASSWORD',
      newPassword: window.securityManager.base64Encode(newPassword)
    });
  }

  async getDiagnosticSnapshot() {
    const status = await this.getStatus();
    const lte = await this.getLteInfo();
    const admin = await this.getAdminInfo();
    return {
      exportedAt: new Date().toISOString(),
      device: 'Yemen Telecom ZLT S25',
      gateway: `${this.scheme}://${this.routerIp}`,
      mode: this.isSimulation ? 'simulation' : 'real_router',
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

window.routerClient = new RouterClient();
