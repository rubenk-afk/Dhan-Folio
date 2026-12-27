"""Fetch pinned Supabase Auth and Mailpit releases into this project on Apple Silicon."""
import hashlib
from pathlib import Path
import platform
import shutil
import subprocess
import tarfile
import tempfile

ROOT = Path(__file__).resolve().parent
DEST = ROOT/'.tools'
RELEASES = [
    ('https://github.com/supabase/auth/releases/download/v2.200.0/auth-v2.200.0-darwin-arm64.tar.gz',
     'efd84a45ee53120da82cc469773c1cedd19c315dc4d271d57033b15b12b17a83', 'auth'),
    ('https://github.com/axllent/mailpit/releases/download/v1.35.1/mailpit-darwin-arm64.tar.gz',
     'b4a10f859ceaef30f19aa320571a4ea0c885d127e67dcede2bb4da66dd15443a', 'mailpit')
]


def install():
    if (platform.system(), platform.machine()) != ('Darwin', 'arm64'):
        raise SystemExit('This helper is for Apple Silicon Macs. See auth/README.md.')
    if DEST.exists():
        raise SystemExit('auth/.tools already exists. No changes made.')
    with tempfile.TemporaryDirectory(dir=ROOT) as folder:
        stage = Path(folder)/'bin'
        stage.mkdir()
        for url, digest, binary in RELEASES:
            print('Downloading',binary,flush=True)
            archive = Path(folder)/(binary+'.tar.gz')
            subprocess.run(['curl','--proto','=https','--proto-redir','=https','-fsSL',
                            '--max-time','180',url,'-o',archive],check=True)
            if hashlib.sha256(archive.read_bytes()).hexdigest()!=digest:
                raise SystemExit('Checksum mismatch for '+binary)
            with tarfile.open(archive,'r:gz') as tar:
                for entry in tar:
                    path = Path(entry.name)
                    if not entry.isfile() or '..' in path.parts or path.is_absolute():
                        continue
                    if entry.name!=binary and not (binary=='auth' and entry.name.startswith('migrations/')):
                        continue
                    dest = stage/path
                    dest.parent.mkdir(parents=True,exist_ok=True)
                    with tar.extractfile(entry) as src, dest.open('wb') as out:
                        shutil.copyfileobj(src,out)
                    if entry.name==binary:
                        dest.chmod(0o755)
        stage.rename(DEST)
    print('Ready. Start Lesson 3.command from the project folder.')


if __name__ == '__main__':
    install()
