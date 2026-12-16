# Booknest for Android

Booknest 1.12 uses Android views, local SQLite storage and the Android share sheet. It supports Android 8 (API 26) and later. The included project can be opened in Android Studio.

## Updating your Android app

Ask Codex to build a signed update over the latest release. Download the new APK on your phone, open it and choose **Update**. Android keeps the existing shelf for a compatible upgrade. You can also save a separate collection backup through **⋮ → Save backup**. If Android reports a signing conflict, stop and check which build is installed. Uninstalling clears local data.

## Shelf appearance and title details

Tap the grid icon beside search or use **⋮ → Shelf appearance**. Choose **Grid**, **List** or **Wood**, a cover size and **System**, **Light** or **Dark**. Tap **Apply** to remember your choices. The display theme leaves printable PDFs unchanged.

Tap a cover to open its details. Tap **Edit**, or long-press a cover on the shelf to go straight to editing. A series page shows the numbers you own in green and missing ones in grey. Tap a number to add or remove it in the editor, review your changes and tap **Save**.

## Tracking progress

Enter **Total in this edition** for a book series or manga. If you have 1–8 of 12, the shelf shows **8/12 owned** and **Missing 9–12**. The total is the number of physical copies in the edition, starting at 1. Volume zero counts as an extra copy. Progress appears in text and PDF exports. Completion and reading status remain separate choices.

When you choose a completed series from MangaDex, Booknest can fill a blank standard-edition total from its final volume number. Check it against your language and edition. Black Edition uses six physical books automatically. For other combined editions, enter the physical total yourself. To update an existing entry, edit its total or run a title lookup. Leave it blank for an unknown total. Scanning a higher number than a saved total shows a warning before clearing the outdated total.

## Statistics

Tap the counts under **My shelf** or choose **⋮ → Statistics**. The totals cover the whole shelf. Series counts include manga and books with part numbers. Completion percentage uses the manual switch across all titles. The page also counts known full sets, missing copies and reading states, and ranks author credits and publishers by physical copies.

To track spending, enter the total paid for each title and a three-letter currency code. Booknest remembers the last currency used and adds each currency separately. Update that amount as you acquire more copies. Prices appear in statistics and private backups only. Monthly additions count titles still on your shelf, starting with new entries in 1.12. Older entries have no recorded month and are excluded from the chart.

## Tracking a book series

Choose **Book** and leave **Parts owned** blank for a standalone book. If you have the first five parts, tap **Set count**, enter `5` and tap **Apply**. This replaces any previous list with `1–5`. For gaps, enter exact numbers such as `1–2, 4–5` directly in **Parts owned**. A single number in this field means that particular part. **+ Next** adds the number after the highest one. Each part counts as one physical copy. The title stays under **Books** and uses book lookup. Its cover, status and metadata apply to the series as a whole.

Scan results with numbers initially default to manga. Tap a result and switch to **Book** to keep those numbers as book parts. Booknest recognizes a matching book series already on the shelf and offers to merge new parts after review.

## Marking a collection complete

Open a manga or book, turn on **Collection complete** below the numbers you own, then tap **Save**. You can own a full set and still have it marked **Unread** or **Reading**. Turn the switch off to remove the badge. Existing entries start with the switch off.

On **My shelf**, look for the green **Complete** badge or choose **Complete first** in the sort menu. PDFs, text lists and backups include your selection. Exports still put titles with gaps first.

If there’s a known missing number, the editor asks you to correct the list or save with the switch off. A shelf scan that introduces a gap warns you in review and clears the badge when saved. Booknest leaves it up to you to decide when you own the full set, even after filling the last gap.

## Finding missing volumes

Tap the sort icon beside **Search my shelf** and choose **Missing first**. Booknest remembers your choice. Titles with gaps come first, followed by the remaining titles. Both groups are alphabetical. Filling the last gap moves a title into the second group.

PDFs, shared text lists and copied lists always use this order for your entire collection, regardless of the current shelf sort or filter. Text lists also show the missing numbers. Backup order stays unchanged.

On **My shelf** and in **Send PDF with covers**, an amber badge lists every missing number from 1 through the total. Without a total, it lists gaps between your first and last owned copies. If you have `1–2, 4–5`, you’ll see **Missing 3**. With no total, a run of `4–7` has no gaps. For Black Edition and other 2-in-1 editions, the badge uses physical book numbers. Tap the title to see the full list and edit your volumes. The badge updates when you save or merge a shelf scan.

## Scanning a row of books

1. Tap the **camera** on My shelf. Leave **Look up scan results online** on for automatic matching, or turn it off for an offline scan. Take a photo or choose one. Start with four to eight spines in a single straight row. Keep the numbers in view. Use even light and move closer if the lettering looks tiny.
2. Booknest checks possible titles against the catalogues and fills clear matches with the title, author, cover, description and ISBN when available. It looks for a series first when spines repeat or show volume numbers. A series has no single ISBN. **Stop and review** keeps completed results.
3. Check **Needs review** for ambiguous titles, possible authors and unmatched text. These start unticked. Tap a row to compare matches or correct the text. If a separate line matches a catalogue author, Booknest flags it even when a book has that name.
4. Compare the suggested titles with their image strips. Booknest fills in volume numbers for matching spines and leaves estimates unticked for review. Check the range and tick each series you want to add. Tap a row to fix the spelling, change Book to Manga, edit volumes or choose an edition. **Done** returns to the review. Add missed titles by hand.
5. **Language** applies to new titles. You can override it for each entry. **Find details** optionally searches online for checked new titles with blank metadata. It fills single exact matches. Tap an uncertain match to compare results. You can stop searching and keep the results so far.
6. Tap **Save** to commit all checked entries together. Already owned titles are skipped. A matching manga entry can gain missing volumes while keeping its cover, description and reading status. Check the proposed additions, especially when editions differ.

### How automatic volume counting works

Booknest groups repeated titles and compares the lettering on adjacent spines. When numbers are readable, it checks both ascending and descending order. For example, four matching books with the outer numbers 7 and 4 fill in as 4–7. If the printed numbers contradict a continuous run, Booknest keeps the numbers it read. For several matching books without readable numbers, it assumes a run starting at 1. A partial reading can also be ambiguous. Check the suggested start and count before saving.

Use **Adjust range** to change the first number or the number of books, or **Use detected** to keep only the numbers that were read. For gaps, tap the title and enter a list such as `1–3, 5`. Counting uses physical books, including for two-in-one editions. Scanning the same series again only adds numbers missing from your shelf.

The camera and file picker are provided by Android. Booknest reads upright and sideways English and German spine text on the phone and never sends the photo to a catalogue. It removes its temporary capture after processing. An original picked from your gallery stays there. Text recognition runs locally. Automatic lookup sends possible titles, which may include names or misread text, to MangaDex, Open Library or Google Books and may fetch metadata and covers. Results are cached on the device. Change this setting on the scan dialog or under **⋮ → Book search**. It starts on unless automatic search was previously disabled. Pasted lists stay local until you request a search. Glare, ornate lettering, tilted spines, separate numbers and author names can confuse recognition. Review before saving. For a specific printing, verify the ISBN using the separate barcode scanner in the editor.

## Paste a list

Choose **⋮ → Paste list** to review text copied from a note or transcribed from a photo. Enter one title per line, up to 40. For manga, use a vertical bar followed by the volumes. For example,

```text
Dune
Frieren | 1-3, 5
One Piece | 10-12
```

Tap **Review**. Check any proposed additions to your existing series, choose the language for new titles, and tap **Save**. Pasting never replaces your collection.

## Language and editions

Choose **Language** and **Edition** once per book or series. English and German are built in, and you can enter custom labels. Search My shelf by language or edition, including “Deutsch” and “Englisch”. The labels appear on shared lists and PDFs and in JSON backups. Older titles keep their numbers with no language assigned.

Search **Manga** for `deathnote` or `Death Note`, choose the original series and set **Edition → Black Edition (2-in-1)**. Tap the physical book numbers 1 through 6. Each contains two original volumes, so books 1 and 3 cover volumes 1–2 and 5–6 and count as two physical copies. When changing a saved entry to Black Edition, check that the numbers match the actual spines. See the [publisher’s series list](https://www.simonandschuster.com/series/Death-Note-Black-Edition). Other manga can use **2-in-1** when each book contains two consecutive volumes from the start of the series. Custom edition names are labels only.

## Manga lookup

Choose **Add title → Manga** and type the series name. Booknest searches [MangaDex](https://mangadex.org) for series and alternate titles, including Japanese, romanized and English names. For example, “eminence in the shadows” matches *The Eminence in Shadow*. Compare the alternate title, creators, cover and publication year to distinguish adaptations and spin-offs. Enter the volumes you own and save. Series artwork can be from a later volume.

The search box on **My shelf** filters saved titles locally. If there are no matches, tap **Find manga online** to search with that text. Type a title in the editor for automatic lookup. Booknest requests 50 MangaDex candidates per search term and ranks up to 50 matching series by title similarity. Use **Show more** below the first three results to see more matches. For **Monster**, choose **Urasawa Naoki** (1994, 18 volumes). MangaDex results and covers are cached locally. When no series matches or the service is unreachable, Booknest tries the print catalogues. A series does not have a single ISBN. Use **Look up ISBN** for an individual edition.

## Book and ISBN lookup

1. Open **Add title**, select **Book** or **Manga**, and type a title. Booknest searches after a short pause. Tap the search icon to search immediately.
2. One exact result fills a new, otherwise blank entry automatically. For close spellings, partial titles and multiple matches, compare covers, authors, publisher, year and ISBN, then tap a result. An explicit choice that conflicts with existing details asks before replacing them.
3. Review the title, author, cover, ISBN and description. Some records lack one or more fields. Enter corrections before tapping **Save**. Use **Look up ISBN** if you need a specific edition. An ISBN refers to one edition, even on a manga series entry.

For books and ISBNs, Booknest searches [Open Library](https://openlibrary.org/dev/docs/api/search) first. It retries incomplete titles with prefixes and adjacent letter swaps and ranks candidates locally. It uses [Google Books](https://developers.google.com/books/docs/v1/using) for failed searches, missing or weak matches, and missing fields on the chosen record. For enrichment it requires matching ISBNs or an exact title and author if no ISBN is known. Search results and edition information depend on the catalogues.

**Menu → Book search** lets you disable automatic searches, clear the local cache or enter an optional Google Books API key. Anonymous Google requests can be rejected or rate limited. If needed, enable Books API in your Google Cloud project, restrict a key to Books API and enter it on your own phone. The key stays in the app’s private preferences and is sent only to Google Books. Never add keys to source control or backups.

Title or ISBN searches go to those services over HTTPS. Visible candidate covers may be fetched for comparison. Opening a saved record does not trigger a lookup. The private SQLite response cache keeps searches for seven days, empty results for six hours and work details and covers for 30 days, subject to eviction (180 entries or 18 MiB). Saved titles, descriptions and covers are stored separately and remain available offline. Backups include descriptions. Text and PDF shares omit descriptions and ISBNs.

Version 1.12 upgrades 1.0 through 1.11 shelves in place and can restore their backups. To update the original signed APK, install the new APK over it without uninstalling.

## Using Booknest

- Choose **Add your first title**. Select Manga or Book, add the title, then tap Save. You can also choose a cover from the Android file picker.
- For manga, enter owned volumes as a list, such as `1-4, 6, 8-10`. Overlaps count once. **+ Next** adds the number after the highest one. Store one series per entry. Status applies to the whole entry.
- Scroll down to Scan. Take or select a clear photo of a 978 or 979 ISBN barcode. Recognition runs on the phone. For online autofill, tap **Look up ISBN**. This searches the catalogues for that edition. Review results before saving. For manga, adjust the title and owned volumes manually when adding a series.
- Tap any cover for details or long-press it to edit. Use the share icon to send a dated copy of the entire shelf, including authors, reading status and volume numbers. PDFs also include covers and any missing volumes or book parts. Search and filters do not limit sharing. A friend can read a PDF or message without Booknest. Send another snapshot after changes.
- PDF exports and suggested backup names use the phone’s local date and 24-hour time, such as `Booknest - 2026-12-16 - 19-30.pdf` and `Booknest - 2026-12-16 - 19-30.json`. Additional PDFs shared in the same minute get a suffix such as ` (2)` so each copy stays separate.
- In the three-dot menu use **Save backup** and choose a location outside the app, such as Drive or Downloads. Backups are plain JSON including any covers and ISBNs. Keep them private. Restoring replaces the current shelf. The previous browser version also offers **Save Android backup** beneath a nonempty personal shelf.
- The collection lives on one phone. Uninstalling or clearing app data removes it. Back up before changing devices, reinstalling or moving to a build signed with another key.

## Building

Use JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. Configure ANDROID_HOME or local.properties. Use the included Gradle 8.9 wrapper.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

### Signing future updates in Codex

Keep the original signing identity separate from Git and any public downloads. The app ID must stay `app.booknest.shelf`. Increase both `versionCode` and `versionName` in `app/build.gradle` for each release. Test first. Then run the update script with the previous signed APK and an output directory.

```sh
tools/build-update.sh ../output/Booknest-1.11.apk ../output
```

The script verifies the previous certificate and package, requires a higher version code and checks the signed output before copying it. The original workspace uses SDK tools in `../work/tools` and signing files in `../work/sign`. On a fresh Linux environment restore the private signing directory outside the checkout, set `BOOKNEST_SIGN_DIR` to the directory containing `booknest.jks` and `pass`, and set `ANDROID_HOME` to the SDK root. Use the Gradle release output in that environment.

```sh
./gradlew :app:assembleRelease
BOOKNEST_UNSIGNED_APK="$PWD/app/build/outputs/apk/release/app-release-unsigned.apk" \
  tools/build-update.sh /path/to/previous.apk /path/to/output
```

Back up the signing files securely before changing workspaces. A GitHub checkout alone cannot sign updates. The signing backup is separate from the JSON collection backup.

The packaged APK was compiled directly with the SDK build tools, signed and verified with apksigner. Its private signing key is excluded from this source archive. A local debug build uses another key. Use a separate device or back up the shelf before uninstalling an existing build.

ZXing Core 3.5.3 reads EAN-13 barcodes. On-device recognition uses [ONNX Runtime 1.22.0](https://github.com/microsoft/onnxruntime) and the Apache 2.0 [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) PP-OCRv5 mobile detector and Latin recognizer from [RapidOCR v3.10.0](https://www.modelscope.cn/models/RapidAI/RapidOCR/files?Revision=v3.10.0). Both models are bundled under `app/src/main/assets/spines`. The output dictionary in `alphabet.txt` comes from the Latin model’s `character` metadata and retains its exact order. The scanner locates text, joins nearby words that share a baseline, aligns the resulting crops and compares both reading directions. An upright pass handles separate volume badges.

| Asset | Original ONNX file | SHA-256 |
| --- | --- | --- |
| detect.onnx | ch_PP-OCRv5_det_mobile.onnx | `4d97c44a20d30a81aad087d6a396b08f786c4635742afc391f6621f5c6ae78ae` |
| latin.onnx | latin_PP-OCRv5_rec_mobile.onnx | `b20bd37c168a570f583afbc8cd7925603890efbcdc000a59e22c269d160b5f5a` |

See `app/src/main/res/raw`, `app/src/main/assets/ThirdPartyNotices.txt` and **About Booknest → License** for notices. Book information and covers are supplied on request by Open Library, Google Books and MangaDex.
