# Building and testing

Use Java 21 and the checked-in Maven wrapper, which pins Maven 3.9.16 and validates
its distribution SHA-256. On Windows, use `mvnw.cmd` in place of `./mvnw`.

```sh
./mvnw --batch-mode --no-transfer-progress clean verify
./mvnw --batch-mode --no-transfer-progress -Pdependency-upgrades clean verify
pre-commit run --all-files
```

`verify` runs JUnit Jupiter, jqwik properties, MockBukkit tests, and packaging
checks. It also generates `target/site/jacoco/index.html` and
requires at least 75% line coverage and 60% branch coverage. These are regression
floors, not a claim of exhaustive coverage. Surefire and Failsafe XML reports are
under `target/surefire-reports` and `target/failsafe-reports`.

H2 is pinned to 2.2.224 in both dependency sets and ignored by Dependabot.
The `dependency-upgrades` profile remains available for compatibility comparisons.
Keep it synchronized with future dependency decisions.

## What the suite exercises

- Database pooling, prepared parameters (including generated strings), failure
  handling, persistence, shutdown, and reconnects against real embedded H2 and SQLite.
- GUI pagination and boundaries, opening inventories, marking cloned items,
  click routing, drag protection, leaked-item cleanup, drops, and pickups.
- Item metadata, lore, tags, glow, player inventory overflow, messages, lifecycle,
  chat input/cancellation/replacement/timeout, configuration binding/default saves,
  concurrent UTF-8 logging, sounds, and update notifications.
- Webhook JSON and update HTTP behavior against loopback HTTP servers only.
- The final shaded JAR includes relocated HikariCP and BoostedYAML but excludes
  all four provided JDBC drivers, SQLite native resources, and test frameworks.
  Packaging checks also reject JDBC service descriptors referencing absent drivers.
  Embedded database tests use the provided drivers on Maven's test classpath;
  they do not imply that these drivers ship in the deliverable.

MockBukkit 3.133.2 is pinned to the existing Paper 1.21 API and Java 21 target.
Its unimplemented Component inventory factory is bridged in the test fixture;
other inventory/player behavior uses MockBukkit. Scheduler callbacks are captured
with Mockito and invoked explicitly for deterministic Folia scheduling contracts.
MockBukkit aborts are converted into failures in the shared Bukkit fixture, so
unsupported methods cannot silently skip those tests. These tests do not launch
a Minecraft server or establish real Folia thread/region correctness.

## Real MariaDB and MySQL integration tests

Start disposable MariaDB and MySQL databases with an `aliien_test` schema and a
user that can create tables there. The integration test deletes its own
`aliien_entries` table's rows, so never point it at a production database.

```sh
export DB_HOST=127.0.0.1
export DB_USER=aliien
export DB_PASSWORD=integration-password
export MARIADB_PORT=3307
export MYSQL_PORT=3308
./mvnw --batch-mode --no-transfer-progress -Pdatabase-integration clean verify
./mvnw --batch-mode --no-transfer-progress -Pdatabase-integration,dependency-upgrades clean verify
```

Missing settings and unavailable services fail the integration profile; they do
not skip it. It exercises both public connection helpers, bound values, commits,
rollbacks, pooled connections, and shutdown. The services run without TLS, also
checking compatibility with the existing helpers' explicit `useSSL=false`.
It does not cover TLS certificate validation, failover, or cloud authentication.

GitHub Actions provisions MariaDB 11.4 and MySQL 8.4 and runs both dependency sets
on pull requests to `main`. It uploads test and coverage reports even on failure.
Pushes and manual workflow dispatch run formatting/hygiene checks only. Pre-commit
also runs formatting and hygiene checks only. To install the lightweight hook
locally, run `pre-commit install`.

## Minecraft runtime compatibility (pull requests only)

Every PR discovers every published, non-prerelease Paper and Folia version from
1.21.1 through 26.3, including patch releases. The catalog is queried from
[PaperMC's downloads service](https://docs.papermc.io/misc/downloads-service/).
Versions with no published server build cannot be tested: for example, Paper has
no 1.21.2 build, and the first published Folia build in this range is 1.21.4.
Failed metadata requests fail the job instead of silently omitting releases.

For each version, CI chooses the newest stable build when available; otherwise
it tests the newest published build and records its experimental channel. It
never substitutes a different Minecraft version. A matrix artifact records the
exact selected versions, build numbers, download URLs, and SHA-256 checksums.
Java 21 runs the 1.21 releases; Java 25 runs the 26.x releases.

The existing JUnit/jqwik/MockBukkit and database suites run in the verification
jobs. A separate consumer plugin is compiled once against Paper 1.21.1 using
Java 21 and shades the just-built framework into its private namespace. The
same binary then runs inside every selected real server. This catches runtime
linkage and behavior problems that recompiling against newer APIs could hide.

The real-server probe checks framework initialization/idempotence, listener
registration, a real global scheduler callback, item names/lore/model data/glow,
persistent tags, inventory creation and round trips, GUI pagination/fill, YAML
binding, duration/sound parsing, console messages, and shutdown/reinitialization.
The server tests complement the existing mocks; they do not replay every JUnit
case or simulate player clients, GUI clicks, chat, or cross-region concurrency.

Servers use fresh disposable worlds, bind to loopback, and accept the Minecraft
EULA for the test instance. Downloads must match the published SHA-256. A probe
failure, wrong runtime/platform, early exit, timeout, or missing result fails the
job. The final `Minecraft compatibility` check succeeds only when all required
verification and runtime jobs succeed; it can be selected as a required PR check.
Logs and probe results are uploaded even on failure. At most four runtime
jobs run concurrently; newer commits to a PR cancel its obsolete run. None of
these tests run on ordinary pushes or via pre-commit. Commits to an open PR do
trigger an updated PR check, as expected.

To inspect the matrix locally:

```sh
python3 -m unittest discover -s scripts -p 'test_*.py' -v
python3 scripts/minecraft_compatibility.py matrix --output target/compatibility-matrix.json
```

To build the probe locally after running the normal verification suite:

```sh
./mvnw --batch-mode --no-transfer-progress -DskipTests -Djacoco.skip=true install
./mvnw --batch-mode --no-transfer-progress -f compatibility/pom.xml clean package
```

`python3 scripts/minecraft_compatibility.py run --help` describes how to run one
JSON matrix row against the packaged probe. Use a fresh directory, an appropriate
Java runtime, and only disposable data.
