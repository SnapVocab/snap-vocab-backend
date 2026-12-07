# SnapVocab Backend

Spring Boot API for SnapVocab, an English vocabulary app. It handles authentication,
vocabulary collections, reviews, quizzes, and image scans. The AI worker and admin
dashboard are maintained in separate repositories.

## Run locally

Install Git, JDK 17, and Docker with Compose v2.

```bash
git clone https://github.com/SnapVocab/snap-vocab-backend.git
cd snap-vocab-backend
cp .env.example .env
docker compose -f compose.dev.yml up -d --wait
sh ./mvnw -Dspring-boot.run.profiles=dev -Dspring-boot.run.arguments=--server.address=127.0.0.1 spring-boot:run
```

On Windows PowerShell:

```powershell
git clone https://github.com/SnapVocab/snap-vocab-backend.git
Set-Location snap-vocab-backend
Copy-Item .env.example .env
docker compose -f compose.dev.yml up -d --wait
.\mvnw.cmd '-Dspring-boot.run.profiles=dev' '-Dspring-boot.run.arguments=--server.address=127.0.0.1' spring-boot:run
```

- **Swagger UI** at `http://127.0.0.1:8080/swagger-ui/index.html`
- **Quick API check** at `http://127.0.0.1:8080/api/collections/system`
- **Local admin** signs in with `admin@snapvocab.com` and password `admin`. The
  first startup creates the database schema and seeds this account.

Compose starts MariaDB on port 3307, Redis on 6379, and S3-compatible storage
on 9000. Stop them with `docker compose -f compose.dev.yml down`. Database and
object data persist in Docker volumes.

## Environment variables

[.env.example](.env.example) contains working local values and documents the
variables used on Oracle. Local storage runs on [Silo](https://github.com/pgsty/silo)
and uses the same `MINIO_*` settings as production.

- For image scans, set `AI_SERVICE_URL` to your
  [AI worker](https://github.com/SnapVocab/snap-vocab-ai). If the worker uses a
  token, set `AI_SERVICE_TOKEN` to its `SERVICE_TOKEN`.
- For email delivery, set `DEV_MAIL_USERNAME` and `DEV_MAIL_PASSWORD`.
- For pronunciation assessment, set `AZURE_SPEECH_KEY` and the Azure region and
  endpoint for your resource.

The API starts without those optional services. Start it from the repository
root so Spring can load `.env`. Jenkins gets production values from
`/opt/snapvocab/.env.prod` on Oracle.

## Tests and deployment

Run `sh ./mvnw test` on macOS/Linux or `.\mvnw.cmd test` on Windows. For
database-backed integration tests, use a dedicated test database and set
`SNAPVOCAB_TEST_DB_URL`, `SNAPVOCAB_TEST_DB_USERNAME`, and
`SNAPVOCAB_TEST_DB_PASSWORD`. The [deployment pipeline](Jenkinsfile) packages
the application without running the Maven test suite.

Pushes that change `prod` trigger Jenkins. See the
[production deployment guide](ops/jenkins/README.md) and the
[database migration guide](migration/README.md).
