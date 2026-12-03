# Daily MariaDB backup

The Jenkins job [`snapvocab-db-backup`](https://jenkins.thanhthbm.online/job/snapvocab-db-backup/)
runs every day at **07:00 Asia/Ho_Chi_Minh** (00:00 UTC), on agent label `spring`.
It connects to Oracle over SSH and runs the commands written in the Jenkinsfile
directly in Bash. It does not call a backup alias, wrapper, Python script or
systemd service. The former
`snapvocab-backup.timer` is disabled and inactive as of 2026-11-11.
The root-run commands use MariaDB socket authentication and MinIO's existing
container credentials internally; no passwords are committed or logged.

## Jenkins operation

- **Build Now** runs a manual backup; **Console Output** shows the upload
  destination and build result. The three-stage upload-only pipeline passed build
  #6 on 2026-11-11, uploading `backups/2026-11-11T08-00-03Z/snapvocab.sql.gz`.
- **Configure → Pipeline** contains the active inline script. The version in
  [`Jenkinsfile`](Jenkinsfile) documents that configuration; local edits do not
  automatically update this inline Jenkins job.
- Schedule: `TZ=Asia/Ho_Chi_Minh` followed by `0 7 * * *`.
- Concurrent builds are disabled; logs are retained for 30 builds. The agent has
  one executor shared with deployment jobs, so a backup can wait for a build.
- Jenkins downtime does not have the former timer's `Persistent=true` catch-up
  behavior. Check history and use **Build Now** after a missed run.
- Credentials: `oracle-db-backup-ssh` and `oracle-db-backup-known-hosts`.
  The SSH key authenticates as `ubuntu`, with `restrict` disabling PTY and port
  forwarding. There is no forced command; the pipeline sends its own Bash
  commands through SSH and uses passwordless sudo on Oracle. The host key is pinned.
- All three stages contain their actual server commands: prepare, dump/compress,
  and upload. Each stage explicitly
  binds its credentials and runs SSH with the server commands in a heredoc;
  no custom Groovy helper is used. Bash, `mariadb-dump`, `gzip`, `jq` and MinIO
  Client are used; Python is not used by the Jenkins pipeline.
- The dump stage holds the same filesystem lock as the manual backup. Later
  stages operate on this build's timestamped directory. `pipefail` propagates
  dump errors, and `uploaded.ok` is written after `mc cp` succeeds. No checksum,
  metadata file, remote size comparison, download verification or extra archive
  validation is performed by the Jenkins pipeline.
- Each remote step has a one-hour timeout; the entire Jenkins build has a
  70-minute timeout. A lost SSH connection may leave a remote command running
  until its timeout. Inspect the failed stage and local files before retrying.
- Database dumps are not Jenkins artifacts. Detailed dump and MinIO errors are
  retained in root-only `dump.stderr` and `mc.stderr` files on Oracle.

Configuration backups from the migration are private on Oracle at
`/opt/snapvocab/.backups/jenkins-db-backup-20261111T073522Z/`.
The one-time Jenkins init hook and plaintext key staging files were removed.
The non-secret installer sources are `install-jenkins-backup.py` and
`configure-jenkins-backup.groovy`; default mode is for first-time installation and
rejects an existing job. `--update-inline` backs up the existing job, loads the
adjacent Jenkinsfile via a one-time init hook, and queues a verification build.
It restarts Jenkins only after checking for running builds. `--finalize` checks
the expected verification build and a newly uploaded backup, confirms the daily
schedule, keeps the old timer disabled, and removes the init hook/obsolete wrapper.

To return to systemd scheduling, first disable the Jenkins backup job, then run
`sudo systemctl enable --now snapvocab-backup.timer`. Only one scheduler should
be enabled. The retained timer definition uses `Persistent=true`.

## Backup contents

Each run creates this private prefix in the `snapvocab` bucket:

```text
backups/<UTC timestamp>/
  snapvocab.sql.gz
```

The dump includes schema, data, routines, events and triggers. It uses
`--single-transaction --quick` for an InnoDB snapshot. Do not run schema changes
while a dump is in progress. Jenkins uploads only the compressed dump and treats
a successful `mc cp` exit status as completion. Backups stay private; the `public/` rule does not
apply to `backups/`. No remote or local retention/deletion is configured.

Installed files:

- `/usr/local/sbin/snapvocab-backup`: legacy manual Python script (Python 3.11+),
  which retains its original checksum/metadata/verification behavior. Jenkins
  does not invoke this script.
- `/usr/local/bin/mc`: MinIO Client.
- `/etc/systemd/system/snapvocab-backup.service` and `.timer`.
- `/var/backups/snapvocab/<UTC timestamp>/`: local dump, diagnostics and an
  `uploaded.ok` marker after successful upload. Older backup directories may also
  contain checksums and metadata from the previous workflow.

```bash
sudo systemctl start snapvocab-backup.service
sudo systemctl status snapvocab-backup.service --no-pager
sudo systemctl list-timers snapvocab-backup.timer --all
sudo journalctl -u snapvocab-backup.service --since today --no-pager
```

For Jenkins runs, failures are visible in the failed stage and preserve local files.
The legacy service remains available for manual use; its logs are in journald.
Concurrent dumps are prevented with a filesystem lock. No automated restore is
performed; restore into an isolated database before using a backup for recovery.
