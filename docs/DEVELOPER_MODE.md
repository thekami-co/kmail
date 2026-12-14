# Developer mode

Open **Settings → Advanced → Developer mode → Logs**. Select All, INFO, WARN, or ERROR to filter. **Copy** copies the newest matching entries (up to 64 Ki characters), **Share file** exports the matching entries as a text file through Android’s share sheet, and **Clear** deletes all local entries and the cached export. Review the file and pick a recipient you trust; nothing is shared automatically.

The switch only hides the screen. Capture is always on and the private log evicts old entries at a 1 MiB limit. On Android 11+, reopen Kmail to import recent Android process exits for crashes, native crashes, ANRs, and low-memory kills. Android may not report every exit. A normal Back navigation isn’t a crash and may have no exit record.

To investigate the reader, turn on airplane mode, open a cached message, and exit with both Back navigation methods. If Kmail closes, open it again and check WARN/ERROR for the event time, WebView renderer loss, uncaught crash, or Android exit. Logs exclude raw Logcat, exception messages, network parameters, and OS trace files. Diagnostics contain no mail body, subject, credentials, or tokens and mask email addresses. No telemetry or upload is used.
