(function (globalScope) {
  'use strict';

  // Comprehensive dictionary tailored to ZLT S25 / Tozed (V3T/512M) and standard LTE CPE routers
  const PHRASE_MAP = new Map([
    // Top navigation, tabs, and sections
    ['home', 'الرئيسية'],
    ['overview', 'نظرة عامة'],
    ['dashboard', 'لوحة التحكم'],
    ['status', 'الحالة'],
    ['quick settings', 'الإعدادات السريعة'],
    ['quick setup', 'الإعداد السريع'],
    ['setup wizard', 'معالج الإعداد'],
    ['wizard', 'معالج الإعداد'],
    ['device settings', 'إعدادات الجهاز'],
    ['device info', 'معلومات الجهاز'],
    ['device information', 'معلومات الجهاز'],
    ['system info', 'معلومات النظام'],
    ['system information', 'معلومات النظام'],
    ['network info', 'معلومات الشبكة'],
    ['network information', 'معلومات الشبكة'],
    ['internet settings', 'إعدادات الإنترنت'],
    ['internet information', 'معلومات الإنترنت'],
    ['internet traffic', 'حركة الإنترنت'],
    ['internet traffic statistics', 'إحصائيات حركة الإنترنت'],
    ['traffic statistics', 'إحصائيات حركة البيانات'],
    ['flow statistics', 'إحصائيات البيانات'],
    ['data statistics', 'إحصائيات البيانات'],
    ['network settings', 'إعدادات الشبكة'],
    ['mobile network', 'شبكة الجوال'],
    ['mobile data', 'بيانات الجوال'],
    ['cellular settings', 'إعدادات الشبكة الخلوية'],
    ['wan settings', 'إعدادات WAN'],
    ['wan info', 'معلومات WAN'],
    ['wan information', 'معلومات WAN'],
    ['wan ip information', 'معلومات WAN IP'],
    ['lan settings', 'إعدادات الشبكة المحلية (LAN)'],
    ['lan info', 'معلومات LAN'],
    ['lan information', 'معلومات LAN'],
    ['wi-fi settings', 'إعدادات الواي فاي'],
    ['wifi settings', 'إعدادات الواي فاي'],
    ['wlan settings', 'إعدادات الشبكة اللاسلكية'],
    ['wireless settings', 'الإعدادات اللاسلكية'],
    ['wireless security', 'الأمان اللاسلكي'],
    ['wireless name', 'اسم الشبكة اللاسلكية'],
    ['internet connection', 'اتصال الإنترنت'],
    ['basic settings', 'الإعدادات الأساسية'],
    ['advanced settings', 'الإعدادات المتقدمة'],
    ['advance settings', 'الإعدادات المتقدمة'],
    ['system settings', 'إعدادات النظام'],
    ['router settings', 'إعدادات الراوتر'],
    ['general settings', 'الإعدادات العامة'],
    ['lte information', 'معلومات LTE'],
    ['lte signal', 'إشارة LTE'],
    ['lte signal information', 'معلومات إشارة LTE'],
    ['signal information', 'معلومات الإشارة'],
    ['signal info', 'معلومات الإشارة'],
    ['statistics', 'الإحصائيات'],
    ['diagnostics', 'التشخيص'],
    ['diagnostic', 'التشخيص'],
    ['administration', 'الإدارة'],
    ['management', 'الإدارة'],
    ['maintenance', 'الصيانة'],
    ['tools', 'الأدوات'],
    ['firewall', 'جدار الحماية'],
    ['firewall settings', 'إعدادات جدار الحماية'],
    ['security', 'الأمان'],
    ['security settings', 'إعدادات الأمان'],
    ['sms', 'الرسائل القصيرة (SMS)'],
    ['sms settings', 'إعدادات الرسائل'],
    ['sim sms', 'رسائل الشريحة'],
    ['device sms', 'رسائل الجهاز'],
    ['messages', 'الرسائل'],
    ['phonebook', 'دفتر الهاتف'],
    ['contacts', 'جهات الاتصال'],
    ['ussd', 'خدمات USSD'],
    ['ussd service', 'خدمة USSD'],
    ['connected devices', 'الأجهزة المتصلة'],
    ['attached devices', 'الأجهزة المتصلة'],
    ['device list', 'قائمة الأجهزة'],
    ['client list', 'قائمة الأجهزة المتصلة'],
    ['online devices', 'الأجهزة النشطة'],
    ['online users', 'المستخدمون النشطون'],
    ['offline devices', 'الأجهزة غير المتصلة'],
    ['blocked devices', 'الأجهزة المحظورة'],
    ['apn settings', 'إعدادات نقطة الوصول (APN)'],
    ['apn management', 'إدارة نقاط الوصول'],
    ['apn list', 'قائمة نقاط الوصول'],
    ['apn configuration', 'إعداد نقطة الوصول'],
    ['sim management', 'إدارة شريحة SIM'],
    ['sim settings', 'إعدادات شريحة SIM'],
    ['pin management', 'إدارة رمز PIN'],
    ['pin settings', 'إعدادات رمز PIN'],
    ['band lock', 'تثبيت التردد'],
    ['band selection', 'اختيار النطاق'],
    ['frequency lock', 'تثبيت التردد'],
    ['cell lock', 'تثبيت الخلية'],
    ['pci lock', 'تثبيت PCI'],
    ['network mode', 'وضع الشبكة'],
    ['preferred network', 'الشبكة المفضلة'],
    ['preferred network mode', 'وضع الشبكة المفضل'],
    ['network selection', 'اختيار الشبكة'],
    ['network search', 'البحث عن الشبكات'],
    ['dial-up', 'الاتصال الهاتفي'],
    ['dial up', 'الاتصال'],
    ['dial settings', 'إعدادات الاتصال'],
    ['connection settings', 'إعدادات الاتصال'],
    ['dhcp settings', 'إعدادات DHCP'],
    ['dhcp server', 'خادم DHCP'],
    ['dhcp reservation', 'حجز عناوين DHCP'],
    ['static lease', 'العناوين الثابتة'],
    ['arp binding', 'ربط ARP'],
    ['port forwarding', 'توجيه المنافذ'],
    ['port mapping', 'ربط المنافذ'],
    ['virtual server', 'الخادم الافتراضي'],
    ['mac filter', 'تصفية MAC'],
    ['mac filtering', 'تصفية MAC'],
    ['ip filter', 'تصفية IP'],
    ['ip filtering', 'تصفية IP'],
    ['port filter', 'تصفية المنافذ'],
    ['port filtering', 'تصفية المنافذ'],
    ['url filter', 'تصفية الروابط'],
    ['url filtering', 'تصفية الروابط'],
    ['parental control', 'الرقابة الأبوية'],
    ['parent control', 'الرقابة الأبوية'],
    ['access control', 'التحكم بالوصول'],
    ['dmz', 'منطقة DMZ'],
    ['dmz settings', 'إعدادات DMZ'],
    ['upnp', 'خدمة UPnP'],
    ['upnp settings', 'إعدادات UPnP'],
    ['alg', 'بوابات التطبيقات (ALG)'],
    ['ddns', 'نظام DDNS'],
    ['vpn', 'شبكة VPN'],
    ['vpn settings', 'إعدادات VPN'],
    ['static routing', 'التوجيه الثابت'],
    ['routing', 'التوجيه'],
    ['tr-069', 'إدارة TR-069'],
    ['tr069', 'إدارة TR-069'],
    ['cwmp', 'إدارة CWMP'],
    ['remote management', 'الإدارة عن بُعد'],
    ['remote access', 'الوصول عن بُعد'],
    ['firmware upgrade', 'تحديث البرنامج الثابت'],
    ['software upgrade', 'تحديث النظام'],
    ['local upgrade', 'تحديث محلي'],
    ['online upgrade', 'تحديث عبر الإنترنت'],
    ['check for updates', 'التحقق من التحديثات'],
    ['check update', 'التحقق من التحديث'],
    ['backup & restore', 'النسخ الاحتياطي والاستعادة'],
    ['backup and restore', 'النسخ الاحتياطي والاستعادة'],
    ['config backup', 'نسخ الإعدادات احتياطياً'],
    ['export config', 'تصدير الإعدادات'],
    ['import config', 'استيراد الإعدادات'],
    ['export configuration', 'تصدير الإعدادات'],
    ['import configuration', 'استيراد الإعدادات'],
    ['restore factory defaults', 'استعادة إعدادات المصنع'],
    ['restore factory', 'استعادة إعدادات المصنع'],
    ['restore defaults', 'استعادة الإعدادات الافتراضية'],
    ['factory reset', 'إعادة ضبط المصنع'],
    ['reboot', 'إعادة التشغيل'],
    ['reboot device', 'إعادة تشغيل الجهاز'],
    ['restart', 'إعادة التشغيل'],
    ['restart router', 'إعادة تشغيل الراوتر'],
    ['auto reboot', 'إعادة التشغيل التلقائي'],
    ['schedule reboot', 'جدولة إعادة التشغيل'],
    ['scheduled reboot', 'إعادة التشغيل المجدولة'],
    ['change password', 'تغيير كلمة المرور'],
    ['modify password', 'تعديل كلمة المرور'],
    ['change username', 'تغيير اسم المستخدم'],
    ['account management', 'إدارة الحساب'],
    ['account settings', 'إعدادات الحساب'],
    ['time settings', 'إعدادات الوقت'],
    ['time & date', 'الوقت والتاريخ'],
    ['date & time', 'التاريخ والوقت'],
    ['language settings', 'إعدادات اللغة'],
    ['system log', 'سجل النظام'],
    ['log settings', 'إعدادات السجل'],
    ['led control', 'التحكم بالمؤشرات الضوئية'],
    ['led switch', 'مفتاح الإضاءة'],
    ['at command', 'أوامر AT'],

    // Login & authentication
    ['login', 'تسجيل الدخول'],
    ['log in', 'تسجيل الدخول'],
    ['sign in', 'تسجيل الدخول'],
    ['please login', 'يرجى تسجيل الدخول'],
    ['please log in', 'يرجى تسجيل الدخول'],
    ['user login', 'دخول المستخدم'],
    ['admin login', 'دخول المسؤول'],
    ['router login', 'تسجيل الدخول للراوتر'],
    ['logout', 'تسجيل الخروج'],
    ['log out', 'تسجيل الخروج'],
    ['sign out', 'تسجيل الخروج'],
    ['username', 'اسم المستخدم'],
    ['user name', 'اسم المستخدم'],
    ['account', 'الحساب'],
    ['password', 'كلمة المرور'],
    ['login password', 'كلمة مرور الدخول'],
    ['admin password', 'كلمة مرور المسؤول'],
    ['default password', 'كلمة المرور الافتراضية'],
    ['enter password', 'أدخل كلمة المرور'],
    ['please enter password', 'يرجى إدخال كلمة المرور'],
    ['please enter your password', 'يرجى إدخال كلمة المرور'],
    ['please enter username', 'يرجى إدخال اسم المستخدم'],
    ['current password', 'كلمة المرور الحالية'],
    ['old password', 'كلمة المرور القديمة'],
    ['new password', 'كلمة المرور الجديدة'],
    ['confirm password', 'تأكيد كلمة المرور'],
    ['confirm new password', 'تأكيد كلمة المرور الجديدة'],
    ['remember password', 'تذكر كلمة المرور'],
    ['remember me', 'تذكرني'],
    ['show password', 'إظهار كلمة المرور'],
    ['hide password', 'إخفاء كلمة المرور'],
    ['auto login', 'دخول تلقائي'],
    ['verification code', 'رمز التحقق'],
    ['verify code', 'رمز التحقق'],
    ['captcha', 'رمز التحقق'],
    ['incorrect password', 'كلمة المرور غير صحيحة'],
    ['wrong password', 'كلمة المرور خاطئة'],
    ['invalid password', 'كلمة المرور غير صالحة'],
    ['incorrect username or password', 'اسم المستخدم أو كلمة المرور غير صحيحة'],
    ['login failed', 'فشل تسجيل الدخول'],
    ['too many login attempts', 'محاولات دخول كثيرة جداً'],
    ['session expired', 'انتهت الجلسة'],
    ['session timeout', 'انتهت مهلة الجلسة'],
    ['another user is logged in', 'يوجد مستخدم آخر مسجل الدخول حالياً'],
    ['only one user can login', 'يمكن لمستخدم واحد فقط تسجيل الدخول'],
    ['change default password', 'تغيير كلمة المرور الافتراضية'],
    ['welcome', 'مرحباً بكم'],
    ['welcome to', 'مرحباً بكم في'],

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
    ['data roaming', 'تجوال البيانات'],
    ['roam switch', 'مفتاح التجوال'],
    ['enabled', 'مفعّل'],
    ['disabled', 'معطّل'],
    ['enable', 'تفعيل'],
    ['disable', 'تعطيل'],
    ['active', 'نشط'],
    ['inactive', 'غير نشط'],
    ['normal', 'طبيعي'],
    ['abnormal', 'غير طبيعي'],
    ['inserted', 'مُدرجة'],
    ['not inserted', 'غير مُدرجة'],
    ['no sim', 'لا توجد شريحة SIM'],
    ['no sim card', 'لا توجد شريحة SIM'],
    ['sim card', 'بطاقة SIM'],
    ['sim status', 'حالة شريحة SIM'],
    ['sim card status', 'حالة شريحة SIM'],
    ['pin required', 'مطلوب رمز PIN'],
    ['puk required', 'مطلوب رمز PUK'],
    ['pin locked', 'رمز PIN مقفل'],
    ['puk locked', 'رمز PUK مقفل'],
    ['pin code', 'رمز PIN'],
    ['puk code', 'رمز PUK'],
    ['remaining attempts', 'المحاولات المتبقية'],
    ['ipv4', 'IPv4'],
    ['ipv6', 'IPv6'],
    ['ipv4 status', 'حالة IPv4'],
    ['ipv6 status', 'حالة IPv6'],
    ['ipv4 information', 'معلومات IPv4'],
    ['ipv6 information', 'معلومات IPv6'],
    ['ipv4 address', 'عنوان IPv4'],
    ['ipv6 address', 'عنوان IPv6'],
    ['wan ip', 'عنوان WAN IP'],
    ['wan ip address', 'عنوان WAN IP'],
    ['wan ipv4 address', 'عنوان WAN IPv4'],
    ['wan ipv6 address', 'عنوان WAN IPv6'],
    ['wan mac', 'عنوان WAN MAC'],
    ['wan mac address', 'عنوان WAN MAC'],
    ['lan ip', 'عنوان LAN IP'],
    ['lan ip address', 'عنوان LAN IP'],
    ['lan mac', 'عنوان LAN MAC'],
    ['lan mac address', 'عنوان LAN MAC'],
    ['ip address', 'عنوان IP'],
    ['mac address', 'عنوان MAC'],
    ['physical address', 'العنوان الفيزيائي (MAC)'],
    ['gateway', 'البوابة الافتراضية'],
    ['gateway address', 'عنوان البوابة'],
    ['default gateway', 'البوابة الافتراضية'],
    ['subnet mask', 'قناع الشبكة'],
    ['netmask', 'قناع الشبكة'],
    ['primary dns', 'DNS الأساسي'],
    ['secondary dns', 'DNS الثانوي'],
    ['dns server', 'خادم DNS'],
    ['preferred dns', 'DNS المفضل'],
    ['alternate dns', 'DNS البديل'],
    ['signal strength', 'قوة الإشارة'],
    ['signal quality', 'جودة الإشارة'],
    ['signal level', 'مستوى الإشارة'],
    ['signal', 'الإشارة'],
    ['network type', 'نوع الشبكة'],
    ['access technology', 'تقنية الوصول'],
    ['operator', 'المشغّل'],
    ['operator name', 'اسم المشغّل'],
    ['network name', 'اسم الشبكة'],
    ['carrier', 'المشغّل'],
    ['band', 'النطاق'],
    ['work band', 'النطاق العامل'],
    ['working band', 'النطاق العامل'],
    ['current band', 'النطاق الحالي'],
    ['frequency band', 'نطاق التردد'],
    ['frequency', 'التردد'],
    ['cell id', 'معرّف الخلية (Cell ID)'],
    ['serving cell', 'الخلية الخادمة'],
    ['antenna', 'الهوائي'],
    ['antenna status', 'حالة الهوائي'],
    ['antenna mode', 'وضع الهوائي'],
    ['antenna settings', 'إعدادات الهوائي'],
    ['external antenna', 'هوائي خارجي'],
    ['internal antenna', 'هوائي داخلي'],
    ['auto antenna', 'هوائي تلقائي'],
    ['external', 'خارجي'],
    ['internal', 'داخلي'],
    ['upload', 'الرفع'],
    ['download', 'التحميل'],
    ['uplink', 'الرفع'],
    ['downlink', 'التحميل'],
    ['up speed', 'سرعة الرفع'],
    ['down speed', 'سرعة التحميل'],
    ['upload speed', 'سرعة الرفع'],
    ['download speed', 'سرعة التحميل'],
    ['upload rate', 'معدل الرفع'],
    ['download rate', 'معدل التحميل'],
    ['current speed', 'السرعة الحالية'],
    ['current upload', 'الرفع الحالي'],
    ['current download', 'التحميل الحالي'],
    ['total upload', 'إجمالي الرفع'],
    ['total download', 'إجمالي التحميل'],
    ['data usage', 'استهلاك البيانات'],
    ['data plan', 'خطة البيانات'],
    ['data limit', 'حد البيانات'],
    ['total traffic', 'إجمالي البيانات'],
    ['daily traffic', 'الاستهلاك اليومي'],
    ['monthly traffic', 'الاستهلاك الشهري'],
    ['used traffic', 'البيانات المستخدمة'],
    ['remaining traffic', 'البيانات المتبقية'],
    ['clear statistics', 'مسح الإحصائيات'],
    ['clear flow', 'تصفير عداد البيانات'],
    ['received', 'المستلمة'],
    ['sent', 'المرسلة'],
    ['rx bytes', 'البيانات المستلمة'],
    ['tx bytes', 'البيانات المرسلة'],
    ['duration', 'المدة'],
    ['connected time', 'مدة الاتصال'],
    ['connection time', 'وقت الاتصال'],
    ['online time', 'وقت الاتصال'],
    ['uptime', 'مدة التشغيل'],
    ['run time', 'وقت التشغيل'],
    ['running time', 'وقت التشغيل'],
    ['device name', 'اسم الجهاز'],
    ['host name', 'اسم المضيف'],
    ['hostname', 'اسم المضيف'],
    ['platform version', 'إصدار المنصة'],
    ['software version', 'إصدار البرنامج'],
    ['hardware version', 'إصدار العتاد'],
    ['firmware version', 'إصدار الفيرموير'],
    ['modem version', 'إصدار المودم'],
    ['build time', 'تاريخ البناء'],
    ['compile time', 'تاريخ البناء'],
    ['model', 'الموديل'],
    ['device model', 'موديل الجهاز'],
    ['product model', 'موديل المنتج'],
    ['serial number', 'الرقم التسلسلي'],
    ['work mode', 'وضع العمل'],
    ['router mode', 'وضع الراوتر'],
    ['bridge mode', 'وضع الجسر (Bridge)'],

    // Wi-Fi, SMS, DHCP, Firewall fields
    ['wi-fi', 'الواي فاي'],
    ['wifi', 'الواي فاي'],
    ['wlan', 'الشبكة اللاسلكية'],
    ['2.4g wi-fi', 'واي فاي 2.4G'],
    ['5g wi-fi', 'واي فاي 5G'],
    ['2.4g wifi', 'واي فاي 2.4G'],
    ['5g wifi', 'واي فاي 5G'],
    ['2.4g wireless', 'لاسلكي 2.4G'],
    ['5g wireless', 'لاسلكي 5G'],
    ['wi-fi switch', 'تشغيل الواي فاي'],
    ['wifi switch', 'تشغيل الواي فاي'],
    ['wireless switch', 'تشغيل اللاسلكي'],
    ['wi-fi name', 'اسم شبكة الواي فاي'],
    ['wifi name', 'اسم شبكة الواي فاي'],
    ['wi-fi password', 'كلمة مرور الواي فاي'],
    ['wifi password', 'كلمة مرور الواي فاي'],
    ['wireless password', 'كلمة مرور اللاسلكي'],
    ['ssid', 'اسم الشبكة (SSID)'],
    ['network name (ssid)', 'اسم الشبكة (SSID)'],
    ['broadcast ssid', 'بث اسم الشبكة'],
    ['hide ssid', 'إخفاء اسم الشبكة'],
    ['ssid broadcast', 'بث اسم الشبكة'],
    ['security mode', 'وضع الأمان'],
    ['security type', 'نوع الأمان'],
    ['encryption', 'التشفير'],
    ['encryption type', 'نوع التشفير'],
    ['encryption algorithm', 'خوارزمية التشفير'],
    ['channel', 'القناة'],
    ['wireless channel', 'القناة اللاسلكية'],
    ['bandwidth', 'عرض النطاق'],
    ['channel bandwidth', 'عرض القناة'],
    ['channel width', 'عرض القناة'],
    ['tx power', 'طاقة الإرسال'],
    ['transmit power', 'طاقة الإرسال'],
    ['max clients', 'الحد الأقصى للأجهزة'],
    ['max access number', 'الحد الأقصى للمتصلين'],
    ['max stations', 'الحد الأقصى للأجهزة'],
    ['guest wi-fi', 'شبكة الضيوف'],
    ['guest wifi', 'شبكة الضيوف'],
    ['guest network', 'شبكة الضيوف'],
    ['wi-fi schedule', 'جدولة الواي فاي'],
    ['wifi schedule', 'جدولة الواي فاي'],
    ['wps', 'اتصال WPS'],
    ['wps settings', 'إعدادات WPS'],
    ['enable wps', 'تفعيل WPS'],
    ['ap isolation', 'عزل المتصلين'],
    ['open', 'مفتوحة'],
    ['none', 'بدون'],
    ['auto', 'تلقائي'],
    ['automatic', 'تلقائي'],
    ['manual', 'يدوي'],
    ['only lte', '4G LTE فقط'],
    ['lte only', '4G LTE فقط'],
    ['4g only', '4G فقط'],
    ['3g only', '3G فقط'],
    ['2g only', '2G فقط'],
    ['4g/3g/2g auto', 'تلقائي 4G/3G/2G'],
    ['4g/3g auto', 'تلقائي 4G/3G'],
    ['auto connect', 'اتصال تلقائي'],
    ['manual connect', 'اتصال يدوي'],
    ['auto dial', 'اتصال تلقائي'],
    ['manual dial', 'اتصال يدوي'],
    ['connection mode', 'وضع الاتصال'],
    ['connection type', 'نوع الاتصال'],
    ['inbox', 'صندوق الوارد'],
    ['outbox', 'صندوق الصادر'],
    ['drafts', 'المسودات'],
    ['draft', 'مسودة'],
    ['send sms', 'إرسال رسالة'],
    ['send message', 'إرسال رسالة'],
    ['new sms', 'رسالة جديدة'],
    ['new message', 'رسالة جديدة'],
    ['recipient', 'المستلم'],
    ['recipients', 'المستلمون'],
    ['receiver', 'المستلم'],
    ['sender', 'المرسل'],
    ['phone number', 'رقم الهاتف'],
    ['content', 'المحتوى'],
    ['message content', 'محتوى الرسالة'],
    ['message', 'الرسالة'],
    ['sms center', 'مركز الرسائل (SMSC)'],
    ['storage status', 'حالة التخزين'],
    ['capacity', 'السعة'],
    ['unread', 'غير مقروءة'],
    ['read', 'مقروءة'],
    ['delivered', 'تم التسليم'],
    ['date', 'التاريخ'],
    ['time', 'الوقت'],
    ['send time', 'وقت الإرسال'],
    ['receive time', 'وقت الاستلام'],
    ['start ip', 'بداية نطاق IP'],
    ['start ip address', 'بداية نطاق IP'],
    ['end ip', 'نهاية نطاق IP'],
    ['end ip address', 'نهاية نطاق IP'],
    ['ip pool', 'نطاق عناوين IP'],
    ['ip address pool', 'نطاق عناوين IP'],
    ['lease time', 'مدة الإيجار'],
    ['profile name', 'اسم الملف'],
    ['current profile', 'الملف الحالي'],
    ['new profile', 'ملف جديد'],
    ['set as default', 'تعيين كافتراضي'],
    ['set default', 'تعيين كافتراضي'],
    ['apn', 'نقطة الوصول (APN)'],
    ['dial number', 'رقم الاتصال'],
    ['pdp type', 'نوع PDP'],
    ['authentication', 'المصادقة'],
    ['auth type', 'نوع المصادقة'],
    ['firewall switch', 'تشغيل جدار الحماية'],
    ['enable firewall', 'تفعيل جدار الحماية'],
    ['ping from wan', 'السماح بـ Ping من WAN'],
    ['web port', 'منفذ الإدارة'],
    ['web management port', 'منفذ إدارة الويب'],
    ['protocol', 'البروتوكول'],
    ['external port', 'المنفذ الخارجي'],
    ['internal port', 'المنفذ الداخلي'],
    ['wan port', 'منفذ WAN'],
    ['lan port', 'منفذ LAN'],
    ['local ip', 'عنوان IP المحلي'],
    ['source ip', 'عنوان IP المصدر'],
    ['destination ip', 'عنوان IP الوجهة'],
    ['filter mode', 'وضع التصفية'],
    ['whitelist', 'القائمة البيضاء'],
    ['blacklist', 'القائمة السوداء'],
    ['allow', 'سماح'],
    ['deny', 'رفض'],
    ['block', 'حظر'],
    ['unblock', 'إلغاء الحظر'],
    ['ping', 'اختبار Ping'],
    ['ping test', 'اختبار Ping'],
    ['traceroute', 'تتبع المسار'],
    ['target host', 'العنوان المستهدف'],
    ['time zone', 'المنطقة الزمنية'],
    ['ntp server', 'خادم الوقت NTP'],
    ['system time', 'وقت النظام'],
    ['current time', 'الوقت الحالي'],
    ['sync with ntp', 'مزامنة مع خادم NTP'],
    ['daylight saving', 'التوقيت الصيفي'],

    // Common buttons, states & dialog actions
    ['apply', 'تطبيق'],
    ['save', 'حفظ'],
    ['save & apply', 'حفظ وتطبيق'],
    ['save and apply', 'حفظ وتطبيق'],
    ['submit', 'إرسال'],
    ['cancel', 'إلغاء'],
    ['reset', 'إعادة ضبط'],
    ['refresh', 'تحديث'],
    ['reload', 'إعادة تحميل'],
    ['update', 'تحديث'],
    ['delete', 'حذف'],
    ['delete all', 'حذف الكل'],
    ['delete selected', 'حذف المحدد'],
    ['remove', 'إزالة'],
    ['edit', 'تعديل'],
    ['modify', 'تعديل'],
    ['add', 'إضافة'],
    ['new', 'جديد'],
    ['create', 'إنشاء'],
    ['send', 'إرسال'],
    ['reply', 'رد'],
    ['forward', 'إعادة توجيه'],
    ['clear', 'مسح'],
    ['clear all', 'مسح الكل'],
    ['search', 'بحث'],
    ['scan', 'فحص'],
    ['detect', 'كشف'],
    ['connect', 'اتصال'],
    ['disconnect', 'قطع الاتصال'],
    ['next', 'التالي'],
    ['previous', 'السابق'],
    ['prev', 'السابق'],
    ['back', 'رجوع'],
    ['finish', 'إنهاء'],
    ['done', 'تم'],
    ['skip', 'تخطي'],
    ['confirm', 'تأكيد'],
    ['ok', 'موافق'],
    ['close', 'إغلاق'],
    ['yes', 'نعم'],
    ['no', 'لا'],
    ['on', 'تشغيل'],
    ['off', 'إيقاف'],
    ['start', 'بدء'],
    ['stop', 'إيقاف'],
    ['test', 'اختبار'],
    ['select', 'اختيار'],
    ['please select', 'يرجى الاختيار'],
    ['select all', 'تحديد الكل'],
    ['deselect all', 'إلغاء تحديد الكل'],
    ['choose file', 'اختر ملفاً'],
    ['select file', 'اختر ملفاً'],
    ['browse', 'استعراض'],
    ['no file chosen', 'لم يتم اختيار ملف'],
    ['import', 'استيراد'],
    ['export', 'تصدير'],
    ['backup', 'نسخ احتياطي'],
    ['restore', 'استعادة'],
    ['upgrade', 'ترقية'],
    ['copy', 'نسخ'],
    ['view', 'عرض'],
    ['show', 'إظهار'],
    ['hide', 'إخفاء'],
    ['details', 'التفاصيل'],
    ['more', 'المزيد'],
    ['less', 'أقل'],
    ['all', 'الكل'],
    ['other', 'أخرى'],
    ['custom', 'مخصص'],
    ['default', 'افتراضي'],
    ['optional', 'اختياري'],
    ['required', 'مطلوب'],
    ['success', 'تم بنجاح'],
    ['succeed', 'تم بنجاح'],
    ['succeeded', 'تم بنجاح'],
    ['operation succeeded', 'تمت العملية بنجاح'],
    ['setting succeeded', 'تم حفظ الإعداد بنجاح'],
    ['saved successfully', 'تم الحفظ بنجاح'],
    ['failed', 'فشل'],
    ['failure', 'فشل'],
    ['operation failed', 'فشلت العملية'],
    ['setting failed', 'فشل حفظ الإعداد'],
    ['error', 'خطأ'],
    ['warning', 'تحذير'],
    ['note', 'ملاحظة'],
    ['notes', 'ملاحظات'],
    ['tip', 'تلميح'],
    ['tips', 'نصائح'],
    ['prompt', 'تنبيه'],
    ['notice', 'تنبيه'],
    ['info', 'معلومات'],
    ['loading...', 'جاري التحميل...'],
    ['loading', 'جاري التحميل'],
    ['please wait...', 'يرجى الانتظار...'],
    ['please wait', 'يرجى الانتظار'],
    ['restarting, please wait...', 'جاري إعادة التشغيل، يرجى الانتظار...'],
    ['do not power off', 'لا تقم بإطفاء الجهاز'],
    ['are you sure?', 'هل أنت متأكد؟'],
    ['cannot be empty', 'لا يمكن أن يكون فارغاً'],
    ['invalid parameter', 'معامل غير صالح'],
    ['format error', 'خطأ في الصيغة'],
    ['help', 'مساعدة'],
    ['language', 'اللغة'],
    ['status:', 'الحالة:'],
    ['action', 'الإجراء'],
    ['operation', 'العملية'],
    ['name', 'الاسم'],
    ['type', 'النوع'],
    ['mode', 'الوضع'],
    ['state', 'الحالة'],
    ['description', 'الوصف'],
    ['remark', 'ملاحظة'],
    ['comment', 'تعليق'],
    ['version', 'الإصدار'],
    ['unknown', 'غير معروف'],
    ['wired', 'سلكي'],
    ['cable', 'سلكي'],
    ['wireless', 'لاسلكي'],
    ['hours', 'ساعات'],
    ['hour', 'ساعة'],
    ['minutes', 'دقائق'],
    ['minute', 'دقيقة'],
    ['seconds', 'ثوانٍ'],
    ['second', 'ثانية'],
    ['days', 'أيام'],
    ['day', 'يوم']
  ]);

  // Single-word vocabulary for smart multi-word fallback when full phrase is unseen
  const WORD_MAP = new Map([
    ['home', 'الرئيسية'],
    ['status', 'الحالة'],
    ['settings', 'إعدادات'],
    ['setting', 'إعداد'],
    ['configuration', 'إعداد'],
    ['config', 'إعدادات'],
    ['setup', 'إعداد'],
    ['quick', 'السريعة'],
    ['basic', 'الأساسية'],
    ['advanced', 'المتقدمة'],
    ['advance', 'المتقدمة'],
    ['system', 'النظام'],
    ['device', 'الجهاز'],
    ['devices', 'الأجهزة'],
    ['router', 'الراوتر'],
    ['modem', 'المودم'],
    ['network', 'الشبكة'],
    ['networks', 'الشبكات'],
    ['mobile', 'الجوال'],
    ['internet', 'الإنترنت'],
    ['wireless', 'اللاسلكي'],
    ['wired', 'السلكي'],
    ['local', 'المحلية'],
    ['remote', 'البعيد'],
    ['global', 'العامة'],
    ['general', 'العامة'],
    ['main', 'الرئيسية'],
    ['primary', 'الأساسي'],
    ['secondary', 'الثانوي'],
    ['preferred', 'المفضل'],
    ['alternate', 'البديل'],
    ['default', 'الافتراضي'],
    ['custom', 'المخصص'],
    ['manual', 'يدوي'],
    ['auto', 'تلقائي'],
    ['automatic', 'تلقائي'],
    ['information', 'معلومات'],
    ['info', 'معلومات'],
    ['details', 'تفاصيل'],
    ['statistics', 'إحصائيات'],
    ['traffic', 'حركة البيانات'],
    ['flow', 'تدفق البيانات'],
    ['data', 'البيانات'],
    ['usage', 'الاستهلاك'],
    ['plan', 'الخطة'],
    ['limit', 'الحد'],
    ['speed', 'السرعة'],
    ['rate', 'المعدل'],
    ['current', 'الحالي'],
    ['total', 'إجمالي'],
    ['daily', 'اليومي'],
    ['monthly', 'الشهري'],
    ['used', 'المستخدم'],
    ['remaining', 'المتبقي'],
    ['free', 'المتاح'],
    ['upload', 'الرفع'],
    ['download', 'التحميل'],
    ['uplink', 'الرفع'],
    ['downlink', 'التحميل'],
    ['sent', 'المرسل'],
    ['received', 'المستلم'],
    ['signal', 'الإشارة'],
    ['strength', 'قوة'],
    ['quality', 'جودة'],
    ['level', 'مستوى'],
    ['antenna', 'الهوائي'],
    ['external', 'خارجي'],
    ['internal', 'داخلي'],
    ['band', 'النطاق'],
    ['bands', 'النطاقات'],
    ['frequency', 'التردد'],
    ['channel', 'القناة'],
    ['bandwidth', 'عرض النطاق'],
    ['width', 'العرض'],
    ['mode', 'الوضع'],
    ['work', 'العمل'],
    ['working', 'العمل'],
    ['type', 'النوع'],
    ['name', 'اسم'],
    ['address', 'عنوان'],
    ['port', 'منفذ'],
    ['ports', 'المنافذ'],
    ['server', 'خادم'],
    ['client', 'عميل'],
    ['clients', 'الأجهزة'],
    ['host', 'المضيف'],
    ['hostname', 'اسم المضيف'],
    ['domain', 'النطاق'],
    ['gateway', 'البوابة'],
    ['subnet', 'الشبكة الفرعية'],
    ['mask', 'القناع'],
    ['pool', 'النطاق'],
    ['start', 'بداية'],
    ['end', 'نهاية'],
    ['range', 'النطاق'],
    ['lease', 'الإيجار'],
    ['duration', 'المدة'],
    ['time', 'الوقت'],
    ['date', 'التاريخ'],
    ['zone', 'المنطقة'],
    ['uptime', 'مدة التشغيل'],
    ['version', 'إصدار'],
    ['platform', 'المنصة'],
    ['software', 'البرنامج'],
    ['hardware', 'العتاد'],
    ['firmware', 'الفيرموير'],
    ['build', 'البناء'],
    ['model', 'الموديل'],
    ['serial', 'التسلسلي'],
    ['number', 'رقم'],
    ['code', 'رمز'],
    ['profile', 'الملف'],
    ['list', 'قائمة'],
    ['table', 'جدول'],
    ['rule', 'قاعدة'],
    ['rules', 'القواعد'],
    ['policy', 'السياسة'],
    ['filter', 'تصفية'],
    ['filtering', 'تصفية'],
    ['forwarding', 'توجيه'],
    ['mapping', 'ربط'],
    ['binding', 'ربط'],
    ['reservation', 'حجز'],
    ['routing', 'التوجيه'],
    ['static', 'ثابت'],
    ['dynamic', 'ديناميكي'],
    ['security', 'الأمان'],
    ['encryption', 'التشفير'],
    ['authentication', 'المصادقة'],
    ['auth', 'المصادقة'],
    ['firewall', 'جدار الحماية'],
    ['protection', 'الحماية'],
    ['access', 'الوصول'],
    ['control', 'التحكم'],
    ['management', 'الإدارة'],
    ['administration', 'الإدارة'],
    ['maintenance', 'الصيانة'],
    ['diagnostics', 'التشخيص'],
    ['diagnostic', 'التشخيص'],
    ['account', 'الحساب'],
    ['user', 'المستخدم'],
    ['users', 'المستخدمون'],
    ['admin', 'المسؤول'],
    ['username', 'اسم المستخدم'],
    ['password', 'كلمة المرور'],
    ['login', 'تسجيل الدخول'],
    ['logout', 'تسجيل الخروج'],
    ['verify', 'التحقق'],
    ['verification', 'التحقق'],
    ['remember', 'تذكر'],
    ['change', 'تغيير'],
    ['modify', 'تعديل'],
    ['edit', 'تعديل'],
    ['update', 'تحديث'],
    ['upgrade', 'ترقية'],
    ['refresh', 'تحديث'],
    ['reload', 'إعادة تحميل'],
    ['save', 'حفظ'],
    ['apply', 'تطبيق'],
    ['submit', 'إرسال'],
    ['cancel', 'إلغاء'],
    ['reset', 'إعادة ضبط'],
    ['restore', 'استعادة'],
    ['factory', 'المصنع'],
    ['backup', 'نسخ احتياطي'],
    ['export', 'تصدير'],
    ['import', 'استيراد'],
    ['reboot', 'إعادة التشغيل'],
    ['restart', 'إعادة التشغيل'],
    ['delete', 'حذف'],
    ['remove', 'إزالة'],
    ['clear', 'مسح'],
    ['add', 'إضافة'],
    ['new', 'جديد'],
    ['create', 'إنشاء'],
    ['send', 'إرسال'],
    ['receive', 'استلام'],
    ['reply', 'رد'],
    ['forward', 'توجيه'],
    ['search', 'بحث'],
    ['scan', 'فحص'],
    ['check', 'فحص'],
    ['test', 'اختبار'],
    ['connect', 'اتصال'],
    ['connected', 'متصل'],
    ['disconnect', 'قطع الاتصال'],
    ['disconnected', 'غير متصل'],
    ['connecting', 'جاري الاتصال'],
    ['connection', 'الاتصال'],
    ['online', 'متصل'],
    ['offline', 'غير متصل'],
    ['enable', 'تفعيل'],
    ['enabled', 'مفعّل'],
    ['disable', 'تعطيل'],
    ['disabled', 'معطّل'],
    ['active', 'نشط'],
    ['inactive', 'غير نشط'],
    ['switch', 'مفتاح'],
    ['allow', 'سماح'],
    ['allowed', 'مسموح'],
    ['deny', 'رفض'],
    ['block', 'حظر'],
    ['blocked', 'محظور'],
    ['unblock', 'إلغاء الحظر'],
    ['lock', 'تثبيت'],
    ['locked', 'مقفل'],
    ['unlock', 'فتح القفل'],
    ['open', 'مفتوح'],
    ['close', 'إغلاق'],
    ['closed', 'مغلق'],
    ['show', 'إظهار'],
    ['hide', 'إخفاء'],
    ['view', 'عرض'],
    ['select', 'اختر'],
    ['selected', 'المحدد'],
    ['please', 'يرجى'],
    ['enter', 'أدخل'],
    ['input', 'أدخل'],
    ['confirm', 'تأكيد'],
    ['next', 'التالي'],
    ['previous', 'السابق'],
    ['back', 'رجوع'],
    ['finish', 'إنهاء'],
    ['skip', 'تخطي'],
    ['done', 'تم'],
    ['ok', 'موافق'],
    ['yes', 'نعم'],
    ['no', 'لا'],
    ['on', 'تشغيل'],
    ['off', 'إيقاف'],
    ['all', 'الكل'],
    ['none', 'بدون'],
    ['only', 'فقط'],
    ['auto', 'تلقائي'],
    ['max', 'الحد الأقصى'],
    ['maximum', 'الحد الأقصى'],
    ['min', 'الحد الأدنى'],
    ['minimum', 'الحد الأدنى'],
    ['broadcast', 'بث'],
    ['guest', 'الضيوف'],
    ['schedule', 'جدولة'],
    ['scheduled', 'مجدول'],
    ['roaming', 'التجوال'],
    ['operator', 'المشغّل'],
    ['carrier', 'المشغّل'],
    ['service', 'الخدمة'],
    ['message', 'الرسالة'],
    ['messages', 'الرسائل'],
    ['inbox', 'الوارد'],
    ['outbox', 'الصادر'],
    ['draft', 'مسودة'],
    ['drafts', 'المسودات'],
    ['sender', 'المرسل'],
    ['recipient', 'المستلم'],
    ['content', 'المحتوى'],
    ['storage', 'التخزين'],
    ['capacity', 'السعة'],
    ['unread', 'غير مقروءة'],
    ['read', 'مقروءة'],
    ['phone', 'الهاتف'],
    ['contact', 'جهة الاتصال'],
    ['contacts', 'جهات الاتصال'],
    ['log', 'السجل'],
    ['logs', 'السجلات'],
    ['error', 'خطأ'],
    ['warning', 'تحذير'],
    ['note', 'ملاحظة'],
    ['tips', 'نصائح'],
    ['tip', 'تلميح'],
    ['help', 'مساعدة'],
    ['language', 'اللغة'],
    ['protocol', 'البروتوكول'],
    ['source', 'المصدر'],
    ['destination', 'الوجهة'],
    ['target', 'الهدف'],
    ['packet', 'حزمة'],
    ['count', 'العدد'],
    ['size', 'الحجم'],
    ['interval', 'الفاصل الزمني'],
    ['timeout', 'المهلة'],
    ['attempt', 'محاولة'],
    ['attempts', 'المحاولات'],
    ['success', 'نجاح'],
    ['succeeded', 'تم بنجاح'],
    ['failed', 'فشل'],
    ['invalid', 'غير صالح'],
    ['empty', 'فارغ'],
    ['required', 'مطلوب'],
    ['optional', 'اختياري'],
    ['normal', 'طبيعي'],
    ['ready', 'جاهز'],
    ['searching', 'جاري البحث'],
    ['registered', 'مسجل'],
    ['unregistered', 'غير مسجل'],
    ['inserted', 'مدرجة'],
    ['unknown', 'غير معروف'],
    ['hours', 'ساعات'],
    ['hour', 'ساعة'],
    ['minutes', 'دقائق'],
    ['minute', 'دقيقة'],
    ['seconds', 'ثوانٍ'],
    ['second', 'ثانية'],
    ['days', 'أيام'],
    ['day', 'يوم']
  ]);

  // Technical acronyms kept crisp inside Arabic phrases when composed word-by-word
  const KEEP_ACRONYMS = new Map([
    ['ip', 'IP'],
    ['ipv4', 'IPv4'],
    ['ipv6', 'IPv6'],
    ['dns', 'DNS'],
    ['mac', 'MAC'],
    ['lte', 'LTE'],
    ['4g', '4G'],
    ['5g', '5G'],
    ['3g', '3G'],
    ['2g', '2G'],
    ['wi-fi', 'واي فاي'],
    ['wifi', 'واي فاي'],
    ['wlan', 'WLAN'],
    ['apn', 'APN'],
    ['vpn', 'VPN'],
    ['sim', 'SIM'],
    ['pin', 'PIN'],
    ['puk', 'PUK'],
    ['sms', 'SMS'],
    ['dhcp', 'DHCP'],
    ['dmz', 'DMZ'],
    ['upnp', 'UPnP'],
    ['lan', 'LAN'],
    ['wan', 'WAN'],
    ['ssid', 'SSID'],
    ['wps', 'WPS'],
    ['tcp', 'TCP'],
    ['udp', 'UDP'],
    ['http', 'HTTP'],
    ['https', 'HTTPS'],
    ['ntp', 'NTP'],
    ['url', 'URL'],
    ['mtu', 'MTU'],
    ['nat', 'NAT'],
    ['ddns', 'DDNS'],
    ['imei', 'IMEI'],
    ['imsi', 'IMSI'],
    ['iccid', 'ICCID'],
    ['rsrp', 'RSRP'],
    ['rsrq', 'RSRQ'],
    ['sinr', 'SINR'],
    ['rssi', 'RSSI'],
    ['pci', 'PCI'],
    ['earfcn', 'EARFCN'],
    ['plmn', 'PLMN'],
    ['tr069', 'TR-069'],
    ['tr-069', 'TR-069'],
    ['cwmp', 'CWMP'],
    ['ussd', 'USSD'],
    ['volte', 'VoLTE'],
    ['icmp', 'ICMP'],
    ['arp', 'ARP'],
    ['alg', 'ALG'],
    ['pppoe', 'PPPoE'],
    ['l2tp', 'L2TP'],
    ['pptp', 'PPTP'],
    ['gre', 'GRE'],
    ['ipsec', 'IPSec'],
    ['led', 'LED'],
    ['usb', 'USB'],
    ['2.4g', '2.4G'],
    ['5g', '5G'],
    ['2.4ghz', '2.4GHz'],
    ['5ghz', '5GHz']
  ]);

  const REGEX_PATTERNS = [
    [/^connected\s+devices\s*\((\d+)\)$/i, 'الأجهزة المتصلة ($1)'],
    [/^online\s+(?:devices|users)\s*\((\d+)\)$/i, 'الأجهزة النشطة ($1)'],
    [/^band\s+(\d+)$/i, 'النطاق Band $1'],
    [/^lte\s+band\s+(\d+)$/i, 'نطاق LTE Band $1'],
    [/^sim\s+card\s+status$/i, 'حالة شريحة SIM'],
    [/^wan\s+ip\s+address$/i, 'عنوان WAN IP'],
    [/^lan\s+ip\s+address$/i, 'عنوان LAN IP'],
    [/^step\s+(\d+)\s+of\s+(\d+)$/i, 'الخطوة $1 من $2'],
    [/^(\d+)\s+days?\s+(\d+)\s+hours?(?:\s+(\d+)\s+minutes?)?/i, '$1 يوم $2 ساعة'],
    [/^welcome\s+to\s+(.+)$/i, 'مرحباً بكم في $1'],
    [/^2\.4g(?:hz)?\s+(.+)$/i, (_, rest) => {
      const sub = translateCore(rest);
      return sub ? `${sub} (2.4G)` : null;
    }],
    [/^5g(?:hz)?\s+(.+)$/i, (_, rest) => {
      const sub = translateCore(rest);
      return sub ? `${sub} (5G)` : null;
    }]
  ];

  const SKIP_TAGS = new Set(['SCRIPT', 'STYLE', 'NOSCRIPT', 'CODE', 'PRE', 'TEXTAREA']);
  const TECHNICAL_VALUE_RE = /^(?:\d{1,3}(?:\.\d{1,3}){3}(?:\/\d{1,2})?|(?:[0-9a-fA-F]{2}[:-]){5}[0-9a-fA-F]{2}|[-+]?\d+(?:\.\d+)?(?:\s*(?:dBm|dB|Mbps|Kbps|bps|MHz|GHz|KB|MB|GB|TB|%|ms|s))?|\d{4}-\d{2}-\d{2}(?:\s+\d{2}:\d{2}(?::\d{2})?)?|\d{10,}|https?:\/\/\S+|www\.\S+|[A-Za-z0-9_.-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,})$/i;
  const FIRMWARE_CODE_RE = /^[A-Z0-9]+(?:[_/-][A-Z0-9.]+)+$/;

  function normalizeDigitsToLatin(str) {
    if (str === null || str === undefined) return '';
    return String(str)
      .replace(/[\u0660-\u0669]/g, (ch) => String(ch.charCodeAt(0) - 0x0660))
      .replace(/[\u06F0-\u06F9]/g, (ch) => String(ch.charCodeAt(0) - 0x06F0));
  }

  function isTechnicalOrProtectedValue(rawText) {
    const trimmed = String(rawText || '').trim();
    if (!trimmed || trimmed.length > 160) return true;
    if (!/[a-zA-Z]/.test(trimmed)) return true;
    if (TECHNICAL_VALUE_RE.test(trimmed)) return true;
    if (FIRMWARE_CODE_RE.test(trimmed)) return true;
    return false;
  }

  function translateByTokens(text) {
    // Handle slash-separated pairs cleanly (e.g., "Save / Apply", "Upload / Download")
    if (text.includes(' / ') || (/^[A-Za-z0-9 .-]+\/[A-Za-z0-9 .-]+$/.test(text) && !text.includes('4G/3G'))) {
      const parts = text.split('/').map((p) => p.trim()).filter(Boolean);
      if (parts.length >= 2 && parts.length <= 4) {
        const mappedParts = parts.map((p) => translateCore(p));
        if (mappedParts.every(Boolean)) {
          return mappedParts.join(' / ');
        }
      }
    }

    const words = text.split(/\s+/).filter(Boolean);
    if (words.length === 0 || words.length > 9) return null;

    const output = [];
    let translatedCount = 0;
    let unknownWordCount = 0;
    let i = 0;

    while (i < words.length) {
      let matched = false;

      // Try 3-word and 2-word sub-phrases first
      for (let len = Math.min(3, words.length - i); len >= 2; len--) {
        const slice = words.slice(i, i + len).join(' ').toLowerCase();
        const phraseHit = PHRASE_MAP.get(slice);
        if (phraseHit) {
          output.push(phraseHit);
          translatedCount += len;
          i += len;
          matched = true;
          break;
        }
      }
      if (matched) continue;

      const rawWord = words[i];
      const lower = rawWord.toLowerCase();

      // Skip filler prepositions/articles in multi-word English labels
      if ((lower === 'the' || lower === 'a' || lower === 'an') && words.length > 1) {
        i++;
        continue;
      }
      if (lower === 'and' || lower === '&') {
        output.push('و');
        i++;
        continue;
      }
      if (lower === 'or') {
        output.push('أو');
        i++;
        continue;
      }
      if (lower === 'of' || lower === 'for' || lower === 'in') {
        i++;
        continue;
      }
      if (lower === 'to') {
        output.push('إلى');
        i++;
        continue;
      }
      if (lower === 'from') {
        output.push('من');
        i++;
        continue;
      }

      const phraseSingle = PHRASE_MAP.get(lower);
      const wordSingle = WORD_MAP.get(lower);
      const acronym = KEEP_ACRONYMS.get(lower);

      if (phraseSingle) {
        output.push(phraseSingle);
        translatedCount++;
      } else if (wordSingle) {
        output.push(wordSingle);
        translatedCount++;
      } else if (acronym) {
        output.push(acronym);
      } else if (/^\d+$/.test(rawWord)) {
        output.push(rawWord);
      } else {
        unknownWordCount++;
        output.push(rawWord);
      }
      i++;
    }

    if (translatedCount === 0) return null;
    // Reject if mostly unknown words (likely user SSID, brand name, or model string)
    if (unknownWordCount > 1 || (unknownWordCount === 1 && translatedCount < 2 && words.length > 1)) {
      return null;
    }
    return output.join(' ').replace(/\s+و\s+/g, ' و');
  }

  function translateCore(lookupCore) {
    if (!lookupCore || isTechnicalOrProtectedValue(lookupCore)) return null;

    const normalizedKey = lookupCore.toLowerCase().replace(/\s+/g, ' ');
    let translated = PHRASE_MAP.get(normalizedKey);
    if (translated) return translated;

    for (const [pattern, replacement] of REGEX_PATTERNS) {
      if (pattern.test(lookupCore)) {
        if (typeof replacement === 'function') {
          const fnRes = lookupCore.replace(pattern, replacement);
          if (fnRes && fnRes !== lookupCore && !fnRes.includes('null')) {
            return fnRes;
          }
        } else {
          return lookupCore.replace(pattern, replacement);
        }
      }
    }

    // Inline key: value pattern (e.g., "Network Mode: LTE", "IPv4 Status: Connected")
    const colonIdx = lookupCore.indexOf(':');
    if (colonIdx > 0 && colonIdx < lookupCore.length - 1) {
      const left = lookupCore.slice(0, colonIdx).trim();
      const right = lookupCore.slice(colonIdx + 1).trim();
      const trLeft = translateCore(left);
      const trRight = translateCore(right) || right;
      if (trLeft) {
        return `${trLeft}: ${trRight}`;
      }
    }

    return translateByTokens(lookupCore);
  }

  function translateTextValue(rawText) {
    if (isTechnicalOrProtectedValue(rawText)) return null;

    const leadingSpace = rawText.match(/^\s*/)?.[0] || '';
    const trailingSpace = rawText.match(/\s*$/)?.[0] || '';
    let core = rawText.trim();

    let prefixMarker = '';
    const bulletMatch = core.match(/^([•\-\*]|\d+\.)\s+(.+)$/);
    if (bulletMatch) {
      prefixMarker = bulletMatch[1] + ' ';
      core = bulletMatch[2].trim();
    }

    let suffixPunct = '';
    const punctMatch = core.match(/^(.+?)(\s*[:：?!*]+|\.{3})$/);
    if (punctMatch && punctMatch[1].trim().length > 0) {
      core = punctMatch[1].trim();
      suffixPunct = punctMatch[2];
    }

    const translated = translateCore(core);
    if (!translated) return null;

    const finalText = prefixMarker + normalizeDigitsToLatin(translated) + suffixPunct;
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
      this.boundFrames = new WeakSet();
      this.originalDocTitle = null;
      this.lastTranslatedCount = 0;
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

    translateAttribute(el, attrName, dataAttrName) {
      if (!el.hasAttribute(attrName)) return false;
      if (!el.hasAttribute(dataAttrName)) {
        el.setAttribute(dataAttrName, el.getAttribute(attrName) || '');
      }
      const orig = el.getAttribute(dataAttrName) || '';
      if (this.enabled) {
        const tr = translateTextValue(orig);
        if (tr !== null) {
          el.setAttribute(attrName, tr);
          return true;
        }
      } else {
        el.setAttribute(attrName, orig);
      }
      return false;
    }

    processDocument(targetDoc, isRoot = true) {
      if (!targetDoc || !targetDoc.body) return 0;
      this.injectAmiriFontStyle(targetDoc);

      let translatedInPass = 0;
      this.isMutating = true;
      try {
        // Translate document title safely
        if (isRoot && typeof targetDoc.title === 'string' && targetDoc.title.length > 0) {
          if (this.originalDocTitle === null) {
            this.originalDocTitle = targetDoc.title;
          }
          if (this.enabled) {
            const trTitle = translateTextValue(this.originalDocTitle);
            if (trTitle !== null) targetDoc.title = trTitle;
          } else {
            targetDoc.title = this.originalDocTitle;
          }
        }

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
              translatedInPass++;
            }
          } else {
            if (textNode.nodeValue !== orig) {
              textNode.nodeValue = orig;
            }
            parent.classList.remove('zlt-translated-ar');
          }
        }

        // Safely translate button values, placeholders, titles, aria-labels, and alt text
        const elems = targetDoc.body.querySelectorAll(
          'input[type="button"], input[type="submit"], input[type="reset"], input[placeholder], textarea[placeholder], [title], [aria-label], [alt]'
        );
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
                translatedInPass++;
              }
            } else {
              el.value = origVal;
              el.classList.remove('zlt-translated-ar');
            }
          }

          if (this.translateAttribute(el, 'placeholder', 'data-zlt-orig-ph')) translatedInPass++;
          if (this.translateAttribute(el, 'title', 'data-zlt-orig-title')) translatedInPass++;
          if (this.translateAttribute(el, 'aria-label', 'data-zlt-orig-aria')) translatedInPass++;
          if (this.translateAttribute(el, 'alt', 'data-zlt-orig-alt')) translatedInPass++;
        }

        // Translate same-origin embedded iframes and attach load listeners for dynamic frame swaps
        const iframes = typeof targetDoc.querySelectorAll === 'function'
          ? targetDoc.querySelectorAll('iframe')
          : (typeof targetDoc.body.querySelectorAll === 'function' ? targetDoc.body.querySelectorAll('iframe') : []);

        for (const frame of iframes) {
          if (!this.boundFrames.has(frame) && typeof frame.addEventListener === 'function') {
            this.boundFrames.add(frame);
            frame.addEventListener('load', () => {
              try {
                const loadedDoc = frame.contentDocument;
                if (loadedDoc && loadedDoc.body) {
                  this.observeDocument(loadedDoc);
                  this.processDocument(loadedDoc, false);
                }
              } catch (_crossOrigin) {
              }
            });
          }
          try {
            const subDoc = frame.contentDocument;
            if (subDoc && subDoc.body) {
              this.observeDocument(subDoc);
              translatedInPass += this.processDocument(subDoc, false);
            }
          } catch (_crossOrigin) {
          }
        }
      } finally {
        this.isMutating = false;
      }

      if (isRoot) {
        this.lastTranslatedCount = translatedInPass;
      }
      return translatedInPass;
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
          this.processDocument(targetDoc, targetDoc === this.doc);
        }, 70);
      });
      observer.observe(targetDoc.body, {
        childList: true,
        subtree: true,
        characterData: true,
        attributes: true,
        attributeFilter: ['placeholder', 'title', 'aria-label', 'value']
      });
      this.observers.add(observer);
    }

    run(enabled) {
      if (typeof enabled === 'boolean') {
        this.enabled = enabled;
      }
      this.observeDocument(this.doc);
      this.processDocument(this.doc, true);
      return this.lastTranslatedCount;
    }

    setEnabled(enabled) {
      this.enabled = Boolean(enabled);
      this.processDocument(this.doc, true);
      return this.lastTranslatedCount;
    }

    getTranslatedCount() {
      return this.lastTranslatedCount;
    }
  }

  if (typeof globalScope !== 'undefined' && globalScope.document) {
    if (!globalScope.__zltTranslator) {
      globalScope.__zltTranslator = new RouterPageTranslator(globalScope.document);
      if (typeof globalScope.addEventListener === 'function') {
        const resweep = () => {
          setTimeout(() => {
            if (globalScope.__zltTranslator) {
              globalScope.__zltTranslator.processDocument(globalScope.document, true);
            }
          }, 180);
        };
        globalScope.addEventListener('hashchange', resweep);
        globalScope.addEventListener('popstate', resweep);
      }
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
