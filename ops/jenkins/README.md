# Backend deployment on Oracle

[Jenkins](https://jenkins.thanhthbm.online/job/snapvocab-backend/) runs the
backend pipeline on the `spring` agent. Production serves the
[SnapVocab API](https://api.snapvocab.thanhthbm.online) through Nginx. For local
development, use the [backend quick start](../../README.md#run-locally).

## GitHub webhook and Jenkins job

1. In GitHub, open the backend repository's **Settings → Webhooks**. Set the
   payload URL to `https://jenkins.thanhthbm.online/github-webhook/`, select
   `application/json` and **Just the push event**, and keep TLS verification
   enabled. Use the same webhook secret already configured in Jenkins.
2. In Jenkins, configure `snapvocab-backend` as **Pipeline script from SCM**.
   Use the Git URL `https://github.com/SnapVocab/snap-vocab-backend.git`, the
   `github-snapvocab` credential, branch `*/prod`, and script path `Jenkinsfile`.
   Enable **GitHub hook trigger for GITScm polling**. The hook checks `prod`
   after a push. The job has no polling schedule.
3. Check **Recent deliveries** in GitHub for a successful webhook response.
   Use **Build History** in Jenkins to confirm the build and deployment result.

[configure-backend-webhook.groovy](configure-backend-webhook.groovy) documents the
one-time migration that applied these settings to the existing job.

## Production files

| On Oracle | Purpose |
| --- | --- |
| `/opt/snapvocab/docker-compose.yml` | Backend service. The repo source is [compose.production.yml](compose.production.yml). |
| `/opt/snapvocab/.env.prod` | Runtime settings and secrets. Use [the env example](../../.env.example) to look up the variable names. |
| `/opt/snapvocab/.deployed-image` | Image from the last successful deployment. |
| `/opt/snapvocab/.previous-image` | Image available for rollback. |

The Compose service uses host networking to reach MariaDB and Redis and binds the
API to `127.0.0.1:8080`. The host's HTTPS proxy uses the
[Nginx configuration](../nginx/snapvocab-api.conf). Edit `.env.prod` on Oracle
and recreate the container through Jenkins when runtime values change.
Runpod Serverless requires a remote `AI_SERVICE_URL` and a `RUNPOD_API_KEY`.

## Pipeline and recovery

The [Jenkinsfile](../../Jenkinsfile) checks the deployment inputs, packages the
application with Maven on Java 17 without running the test suite, and pushes an
image to GHCR tagged `build-<number>-<commit>`. When `DEPLOY_PRODUCTION` is
enabled, Jenkins updates the backend and checks `/api/collections/system`. If
the update or check fails, Jenkins attempts to restore the previous image when
one is available.

To check the running service, connect with `ssh oracle` and run:

```bash
curl --fail http://127.0.0.1:8080/api/collections/system
sudo docker logs --tail=100 snapvocab-backend
```

To roll back manually on Oracle:

```bash
sudo sh -c '
  set -eu
  cd /opt/snapvocab
  export BACKEND_IMAGE="$(cat .previous-image)"
  export IMAGE_TAG=rollback
  docker compose -p snapvocab up -d --no-deps backend
  curl --fail http://127.0.0.1:8080/api/collections/system
  printf "%s\n" "$BACKEND_IMAGE" > .deployed-image
  chown 1000:1000 .deployed-image
'
```

Image rollback leaves database changes in place. See the
[database backup guide](../backup/README.md) for backup and verification steps.
