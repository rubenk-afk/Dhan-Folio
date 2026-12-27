#!/usr/bin/env python3
"""Create a unique disposable MySQL, run all tests, optionally run Postman, remove only owned resources."""
import argparse, base64, json, os, secrets, shutil, socket, subprocess, time, urllib.request, urllib.error, uuid
from pathlib import Path

root=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--postman', action='store_true')
p.add_argument('--newman', default='newman')
args=p.parse_args()
name='pennypilot-test-'+uuid.uuid4().hex[:12]
env={k:v for k,v in os.environ.items() if not k.startswith(('SPRING_', 'DB_', 'TEST_DB_', 'APP_JWT_', 'APP_FIXTURES_', 'TWILIO_VERIFY_')) and k not in ('JAVA_TOOL_OPTIONS','JDK_JAVA_OPTIONS','JWT_SECRET')}
password=secrets.token_urlsafe(32)
env.update(MYSQL_ROOT_PASSWORD=secrets.token_urlsafe(32),MYSQL_DATABASE='pennypilot_test',MYSQL_USER='pennypilot_test',MYSQL_PASSWORD=password)
app=None; created=False; log=None

def docker(*items, **kw):
    return subprocess.run(['docker',*items],check=True,text=True,**kw)

try:
    docker('run','-d','--name',name,'--label','pennypilot.test-run='+name,
           '--publish','127.0.0.1::3306','--tmpfs','/var/lib/mysql:rw',
           '-e','MYSQL_ROOT_PASSWORD','-e','MYSQL_DATABASE','-e','MYSQL_USER','-e','MYSQL_PASSWORD',
           'mysql:8.4',env=env,capture_output=True)
    created=True
    port=json.loads(docker('inspect','--format','{{json .NetworkSettings.Ports}}',name,capture_output=True).stdout)['3306/tcp'][0]['HostPort']
    for attempt in range(120):
        result=subprocess.run(['docker','exec',name,'sh','-c','MYSQL_PWD="$MYSQL_PASSWORD" mysql -u "$MYSQL_USER" pennypilot_test -e "SELECT 1"'],capture_output=True)
        if result.returncode==0:break
        time.sleep(0.5)
    else:raise RuntimeError('Isolated MySQL did not start')
    url=f'jdbc:mysql://127.0.0.1:{port}/pennypilot_test'
    env.update(TEST_DB_URL=url,TEST_DB_USERNAME='pennypilot_test',TEST_DB_PASSWORD=password)
    print('Testing only:',url,flush=True)
    subprocess.run(['sh','./mvnw','-B','-ntp','verify'],cwd=root,env=env,check=True)
    if args.postman:
        runner=shutil.which(args.newman)
        if runner is None:raise RuntimeError('Install Newman first, or pass --newman /absolute/path/to/newman')
        with socket.socket() as sock:
            sock.bind(('127.0.0.1',0));http_port=sock.getsockname()[1]
        env.update(SPRING_DATASOURCE_URL=url,SPRING_DATASOURCE_USERNAME='pennypilot_test',SPRING_DATASOURCE_PASSWORD=password,
                   SPRING_JPA_HIBERNATE_DDL_AUTO='validate',SPRING_FLYWAY_ENABLED='false',
                   DB_URL=url,DB_USERNAME='pennypilot_test',DB_PASSWORD=password,
                   JWT_SECRET=base64.b64encode(secrets.token_bytes(32)).decode(),SPRING_PROFILES_ACTIVE='prod',
                   SERVER_ADDRESS='127.0.0.1',PORT=str(http_port),
                   APP_FIXTURES_UNVERIFIED_REGISTRATION='true')
        report=root/'target/readiness';report.mkdir(parents=True,exist_ok=True)
        log=(report/'server.log').open('w');os.chmod(report/'server.log',0o600)
        java=str(Path(env['JAVA_HOME'])/'bin/java') if 'JAVA_HOME' in env else 'java'
        app=subprocess.Popen([java,'-jar',str(root/'target/pennypilot-backend-0.0.1-SNAPSHOT.jar')],cwd=root,env=env,stdout=log,stderr=subprocess.STDOUT)
        base=f'http://127.0.0.1:{http_port}'
        for attempt in range(120):
            if app.poll() is not None:raise RuntimeError('Test app exited; see target/readiness/server.log')
            try:urllib.request.urlopen(base+'/api/auth/me',timeout=1)
            except urllib.error.HTTPError as e:
                if e.code==401:break
            except (OSError,urllib.error.URLError):pass
            time.sleep(0.5)
        else:raise RuntimeError('Test app did not become ready')
        subprocess.run([runner,'run',str(root/'postman/PennyPilot.postman_collection.json'),
                        '--env-var','baseUrl='+base,'--timeout-request','10000','--reporters','cli,junit',
                        '--reporter-junit-export',str(report/'postman.xml')],cwd=root,check=True)
finally:
    if app is not None:
        app.terminate()
        try:app.wait(timeout=20)
        except subprocess.TimeoutExpired:app.kill();app.wait()
    if log is not None:log.close()
    if created:
        # Never discover, stop, reset, or remove another container, especially pennypilot-mysql.
        label=docker('inspect','--format','{{index .Config.Labels "pennypilot.test-run"}}',name,capture_output=True).stdout.strip()
        if label==name:docker('rm','-f',name,capture_output=True)
