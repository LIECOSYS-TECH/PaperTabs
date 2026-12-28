# Reporting Issues & Feedback

PaperTabs does **not** accept pull requests or code contributions (see [LICENSE.md](LICENSE.md), Section 6). Bug reports and feature requests are welcome through GitHub Issues. Without a GitHub account, email [support@liecosys.xyz](mailto:support@liecosys.xyz?subject=PaperTabs%20help) with "PaperTabs" in the subject. The [code of conduct](CODE_OF_CONDUCT.md) applies there.

## Security vulnerabilities

Do **not** open a public issue. Email [security@liecosys.xyz](mailto:security@liecosys.xyz?subject=PaperTabs%20security%20report), or open the repository's **Security** tab and choose **Report a vulnerability**. See [SECURITY.md](SECURITY.md).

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

For anything the license says needs prior written permission (redistribution, commercial use), email [legal@liecosys.xyz](mailto:legal@liecosys.xyz?subject=PaperTabs%20license), or open an issue titled "Permission request", with who you are, what you want to do, and for how long.

## Maintainer note

Releases are automated. A commit on the default branch has a [Conventional Commits](https://www.conventionalcommits.org/) subject (`feat:`, `fix:`, `security:`, `docs:` and so on, 72 characters at most). Its description lists what a user will notice, one change per line. Each line starts with `New:`, `Changed:`, `Fixed:`, `Security:` or `Removed:`. The release notes and `CHANGELOG.md` are made from those lines. Without them, the subject of a `feat`, `fix`, `security`, `perf` or `revert` commit is used instead. Commits of any other type (`docs`, `test`, `build`, `ci`, `chore`, `refactor`, `style`) are left out unless they have such lines.
