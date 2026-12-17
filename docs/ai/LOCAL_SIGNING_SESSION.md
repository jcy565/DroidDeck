# Local signing session — experimental, 2026-12-17

The original Termux PKCS12 remains in Termux. Neither private key nor password is sent to GitHub or written by the new tool. Once mode (default) checks the trusted AI branch. Optional --watch polls every 15 minutes for at most eight hours, prompting only for the first eligible build; the password stays in process memory for the session. Stopping Termux, a process kill, error, or expiry ends that authorization. Python cannot guarantee secure memory erasure. Android's normal install confirmation still applies.

Run from a reviewed local copy of tools/offline-ai/local-update-session.py:
    pkg install python gh aapt apksigner
    python local-update-session.py
    python local-update-session.py --watch

If the installed version is not visible to Termux, supply --installed-version with the actual current versionCode. Canceling installation leaves the old app intact and the verified APK in Download; restart or open it manually. No silent install, new key, or automatic publication. The tool never executes scripts from downloaded artifacts. It only selects successful push builds on ai-quality-apk-check, not unreviewed upstream candidates. Promotion of a candidate to that trusted branch remains a separate operation. No changes to main or the existing release workflow.

Local Python compile and four mock unit tests passed (signer formats/rejection, hash/version, CI provenance, installed version fallback). Actual Termux, signing key, Android install, network and long-running process behavior remain unverified. Not a stable release.
