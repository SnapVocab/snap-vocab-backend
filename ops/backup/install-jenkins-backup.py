#!/usr/bin/env python3
"""One-time Oracle installer. Stage the adjacent files, then restart idle Jenkins.

Never prints credentials. Does not disable the existing backup timer.
"""
import datetime
import json
import os
from pathlib import Path
import subprocess
import tempfile
import time
import sys
import xml.etree.ElementTree as ET


def run(*args, **kwargs):
    return subprocess.run(args, check=True, capture_output=True, text=True, **kwargs).stdout


def finalize():
    home = Path(next(m['Source'] for m in json.loads(run('docker', 'inspect', 'jenkins'))[0]['Mounts']
                     if m['Destination'] == '/var/jenkins_home'))
    builds = home / 'jobs/snapvocab-db-backup/builds'
    expected_file = home / 'snapvocab-db-backup-verification-build'
    build = (builds / expected_file.read_text().strip()) if expected_file.exists() else max(
        (p for p in builds.iterdir() if p.name.isdigit()), key=lambda p: int(p.name))
    build_file = build / 'build.xml'
    for attempt in range(25):
        root = ET.parse(build_file).getroot() if build_file.exists() else None
        if root is not None and root.find('result') is not None:
            break
        time.sleep(2)
    assert root is not None and root.findtext('result') == 'SUCCESS', 'Verification build not successful; old timer retained'
    config = ET.parse(home / 'jobs/snapvocab-db-backup/config.xml').getroot()
    schedules = [node.text for node in config.findall('.//spec')]
    assert 'TZ=Asia/Ho_Chi_Minh\n0 7 * * *' in schedules, 'Daily Jenkins schedule missing'
    latest = max(Path('/var/backups/snapvocab').glob('*/uploaded.ok'), key=lambda p: p.stat().st_mtime)
    assert latest.stat().st_mtime >= int(root.findtext('timestamp')) / 1000, 'No newly uploaded backup from this build'
    print('Verification build #' + build.name + ': SUCCESS')
    print('New uploaded backup: ' + latest.parent.name)
    print('Jenkins schedule: daily 07:00 Asia/Ho_Chi_Minh')
    run('systemctl', 'disable', '--now', 'snapvocab-backup.timer')
    # is-enabled/is-active return nonzero for the expected disabled/inactive states.
    for command in ['is-enabled', 'is-active']:
        status = subprocess.run(['systemctl', command, 'snapvocab-backup.timer'], capture_output=True, text=True)
        expected = 'disabled' if command == 'is-enabled' else 'inactive'
        assert status.stdout.strip() == expected, 'Unexpected timer state: ' + status.stdout.strip()
        print('Old timer ' + command + ': ' + status.stdout.strip())
    hook = home / 'init.groovy.d/40-snapvocab-db-backup.groovy'
    hook.unlink(missing_ok=True)
    assert not (home / 'backup-setup-private').exists(), 'Temporary key staging directory was not removed'
    if 'mariadb-dump' in config.findtext('definition/script', ''):
        assert 'command="/usr/local/sbin/jenkins-snapvocab-backup"' not in Path('/home/ubuntu/.ssh/authorized_keys').read_text()
        Path('/usr/local/sbin/jenkins-snapvocab-backup').unlink(missing_ok=True)
    print('Migration complete; one-time hook removed and plaintext staging key absent.')


def update():
    os.umask(0o077)
    import shutil
    source = Path(__file__).resolve().parent
    home = Path(next(m['Source'] for m in json.loads(run('docker', 'inspect', 'jenkins'))[0]['Mounts']
                     if m['Destination'] == '/var/jenkins_home'))
    for job in (home / 'jobs').iterdir():
        builds = job / 'builds'
        if builds.is_dir():
            for build in builds.iterdir():
                if build.name.isdigit():
                    xml = build / 'build.xml'
                    if not xml.exists() or ET.parse(xml).getroot().find('result') is None:
                        raise RuntimeError('A Jenkins build may be running: ' + job.name + '/' + build.name)
    queue = ET.parse(home / 'queue.xml').getroot().find('items') if (home / 'queue.xml').exists() else None
    assert queue is None or not len(queue), 'Jenkins queue is not empty'
    config = home / 'jobs/snapvocab-db-backup/config.xml'
    assert config.exists(), 'Backup job missing'
    stamp = datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')
    backup = Path('/opt/snapvocab/.backups') / ('jenkins-db-backup-inline-' + stamp)
    backup.mkdir(mode=0o700)
    authorized = Path('/home/ubuntu/.ssh/authorized_keys')
    shutil.copy2(config, backup / 'job-config.xml')
    shutil.copy2(authorized, backup / 'authorized_keys')
    lines = authorized.read_text().splitlines()
    count = 0
    for index, line in enumerate(lines):
        if line.endswith(' jenkins-db-backup'):
            old = 'restrict,command="/usr/local/sbin/jenkins-snapvocab-backup" '
            assert line.startswith(old) or line.startswith('restrict ssh-ed25519 '), 'Unexpected backup authorized-key configuration'
            if line.startswith(old):
                lines[index] = 'restrict ' + line[len(old):]
            count += 1
    assert count == 1, 'Expected exactly one backup SSH key'
    inputs = home / 'backup-setup-private'
    assert not inputs.exists(), 'Setup staging directory already exists'
    inputs.mkdir(mode=0o700)
    shutil.copy2(source / 'Jenkinsfile', inputs / 'Jenkinsfile')
    for file in inputs.iterdir():
        os.chown(file, 1000, 1000)
        file.chmod(0o600)
    os.chown(inputs, 1000, 1000)
    hook = home / 'init.groovy.d/40-snapvocab-db-backup.groovy'
    shutil.copy2(source / 'configure-jenkins-backup.groovy', hook)
    os.chown(hook, 1000, 1000)
    hook.chmod(0o600)
    (home / 'snapvocab-db-backup-verification-build').write_text(
        (home / 'jobs/snapvocab-db-backup/nextBuildNumber').read_text())
    authorized.write_text('\n'.join(lines) + '\n')
    print('Previous configuration saved at ' + str(backup), flush=True)
    run('docker', 'restart', 'jenkins')
    print('Jenkins restarted; inline backup verification build queued.', flush=True)


def main():
    os.umask(0o077)
    source = Path(__file__).resolve().parent
    home = Path(next(m['Source'] for m in json.loads(run('docker', 'inspect', 'jenkins'))[0]['Mounts']
                     if m['Destination'] == '/var/jenkins_home'))
    # Completed builds have a result; running builds do not.
    for job in (home / 'jobs').iterdir():
        builds = job / 'builds'
        if builds.is_dir():
            for build in builds.iterdir():
                if build.name.isdigit():
                    xml = build / 'build.xml'
                    if not xml.exists() or ET.parse(xml).getroot().find('result') is None:
                        raise RuntimeError('A Jenkins build may be running: ' + job.name + '/' + build.name)
    queue = ET.parse(home / 'queue.xml').getroot().find('items') if (home / 'queue.xml').exists() else None
    if queue is not None and len(queue):
        raise RuntimeError('Jenkins queue is not empty')
    assert not (home / 'jobs/snapvocab-db-backup').exists(), 'Backup job already exists'
    assert not (home / 'snapvocab-db-backup-setup.complete').exists(), 'Setup already completed'
    stamp = datetime.datetime.now(datetime.timezone.utc).strftime('%Y%m%dT%H%M%SZ')
    backup = Path('/opt/snapvocab/.backups') / ('jenkins-db-backup-' + stamp)
    backup.mkdir(parents=True, mode=0o700)
    import shutil
    for name in ['credentials.xml', 'config.xml', 'queue.xml']:
        shutil.copy2(home / name, backup / name)
    authorized = Path('/home/ubuntu/.ssh/authorized_keys')
    shutil.copy2(authorized, backup / 'authorized_keys')

    inputs = home / 'backup-setup-private'
    inputs.mkdir(mode=0o700)
    try:
        with tempfile.TemporaryDirectory(prefix='jenkins-backup-key-') as temp:
            key = Path(temp) / 'id_ed25519'
            run('ssh-keygen', '-q', '-t', 'ed25519', '-N', '', '-C', 'jenkins-db-backup', '-f', str(key))
            with authorized.open('a') as file:
                file.write('\nrestrict ' +
                           key.with_suffix('.pub').read_text().strip() + '\n')
            shutil.copy2(key, inputs / 'id_ed25519')
        public = Path('/etc/ssh/ssh_host_ed25519_key.pub').read_text().split()
        (inputs / 'known_hosts').write_text('140.245.123.111 ' + ' '.join(public[:2]) + '\n')
        shutil.copy2(source / 'Jenkinsfile', inputs / 'Jenkinsfile')
        for file in inputs.iterdir():
            os.chown(file, 1000, 1000)
            file.chmod(0o600)
        os.chown(inputs, 1000, 1000)
        hook = home / 'init.groovy.d/40-snapvocab-db-backup.groovy'
        assert not hook.exists(), 'Init hook already exists'
        shutil.copy2(source / 'configure-jenkins-backup.groovy', hook)
        os.chown(hook, 1000, 1000)
        hook.chmod(0o600)
        print('Configuration backed up at ' + str(backup), flush=True)
        run('docker', 'restart', 'jenkins')
        print('Jenkins restarted; inspect setup marker and verification build. Old timer remains enabled.', flush=True)
    except Exception:
        shutil.rmtree(inputs, ignore_errors=True)
        raise


if __name__ == '__main__':
    if sys.argv[1:] == ['--finalize']:
        finalize()
    elif sys.argv[1:] == ['--update-inline']:
        update()
    else:
        main()
