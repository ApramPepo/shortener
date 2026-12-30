# k6 performance test

`shortener.js` first checks the app's health endpoint, then exercises the URL
lifecycle: create a short URL, read its stats, follow its redirect without
contacting the destination, and verify the click count increased.

Start the backend and its MongoDB and Redis dependencies, then run the test
from the repository root with [k6](https://k6.io/) installed:

```powershell
docker compose up --build -d backend
k6 run .\k6\shortener.js
```

The default target is `http://localhost:8085` and the default workload ramps
up to 1,000 virtual users over 30 seconds, runs for 2 minutes, then ramps down
over 30 seconds. Set `BASE_URL` to test another instance, and tune the workload
with `VUS`, `RAMP_UP`, `DURATION`, and `RAMP_DOWN`. For example:

```powershell
$env:BASE_URL = 'http://localhost:8085'
$env:VUS = '10'
$env:RAMP_UP = '10s'
$env:DURATION = '5m'
$env:RAMP_DOWN = '10s'
k6 run .\k6\shortener.js
```

Each successful iteration sends four API requests. The app's default rate
limit is 100 requests per minute per client IP. To measure application capacity
instead, set `K6_BYPASS_TOKEN` in both the k6 process environment and the
backend environment to the same secret value. The backend bypass is disabled
when the Spring `prod` or `production` profile is active. Without a configured
token, k6 requests continue to use normal IP rate limiting. The test
intentionally does not spoof client IPs or follow redirects to the external
destination.

For GitHub Actions, add a repository Actions secret named `K6_BYPASS_TOKEN`.
The performance workflow only runs on pushes to `main` and `master`, and
provides the secret to the backend and k6 process only in that workflow. Enable
branch protection for those branches and require reviewed changes before
merging. Pull request runs do not execute the performance workflow.

For a staging deployment, configure the same high-entropy `K6_BYPASS_TOKEN`
for the backend and the k6 runner using your secret manager. Activate a
non-production Spring profile such as `staging`; do not configure this token
for production. Production deployments must activate the Spring `prod` or
`production` profile so the filter disables bypass even if a token is present.
Never put the token in source control or print it in CI logs.

The test fails if checks pass at a rate of 99% or lower, HTTP requests fail at
a rate of 1% or higher, or p95 create, stats, or redirect latency reaches one
second.
