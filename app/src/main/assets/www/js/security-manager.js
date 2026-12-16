class SecurityManager {
  hasNativeBridge() {
    return typeof globalThis !== 'undefined' &&
      typeof globalThis.AndroidRouterBridge !== 'undefined' &&
      globalThis.AndroidRouterBridge !== null;
  }

  escapeHtml(value) {
    if (value === null || value === undefined) return '';
    return String(value)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  normalizeLatinDigits(value) {
    if (value === null || value === undefined) return '';
    return String(value)
      .replace(/[\u0660-\u0669]/g, (ch) => String(ch.charCodeAt(0) - 0x0660))
      .replace(/[\u06F0-\u06F9]/g, (ch) => String(ch.charCodeAt(0) - 0x06F0))
      .replace(/\u066B/g, '.')
      .replace(/\u066C/g, '');
  }

  isValidPrivateIp(ip) {
    if (!ip || typeof ip !== 'string') return false;
    const normalized = this.normalizeLatinDigits(ip).trim();
    const match = normalized.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/);
    if (!match) return false;
    const octets = match.slice(1).map(Number);
    if (octets.some((n) => Number.isNaN(n) || n < 0 || n > 255)) return false;
    const [a, b] = octets;
    return a === 10 || (a === 172 && b >= 16 && b <= 31) || (a === 192 && b === 168);
  }

  sha256Hex(text) {
    if (this.hasNativeBridge() && typeof globalThis.AndroidRouterBridge.sha256Hex === 'function') {
      return globalThis.AndroidRouterBridge.sha256Hex(String(text));
    }
    return '';
  }

  md5Hex(text) {
    if (this.hasNativeBridge() && typeof globalThis.AndroidRouterBridge.md5Hex === 'function') {
      return globalThis.AndroidRouterBridge.md5Hex(String(text));
    }
    return '';
  }

  base64Encode(text) {
    if (this.hasNativeBridge() && typeof globalThis.AndroidRouterBridge.base64Encode === 'function') {
      return globalThis.AndroidRouterBridge.base64Encode(String(text));
    }
    try {
      return btoa(unescape(encodeURIComponent(String(text))));
    } catch (_e) {
      return '';
    }
  }

  trustRouterCertificate(ip, fingerprintSha256) {
    if (!this.hasNativeBridge() || typeof globalThis.AndroidRouterBridge.trustRouterCertificate !== 'function') {
      return false;
    }
    try {
      return Boolean(globalThis.AndroidRouterBridge.trustRouterCertificate(ip, fingerprintSha256));
    } catch (_e) {
      return false;
    }
  }

  clearTrustedRouterCertificate(ip) {
    if (!this.hasNativeBridge() || typeof globalThis.AndroidRouterBridge.clearTrustedRouterCertificate !== 'function') {
      return false;
    }
    try {
      return Boolean(globalThis.AndroidRouterBridge.clearTrustedRouterCertificate(ip));
    } catch (_e) {
      return false;
    }
  }

  saveEncryptedProfile(ip, scheme, username, password, ssidHint, rememberPassword) {
    if (!this.hasNativeBridge()) return false;
    try {
      return globalThis.AndroidRouterBridge.saveProfile(
        ip,
        scheme,
        username,
        password,
        ssidHint || '',
        Boolean(rememberPassword)
      );
    } catch (_e) {
      return false;
    }
  }

  getSavedProfiles() {
    if (!this.hasNativeBridge()) return [];
    try {
      const raw = globalThis.AndroidRouterBridge.getSavedProfiles();
      return raw ? JSON.parse(raw) : [];
    } catch (_e) {
      return [];
    }
  }

  getActiveProfile() {
    if (!this.hasNativeBridge()) return null;
    try {
      const raw = globalThis.AndroidRouterBridge.getActiveProfile();
      return raw ? JSON.parse(raw) : null;
    } catch (_e) {
      return null;
    }
  }

  deleteProfile(ip) {
    if (!this.hasNativeBridge()) return false;
    try {
      return globalThis.AndroidRouterBridge.deleteProfile(ip);
    } catch (_e) {
      return false;
    }
  }
}

const securityManagerInstance = new SecurityManager();
if (typeof globalThis !== 'undefined') {
  globalThis.securityManager = securityManagerInstance;
}
if (typeof module !== 'undefined' && module.exports) {
  module.exports = { SecurityManager };
}
