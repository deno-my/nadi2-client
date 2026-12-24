# Security Policy

## Reporting a vulnerability

Please report security problems privately. Do not open a public issue, pull request or discussion about a vulnerability.

Use GitHub private vulnerability reporting:

<https://github.com/deno-my/nadi2-client/security/advisories/new>

Include as much as you can:

- what the problem is and what an attacker could do with it
- the affected app, platform and version or commit
- steps to reproduce, or a proof of concept
- any ideas you have for a fix

We aim to acknowledge a report within 5 working days and will keep you updated while we work on a fix. When the fix is released we will credit you in the advisory unless you ask us not to.

Please give us a reasonable time to fix the problem before you disclose it publicly, and do not access, change or delete data that is not yours while you investigate.

## The Nadi Bot backend

The Nadi Bot backend and the service at nadi2.com are not part of this repository and their source is private. They are out of scope for the code here, but we still want to hear about problems with them. Report them through the same private channel above and we will pass them to the right people.

Never include real API keys, passwords or other people's data in a report. If you found a leaked key, tell us where it is rather than using it.

## Supported versions

The project is at an early stage and has no stable release yet. Security fixes go into the `main` branch only.

| Version | Supported |
| --- | --- |
| `main` branch | Yes |
| Anything else | No |

This table will be updated when the first stable release ships.
