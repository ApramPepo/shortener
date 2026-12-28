# Contributing

Feedback, pull requests, issue reports, and forks are welcome and encouraged. If you try this project and find a problem, have an improvement idea, or notice a gap in the documentation, please share it.

## Ways to contribute

- **Report problems:** Open an issue describing what happened, what you expected, and how to reproduce the problem.
- **Suggest improvements:** Open an issue for a feature, configuration change, test, documentation update, or architecture proposal.
- **Submit code:** Fork the repository, create a branch, make a focused change, and open a pull request.
- **Fork the project:** Build or adapt the project for your own needs. If you discover a fix or useful improvement, consider sharing it back.
- **Improve documentation:** Submit corrections or additions to the README, agent guide, or files under `docs/`.

## Before opening an issue or pull request

Please include enough detail for maintainers to understand and reproduce the concern:

- The steps taken and expected behavior.
- The actual behavior or error output.
- Relevant environment details, such as operating system, Java version, Docker version, and whether the issue occurs locally or with Compose.
- Log excerpts or screenshots where appropriate.
- The smallest example or API request that reproduces the problem.

Search existing issues before opening a new one to avoid duplicate reports.

## Development setup

Use Docker Compose for the full integration environment:

```powershell
docker compose up --build
```

For backend-only development, start MongoDB and Redis and run the application with the Maven Wrapper:

```powershell
docker compose up -d mongodb redis
./mvnw spring-boot:run
```

The backend is available at `http://localhost:8085`.

## Pull request expectations

- Keep changes focused and describe the problem being solved.
- Follow the existing package structure and coding style.
- Add or update tests for behavior changes.
- Update related documentation when API, configuration, architecture, or setup behavior changes.
- Place architecture decision records under `docs/adr/`.
- Do not commit secrets or environment-specific credentials.
- Review the diff for unrelated changes before submitting.

For architecture changes or a significant tradeoff, add or update an ADR in `docs/adr/` before implementation where practical.

## Validation

Run the smallest relevant checks before submitting:

```powershell
./mvnw test
docker compose config --quiet
```

For API or load-sensitive changes, also run the k6 lifecycle test against a running backend:

```powershell
docker compose up --build -d backend mongodb redis
k6 run ./k6/shortener.js
```

Stop and remove the local containers after validation:

```powershell
docker compose down -v
```

## Security-sensitive reports

For a security issue, do not publish sensitive exploit details or credentials in a public issue. Provide the report privately to the repository owner or maintainers through an appropriate private channel.

## Contributor conduct

Be respectful, constructive, and specific. Good feedback helps maintainers understand the problem and collaborate on a practical solution.
