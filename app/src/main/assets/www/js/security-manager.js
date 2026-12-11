class SecurityManager {
  hasNativeBridge() {
    return typeof window.AndroidRouterBridge !== 'undefined' && window.AndroidRouterBridge !== null;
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

  isValidPrivateIp(ip) {
    if (!ip || typeof ip !== 'string') return false;
    const match = ip.trim().match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/);
    if (!match) return false;
    const octets = match.slice(1).map(Number);
    if (octets.some((n) => Number.isNaN(n) || n < 0 || n > 255)) return false;
    const [a, b] = octets;
    return a === 10 || (a === 172 && b >= 16 && b <= 31) || (a === 192 && b === 168);
  }

  sha256Hex(text) {
    if (this.hasNativeBridge() && typeof window.AndroidRouterBridge.sha256Hex === 'function') {
      return window.AndroidRouterBridge.sha256Hex(String(text));
    }
    return '';
  }

  base64Encode(text) {
    if (this.hasNativeBridge() && typeof window.AndroidRouterBridge.base64Encode === 'function') {
      return window.AndroidRouterBridge.base64Encode(String(text));
    }
    try {
      return btoa(unescape(encodeURIComponent(String(text))));
    } catch (_e) {
      return '';
    }
  }

  saveEncryptedProfile(ip, scheme, username, password, ssidHint, rememberPassword) {
    if (!this.hasNativeBridge()) return false;
    try {
      return window.AndroidRouterBridge.saveProfile(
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
      const raw = window.AndroidRouterBridge.getSavedProfiles();
      return raw ? JSON.parse(raw) : [];
    } catch (_e) {
      return [];
    }
  }

  getActiveProfile() {
    if (!this.hasNativeBridge()) return null;
    try {
      const raw = window.AndroidRouterBridge.getActiveProfile();
      return raw ? JSON.parse(raw) : null;
    } catch (_e) {
      return null;
    }
  }

  deleteProfile(ip) {
    if (!this.hasNativeBridge()) return false;
    try {
      return window.AndroidRouterBridge.deleteProfile(ip);
    } catch (_e) {
      return false;
    }
  }
}

window.securityManager = new SecurityManager();
