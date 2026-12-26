# Background graphics analysis

Independent base c82c540249777005fd4a2f3bd17f4f739b0e7921. The former recommendation ran under rememberCoroutineScope. Disposing the dialog cancelled that scope and discarded the review. An activity stopping alone does not establish the cause of the device report.

## Scope and recovery

Opening game optimization while visible starts bounded local file analysis. Explicit recommendations re-read the files, owned prefix, runtime, backup state and device profile before running local inference. GraphicsAnalysisService is non-exported, uses the existing dataSync permission for local file processing and starts foreground before executing. No action starts at boot. A per-attempt notification action and the reopened optimization screen can cancel. Notification visibility depends on user permissions and channel settings. The notification opens DroidDeck. Reopen the same game's optimization dialog to see the result.

LocalJobCoordinator owns a single reservation through worker cleanup. Its observable in-memory state retains up to eight recent targets. No screen context, file contents or generated answer is written to the interruption marker. Only the digest of the pending target is retained in app-private preferences. A detected interruption asks for a manual rescan. The service uses START_NOT_STICKY. A force-stop, process kill or eviction can lose the preview. No model or approval is automatically replayed.

The monitor checks Android memory pressure, game state and a five-minute elapsed limit. Cancellation targets the worker thread associated with the job. The global game gate, model verification, native deadline and 4 GB cap remain in force. Blocking I/O and worker shutdown may take time. A review never writes game settings. Only the existing approval action enters GraphicsOptimizationCoordinator, including fresh profile, digest, backup and restore checks.

## Validation

Standalone Kotlin 1.9.24 with Compose compiler 1.5.14, Compose 1.6.1 and Robolectric API 34 android-all classes compiled the service, worker client, UI and UI test source. Host JUnit used a temporary context, session, runtime preferences, library, diagnostics and model substitutes. It exercised production inventory, coordinator, jobs, notification receiver, approval transaction and byte restoration. The injected model executes on a dedicated thread without an Android service. Android Gradle configuration failed with SDK location not found. No Compose runtime, OS foreground scheduling, actual notification, model inference or phone result is claimed.

Host JUnit passed 30 tests with simulated Android services and model responses, including the synthetic eight-file, twelve-field case. The Compose flow test compiled with test substitutes. Android execution requires an SDK unavailable here.

Run GraphicsJobTest, LocalJobCoordinatorTest, GraphicsInventoryTest, GraphicsIniTest and UniversalGraphicsFlowTest in Android CI. On a device exercise app switching, notification cancellation, notification denial, reopening before and after completion, session launch and low RAM. Confirm stale-file refusal and restore after explicit approval. Reuse the coordinator next for resumable Hanpa draft generation, retaining its existing checkpoint and approval logic. Downloads, installs and other tasks were not migrated here.

## Platform references

The project compiles and targets SDK 34. Reviewed [foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types), [start restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start), [notification permission](https://developer.android.com/develop/ui/compose/notifications/notification-permission), and Android 17 changes [for all apps](https://developer.android.com/about/versions/17/behavior-changes-all) and [for target 37](https://developer.android.com/about/versions/17/behavior-changes-17). API 37 device behavior remains unverified.
