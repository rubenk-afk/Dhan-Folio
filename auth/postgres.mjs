// Supabase Auth uses a private socket. Only Lesson 4 supplies a persistent directory.
import { PGlite } from '@electric-sql/pglite';
import { PGLiteSocketServer } from '@electric-sql/pglite-socket';
const db = await PGlite.create(process.argv[3] || 'memory://');
await db.exec('CREATE SCHEMA IF NOT EXISTS auth; SET search_path TO auth, public;');
const server = new PGLiteSocketServer({db, path: process.argv[2], maxConnections: 8});
await server.start();
async function stop() {
  await server.stop();
  await db.close();
  process.exit(0);
}
process.once('SIGTERM',stop);
process.once('SIGINT',stop);
