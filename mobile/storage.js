import { openDatabaseSync } from 'expo-sqlite';

// One small snapshot per device for this lesson. Only use fictional data.
const db = openDatabaseSync('dhan-lesson.db');
db.execSync('CREATE TABLE IF NOT EXISTS snapshots (id INTEGER PRIMARY KEY, body TEXT NOT NULL)');
export function read() {
  return JSON.parse(db.getFirstSync('SELECT body FROM snapshots WHERE id=1')?.body ?? 'null');
}
export function store(value) {
  db.runSync('INSERT OR REPLACE INTO snapshots (id,body) VALUES (1,?)', JSON.stringify(value));
}
