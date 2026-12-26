# Manifest permissions

All variants use INTERNET and ACCESS_NETWORK_STATE for sockets, network checks and route cancellation. Only Debug and InternalRc declare ACCESS_LOCAL_NETWORK. No camera or broad storage permission is requested. Document access depends on a provider URI grant.

On API 37 or newer, test the initial denial, subsequent grant, revocation during file selection and relock after the permission dialog. No socket, listener or discovery should start before permission is granted and the user reopens exchange. Verify that a pending transfer never resumes automatically. On API 26–36 the extra prompt must not appear.

The host APK check verifies the exact permission set and target for each package. Runtime consent, network behavior and user interaction still require device testing.
