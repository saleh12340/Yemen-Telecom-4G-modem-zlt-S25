const test = require('node:test');
const assert = require('node:assert/strict');

const {
  RouterPageTranslator,
  translateTextValue,
  normalizeDigitsToLatin,
  isTechnicalOrProtectedValue
} = require('../app/src/main/assets/www/js/router-translator.js');

test('translateTextValue translates common ZLT S25 phrases and preserves colons and spacing', () => {
  assert.equal(translateTextValue('Login'), 'تسجيل الدخول');
  assert.equal(translateTextValue('  Connected  '), '  متصل  ');
  assert.equal(translateTextValue('WAN IP Information:'), 'معلومات WAN IP:');
  assert.equal(translateTextValue('Internet Traffic Statistics'), 'إحصائيات حركة الإنترنت');
  assert.equal(translateTextValue('LTE Signal Information'), 'معلومات إشارة LTE');
  assert.equal(translateTextValue('Platform Version'), 'إصدار المنصة');
  assert.equal(translateTextValue('Connected Devices (4)'), 'الأجهزة المتصلة (4)');
  assert.equal(translateTextValue('Band 28'), 'النطاق Band 28');
  assert.equal(translateTextValue('Quick Settings'), 'الإعدادات السريعة');
  assert.equal(translateTextValue('Firewall'), 'جدار الحماية');
});

test('translateTextValue handles unseen multi-word combinations, slash pairs, and inline key-value labels', () => {
  assert.equal(translateTextValue('Save / Apply'), 'حفظ / تطبيق');
  assert.equal(translateTextValue('Network Mode: LTE'), 'وضع الشبكة: LTE');
  assert.equal(translateTextValue('IPv4 Status: Connected'), 'حالة IPv4: متصل');
  assert.equal(translateTextValue('2.4G Wireless Security'), 'الأمان اللاسلكي (2.4G)');
  const unseen = translateTextValue('Remote Management Port');
  assert.ok(unseen && unseen.includes('الإدارة عن بُعد') && unseen.includes('منفذ'));
});

test('isTechnicalOrProtectedValue protects IPs, DNS, MAC, IMEI, signal numbers, and firmware IDs', () => {
  assert.equal(isTechnicalOrProtectedValue('192.168.0.1'), true);
  assert.equal(isTechnicalOrProtectedValue('8.8.8.8'), true);
  assert.equal(isTechnicalOrProtectedValue('A4:C1:38:52:90:11'), true);
  assert.equal(isTechnicalOrProtectedValue('-85 dBm'), true);
  assert.equal(isTechnicalOrProtectedValue('18.4 Mbps'), true);
  assert.equal(isTechnicalOrProtectedValue('860123456789012'), true);
  assert.equal(isTechnicalOrProtectedValue('V3T/512M'), true);
  assert.equal(isTechnicalOrProtectedValue('Platform Version'), false);
});

test('normalizeDigitsToLatin converts Arabic-Indic digits to Western 0-9', () => {
  assert.equal(normalizeDigitsToLatin('النطاق ٢٨ — ١٩٢.١٦٨.٠.١'), 'النطاق 28 — 192.168.0.1');
  assert.equal(normalizeDigitsToLatin('۰۱۲۳۴۵۶۷۸۹'), '0123456789');
});

test('RouterPageTranslator translates DOM, document.title, aria-label, preserves input values, and restores English on toggle', () => {
  function makeTextNode(val, parent) {
    return { nodeType: 3, nodeValue: val, parentElement: parent };
  }

  const classSet = () => {
    const set = new Set();
    return { add: (c) => set.add(c), remove: (c) => set.delete(c), has: (c) => set.has(c) };
  };

  const titleParent = { tagName: 'H1', isContentEditable: false, classList: classSet() };
  const statusParent = { tagName: 'SPAN', isContentEditable: false, classList: classSet() };
  const ipParent = { tagName: 'TD', isContentEditable: false, classList: classSet() };

  const titleText = makeTextNode('System Settings', titleParent);
  const statusText = makeTextNode('Connected', statusParent);
  const ipText = makeTextNode('192.168.0.1', ipParent);

  const loginBtnEl = {
    tagName: 'INPUT',
    type: 'submit',
    value: 'Login',
    attrs: new Map([['aria-label', 'Login']]),
    classList: classSet(),
    hasAttribute(k) { return this.attrs.has(k); },
    getAttribute(k) { return this.attrs.get(k); },
    setAttribute(k, v) { this.attrs.set(k, v); }
  };

  const passInputEl = {
    tagName: 'INPUT',
    type: 'password',
    value: 'MySecretPass123',
    attrs: new Map([['placeholder', 'Enter Password']]),
    classList: classSet(),
    hasAttribute(k) { return this.attrs.has(k); },
    getAttribute(k) { return this.attrs.get(k); },
    setAttribute(k, v) { this.attrs.set(k, v); }
  };

  const nodes = [titleText, statusText, ipText];
  const fakeDoc = {
    title: 'Router Management',
    head: {
      appendChild() {}
    },
    body: {
      querySelectorAll(sel) {
        if (sel === 'iframe') return [];
        return [loginBtnEl, passInputEl];
      }
    },
    querySelectorAll(sel) {
      if (sel === 'iframe') return [];
      return [];
    },
    defaultView: globalThis,
    getElementById() { return { id: 'zlt-amiri-font-style' }; },
    createElement() { return { textContent: '' }; },
    createTreeWalker() {
      let idx = 0;
      return {
        nextNode() {
          return idx < nodes.length ? nodes[idx++] : null;
        }
      };
    }
  };

  const translator = new RouterPageTranslator(fakeDoc);
  const count = translator.run(true);

  assert.ok(count >= 4);
  assert.equal(titleText.nodeValue, 'إعدادات النظام');
  assert.equal(statusText.nodeValue, 'متصل');
  assert.equal(ipText.nodeValue, '192.168.0.1');
  assert.equal(loginBtnEl.value, 'تسجيل الدخول');
  assert.equal(loginBtnEl.getAttribute('aria-label'), 'تسجيل الدخول');
  assert.equal(passInputEl.value, 'MySecretPass123');
  assert.equal(passInputEl.getAttribute('placeholder'), 'أدخل كلمة المرور');

  // Toggle back to Original English
  translator.setEnabled(false);
  assert.equal(titleText.nodeValue, 'System Settings');
  assert.equal(statusText.nodeValue, 'Connected');
  assert.equal(loginBtnEl.value, 'Login');
  assert.equal(loginBtnEl.getAttribute('aria-label'), 'Login');
  assert.equal(passInputEl.value, 'MySecretPass123');
  assert.equal(passInputEl.getAttribute('placeholder'), 'Enter Password');
  assert.equal(fakeDoc.title, 'Router Management');
});
