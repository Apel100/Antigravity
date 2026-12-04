# Security Policy

## Reporting a Vulnerability

If you discover a security vulnerability in **Antigravity for Android** (such as OAuth token leakage, privilege escalation in the local gateway/WebView bridge, or unsafe binary execution), please **do not** open a public issue with exploit details.

Instead:
1. Use GitHub **Private Vulnerability Reporting** (if enabled on the repository Security tab), or
2. Open a minimal issue requesting a private contact channel without disclosing sensitive details publicly.

## Credential & Token Hygiene

- Never commit personal OAuth tokens, API keys, GitHub PATs, or `.jks` signing keystores into source files, issues, or pull requests.
- The local gateway (`127.0.0.1:45161`) and userspace runtime run strictly on-device; report any unexpected external network exposure immediately.
