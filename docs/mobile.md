# Activity, focus and journal media

Build with `./gradlew -PmobilePreview=true :app:assembleDebug` to get a side-by-side install as `org.wit.vitasense.mobile`. It has a separate database. The default app ID is unchanged. No map key or server migration is needed.

## Activity

Start the counter from Home → Activity. A walk or run can also start it for one session. A counter that was already on continues after the activity ends. Time and steps during pauses are excluded from the session. Today's total includes the periods when the counter is on. The service uses Android's step counter, then the step detector, then an accelerometer estimate. Accelerometer estimates are sensitive to shaking, and a sleeping device can suspend delivery. No steps cannot establish that someone is sitting.

Move reminders start the counter and work between 08:00 and 22:00 local time. They require notifications. Reminders can be delayed while the phone sleeps. The service is user started and stops when the counter and activity are both off. A process interruption preserves the most recent checkpoint. It does not restart location recording.

GPS requires precise location and an enabled provider. There is no background location permission. A visible foreground service continues a user-started route. Poor fixes and implausible jumps are ignored. Pauses and long gaps start a separate line segment. The history page plays back saved points in order. The mood map links each saved location to its journal date or finished route.

The plot, markers and zoom controls work locally. Selecting Streets and confirming requests the visible tiles from [OpenStreetMap](https://www.openstreetmap.org/copyright). The provider receives the requested area and network address. Tiles are cached for seven days before refresh and the OS can evict them. Clearing local health records clears saved coordinates. See the [tile policy](https://operations.osmfoundation.org/policies/tiles/) before deploying to a wider audience.

## Screen time

The Screen page reads Android usage events when opened with Usage Access. Screen-on time uses interactive and non-interactive events. Foreground app time and keyguard dismissals use separate events. Android may retain partial history. A blank day lacks usable screen events. The current day is incomplete.

For each recorded night the app intersects screen intervals with the 60 minutes preceding sleep onset. It skips unknown initial states. Only date, bedtime and minutes are cached locally for later pairing. If bedtime changes the old pair is ignored. Open Screen regularly to capture nights before Android expires the raw events. A 30-day comparison uses Spearman correlation with at least ten paired nights and variation in both metrics. Correlation cannot establish cause. App names and raw usage events are not stored by VitaSense.

## Focus and media

Focus stores the task, active time and last resume time. An inexact alarm posts completion when allowed by Android. Reopening the page recalculates the timer from the saved deadline. A completed session can be rated in History. The optional five-minute rest is a local countdown.

In Focus training, tap 1 through 16 in order. The timer starts on the first correct tap. The best time only counts rounds without mistakes and is cleared with local health data. Training rounds do not add to the daily focus timer.

Photos come from the document picker or camera app and are re-encoded as JPEG. Voice recording requires microphone permission and stops when the screen leaves the foreground or after 90 seconds. A location is added only on request. Up to six small attachments per entry are held in Room. Removing the entry removes its media and location. Clearing local health data also clears the new local tables. Existing note-sharing preferences still apply to the text.

## Verification

Run the Android tests MobileFlowTest, FeatureMigrationTest and NewFeaturesNavigationTest. On physical hardware also verify a screen-off walk, pause and resume across two route segments, an idle reminder after the configured interval, camera capture and recording playback. Confirm that revoking a permission leaves unrelated tools usable.
