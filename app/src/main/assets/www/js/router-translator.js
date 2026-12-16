(function (globalScope) {
  'use strict';

  const PHRASE_MAP = new Map([
    // Top navigation, tabs, and sections
    ['home', 'الرئيسية'],
    ['status', 'الحالة'],
    ['quick settings', 'الإعدادات السريعة'],
    ['quick setup', 'الإعداد السريع'],
    ['device settings', 'إعدادات الجهاز'],
    ['internet settings', 'إعدادات الإنترنت'],
    ['network settings', 'إعدادات الشبكة'],
    ['mobile network', 'شبكة الجوال'],
    ['wan settings', 'إعدادات WAN'],
    ['lan settings', 'إعدادات الشبكة المحلية (LAN)'],
    ['wi-fi settings', 'إعدادات الواي فاي'],
    ['wifi settings', 'إعدادات الواي فاي'],
    ['wireless settings', 'الإعدادات اللاسلكية'],
    ['wlan settings', 'إعدادات الشبكة اللاسلكية'],
    ['advanced settings', 'الإعدادات المتقدمة'],
    ['advance settings', 'الإعدادات المتقدمة'],
    ['system settings', 'إعدادات النظام'],
    ['router settings', 'إعدادات الراوتر'],
    ['device information', 'معلومات الجهاز'],
    ['system information', 'معلومات النظام'],
    ['network information', 'معلومات الشبكة'],
    ['lte information', 'معلومات LTE'],
    ['signal information', 'معلومات الإشارة'],
    ['traffic statistics', 'إحصائيات حركة البيانات'],
    ['internet traffic', 'حركة الإنترنت'],
    ['statistics', 'الإحصائيات'],
    ['diagnostics', 'التشخيص'],
    ['administration', 'الإدارة'],
    ['management', 'الإدارة'],
    ['maintenance', 'الصيانة'],
    ['firewall', 'جدار الحماية'],
    ['security', 'الأمان'],
    ['sms', 'الرسائل القصيرة (SMS)'],
    ['messages', 'الرسائل'],
    ['phonebook', 'دفتر الهاتف'],
    ['ussd', 'خدمات USSD'],
    ['connected devices', 'الأجهزة المتصلة'],
    ['attached devices', 'الأجهزة المتصلة'],
    ['client list', 'قائمة الأجهزة المتصلة'],
    ['online devices', 'الأجهزة النشطة'],
    ['apn settings', 'إعدادات نقطة الوصول (APN)'],
    ['apn management', 'إدارة نقاط الوصول'],
    ['sim management', 'إدارة شريحة SIM'],
    ['pin management', 'إدارة رمز PIN'],
    ['band lock', 'تثبيت التردد'],
    ['frequency lock', 'تثبيت التردد'],
    ['cell lock', 'تثبيت الخلية'],
    ['network mode', 'وضع الشبكة'],
    ['network selection', 'اختيار الشبكة'],
    ['dhcp settings', 'إعدادات DHCP'],
    ['port forwarding', 'توجيه المنافذ'],
    ['virtual server', 'الخادم الافتراضي'],
    ['mac filter', 'تصفية MAC'],
    ['ip filter', 'تصفية IP'],
    ['url filter', 'تصفية الروابط'],
    ['dmz', 'منطقة DMZ'],
    ['upnp', 'خدمة UPnP'],
    ['vpn', 'شبكة VPN'],
    ['vpn settings', 'إعدادات VPN'],
    ['tr-069', 'إدارة TR-069'],
    ['firmware upgrade', 'تحديث البرنامج الثابت'],
    ['software upgrade', 'تحديث النظام'],
    ['backup & restore', 'النسخ الاحتياطي والاستعادة'],
    ['backup and restore', 'النسخ الاحتياطي والاستعادة'],
    ['restore factory defaults', 'استعادة إعدادات المصنع'],
    ['factory reset', 'إعادة ضبط المصنع'],
    ['reboot', 'إعادة التشغيل'],
    ['restart', 'إعادة التشغيل'],
    ['change password', 'تغيير كلمة المرور'],
    ['modify password', 'تعديل كلمة المرور'],
    ['account management', 'إدارة الحساب'],
    ['time settings', 'إعدادات الوقت'],
    ['system log', 'سجل النظام'],

    // Login & authentication
    ['login', 'تسجيل الدخول'],
    ['log in', 'تسجيل الدخول'],
    ['sign in', 'تسجيل الدخول'],
    ['logout', 'تسجيل الخروج'],
    ['log out', 'تسجيل الخروج'],
    ['sign out', 'تسجيل الخروج'],
    ['username', 'اسم المستخدم'],
    ['user name', 'اسم المستخدم'],
    ['account', 'الحساب'],
    ['password', 'كلمة المرور'],
    ['enter password', 'أدخل كلمة المرور'],
    ['please enter password', 'يرجى إدخال كلمة المرور'],
    ['current password', 'كلمة المرور الحالية'],
    ['old password', 'كلمة المرور القديمة'],
    ['new password', 'كلمة المرور الجديدة'],
    ['confirm password', 'تأكيد كلمة المرور'],
    ['remember password', 'تذكر كلمة المرور'],
    ['auto login', 'دخول تلقائي'],
    ['incorrect password', 'كلمة المرور غير صحيحة'],
    ['wrong password', 'كلمة المرور خاطئة'],
    ['login failed', 'فشل تسجيل الدخول'],
    ['too many login attempts', 'محاولات دخول كثيرة جداً'],
    ['session expired', 'انتهت الجلسة'],
    ['welcome', 'مرحباً بكم'],

    // Status, LTE, WAN, Hardware
    ['connected', 'متصل'],
    ['disconnected', 'غير متصل'],
    ['connecting', 'جاري الاتصال'],
    ['disconnecting', 'جاري قطع الاتصال'],
    ['online', 'متصل'],
    ['offline', 'غير متصل'],
    ['ready', 'جاهز'],
    ['not ready', 'غير جاهز'],
    ['no service', 'لا توجد خدمة'],
    ['searching', 'جاري البحث'],
    ['limited service', 'خدمة محدودة'],
    ['registered', 'مسجل'],
    ['unregistered', 'غير مسجل'],
    ['roaming', 'التجوال'],
    ['enabled', 'مفعّل'],
    ['disabled', 'معطّل'],
    ['enable', 'تفعيل'],
    ['disable', 'تعطيل'],
    ['active', 'نشط'],
    ['inactive', 'غير نشط'],
    ['normal', 'طبيعي'],
    ['inserted', 'مُدرجة'],
    ['no sim', 'لا توجد شريحة SIM'],
    ['no sim card', 'لا توجد شريحة SIM'],
    ['sim card', 'بطاقة SIM'],
    ['sim status', 'حالة شريحة SIM'],
    ['pin required', 'مطلوب رمز PIN'],
    ['puk required', 'مطلوب رمز PUK'],
    ['ipv4', 'IPv4'],
    ['ipv6', 'IPv6'],
    ['ipv4 status', 'حالة IPv4'],
    ['ipv6 status', 'حالة IPv6'],
    ['ipv4 information', 'معلومات IPv4'],
    ['wan ip', 'عنوان WAN IP'],
    ['wan ip address', 'عنوان WAN IP'],
    ['wan information', 'معلومات WAN'],
    ['lan ip', 'عنوان LAN IP'],
    ['lan ip address', 'عنوان LAN IP'],
    ['ip address', 'عنوان IP'],
    ['mac address', 'عنوان MAC'],
    ['gateway', 'البوابة الافتراضية'],
    ['default gateway', 'البوابة الافتراضية'],
    ['subnet mask', 'قناع الشبكة'],
    ['primary dns', 'DNS الأساسي'],
    ['secondary dns', 'DNS الثانوي'],
    ['dns server', 'خادم DNS'],
    ['signal strength', 'قوة الإشارة'],
    ['signal', 'الإشارة'],
    ['network type', 'نوع الشبكة'],
    ['operator', 'المشغّل'],
    ['network name', 'اسم الشبكة'],
    ['carrier', 'المشغّل'],
    ['band', 'النطاق'],
    ['frequency band', 'نطاق التردد'],
    ['antenna', 'الهوائي'],
    ['antenna status', 'حالة الهوائي'],
    ['external antenna', 'هوائي خارجي'],
    ['internal antenna', 'هوائي داخلي'],
    ['auto antenna', 'هوائي تلقائي'],
    ['upload', 'الرفع'],
    ['download', 'التحميل'],
    ['uplink', 'الرفع'],
    ['downlink', 'التحميل'],
    ['upload speed', 'سرعة الرفع'],
    ['download speed', 'سرعة التحميل'],
    ['current speed', 'السرعة الحالية'],
    ['data usage', 'استهلاك البيانات'],
    ['total traffic', 'إجمالي البيانات'],
    ['received', 'المستلمة'],
    ['sent', 'المرسلة'],
    ['duration', 'المدة'],
    ['uptime', 'مدة التشغيل'],
    ['run time', 'وقت التشغيل'],
    ['device name', 'اسم الجهاز'],
    ['host name', 'اسم المضيف'],
    ['platform version', 'إصدار المنصة'],
    ['software version', 'إصدار البرنامج'],
    ['hardware version', 'إصدار العتاد'],
    ['firmware version', 'إصدار الفيرموير'],
    ['model', 'الموديل'],
    ['device model', 'موديل الجهاز'],
    ['serial number', 'الرقم التسلسلي'],

    // Wi-Fi, SMS, DHCP, Firewall fields
    ['wi-fi', 'الواي فاي'],
    ['wifi', 'الواي فاي'],
    ['ssid', 'اسم الشبكة (SSID)'],
    ['network name (ssid)', 'اسم الشبكة (SSID)'],
    ['broadcast ssid', 'بث اسم الشبكة'],
    ['hide ssid', 'إخفاء اسم الشبكة'],
    ['ssid broadcast', 'بث اسم الشبكة'],
    ['security mode', 'وضع الأمان'],
    ['encryption', 'التشفير'],
    ['encryption type', 'نوع التشفير'],
    ['channel', 'القناة'],
    ['bandwidth', 'عرض النطاق'],
    ['channel bandwidth', 'عرض القناة'],
    ['max clients', 'الحد الأقصى للأجهزة'],
    ['guest wi-fi', 'شبكة الضيوف'],
    ['wps', 'اتصال WPS'],
    ['open', 'مفتوحة'],
    ['none', 'بدون'],
    ['auto', 'تلقائي'],
    ['automatic', 'تلقائي'],
    ['manual', 'يدوي'],
    ['only lte', '4G LTE فقط'],
    ['lte only', '4G LTE فقط'],
    ['4g only', '4G فقط'],
    ['3g only', '3G فقط'],
    ['inbox', 'صندوق الوارد'],
    ['outbox', 'صندوق الصادر'],
    ['drafts', 'المسودات'],
    ['send sms', 'إرسال رسالة'],
    ['new message', 'رسالة جديدة'],
    ['recipient', 'المستلم'],
    ['receiver', 'المستلم'],
    ['sender', 'المرسل'],
    ['content', 'المحتوى'],
    ['message', 'الرسالة'],
    ['date', 'التاريخ'],
    ['time', 'الوقت'],
    ['dhcp server', 'خادم DHCP'],
    ['start ip', 'بداية نطاق IP'],
    ['end ip', 'نهاية نطاق IP'],
    ['lease time', 'مدة الإيجار'],
    ['profile name', 'اسم الملف'],
    ['apn', 'نقطة الوصول (APN)'],
    ['authentication', 'المصادقة'],
    ['auth type', 'نوع المصادقة'],
    ['firewall switch', 'تشغيل جدار الحماية'],
    ['ping', 'اختبار Ping'],

    // Common buttons & dialog actions
    ['apply', 'تطبيق'],
    ['save', 'حفظ'],
    ['submit', 'إرسال'],
    ['cancel', 'إلغاء'],
    ['reset', 'إعادة ضبط'],
    ['refresh', 'تحديث'],
    ['reload', 'إعادة تحميل'],
    ['update', 'تحديث'],
    ['delete', 'حذف'],
    ['delete all', 'حذف الكل'],
    ['remove', 'إزالة'],
    ['edit', 'تعديل'],
    ['add', 'إضافة'],
    ['new', 'جديد'],
    ['send', 'إرسال'],
    ['reply', 'رد'],
    ['forward', 'إعادة توجيه'],
    ['clear', 'مسح'],
    ['search', 'بحث'],
    ['scan', 'فحص'],
    ['connect', 'اتصال'],
    ['disconnect', 'قطع الاتصال'],
    ['next', 'التالي'],
    ['previous', 'السابق'],
    ['back', 'رجوع'],
    ['finish', 'إنهاء'],
    ['confirm', 'تأكيد'],
    ['ok', 'موافق'],
    ['close', 'إغلاق'],
    ['yes', 'نعم'],
    ['no', 'لا'],
    ['on', 'تشغيل'],
    ['off', 'إيقاف'],
    ['success', 'تم بنجاح'],
    ['failed', 'فشل'],
    ['loading...', 'جاري التحميل...'],
    ['loading', 'جاري التحميل'],
    ['please wait...', 'يرجى الانتظار...'],
    ['please wait', 'يرجى الانتظار'],
    ['are you sure?', 'هل أنت متأكد؟'],
    ['help', 'مساعدة'],
    ['language', 'اللغة'],
    ['english', 'English'],
    ['english / العربية', 'English / العربية']
  ]);

  const REGEX_PATTERNS = [
    [/^connected\s+devices\s*\((\d+)\)$/i, 'الأجهزة المتصلة ($1)'],
    [/^band\s+(\d+)$/i, 'النطاق Band $1'],
    [/^lte\s+band\s+(\d+)$/i, 'نطاق LTE Band $1'],
    [/^sim\s+card\s+status$/i, 'حالة شريحة SIM'],
    [/^wan\s+ip\s+address$/i, 'عنوان WAN IP'],
    [/^lan\s+ip\s+address$/i, 'عنوان LAN IP'],
    [/^(\d+)\s+days?\s+(\d+)\s+hours?/i, '$1 يوم $2 ساعة']
  ];

  const SKIP_TAGS = new Set(['SCRIPT', 'STYLE', 'NOSCRIPT', 'CODE', 'PRE', 'TEXTAREA']);
  const TECHNICAL_VALUE_RE = /^(?:\d{1,3}(?:\.\d{1,3}){3}(?:\/\d{1,2})?|(?:[0-9a-fA-F]{2}[:-]){5}[0-9a-fA-F]{2}|[-+]?\d+(?:\.\d+)?(?:\s*(?:dBm|dB|Mbps|Kbps|bps|MHz|GHz|KB|MB|GB|TB|%|ms|s))?|\d{4}-\d{2}-\d{2}(?:\s+\d{2}:\d{2}(?::\d{2})?)?|\d{10,})$/i;

  function normalizeDigitsToLatin(str) {
    if (str === null || str === undefined) return '';
    return String(str)
      .replace(/[\u0660-\u0669]/g, (ch) => String(ch.charCodeAt(0) - 0x0660))
      .replace(/[\u06F0-\u06F9]/g, (ch) => String(ch.charCodeAt(0) - 0x06F0));
  }

  function isTechnicalOrProtectedValue(rawText) {
    const trimmed = String(rawText || '').trim();
    if (!trimmed || trimmed.length > 140) return true;
    if (!/[a-zA-Z]/.test(trimmed)) return true;
    if (TECHNICAL_VALUE_RE.test(trimmed)) return true;
    return false;
  }

  function translateTextValue(rawText) {
    if (isTechnicalOrProtectedValue(rawText)) return null;

    const leadingSpace = rawText.match(/^\s*/)?.[0] || '';
    const trailingSpace = rawText.match(/\s*$/)?.[0] || '';
    const core = rawText.trim();

    let suffixColon = '';
    let lookupCore = core;
    if (lookupCore.endsWith(':')) {
      suffixColon = ':';
      lookupCore = lookupCore.slice(0, -1).trim();
    }

    const normalizedKey = lookupCore.toLowerCase().replace(/\s+/g, ' ');
    let translated = PHRASE_MAP.get(normalizedKey);

    if (!translated) {
      for (const [pattern, replacement] of REGEX_PATTERNS) {
        if (pattern.test(lookupCore)) {
          translated = lookupCore.replace(pattern, replacement);
          break;
        }
      }
    }

    if (!translated) return null;

    const finalText = normalizeDigitsToLatin(translated) + suffixColon;
    return leadingSpace + finalText + trailingSpace;
  }

  class RouterPageTranslator {
    constructor(doc) {
      this.doc = doc;
      this.enabled = true;
      this.isMutating = false;
      this.textOriginals = new WeakMap();
      this.observers = new Set();
      this.observedDocs = new WeakSet();
    }

    injectAmiriFontStyle(targetDoc) {
      if (!targetDoc || !targetDoc.head) return;
      if (targetDoc.getElementById('zlt-amiri-font-style')) return;
      const styleEl = targetDoc.createElement('style');
      styleEl.id = 'zlt-amiri-font-style';
      styleEl.textContent = [
        '@font-face { font-family: "AmiriZlt"; src: url("/__zlt_manager__/amiri.ttf") format("truetype"); font-weight: normal; font-style: normal; font-display: swap; }',
        '.zlt-translated-ar { font-family: "AmiriZlt", "Noto Naskh Arabic", "Tahoma", sans-serif !important; }',
        'input, select, textarea { font-variant-numeric: tabular-nums; }'
      ].join('\n');
      targetDoc.head.appendChild(styleEl);
    }

    processDocument(targetDoc) {
      if (!targetDoc || !targetDoc.body) return;
      this.injectAmiriFontStyle(targetDoc);

      this.isMutating = true;
      try {
        const win = targetDoc.defaultView || globalScope;
        const NodeFilterRef = win.NodeFilter || { SHOW_TEXT: 4 };
        const walker = targetDoc.createTreeWalker(targetDoc.body, NodeFilterRef.SHOW_TEXT, null);

        const textNodes = [];
        let node = walker.nextNode();
        while (node) {
          textNodes.push(node);
          node = walker.nextNode();
        }

        for (const textNode of textNodes) {
          const parent = textNode.parentElement;
          if (!parent || SKIP_TAGS.has(parent.tagName)) continue;
          if (parent.isContentEditable) continue;

          if (!this.textOriginals.has(textNode)) {
            this.textOriginals.set(textNode, textNode.nodeValue || '');
          } else if (this.enabled) {
            const currentVal = textNode.nodeValue || '';
            const lastOriginal = this.textOriginals.get(textNode);
            const expectedTranslated = translateTextValue(lastOriginal);
            if (currentVal !== lastOriginal && currentVal !== expectedTranslated) {
              // Underlying router JS dynamically updated this text node
              this.textOriginals.set(textNode, currentVal);
            }
          }

          const orig = this.textOriginals.get(textNode) || '';
          if (this.enabled) {
            const translated = translateTextValue(orig);
            if (translated !== null) {
              if (textNode.nodeValue !== translated) {
                textNode.nodeValue = translated;
              }
              parent.classList.add('zlt-translated-ar');
            }
          } else {
            if (textNode.nodeValue !== orig) {
              textNode.nodeValue = orig;
            }
            parent.classList.remove('zlt-translated-ar');
          }
        }

        // Safely translate button values & input placeholders/titles (never user input values)
        const elems = targetDoc.body.querySelectorAll('input[type="button"], input[type="submit"], input[type="reset"], input[placeholder], button[title], a[title], [aria-label]');
        for (const el of elems) {
          if (el.tagName === 'INPUT' && ['button', 'submit', 'reset'].includes((el.type || '').toLowerCase())) {
            if (!el.hasAttribute('data-zlt-orig-val')) {
              el.setAttribute('data-zlt-orig-val', el.value || '');
            } else if (this.enabled) {
              const origBtn = el.getAttribute('data-zlt-orig-val') || '';
              const trBtn = translateTextValue(origBtn);
              if (el.value !== origBtn && el.value !== trBtn) {
                el.setAttribute('data-zlt-orig-val', el.value || '');
              }
            }
            const origVal = el.getAttribute('data-zlt-orig-val') || '';
            if (this.enabled) {
              const tr = translateTextValue(origVal);
              if (tr !== null) {
                el.value = tr;
                el.classList.add('zlt-translated-ar');
              }
            } else {
              el.value = origVal;
              el.classList.remove('zlt-translated-ar');
            }
          }

          if (el.hasAttribute('placeholder')) {
            if (!el.hasAttribute('data-zlt-orig-ph')) {
              el.setAttribute('data-zlt-orig-ph', el.getAttribute('placeholder') || '');
            }
            const origPh = el.getAttribute('data-zlt-orig-ph') || '';
            if (this.enabled) {
              const trPh = translateTextValue(origPh);
              if (trPh !== null) el.setAttribute('placeholder', trPh);
            } else {
              el.setAttribute('placeholder', origPh);
            }
          }

          if (el.hasAttribute('title')) {
            if (!el.hasAttribute('data-zlt-orig-title')) {
              el.setAttribute('data-zlt-orig-title', el.getAttribute('title') || '');
            }
            const origTitle = el.getAttribute('data-zlt-orig-title') || '';
            if (this.enabled) {
              const trTitle = translateTextValue(origTitle);
              if (trTitle !== null) el.setAttribute('title', trTitle);
            } else {
              el.setAttribute('title', origTitle);
            }
          }
        }

        // Also translate same-origin embedded iframes if used by router firmware
        const iframes = typeof targetDoc.querySelectorAll === 'function'
          ? targetDoc.querySelectorAll('iframe')
          : (typeof targetDoc.body.querySelectorAll === 'function' ? targetDoc.body.querySelectorAll('iframe') : []);
        for (const frame of iframes) {
          try {
            const subDoc = frame.contentDocument;
            if (subDoc && subDoc.body) {
              this.observeDocument(subDoc);
              this.processDocument(subDoc);
            }
          } catch (_crossOrigin) {
          }
        }
      } finally {
        this.isMutating = false;
      }
    }

    observeDocument(targetDoc) {
      if (!targetDoc || !targetDoc.body || this.observedDocs.has(targetDoc)) return;
      const win = targetDoc.defaultView || globalScope;
      if (typeof win.MutationObserver !== 'function') return;

      this.observedDocs.add(targetDoc);
      let timer = null;
      const observer = new win.MutationObserver(() => {
        if (this.isMutating) return;
        if (timer) clearTimeout(timer);
        timer = setTimeout(() => {
          this.processDocument(targetDoc);
        }, 80);
      });
      observer.observe(targetDoc.body, {
        childList: true,
        subtree: true,
        characterData: true
      });
      this.observers.add(observer);
    }

    run(enabled) {
      if (typeof enabled === 'boolean') {
        this.enabled = enabled;
      }
      this.observeDocument(this.doc);
      this.processDocument(this.doc);
    }

    setEnabled(enabled) {
      this.enabled = Boolean(enabled);
      this.processDocument(this.doc);
    }
  }

  if (typeof globalScope !== 'undefined' && globalScope.document) {
    if (!globalScope.__zltTranslator) {
      globalScope.__zltTranslator = new RouterPageTranslator(globalScope.document);
    }
    const desired = typeof globalScope.__zltDesiredArabic === 'boolean' ? globalScope.__zltDesiredArabic : true;
    globalScope.__zltTranslator.run(desired);
  }

  if (typeof module !== 'undefined' && module.exports) {
    module.exports = {
      RouterPageTranslator,
      translateTextValue,
      normalizeDigitsToLatin,
      isTechnicalOrProtectedValue
    };
  }
})(typeof window !== 'undefined' ? window : globalThis);
