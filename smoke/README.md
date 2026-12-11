# Packaged Tag Manager read smoke

Use Java 11, sbt, Bash, and Docker Compose v2 on Linux or macOS.
On Linux, the runner uses `/var/run/docker.sock`. On macOS, start Docker
Desktop and install GNU coreutils (`brew install coreutils`). The runner
prefers `~/.docker/run/docker.sock` and falls back to `/var/run/docker.sock`.
Keep the checkout and package in directories shared with Docker Desktop.

To test a local candidate, run from the repository root:

```sh
./scripts/test-smoke.sh
```

With no arguments, the script uses `target/tag-manager_1.0_all.deb` if it
exists. Otherwise, it builds the frontend, icons, and Debian package before
running the smoke test. For the build, use the Node.js version in
[`.nvmrc`](../.nvmrc). To test a downloaded CI package instead, pass its
absolute path or a path relative to your current directory:

```sh
./scripts/test-smoke.sh ~/Downloads/tag-manager.deb
```

The Java 11 runner container extracts the application, but does not install it,
run maintainer scripts, or start systemd.

The wrapper calls `smoke/run`, which also accepts an absolute package path when
called directly. `smoke/run` stages the harness jars with sbt, then creates a
unique Compose project. The Java runner shares the fresh MiniStack container's
loopback-only network namespace and verifies isolation and service availability
before provisioning. The MiniStack image is pinned by digest in `compose.yaml`.
The real `cloudformation/pillar-dynamo.yaml` is applied whole with `Stage=DEV`.
A successful run checks that the table is active, that the packaged app starts,
that `/api/pillar/:id` rejects a request without a cookie (HTTP 401), and that
the authenticated request returns the exact synthetic numeric ID and name
(HTTP 200).

The app loads synthetic DEV properties, PanDomain settings and the editorial
permissions cache from MiniStack S3. The harness generates a fresh signing
key and grants one synthetic user `tag_manager_access`. The cookie does not
claim prior Tag Manager validation, so Tag Manager must check that permission
itself. No real cookies, SSO, secrets or editorial data are used.

The Java runner mounts only the staged harness jars, the untouched `.deb`,
and the deployment template, all read-only. The app starts with a clean
environment and temporary home. Its AWS SDK points S3 (including the separate
editorial permissions client) and DynamoDB at MiniStack on loopback. Neither
container has an external network interface or publishes ports. For this
invocation only, the AWS credential chain skips EC2 metadata, the stage
discovery client points at a closed loopback port, and unrelated workers
are disabled.

On failure, the runner prints bounded app and emulator logs and stack
events for provisioning failures. The app and extracted package live only
in the Java runner container. `smoke/run` removes its staging directory and
Compose removes only the per-run containers and volumes.
Formatting and unit tests do not need Docker or a `.deb`:

```sh
cd smoke
sbt scalafmtCheckAll scalafmtSbtCheck test
```

This is a release-artifact check, not a replacement for application tests or
deployed CODE checks. It does not validate EC2 installation, systemd,
deployed routing, IAM, cross-account access or live SSO and permissions.

## Release gate

The `CI` job builds and uploads one release candidate. The read smoke and Tag
Manager publication download it by the same upload's artifact ID, including
when a downstream job is retried. The read smoke job checks harness formatting
and runs unit tests before launching Compose. Tag Manager publication requires
that job to succeed. Certificate publication only requires the build.

Both publications remain eligible on `main` pushes, manual dispatches and
same-repository PRs that can use the release role. Fork and Dependabot PRs run
the credential-free jobs without attempting publication.

Before merging, verify this on a hosted runner with an authorized release
test: compare the artifact IDs in smoke and publication logs, including a
downstream rerun; then exercise a wrong or missing pillar fixture and, in a
separate run, a failing harness check. The latter should stop the job before
Compose starts. In both failure runs, Tag Manager publication must be skipped
and certificates must remain eligible. Check the fork, same-repo PR, push and
manual cases against the repository's OIDC trust and branch protection settings.
