const test = require('node:test');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');

const { StorageManager } = require('../app/src/main/assets/www/js/storage-manager.js');
const { SecurityManager } = require('../app/src/main/assets/www/js/security-manager.js');
const { RouterDiscovery } = require('../app/src/main/assets/www/js/router-discovery.js');
const { RouterClient } = require('../app/src/main/assets/www/js/router-client.js');

function setupEnv(bridgeMock) {
  globalThis.AndroidRouterBridge = bridgeMock;
  globalThis.storageManager = new StorageManager();
  globalThis.securityManager = new SecurityManager();
  globalThis.routerDiscovery = new RouterDiscovery();
  return new RouterClient();
}

test('RouterDiscovery discovers gateway and detects Tozed reqproc protocol/API', () => {
  const client = setupEnv({
    getNetworkInfo: () => JSON.stringify({
      connectedToWifi: true,
      gatewayIp: '192.168.0.1',
      suggestedGateway: '192.168.0.1',
      localIp: '192.168.0.105'
    }),
    probeRouter: (ip) => JSON.stringify({
      reachable: ip === '192.168.0.1',
      scheme: 'https',
      port: -1,
      apiType: 'tozed_reqproc',
      apiEndpointGet: '/reqproc/proc_get',
      apiEndpointPost: '/reqproc/proc_post'
    })
  });

  const discovery = globalThis.routerDiscovery.discoverAndProbe();
  assert.equal(discovery.found, true);
  assert.equal(discovery.ip, '192.168.0.1');
  assert.equal(discovery.scheme, 'https');
  assert.equal(discovery.apiType, 'tozed_reqproc');

  client.setTarget(discovery.ip, discovery.scheme, discovery.apiType);
  assert.deepEqual(client.getEndpoints(), {
    getPath: '/reqproc/proc_get',
    postPath: '/reqproc/proc_post'
  });
});

test('RouterClient auto-switches from goform to reqproc on 404 and parses real Band 28 status', async () => {
  const requestedPaths = [];
  const client = setupEnv({
    getNetworkInfo: () => JSON.stringify({ connectedToWifi: true, gatewayIp: '192.168.0.1' }),
    probeRouter: () => JSON.stringify({
      reachable: true,
      scheme: 'http',
      apiType: 'tozed_reqproc',
      apiEndpointGet: '/reqproc/proc_get',
      apiEndpointPost: '/reqproc/proc_post'
    }),
    requestRouter: (_method, _ip, _scheme, path) => {
      requestedPaths.push(path);
      if (path.startsWith('/goform/')) {
        return JSON.stringify({ ok: false, status: 404, errorCode: 'ENDPOINT_NOT_FOUND' });
      }
      if (path.startsWith('/reqproc/proc_get') && path.includes('ppp_status')) {
        return JSON.stringify({
          ok: true,
          status: 200,
          body: JSON.stringify({
            wa_inner_version: 'V3T/512M',
            ppp_status: 'ppp_connected',
            modem_main_state: 'modem_init_complete',
            network_type: 'LTE',
            network_provider: 'Yemen Telecom',
            wan_ipaddr: '10.90.1.5',
            loginfo: 'ok'
          })
        });
      }
      return JSON.stringify({
        ok: true,
        status: 200,
        body: JSON.stringify({ lte_band: 'Band 28', rsrp: '-86', sinr: '14' })
      });
    }
  });

  // Pretend previously probed as goform so 404 triggers re-probe recovery
  client.probedTargetKey = '192.168.0.1:http:-1';
  client.apiType = 'zlt_goform';
  client.isAuthenticated = true;

  const status = await client.getStatus();
  assert.equal(status.ok, true);
  assert.equal(status.isSimulation, false);
  assert.equal(status.firmware, 'V3T/512M');
  assert.equal(status.operator, 'Yemen Telecom');
  assert.equal(status.antennaStatus, 'غير متاح في هذا الفيرموير');
  assert.equal(client.apiType, 'tozed_reqproc');
  assert.ok(requestedPaths.some((p) => p.startsWith('/reqproc/proc_get')));

  const lte = await client.getLteInfo();
  assert.equal(lte.ok, true);
  assert.equal(lte.activeBand, 'Band 28');
  assert.equal(lte.volteStatus, 'غير مدعوم في هذا الفيرموير');
});

test('RouterClient separates SSL_SELF_SIGNED, AUTH_REQUIRED, AUTH_REJECTED, SESSION_EXPIRED, and TIMEOUT', async () => {
  // 1. Self-signed HTTPS
  const certClient = setupEnv({
    probeRouter: () => JSON.stringify({
      reachable: true,
      sslSelfSigned: true,
      scheme: 'https',
      certFingerprint: 'AA:BB:CC',
      errorCode: 'SSL_SELF_SIGNED',
      error: 'يستخدم الراوتر شهادة HTTPS محلية غير موثقة.'
    })
  });
  const certStatus = await certClient.getStatus();
  assert.equal(certStatus.ok, false);
  assert.equal(certStatus.sslSelfSigned, true);
  assert.equal(certStatus.certFingerprint, 'AA:BB:CC');

  // 2. HTTP 401 -> AUTH_REQUIRED (never "unreachable")
  const authClient = setupEnv({
    probeRouter: () => JSON.stringify({ reachable: true, scheme: 'http', apiType: 'zlt_goform' }),
    requestRouter: () => JSON.stringify({ ok: false, status: 401, errorCode: 'HTTP_AUTH_REQUIRED' })
  });
  const unauthStatus = await authClient.getStatus();
  assert.equal(unauthStatus.ok, false);
  assert.equal(unauthStatus.authRequired, true);
  assert.equal(unauthStatus.errorCode, 'AUTH_REQUIRED');

  // 3. Wrong password on LOGIN -> AUTH_REJECTED with SHA-256 challenge
  const badLoginClient = setupEnv({
    sha256Hex: (s) => crypto.createHash('sha256').update(s).digest('hex'),
    base64Encode: (s) => Buffer.from(s, 'utf8').toString('base64'),
    probeRouter: () => JSON.stringify({ reachable: true, scheme: 'http', apiType: 'zlt_goform' }),
    requestRouter: (method, _ip, _scheme, path) => {
      if (method === 'GET' && path.includes('LD')) {
        return JSON.stringify({ ok: true, status: 200, body: JSON.stringify({ LD: 'challenge123', WEB_ATTR_IF_SUPPORT_SHA256: '1' }) });
      }
      return JSON.stringify({ ok: true, status: 200, body: JSON.stringify({ result: '1' }) });
    }
  });
  const loginFail = await badLoginClient.login('admin', 'wrongpass');
  assert.equal(loginFail.ok, false);
  assert.equal(loginFail.errorCode, 'AUTH_REJECTED');

  // 4. Session expired during POST -> SESSION_EXPIRED
  const expiredClient = setupEnv({
    probeRouter: () => JSON.stringify({ reachable: true, scheme: 'http', apiType: 'zlt_goform' }),
    requestRouter: () => JSON.stringify({ ok: true, status: 200, body: JSON.stringify({ result: '3' }) })
  });
  expiredClient.isAuthenticated = true;
  const setRes = await expiredClient.goformSet({ goformId: 'REBOOT_DEVICE' });
  assert.equal(setRes.ok, false);
  assert.equal(setRes.sessionExpired, true);
  assert.equal(setRes.errorCode, 'SESSION_EXPIRED');
  assert.equal(expiredClient.isAuthenticated, false);

  // 5. Socket timeout -> TIMEOUT
  const timeoutClient = setupEnv({
    probeRouter: () => JSON.stringify({ reachable: false, errorCode: 'TIMEOUT', error: 'انتهت مهلة الاتصال' })
  });
  const timeoutRes = await timeoutClient.getStatus();
  assert.equal(timeoutRes.ok, false);
  assert.equal(timeoutRes.errorCode, 'TIMEOUT');
  assert.equal(timeoutRes.offline, true);
});

test('RouterClient login supports uppercase SHA-256 + AD digest and avoids brute-force on lockout', async () => {
  const sha = (s) => crypto.createHash('sha256').update(s).digest('hex');
  const md5 = (s) => crypto.createHash('md5').update(s).digest('hex');

  const expectedUpperHash = sha(sha('admin123').toUpperCase() + 'ABCDEF1234567890').toUpperCase();
  const expectedAd = md5(md5('V3T/512M' + 'CR_YT_1.0') + 'RAND999');

  let capturedBody = '';
  const client = setupEnv({
    sha256Hex: sha,
    md5Hex: md5,
    base64Encode: (s) => Buffer.from(s, 'utf8').toString('base64'),
    probeRouter: () => JSON.stringify({
      reachable: true,
      scheme: 'http',
      apiType: 'tozed_reqproc',
      loginHints: ['hex_sha256', 'toUpperCase', 'RD', 'LD']
    }),
    requestRouter: (method, _ip, _scheme, path, body) => {
      if (method === 'GET' && path.includes('LD')) {
        return JSON.stringify({
          ok: true,
          status: 200,
          body: JSON.stringify({
            LD: 'ABCDEF1234567890',
            RD: 'RAND999',
            wa_inner_version: 'V3T/512M',
            cr_version: 'CR_YT_1.0',
            WEB_ATTR_IF_SUPPORT_SHA256: '1',
            loginfo: 'no'
          })
        });
      }
      if (method === 'POST') {
        capturedBody = body || '';
        const params = new URLSearchParams(capturedBody);
        const passOk = params.get('password') === expectedUpperHash;
        const adOk = params.get('AD') === expectedAd;
        return JSON.stringify({
          ok: true,
          status: 200,
          body: JSON.stringify({ result: passOk && adOk ? '0' : '1' })
        });
      }
      if (method === 'GET' && path.includes('loginfo')) {
        return JSON.stringify({
          ok: true,
          status: 200,
          body: JSON.stringify({ loginfo: 'ok', wa_inner_version: 'V3T/512M' })
        });
      }
      return JSON.stringify({ ok: true, status: 200, body: '{}' });
    }
  });

  const loginOk = await client.login('admin', 'admin123');
  assert.equal(loginOk.ok, true);
  assert.equal(client.isAuthenticated, true);
  assert.equal(client.lastLoginDebug.attemptsTried[0], 'sha256_double_upper');

  // Lockout guard: does not issue POST when login_lock_time > 0
  let postAttemptedWhileLocked = false;
  const lockedClient = setupEnv({
    sha256Hex: sha,
    md5Hex: md5,
    base64Encode: (s) => Buffer.from(s, 'utf8').toString('base64'),
    probeRouter: () => JSON.stringify({ reachable: true, scheme: 'http', apiType: 'zlt_goform' }),
    requestRouter: (method) => {
      if (method === 'POST') {
        postAttemptedWhileLocked = true;
      }
      return JSON.stringify({
        ok: true,
        status: 200,
        body: JSON.stringify({ login_lock_time: '120', loginfo: 'no' })
      });
    }
  });
  const lockRes = await lockedClient.login('admin', 'admin123');
  assert.equal(lockRes.ok, false);
  assert.equal(lockRes.errorCode, 'AUTH_LOCKED');
  assert.equal(postAttemptedWhileLocked, false);
});

test('SecurityManager normalizes Arabic-Indic digits to English 0-9 for IP validation', () => {
  const sec = new SecurityManager();
  assert.equal(sec.normalizeLatinDigits('١٩٢.١٦٨.٠.١'), '192.168.0.1');
  assert.equal(sec.normalizeLatinDigits('۱۰.۰.۰.۱'), '10.0.0.1');
  assert.equal(sec.isValidPrivateIp('١٩٢.١٦٨.٠.١'), true);
  assert.equal(sec.isValidPrivateIp('8.8.8.8'), false);
});

