class StorageManager {
  constructor() {
    this.STORAGE_PREFIX = 'zlt_s25_';
    this.dbPromise = null;
  }

  get(key, defaultValue = null) {
    try {
      if (typeof localStorage === 'undefined') return defaultValue;
      const val = localStorage.getItem(this.STORAGE_PREFIX + key);
      return val !== null ? JSON.parse(val) : defaultValue;
    } catch (_e) {
      return defaultValue;
    }
  }

  set(key, value) {
    try {
      if (typeof localStorage === 'undefined') return false;
      localStorage.setItem(this.STORAGE_PREFIX + key, JSON.stringify(value));
      return true;
    } catch (_e) {
      return false;
    }
  }

  remove(key) {
    try {
      if (typeof localStorage === 'undefined') return;
      localStorage.removeItem(this.STORAGE_PREFIX + key);
    } catch (_e) {
    }
  }

  openDb() {
    if (this.dbPromise) return this.dbPromise;
    this.dbPromise = new Promise((resolve) => {
      if (typeof window === 'undefined' || !window.indexedDB) {
        resolve(null);
        return;
      }
      const req = indexedDB.open('zlt_s25_metrics_db', 1);
      req.onupgradeneeded = (event) => {
        const db = event.target.result;
        if (!db.objectStoreNames.contains('signal_history')) {
          db.createObjectStore('signal_history', { keyPath: 'ts' });
        }
        if (!db.objectStoreNames.contains('usage_history')) {
          db.createObjectStore('usage_history', { keyPath: 'date' });
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => resolve(null);
    });
    return this.dbPromise;
  }

  async addSignalSample(sample) {
    const db = await this.openDb();
    if (!db) return;
    return new Promise((resolve) => {
      const tx = db.transaction('signal_history', 'readwrite');
      const store = tx.objectStore('signal_history');
      store.put({
        ts: Date.now(),
        rsrp: Number(sample.rsrp),
        sinr: Number(sample.sinr),
        rsrq: Number(sample.rsrq),
        band: String(sample.band || '')
      });
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    });
  }

  async getRecentSignalSamples(limit = 20) {
    const db = await this.openDb();
    if (!db) return [];
    return new Promise((resolve) => {
      const tx = db.transaction('signal_history', 'readonly');
      const store = tx.objectStore('signal_history');
      const req = store.getAll();
      req.onsuccess = () => {
        const rows = Array.isArray(req.result) ? req.result : [];
        rows.sort((a, b) => a.ts - b.ts);
        resolve(rows.slice(-limit));
      };
      req.onerror = () => resolve([]);
    });
  }

  async recordDailyUsage(dateStr, totalGb) {
    const db = await this.openDb();
    if (!db) return;
    return new Promise((resolve) => {
      const tx = db.transaction('usage_history', 'readwrite');
      tx.objectStore('usage_history').put({
        date: dateStr,
        totalGb: Number(totalGb) || 0,
        updatedAt: Date.now()
      });
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    });
  }

  async getUsageHistory(limit = 7) {
    const db = await this.openDb();
    if (!db) return [];
    return new Promise((resolve) => {
      const tx = db.transaction('usage_history', 'readonly');
      const req = tx.objectStore('usage_history').getAll();
      req.onsuccess = () => {
        const rows = Array.isArray(req.result) ? req.result : [];
        rows.sort((a, b) => a.date.localeCompare(b.date));
        resolve(rows.slice(-limit));
      };
      req.onerror = () => resolve([]);
    });
  }
}

const storageManagerInstance = new StorageManager();
if (typeof globalThis !== 'undefined') {
  globalThis.storageManager = storageManagerInstance;
}
if (typeof module !== 'undefined' && module.exports) {
  module.exports = { StorageManager };
}
