import { useCallback, useEffect, useRef, useState } from 'react';
import { randomUUID } from 'expo-crypto';
import { merge, summarize } from './ledger';
import { read, store } from './storage';

function firstBook() {
  const now = Date.now();
  const samples = [
    ['TRANSFER', 'Cash withdrawal', 50000],
    ['EXPENSE', 'Groceries', 82550],
    ['INCOME', 'Freelance work', 250000]
  ];
  return {
    id: randomUUID(), currency: 'INR', enabled: ['INR'],
    entries: samples.map(([kind, title, amount], i) => ({
      id: randomUUID(), revision: randomUUID(), kind, title, amount,
      created: now - i * 60000, edited: now - i * 60000, removed: false, currency: 'INR'
    }))
  };
}

// Store edits locally before submitting them. Replaying the same revisions is safe.
export function useBook() {
  const [book, setBook] = useState(() => read() ?? firstBook());
  const [status, setStatus] = useState('Connecting');
  const latest = useRef(book);
  const busy = useRef(false);
  const commit = useCallback(next => {
    store(next);
    latest.current = next;
    setBook(next);
  }, []);

  const sync = useCallback(async () => {
    if (process.env.EXPO_PUBLIC_PRACTICE_SYNC !== 'true' || globalThis.location?.protocol === 'file:') {
      setStatus('Local demo');
      return;
    }
    if (busy.current) return;
    busy.current = true;
    const sent = latest.current;
    const controller = new AbortController();
    const timeout = setTimeout(() => controller.abort(), 5000);
    try {
      const base = process.env.EXPO_PUBLIC_PRACTICE_URL || 'http://127.0.0.1:8091';
      const response = await fetch(base + '/api/demo/' + sent.id + '/sync', {
        method: 'POST', headers: {'Content-Type':'application/json'},
        body: JSON.stringify(sent.entries), signal: controller.signal
      });
      if (!response.ok) { setStatus('Check sync'); return; }
      const server = await response.json();
      const current = latest.current;
      const entries = merge(server.entries, current.entries);
      const changed = entries.length !== current.entries.length ||
        entries.some((e,i) => e.revision !== current.entries[i]?.revision);
      if (changed) commit({...current, entries});
      const pending = current.entries !== sent.entries;
      const local = summarize(entries, current.currency);
      const remote = server.totals[current.currency];
      const agrees = Object.keys(local).every(k => local[k] === remote[k]);
      setStatus(pending ? 'Saved locally' : agrees ? 'Synced' : 'Check totals');
    } catch {
      setStatus('Offline');
    } finally {
      clearTimeout(timeout);
      busy.current = false;
    }
  }, [commit]);

  useEffect(() => {
    store(latest.current);
    if (process.env.EXPO_PUBLIC_PRACTICE_SYNC !== 'true') return;
    sync();
    const timer = setInterval(sync, 15000);
    return () => clearInterval(timer);
  }, [sync]);

  function save(entry) {
    const current = latest.current;
    const now = Date.now();
    const row = {...entry, id: entry.id || randomUUID(), revision: randomUUID(),
      created: entry.created || now, edited: Math.max(now, (entry.edited || 0) + 1)};
    commit({...current, entries: merge(current.entries, [row])});
    setStatus('Saved locally');
    sync();
  }
  function select(currency, enabled) {
    commit({...latest.current, currency, enabled});
  }
  return {book, status, sync, save, select};
}
