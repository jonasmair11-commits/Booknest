# Booknest for Android

Booknest 1.1 uses Android views, local SQLite storage and the Android share sheet. It supports Android 8 (API 26) and later. The included project can be opened in Android Studio.

## Title lookup

1. Open **Add title**, select **Book** or **Manga**, and type a title. Booknest searches after a short pause. Tap the search icon to search immediately.
2. One exact result fills a new, otherwise blank entry automatically. For close spellings, partial titles and multiple matches, compare covers, authors, publisher, year and ISBN, then tap a result. An explicit choice that conflicts with existing details asks before replacing them.
3. Review the title, author, cover, ISBN and description. Some records lack one or more fields. Enter corrections before tapping **Save**. Use **Look up ISBN** if you need a specific edition. An ISBN refers to one edition, even on a manga series entry.

Booknest searches [Open Library](https://openlibrary.org/dev/docs/api/search) first. It retries incomplete titles with prefixes and adjacent letter swaps and ranks candidates locally. It uses [Google Books](https://developers.google.com/books/docs/v1/using) for failed searches, missing or weak matches, and missing fields on the chosen record. For enrichment it requires matching ISBNs or an exact title and author if no ISBN is known. Search results and edition information depend on the catalogues.

**Menu → Book search** lets you disable automatic searches, clear the local cache or enter an optional Google Books API key. Anonymous Google requests can be rejected or rate limited. If needed, enable Books API in your Google Cloud project, restrict a key to Books API and enter it on your own phone. The key stays in the app’s private preferences and is sent only to Google Books. Never add keys to source control or backups.

Title or ISBN searches go to those services over HTTPS. Visible candidate covers may be fetched for comparison. Opening a saved record does not trigger a lookup. The private SQLite response cache keeps searches for seven days, empty results for six hours and work details and covers for 30 days, subject to eviction (180 entries or 18 MiB). Saved titles, descriptions and covers are stored separately and remain available offline. Backups include descriptions. Text and PDF shares omit descriptions and ISBNs.

Version 1.1 upgrades a 1.0 shelf in place and can restore 1.0 backups. To update the original signed APK, install the new APK over it without uninstalling.

## Using Booknest

- Choose **Add your first title**. Select Manga or Book, add the title, then tap Save. You can also choose a cover from the Android file picker.
- For manga, enter owned volumes as a list, such as `1-4, 6, 8-10`. Overlaps count once. **+ Next** adds the number after the highest one. Store one series per entry. Status applies to the whole entry.
- Scroll down to Scan. Take or select a clear photo of a 978 or 979 ISBN barcode. Recognition runs on the phone. For online autofill, tap **Look up ISBN**. This searches the catalogues for that edition. Review results before saving. For manga, adjust the title and owned volumes manually when adding a series.
- Tap any cover to edit it. Use the share icon to send a dated copy of the entire shelf, including authors, reading status and volume numbers. PDFs also include covers. Search and filters do not limit sharing. A friend can read a PDF or message without Booknest. Send another snapshot after changes.
- In the three-dot menu use **Save backup** and choose a location outside the app, such as Drive or Downloads. Backups are plain JSON including any covers and ISBNs. Keep them private. Restoring replaces the current shelf. The previous browser version also offers **Save Android backup** beneath a nonempty personal shelf.
- The collection lives on one phone. Uninstalling or clearing app data removes it. Back up before changing devices, reinstalling or moving to a build signed with another key.

## Building

Use JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. Configure ANDROID_HOME or local.properties. Use the included Gradle 8.9 wrapper.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

The packaged APK was compiled directly with the SDK build tools, signed and verified with apksigner. Its private signing key is excluded from this source archive. A local debug build uses another key. Use a separate device or back up the shelf before uninstalling an existing build. For future releases generate and retain your own private signing key.

ZXing Core 3.5.3 is used for EAN-13 recognition. Its Apache 2.0 license is included in app/src/main/res/raw. Book information and covers are supplied on request by Open Library and Google Books.
