# Public Preview catalog and GitHub connection continuity

This candidate keeps APK installation and the owner's device-held signing key unchanged.
The public Preview lookup requests exactly one fixed raw HTTPS JSON file in the
owner's repository (dot-preview-public-catalog/preview.json). It does not send a
GitHub access token. The publisher records only the canonical, fully verified
build and its exact artifact ZIP, check suite, four receipt ids, SHA-256, size,
CI certificate pin and expiry after a successful independent APK verification.
Never publish pending or failed builds, older version codes, or a replacement
for the same version. Publication is to that dedicated branch only, not main,
official releases, or any private key. The app trusts the repository's HTTPS
metadata as it previously trusted the GitHub API. This is not a privately
signed catalog. The actual transfer and installation keep the existing archive
digest, exact build metadata, code and app package checks, pinned CI APK signer
and local owner-signature verification; the private key is never uploaded.
The existing public artifact transport is available without an account.
The direct GitHub API lookup remains only as a compatibility fallback for a
404 before any catalog has been accepted. No fallback for bad metadata,
rollback, later disappearance, or other HTTP failures. The highest accepted
version and its identity are stored; authenticated and anonymous lookups share
one public catalog cache. An expired archive is not newly offered.

A GitHub device authorization now begins polling when its code arrives instead
of requiring the user to reopen the browser button. The application-owned
controller survives Activity/screen recreation, deduplicates requests and
rejects stale work on explicit cancellation; saving is non-interruptible from
the UI. No pending device code survives Android process death. Existing
AndroidKeyStore alias, encrypted AtomicFile path, associated OAuth client id,
token expiry, public-only scope and no refresh token rules remain unchanged.
A failed key/credential read is distinct from missing or expired credentials;
a provider 401 disables token use without deleting the existing file or key,
and validated new authorization can replace it. Explicit disconnect still
removes the credential. An actual device upgrade and credential reauthorization
are not proved by these host checks.

Independent evidence: public manifest retrieved without Authorization from
the fixed raw GitHub URL; existing verified Preview 69 ZIP fetched using the
public artifact mirror without a GitHub account, 125,521,042 bytes and
SHA-256 4a3565f987c56bc868fd75ada6df3133ccf3c9922f6ef62b53b5d87ffd05660f
exactly match the verified canonical artifact. Host Kotlin/JVM 2.1.20 with real
JUnit/JSON and coroutine runtime exercised the controller and parser/transport
with test stubs for Android-only environment, eight tests pass. No actual phone
or Android UI/store test is implied. Android test classes retain Robolectric
configuration; actual full CI required. 
