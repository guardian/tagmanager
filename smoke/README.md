# Packaged Tag Manager read smoke

With a release-format Debian package already built, run from the repository root:

```sh
./smoke/run /absolute/path/to/tag-manager.deb
```

Use Linux (or a Linux VM), Java 11, sbt, Bash, `dpkg-deb`, `curl`,
`bubblewrap` (`bwrap` with unprivileged user namespaces enabled), `socat`, and
Docker Compose v2 with access to the local Docker socket at `/var/run/docker.sock`.
The application is extracted, not installed; no maintainer scripts or systemd
units run. To build a local candidate use the frontend, icons and
`Debian/packageBin` steps in [CI](../.github/workflows/ci.yml).

The runner creates a unique Compose project and checks ownership of the
loopback-only port and the reported MiniStack version before writing anything.
Keep the image tag in `compose.yaml` and the expected version in `Smoke.scala`
and its test in sync. The real `cloudformation/pillar-dynamo.yaml` is applied
whole with `Stage=DEV`. A successful run checks that the table is active, that
the packaged app starts, that `/api/pillar/:id` rejects a request without a
cookie (HTTP 401), and that the authenticated request returns the exact
synthetic numeric ID and name (HTTP 200).

The app loads synthetic DEV properties, PanDomain settings and the editorial
permissions cache from MiniStack S3. The harness generates a fresh signing
key and grants one synthetic user `tag_manager_access`. The cookie does not
claim prior Tag Manager validation, so Tag Manager must check that permission
itself. No real cookies, SSO, secrets or editorial data are used.

The app has a clean environment, private home and PID/network namespaces, and
no host credentials or host networking. Its only outward connection is a Unix
socket relay to the verified MiniStack port. The app's AWS SDK points S3
(including the separate editorial permissions client) and DynamoDB at the
relay on private loopback. EC2 metadata and unrelated workers are disabled
for this invocation only. The harness uses a separate Unix socket to call
the app; its HTTP port is not reachable on the host network.

On failure, the runner prints bounded app and emulator logs and stack
events for provisioning failures. It removes the extracted package and stops
the app and its relays. Compose removes only the per-run containers and volumes.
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
when a downstream job is retried. Tag Manager publication requires the build,
harness checks and packaged read smoke to succeed. Certificates still require
the build, but neither smoke job gates their publication.

Both publications remain eligible on `main` pushes, manual dispatches and
same-repository PRs that can use the release role. Fork and Dependabot PRs run
the credential-free jobs without attempting publication.

Before merging, verify this on a hosted runner with an authorized release
test: compare the artifact IDs in smoke and publication logs, including a
downstream rerun; then exercise a wrong or missing pillar fixture and, in
a separate run with a passing smoke, a failing harness check. In both failure
runs, Tag Manager publication must be skipped and certificates must remain
eligible. Check the fork, same-repo PR, push and manual cases against the
repository's OIDC trust and branch protection settings.
