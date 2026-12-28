"""Run local lesson services on loopback with optional persistent lesson storage."""
import argparse
import base64
import contextlib
import functools
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import tempfile
import time
import urllib.request
import uuid
import webbrowser

ROOT = Path(__file__).resolve().parent
BACKEND = ROOT / 'backend'
MOBILE = ROOT / 'mobile'
API = 'http://127.0.0.1:8092/api/'
EMAIL = 'student@example.invalid'
# Prevent local requests going through a configured external proxy.
http = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def post(path, body, token=None):
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    req = urllib.request.Request(API + path, json.dumps(body).encode(), headers)
    with http.open(req, timeout=10) as response:
        return json.loads(response.read() or b'null')


def seed(password):
    credentials = dict(email=EMAIL, password=password)
    post('users', dict(name='Student', **credentials))
    token = post('auth/login', credentials)['accessToken']
    bank = post('accounts', dict(name='Bank', type='BANK', initialBalance='5000.00'), token)['id']
    cash = post('accounts', dict(name='Cash', type='CASH', initialBalance='0.00'), token)['id']
    for kind, description, amount, source, destination in [
        ('INCOME', 'Freelance work', '2500.00', None, bank),
        ('EXPENSE', 'Groceries', '825.50', bank, None),
        ('TRANSFER', 'Cash withdrawal', '500.00', bank, cash)
    ]:
        post('transactions', dict(type=kind, amount=amount, description=description,
             clientRequestId=str(uuid.uuid4()), sourceAccountId=source, destinationAccountId=destination), token)
    post('auth/logout', {}, token)


@contextlib.contextmanager
def process(args, **kwargs):
    child = subprocess.Popen(args, **kwargs)
    try:
        yield child
    finally:
        if child.poll() is None:
            child.terminate()
            try:
                child.wait(timeout=20)
            except subprocess.TimeoutExpired:
                child.kill()
                child.wait()


def free_port(number=0):
    with socket.socket() as sock:
        if number:
            sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        try:
            sock.bind(('127.0.0.1', number))
            sock.listen(1)
        except OSError as exc:
            raise SystemExit(f'Cannot start the lesson on local port {number}. Check for another running server. {exc}')
        return sock.getsockname()[1]


@contextlib.contextmanager
def database(tmp, password, state=None):
    datadir = (state or tmp)/'db'
    existing = (datadir/'auto.cnf').is_file()
    # A native MySQL distribution can be supplied on machines without Docker.
    local = Path(os.environ.get('LESSON_MYSQL_HOME', ROOT.parent.parent / 'work/mysql')).resolve()
    if (local / 'bin/mysqld').is_file():
        port = free_port()
        args = [str(local/'bin/mysqld'), '--no-defaults', f'--basedir={local}', f'--datadir={datadir}']
        if not existing:
            subprocess.run(args + ['--initialize-insecure'], check=True)
        init = tmp/'init.sql'
        init.write_text(f"""ALTER USER 'root'@'localhost' IDENTIFIED BY '{secrets.token_hex(24)}';
CREATE DATABASE folio_lesson;
CREATE USER 'folio'@'127.0.0.1' IDENTIFIED BY '{password}';
GRANT ALL ON folio_lesson.* TO 'folio'@'127.0.0.1';
""")
        with process(args + [f'--port={port}', '--bind-address=127.0.0.1', '--mysqlx=OFF',
                             f'--socket={tmp}/lesson.sock', f'--pid-file={tmp}/mysql.pid'] +
                     ([] if existing else [f'--init-file={init}'])) as db:
            for _ in range(120):
                if db.poll() is not None:
                    raise RuntimeError('Temporary MySQL exited')
                if (tmp/'lesson.sock').exists():
                    check = subprocess.run([str(local/'bin/mysql'), '--no-defaults', '-h127.0.0.1',
                                            f'-P{port}', '-ufolio', 'folio_lesson', '-e', 'SELECT 1'],
                                           env=dict(os.environ, MYSQL_PWD=password), capture_output=True)
                    if check.returncode == 0:
                        break
                time.sleep(.5)
            else:
                raise RuntimeError('Temporary MySQL did not become ready')
            init.unlink()
            yield port
        return

    if not shutil.which('docker'):
        raise SystemExit('Start Docker Desktop or set LESSON_MYSQL_HOME to a native MySQL installation.')
    env = dict(os.environ, MYSQL_ROOT_PASSWORD=secrets.token_hex(24), MYSQL_DATABASE='folio_lesson',
               MYSQL_USER='folio', MYSQL_PASSWORD=password)
    storage = ['--tmpfs', '/var/lib/mysql:rw'] if state is None else ['--volume',f'{state}/docker-mysql:/var/lib/mysql']
    container = subprocess.check_output(['docker', 'run', '-d', '--rm', '--publish', '127.0.0.1::3306',
        *storage, '-e', 'MYSQL_ROOT_PASSWORD', '-e', 'MYSQL_DATABASE',
        '-e', 'MYSQL_USER', '-e', 'MYSQL_PASSWORD', 'mysql:8.4'], text=True, env=env).strip()
    try:
        port = subprocess.check_output(['docker', 'port', container, '3306/tcp'], text=True).strip().split(':')[-1]
        for _ in range(120):
            check = subprocess.run(['docker', 'exec', container, 'sh', '-c',
                'MYSQL_PWD="$MYSQL_PASSWORD" mysql -h127.0.0.1 -ufolio folio_lesson -e "SELECT 1"'],
                capture_output=True)
            if check.returncode == 0:
                break
            time.sleep(.5)
        else:
            raise RuntimeError('Temporary MySQL did not become ready')
        yield int(port)
    finally:
        subprocess.run(['docker', 'stop', container], check=False)


def run():
    parser = argparse.ArgumentParser()
    parser.add_argument('--auth', action='store_true', help='Start the Lesson 3 Supabase and Mailpit lab')
    parser.add_argument('--persistent', action='store_true', help='Lesson 4, keep identities and ledgers between launches')
    parser.add_argument('--management', action='store_true', help='Lesson 5, manage the persistent ledger')
    parser.add_argument('--budgets', action='store_true', help='Lesson 6, categories and monthly budgets')
    parser.add_argument('--reports', action='store_true', help='Lesson 7, monthly financial reports')
    parser.add_argument('--groups', action='store_true', help='Lesson 8, shared expenses and settlements')
    parser.add_argument('--upi', action='store_true', help='Lesson 9, UPI detection and review')
    parser.add_argument('--offline', action='store_true', help='Lesson 10, offline transaction queue and sync')
    parser.add_argument('--recurring', action='store_true', help='Lesson 11, recurring transactions and reminders')
    args = parser.parse_args()
    persistent = args.persistent or args.management or args.budgets or args.reports or args.groups or args.upi or args.offline or args.recurring
    with_auth = args.auth or persistent
    if persistent:
        os.umask(0o077)
        state = Path(os.environ.get('LESSON4_DATA_DIR',ROOT/'.lesson4')).resolve()
        state.mkdir(mode=0o700,parents=True,exist_ok=True)
        if state.stat().st_mode & 0o077:
            raise SystemExit('Use a private Lesson 4 data directory with mode 0700.')
        import fcntl
        lease = (state/'lesson.lock').open('a')
        fcntl.flock(lease, fcntl.LOCK_EX | fcntl.LOCK_NB)
        config = state/'local-keys.json'
        if not config.exists():
            if any((state/k).exists() for k in ['db','docker-mysql','auth-db']):
                raise SystemExit('Lesson 4 keys are missing. Restore the complete lesson directory.')
            with config.open('x') as stream:
                json.dump(dict(mysql=secrets.token_hex(24),auth=secrets.token_hex(32),
                          jwt=base64.b64encode(secrets.token_bytes(32)).decode()),stream)
        keys=json.loads(config.read_text())
        if 'totp' not in keys:
            keys['totp']=base64.b64encode(secrets.token_bytes(32)).decode()
            temporary=config.with_suffix('.tmp')
            temporary.write_text(json.dumps(keys))
            temporary.replace(config)
        native = (Path(os.environ.get('LESSON_MYSQL_HOME',ROOT.parent.parent/'work/mysql'))/'bin/mysqld').is_file()
        if (state/('docker-mysql' if native else 'db')).exists():
            raise SystemExit('Keep using the same MySQL distribution as your first Lesson 4 launch.')
    else:
        state, keys = None, {}
    free_port(8092)
    free_port(8081)
    env = {k:v for k,v in os.environ.items() if not k.startswith(
        ('SPRING_', 'TEST_DB_', 'DB_', 'APP_', 'TWILIO_', 'GOOGLE_', 'SUPABASE_', 'EXPO_PUBLIC_', 'JDK_JAVA_', 'JAVA_TOOL_'))}
    env.update(CI='1', EXPO_NO_TELEMETRY='1', EXPO_NO_DOTENV='1', EXPO_OFFLINE='1')
    env['EXPO_PUBLIC_LESSON'] = '11' if args.recurring else '10' if args.offline else '9' if args.upi else '8' if args.groups else '7' if args.reports else '6' if args.budgets else '5' if args.management else '4' if persistent else '3' if with_auth else '2'
    cache = ROOT.parent.parent / 'work/m2'
    maven = ['sh', './mvnw', '-B', '-ntp']
    if (cache/'org/springframework/boot').is_dir():
        maven.extend(['-o', f'-Dmaven.repo.local={cache}'])
    subprocess.run(maven + ['-DskipTests', 'package'], cwd=BACKEND, env=env, check=True)
    if not (MOBILE/'node_modules/.bin/expo').is_file() or not (MOBILE/'node_modules/expo-secure-store').exists():
        subprocess.run(['npm','ci','--no-audit','--no-fund'], cwd=MOBILE, env=env, check=True)

    with tempfile.TemporaryDirectory(prefix='folio-', dir='/tmp') as directory:
        tmp = Path(directory)
        site = tmp/'web'
        subprocess.run(['./node_modules/.bin/expo','export','-p','web','--output-dir',str(site)],
                       cwd=MOBILE, env=env, check=True)
        if args.offline or args.recurring:
            import hashlib
            assets = ['/' + p.relative_to(site).as_posix() for p in site.rglob('*') if p.is_file()]
            version = hashlib.sha256((site/'index.html').read_bytes()).hexdigest()[:16]
            worker = (ROOT/'offline-worker.js').read_text().replace('__VERSION__',version).replace('__ASSETS__',json.dumps(assets))
            (site/'offline-worker.js').write_text(worker)
        db_password = keys.get('mysql') or secrets.token_hex(24)
        with contextlib.ExitStack() as stack:
            port = stack.enter_context(database(tmp, db_password, state))
            if with_auth:
                from local_auth import local_auth
                env['SUPABASE_AUTH_URL'] = stack.enter_context(local_auth(tmp,state,keys.get('auth')))
            env.update(PORT='8092', SERVER_ADDRESS='127.0.0.1', APP_LESSON_WEB='true',
                       APP_FIXTURES_UNVERIFIED_REGISTRATION='false' if with_auth else 'true', SPRING_FLYWAY_ENABLED='true',
                       DB_URL=f'jdbc:mysql://127.0.0.1:{port}/folio_lesson', DB_USERNAME='folio',
                       DB_PASSWORD=db_password, JWT_SECRET=keys.get('jwt') or base64.b64encode(secrets.token_bytes(32)).decode(),
                       APP_TOTP_KEY=keys['totp'],
                       APP_AUTH_PERSISTENT='true' if persistent else 'false', APP_RECURRING_ENABLED='true' if args.recurring else 'false')
            jar = tmp/'lesson-backend.jar'
            shutil.copy2(BACKEND/'target/pennypilot-backend-0.0.1-SNAPSHOT.jar',jar)
            with process(['java','-jar',str(jar)], cwd=tmp, env=env) as app:
                for _ in range(120):
                    if app.poll() is not None:
                        raise RuntimeError('Spring Boot exited')
                    try:
                        with http.open('http://127.0.0.1:8092/actuator/health/readiness', timeout=1) as resp:
                            if json.load(resp)['status'] == 'UP':
                                break
                    except OSError:
                        pass
                    time.sleep(.5)
                else:
                    raise RuntimeError('Spring Boot did not become ready')
                password = secrets.token_hex(6)
                if not with_auth:
                    seed(password)
                handler = functools.partial(SimpleHTTPRequestHandler, directory=str(site))
                with ThreadingHTTPServer(('127.0.0.1', 8081), handler) as web:
                    if with_auth:
                        print('\nDhan Folio · http://127.0.0.1:8081\nLocal test inbox · http://127.0.0.1:8025')
                        print('Use a fictional email and a throwaway password. No email leaves this Mac.')
                    else:
                        print(f'\nDhan Folio · http://127.0.0.1:8081\nEmail     {EMAIL}\nPassword  {password}')
                    print('Fictional entries only. Control+C stops the lesson. ' +
                          ('The app saves profiles, sessions and ledgers in '+str(state) if persistent else
                           'This earlier lesson discards the connected data.'), flush=True)
                    if not os.environ.get('LESSON_NO_BROWSER'):
                        webbrowser.open('http://127.0.0.1:8081')
                    web.serve_forever()


if __name__ == '__main__':
    try:
        run()
    except KeyboardInterrupt:
        print('Lesson stopped.')
