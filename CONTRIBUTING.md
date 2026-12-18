# Reporting Issues & Feedback

PaperTabs does **not** accept pull requests or code contributions (see [LICENSE.md](LICENSE.md), Section 6). Bug reports and feature requests are welcome through GitHub Issues.

## Security vulnerabilities

Do **not** open a public issue. Use GitHub's private reporting: open the repository's **Security** tab and choose **Report a vulnerability**. See [SECURITY.md](SECURITY.md).

## Bug reports

Open an issue with the **Bug report** form. Including the details below helps get it fixed faster:

- PaperTabs version (Settings, or the release you installed)
- Android version and device model
- Exact steps to reproduce, and what you expected to happen
- What actually happened (screenshots are welcome; **never include real note contents or backup files**)
- Whether it happens every time

## Feature requests

Open an issue with the **Feature request** form. Describe the problem you want solved, not only the solution. PaperTabs is offline by design, so it won't add network access, cloud sync, accounts, or telemetry.

## Permission requests

For anything the license says needs prior written permission (redistribution, commercial use), open an issue titled "Permission request" with who you are, what you want to do, and for how long.

## Maintainer note

Releases are automated. Commits on the default branch must follow [Conventional Commits](https://www.conventionalcommits.org/) (`feat:`, `fix:`, `security:`, `perf:`, `refactor:`, `docs:`; add `!` for breaking changes) because release notes and `CHANGELOG.md` are generated from them. `chore`, `ci`, `build`, `test`, and `style` commits are left out of the changelog.
