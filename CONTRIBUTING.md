# Reporting problems and ideas

Thank you for taking the time. PaperTabs does **not** accept pull requests or code contributions (see [LICENSE.md](LICENSE.md), Section 6). Bug reports and ideas are welcome, and this page says how to make them count. The [code of conduct](CODE_OF_CONDUCT.md) applies everywhere in this repository.

| You want to | Do this |
| --- | --- |
| Report a security problem | **Never as a public issue.** Email [security@liecosys.xyz](mailto:security@liecosys.xyz?subject=PaperTabs%20security%20report), or open the **Security** tab and choose **Report a vulnerability**. See [SECURITY.md](SECURITY.md#reporting-a-vulnerability) |
| Report a bug | Open an issue with the **Bug report** form |
| Suggest something | Open an issue with the **Feature request** form |
| Get help, or write without a GitHub account | Email [support@liecosys.xyz](mailto:support@liecosys.xyz?subject=PaperTabs%20help) with "PaperTabs" in the subject |
| Use the code beyond the license | Email [legal@liecosys.xyz](mailto:legal@liecosys.xyz?subject=PaperTabs%20license), or open an issue titled "Permission request", with who you are, what you want to do, and for how long |

## Before you post

- **Never include real note contents, backup files or passphrases.** Make a small example note that shows the same problem. In PaperTabs, screenshots are blocked until you turn that off in Settings. Turn it on again afterwards.
- Look whether the newest release still has the problem, and whether an issue for it exists.

## Bug reports

These details get a bug fixed faster:

1. The PaperTabs version, from the bottom of Settings
2. The Android version and the phone
3. The exact steps, and what you expected
4. What happened instead
5. Whether it happens every time
6. What is special about your phone: a large font, a tablet, another launcher, a keyboard app, battery saving

## Feature requests

Describe the problem you want solved, not only the solution. PaperTabs is offline by design, so it won't add network access, cloud sync, accounts or telemetry.

## How releases are made

Releases are automated. A commit on the default branch has a [Conventional Commits](https://www.conventionalcommits.org/) subject (`feat:`, `fix:`, `security:`, `docs:` and so on, 72 characters at most). Its description lists what a user will notice, one change per line. Each line starts with `New:`, `Changed:`, `Fixed:`, `Security:` or `Removed:`. The release notes and [CHANGELOG.md](CHANGELOG.md) are made from those lines. Without them, the subject of a `feat`, `fix`, `security`, `perf` or `revert` commit is used instead. Commits of any other type (`docs`, `test`, `build`, `ci`, `chore`, `refactor`, `style`) are left out unless they have such lines.
