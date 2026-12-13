# Android quality review

Follow-up source review against `6b94da7`. This is not a device test or a Play Store readiness certification.

## Findings addressed

| ID | Finding | Change |
| --- | --- | --- |
| AQ-01 | The composer could acknowledge a scheduled send and delete the draft while WorkManager was still trying to enqueue it. Payload writes also ran on the UI thread. | Write the payload and commit metadata on the I/O dispatcher; wait for WorkManager's enqueue result before reporting success. Keep the draft when scheduling fails. |
| AQ-02 | Composer disposal could invoke Back/save during activity recreation, closing an editor the user had not left. The share route also registered a competing Back handler. | Only explicit Back/Up enters the save-and-close path. Share navigation uses the composer's close callback. |
| AQ-03 | Send and some editing controls were available while saving the final draft snapshot. | Disable those controls and reject overlapping send/edit requests in the ViewModel. |
| AQ-04 | A new mailbox/search could briefly display the previous Room result, and bulk action code used raw selection IDs even when the UI did not show them. | Match rows to their mailbox and normalized search; clear selection on scope/filter changes and restrict bulk actions to visible selected IDs. |
| AQ-05 | A local search could auto-fetch older mail, and Starred search offered an older-mail action with no target. | Use explicit older-mail loading in search, and omit it in Starred. |
| AQ-06 | Body prefetch read and sorted the full cached inbox to pick 15 messages. | Limit and order the live-row query in Room. Added a regression test for the newest 15 live messages in a larger cache. |
| AQ-07 | QR camera initialization could complete after leaving the screen, and camera unavailability could throw on the main thread. | Tie binding, analysis, and callbacks to the screen lifecycle; unbind only this screen's use cases and show a localized file-import fallback on failure. |
| AQ-08 | Reader and composer could count system insets twice. Custom search headers handled status bars but not horizontal cutouts; settings results could extend behind system UI. | Consume applied scaffold padding, use safe drawing insets for custom headers, and keep search results clear of the keyboard and system bars. |
| AQ-09 | Four composer actions crowded the title on narrow windows. | Keep Send and Attach visible, move Schedule into overflow, and constrain title text to one line. |

## Still to verify or address

- Run the signed Release workflow for the changes. Validate layouts on compact/short windows, landscape cutouts, tablets and split screen, with gesture and three-button navigation, light/dark themes, large text and TalkBack. Exercise settings and inbox search with the IME open and rotate a dirty composer without leaving it.
- Exercise denied permission, missing or occupied camera, and rapid QR-screen dismissal on an Android device. Run scheduled-send failure and restart scenarios with a test mailbox.
- Enqueue confirmation does not make SMTP exactly-once. Cancellation or process loss after server acceptance can still leave delivery ambiguous. The worker also deletes the queued payload after terminal failure; a recoverable outbox with a visible failure state needs a separate change. Do not infer delivery guarantees from the enqueue fix.
- This batch did not exhaustively review all resources, build variants or user journeys. Passing source checks or release compilation alone is not a device-compatibility or Play readiness sign-off.
