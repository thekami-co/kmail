# UI/UX review — debug branch

Source review of the Compose screens and their navigation/state. **Fixed** means changed on this branch; it does not mean verified on a device. **Check** identifies a visual or interaction hypothesis, not a confirmed defect.

## Findings by priority

| Priority | Finding and reason | Result |
| --- | --- | --- |
| P1 | Failed scheduled work deleted the only queued payload. A lost SMTP response cannot establish that a message was not sent. | **Fixed:** retain terminal failures, distinguish “could not start” from uncertain delivery, and provide retry with a duplicate warning, `.eml` export, and confirmed deletion in Drafts. No automatic SMTP resend after an attempt. |
| P1 | Rapid Continue/IME taps could stack setup destinations; a restored deep setup step could have no in-memory password; Back could race with the final save. | **Fixed:** route guard, return to credentials after process death, and block cancellation during account persistence. Ordinary rotation keeps the form in the ViewModel. |
| P2 | Connection failures offered only Retry. A bad IMAP setting should be editable without repeating SMTP navigation; progress needs a way out before saving. | **Fixed:** visible Back/Cancel, and incoming failures return to the incoming form. Short-window status screens scroll to keep actions reachable. |
| P2 | Login fields lacked autofill semantics, and a revealed password stayed revealed on rotation. | **Fixed:** email/username and password hints on the login form, remask on recreation. Confirm with the phone’s autofill provider. |
| P2 | Unrecognized QR scans looked like no scan at all. | **Fixed:** show the existing invalid-transfer message while allowing another scan. |
| P2 | Contacts search remained active without permission and did not reserve keyboard space. | **Fixed:** hide unusable search; consume scaffold and IME insets in the list. |
| P2 | The custom schedule picker silently turned a past selection into a send a minute from now. Ordinary draft deletion was irreversible with no confirmation. | **Fixed:** reject past selections with inline feedback, and confirm destructive draft deletion. |
| P3 | Several compact layouts use a dense horizontal arrangement. Source cannot prove whether translations, cutouts, dark theme contrast, or TalkBack traversal work on this phone. | **Check:** compare screenshots before adding layout variants or changing typography. Server security chips now wrap. |

## Screen-by-screen follow-up

| Screen or surface | What to keep, change, or verify |
| --- | --- |
| First-run provider chooser, Add account, help, other import options | Keep manual setup and transfer paths distinct. Check legal/help links, exit behavior, and whether all options are visible or reachable by scrolling at large text. |
| Email and password | Keep field-level validation, unsupported-Gmail guidance, localized show/hide labels and Next/Done. Verify password manager fills the intended fields without exposing secrets. Check whether auto-focus hides the step heading on a short screen. |
| Incoming and outgoing servers | Keep independent usernames/passwords and secure TLS choices. Verify host/port readability with the keyboard and 200% text; stack these fields at narrow widths if errors or the host label clip. Check that non-default port and TLS mode remain understandable. |
| Connecting and Connected | Verify offline, invalid credentials and TLS failures separately; test hardware/gesture Back, rotation during checking/saving, and repeat taps on the success screen. Keep “Open inbox” as the primary action. |
| QR camera, file import, passphrase, progress and results | Test denied/permanently denied permission, unavailable camera, invalid code, bad passphrase, and transfer file picker Back. Keep a file fallback. Verify dark camera chrome and whether the rejection is announced by TalkBack. |
| Inbox, folder drawer, unread/starred, search, selection and move | Keep cached scope and per-account errors explicit. Verify offline cached mail, first sync without cache, filter/no-result, swipe/undo, scroll and TalkBack. Check drawer/header crowding and stacked error banners in split screen. |
| Reader, HTML/thread, save attachment, link and move dialogs | Keep user control of remote content. Verify uncached body failure, cached offline read, wide HTML, large text, gesture conflicts, reply actions and dialog cancellation. A screenshot is needed to judge dark HTML readability and fixed reply controls. |
| Composer, attachment picker, recipient suggestions, discard and scheduled send picker | Keep a visible Send action and usable editor while the IME is open. Check reply/forward text, share targets, focus and attachment warnings before sending. Verify choosing and editing a future time. |
| Drafts and failed scheduled sends | Check loading/empty and failed/uncertain delivery separately, including notifications disabled. Test draft deletion confirmation, export, retry, discard and rotation on the recovery dialog. |
| Contacts and contact profile, phone/editor choices | Distinguish a search with no matches from an empty address book in a follow-up. Check permission return, missing or edited contacts, empty profile fields and external app failure. |
| Lock, biometrics, recovery questions and PIN dialogs | Verify error announcements and attempt lockout, biometric cancel fallback, focused fields with the IME, and password/PIN masking. Avoid screenshots of secrets and recovery answers. |
| Settings hub, search, accounts and account detail | Verify Back from search/detail, scroll restoration, account removal, and long account names. Check whether the active result and section hierarchy are clear to TalkBack. |
| Settings: Appearance, Language, Sync, Privacy, Inbox, Links, sender images, About | Check system/light/dark contrast, language changes and root navigation, long labels, toggle roles/state, permission states, and offline links. Keep requested sync cadence and sender-image network disclosure explicit. |
| Signature editor and account transfer/export/result dialogs | Check editing with IME, formatting controls at large text, export and cancellation, wrong passphrase and result announcements. Exercise account switching and confirm input does not leak across accounts. |

## Credentials and debug install

- Setup passwords stay in process memory and are not put in saved-instance state. Mail passwords are AES-GCM encrypted with an Android Keystore key, scoped to account and purpose. No credential or database schema change was made.
- `com.kmail.thekami.debug` installs alongside the release app. It has separate accounts, app lock, storage, permissions, and Keystore. IMAP/SMTP login behavior is unchanged, but the debug app needs a fresh account setup or a supported encrypted transfer. Autofill providers may treat it as a new app. A GitHub-hosted runner's default debug signing key may change between runs, so one debug build may require uninstalling the previous **debug** install before testing; leave the release install in place.
- Debug CI runs `:app:testDebugUnitTest` and `:app:assembleDebug` and uploads an APK only. No release jobs, keystore secrets or toolchain/dependency version changes are involved on `ui-review`.
- Android can delay scheduled jobs while offline. A retained “delivery could not be confirmed” record is not proof a message was unsent; SMTP does not offer app-level exactly-once delivery. Older versions already deleted some failed payloads; those cannot be recovered by this update.
