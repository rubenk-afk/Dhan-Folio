"""Disposable Supabase Auth, private PostgreSQL cluster and loopback-only Mailpit."""
import contextlib
import functools
import os
from pathlib import Path
import secrets
import subprocess
import threading
import time
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from lesson import free_port, http, process, ROOT

INBOX = 'http://127.0.0.1:8025'
BUNDLED = ROOT/'auth/.tools'
TOOLS = Path(os.environ.get('LESSON_AUTH_HOME',
              BUNDLED if BUNDLED.is_dir() else ROOT.parent.parent/'work/tools')).resolve()


class TemplateHandler(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass


def ready(child, url, title):
    for _ in range(120):
        if child.poll() is not None:
            raise RuntimeError(title + ' exited')
        try:
            with http.open(url, timeout=1) as response:
                if response.status == 200:
                    return
        except OSError:
            time.sleep(.25)
    raise RuntimeError(title + ' did not become ready')


@contextlib.contextmanager
def local_auth(tmp, state=None, auth_secret=None):
    if not (ROOT/'auth/node_modules/@electric-sql/pglite-socket').is_dir():
        subprocess.run(['npm','ci','--ignore-scripts','--no-fund','--no-audit'],cwd=ROOT/'auth', check=True)
    if not all(p.is_file() for p in (TOOLS/'auth', TOOLS/'mailpit')):
        raise SystemExit('Missing local Auth binaries. See auth/README.md for setup.')
    free_port(8025)
    smtp_port, api_port = free_port(), free_port(54381 if state else 0)
    api = f'http://127.0.0.1:{api_port}'
    # No inherited provider configuration, SMTP credentials or remote database URLs.
    env = dict(PATH=os.environ['PATH'], HOME=str(tmp), LANG='C', LC_ALL='C')
    with contextlib.ExitStack() as stack:
        sock = tmp/'.s.PGSQL.5432'
        db = stack.enter_context(process(['node', ROOT/'auth/postgres.mjs',sock] +
                                         ([state/'auth-db'] if state else []), env=env,cwd=tmp, start_new_session=True))
        for _ in range(150):
            if db.poll() is not None:
                raise RuntimeError('PostgreSQL stopped')
            if sock.exists():
                break
            time.sleep(.1)
        else:
            raise RuntimeError('PostgreSQL did not become ready')
        mail = stack.enter_context(process([TOOLS/'mailpit','--quiet','--disable-version-check',
            '--listen','127.0.0.1:8025','--smtp',f'127.0.0.1:{smtp_port}', '--database',tmp/'inbox.db'],
            env=env, cwd=tmp))
        ready(mail, INBOX+'/api/v1/messages', 'Mailpit')
        handler = functools.partial(TemplateHandler,directory=str(ROOT/'auth/templates'))
        templates = stack.enter_context(ThreadingHTTPServer(('127.0.0.1',0),handler))
        threading.Thread(target=templates.serve_forever,daemon=True).start()
        stack.callback(templates.shutdown)
        template = f'http://127.0.0.1:{templates.server_port}/code.html'
        db_url = f'postgres://postgres@/postgres?host={tmp}&sslmode=disable'
        env.update(DATABASE_URL=db_url, GOTRUE_DB_DRIVER='postgres', GOTRUE_DB_MAX_POOL_SIZE='3', DB_NAMESPACE='auth',
                   GOTRUE_API_HOST='127.0.0.1', PORT=str(api_port), API_EXTERNAL_URL=api,
                   GOTRUE_SITE_URL='http://127.0.0.1:8081', GOTRUE_JWT_SECRET=auth_secret or secrets.token_hex(32),
                   GOTRUE_JWT_AUD='authenticated',
                   GOTRUE_EXTERNAL_EMAIL_ENABLED='true', GOTRUE_PASSWORD_MIN_LENGTH='8',
                   GOTRUE_MAILER_AUTOCONFIRM='false', GOTRUE_MAILER_OTP_LENGTH='6',
                   GOTRUE_MAILER_OTP_EXP='600', GOTRUE_SMTP_MAX_FREQUENCY='30s',
                   GOTRUE_SMTP_HOST='127.0.0.1', GOTRUE_SMTP_PORT=str(smtp_port),
                   GOTRUE_SMTP_ADMIN_EMAIL='auth@example.invalid', GOTRUE_SMTP_SENDER_NAME='Dhan Folio',
                   GOTRUE_MAILER_SUBJECTS_MAGIC_LINK='Your Dhan Folio sign-in code',
                   GOTRUE_MAILER_SUBJECTS_CONFIRMATION='Confirm your Dhan Folio email',
                   GOTRUE_MAILER_SUBJECTS_RECOVERY='Your Dhan Folio password reset code',
                   GOTRUE_MAILER_TEMPLATES_RECOVERY=template,
                   GOTRUE_MAILER_TEMPLATES_CONFIRMATION=template, GOTRUE_MAILER_TEMPLATES_MAGIC_LINK=template,
                   GOTRUE_LOG_LEVEL='error')
        (tmp/'migrations').symlink_to(TOOLS/'migrations',target_is_directory=True)
        auth = stack.enter_context(process([TOOLS/'auth'],env=env,cwd=tmp))
        ready(auth,api+'/health','Supabase Auth')
        yield api
