package app.morphe.extension.shared.patches;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.shared.patches.toolkit.StorageScanner;
import app.morphe.extension.shared.patches.toolkit.StorageScanner.AccountInfo;
import app.morphe.extension.shared.patches.toolkit.StorageScanner.AlbumInfo;
import app.morphe.extension.shared.patches.toolkit.StorageScanner.MediaItem;
import app.morphe.extension.shared.patches.toolkit.StorageScanner.SqlWhere;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.Test;

public class StorageScannerHelperTest {

    private static MediaItem item(String dedupKey, String mediaKey, String filename,
                                  long sizeBytes, long quotaBytes, long captureTs,
                                  String remoteUrl, long trashTs, String caption) {
        return new MediaItem(
                dedupKey, mediaKey, filename, sizeBytes, quotaBytes, captureTs,
                remoteUrl, trashTs, 4000, 3000, 0L, false, false, false,
                "IMAGE/JPEG", 0.0, 0.0, caption
        );
    }

    @Test
    public void parseAccountIdFromDbFilenameValidatesPatternAndRange() {
        assertEquals(-1, StorageScanner.parseAccountIdFromDbFilename(null));
        assertEquals(-1, StorageScanner.parseAccountIdFromDbFilename(""));
        assertEquals(-1, StorageScanner.parseAccountIdFromDbFilename("gphotos.db"));
        assertEquals(-1, StorageScanner.parseAccountIdFromDbFilename("gphotos1.db-wal"));
        assertEquals(-1, StorageScanner.parseAccountIdFromDbFilename("photos1.db"));
        assertEquals(-1, StorageScanner.parseAccountIdFromDbFilename("gphotos99999999999999.db"));

        assertEquals(0, StorageScanner.parseAccountIdFromDbFilename("gphotos0.db"));
        assertEquals(1, StorageScanner.parseAccountIdFromDbFilename("gphotos1.db"));
        assertEquals(42, StorageScanner.parseAccountIdFromDbFilename("gphotos42.db"));
    }

    @Test
    public void buildPlaceholdersAndAppendInClauseHandleEmptyAndPopulatedLists() {
        assertEquals("", StorageScanner.buildPlaceholders(-1));
        assertEquals("", StorageScanner.buildPlaceholders(0));
        assertEquals("?", StorageScanner.buildPlaceholders(1));
        assertEquals("?,?,?", StorageScanner.buildPlaceholders(3));

        StringBuilder where = new StringBuilder("1=1");
        List<String> args = new ArrayList<>();
        StorageScanner.appendInClause(where, args, " AND col IN (", Collections.emptyList(), ")");
        StorageScanner.appendInClause(where, args, " AND col IN (", null, ")");
        assertEquals("1=1", where.toString());
        assertTrue(args.isEmpty());

        StorageScanner.appendInClause(where, args, " AND col IN (", Arrays.asList("k1", "k2"), ")");
        assertEquals("1=1 AND col IN (?,?)", where.toString());
        assertEquals(Arrays.asList("k1", "k2"), args);
    }

    @Test
    public void matchesPatternFilterSupportsIncludeExcludeAndNullSafety() {
        StorageScanner.clearSchemaCache();
        try {
            assertTrue(StorageScanner.matchesPatternFilter(null, "anything.jpg", "include"));
            assertTrue(StorageScanner.matchesPatternFilter(null, null, "exclude"));

            Pattern pat = StorageScanner.getCachedPattern("^pxl_\\d+");
            assertNotNull(pat);

            assertTrue(StorageScanner.matchesPatternFilter(pat, "PXL_2024.jpg", "include"));
            assertFalse(StorageScanner.matchesPatternFilter(pat, "IMG_2024.jpg", "include"));
            assertFalse(StorageScanner.matchesPatternFilter(pat, null, "include"));

            assertFalse(StorageScanner.matchesPatternFilter(pat, "PXL_2024.jpg", "exclude"));
            assertTrue(StorageScanner.matchesPatternFilter(pat, "IMG_2024.jpg", "exclude"));
            assertTrue(StorageScanner.matchesPatternFilter(pat, null, "exclude"));

            assertTrue(StorageScanner.matchesPatternFilter(pat, "IMG_2024.jpg", "other"));
        } finally {
            StorageScanner.clearSchemaCache();
        }
    }

    @Test
    public void parseCommaDelimitedKeysTrimsAndDropsEmptyTokens() {
        assertTrue(StorageScanner.parseCommaDelimitedKeys(null).isEmpty());
        assertTrue(StorageScanner.parseCommaDelimitedKeys("").isEmpty());
        assertTrue(StorageScanner.parseCommaDelimitedKeys(" , , ").isEmpty());

        assertEquals(Collections.singletonList("alb1"), StorageScanner.parseCommaDelimitedKeys("alb1"));
        assertEquals(
                Arrays.asList("alb1", "alb2", "alb3"),
                StorageScanner.parseCommaDelimitedKeys(" alb1 , , alb2,alb3 , ")
        );
    }

    @Test
    public void sanitizeRemoteMediaKeyRejectsBlankAndLocalKeys() {
        assertNull(StorageScanner.sanitizeRemoteMediaKey(null));
        assertNull(StorageScanner.sanitizeRemoteMediaKey(""));
        assertNull(StorageScanner.sanitizeRemoteMediaKey("   "));
        assertNull(StorageScanner.sanitizeRemoteMediaKey("local:123"));
        assertNull(StorageScanner.sanitizeRemoteMediaKey("  local:123  "));
        assertEquals("AF1QipXYZ", StorageScanner.sanitizeRemoteMediaKey("  AF1QipXYZ  "));
    }

    @Test
    public void buildKeyWhereHelpersCoverAllColumnCombinations() {
        SqlWhere wBoth = StorageScanner.buildRemoteKeyWhere("dk1", "mk1", true, true);
        assertNotNull(wBoth);
        assertEquals("(dedup_key = ? OR media_key = ? OR remote_media_key = ?)", wBoth.clause);
        assertArrayEquals(new String[]{"dk1", "mk1", "mk1"}, wBoth.args);

        SqlWhere wRemoteOnly = StorageScanner.buildRemoteKeyWhere("dk1", "mk1", false, true);
        assertNotNull(wRemoteOnly);
        assertEquals("(dedup_key = ? OR remote_media_key = ?)", wRemoteOnly.clause);
        assertArrayEquals(new String[]{"dk1", "mk1"}, wRemoteOnly.args);

        SqlWhere wLegacyOnly = StorageScanner.buildRemoteKeyWhere("dk1", "mk1", true, false);
        assertNotNull(wLegacyOnly);
        assertEquals("(dedup_key = ? OR media_key = ?)", wLegacyOnly.clause);
        assertArrayEquals(new String[]{"dk1", "mk1"}, wLegacyOnly.args);

        SqlWhere wDedupOnly = StorageScanner.buildRemoteKeyWhere("dk1", "mk1", false, false);
        assertNotNull(wDedupOnly);
        assertEquals("dedup_key = ?", wDedupOnly.clause);
        assertArrayEquals(new String[]{"dk1"}, wDedupOnly.args);

        SqlWhere wSameKey = StorageScanner.buildRemoteKeyWhere("dk1", "dk1", true, true);
        assertNotNull(wSameKey);
        assertEquals("dedup_key = ?", wSameKey.clause);
        assertArrayEquals(new String[]{"dk1"}, wSameKey.args);

        SqlWhere wNoDedup = StorageScanner.buildRemoteKeyWhere("", "mk1", true, true);
        assertNotNull(wNoDedup);
        assertEquals("(media_key = ? OR remote_media_key = ?)", wNoDedup.clause);
        assertArrayEquals(new String[]{"mk1", "mk1"}, wNoDedup.args);

        SqlWhere wNoDedupRemoteOnly = StorageScanner.buildRemoteKeyWhere(null, "mk1", false, true);
        assertNotNull(wNoDedupRemoteOnly);
        assertEquals("remote_media_key = ?", wNoDedupRemoteOnly.clause);
        assertArrayEquals(new String[]{"mk1"}, wNoDedupRemoteOnly.args);

        SqlWhere wNoDedupLegacyOnly = StorageScanner.buildRemoteKeyWhere(null, "mk1", true, false);
        assertNotNull(wNoDedupLegacyOnly);
        assertEquals("media_key = ?", wNoDedupLegacyOnly.clause);
        assertArrayEquals(new String[]{"mk1"}, wNoDedupLegacyOnly.args);

        assertNull(StorageScanner.buildRemoteKeyWhere(null, "", true, true));

        SqlWhere mCanonical = StorageScanner.buildMediaTableKeyWhere("dk1", "mk1", true);
        assertNotNull(mCanonical);
        assertEquals("(dedup_key = ? OR canonical_media_key = ?)", mCanonical.clause);
        assertArrayEquals(new String[]{"dk1", "mk1"}, mCanonical.args);

        SqlWhere mNoCanonical = StorageScanner.buildMediaTableKeyWhere("dk1", "mk1", false);
        assertNotNull(mNoCanonical);
        assertEquals("dedup_key = ?", mNoCanonical.clause);
        assertArrayEquals(new String[]{"dk1"}, mNoCanonical.args);

        SqlWhere mOnlyCanonical = StorageScanner.buildMediaTableKeyWhere("", "mk1", true);
        assertNotNull(mOnlyCanonical);
        assertEquals("canonical_media_key = ?", mOnlyCanonical.clause);
        assertArrayEquals(new String[]{"mk1"}, mOnlyCanonical.args);

        assertNull(StorageScanner.buildMediaTableKeyWhere("", "mk1", false));
    }

    @Test
    public void isItemCloudBackedUpAndModelDefaultsBehaveCorrectly() {
        assertFalse(StorageScanner.isItemCloudBackedUp(null));

        MediaItem localOnly = item("dk1", "local:1", null, 1536L, 0L, 0L, "/storage/emulated/0/a.jpg", 0L, null);
        assertEquals("Unknown", localOnly.filename);
        assertEquals("", localOnly.caption);
        assertSame("image/jpeg", localOnly.mimeType);
        assertFalse(localOnly.isTrashed());
        assertEquals("1.5 KB", localOnly.getFormattedSize());
        assertEquals("0 B", localOnly.getFormattedQuota());
        assertFalse(StorageScanner.isItemCloudBackedUp(localOnly));

        MediaItem localSlash = item("dk1", "/local/key", "a.jpg", 10L, 0L, 0L, "", 123L, "");
        assertTrue(localSlash.isTrashed());
        assertFalse(StorageScanner.isItemCloudBackedUp(localSlash));

        MediaItem localFileKey = item("dk1", "file:///a.jpg", "a.jpg", 10L, 0L, 0L, "", 0L, "");
        assertFalse(StorageScanner.isItemCloudBackedUp(localFileKey));

        MediaItem sameKey = item("dk1", "dk1", "a.jpg", 10L, 0L, 0L, "", 0L, "");
        assertFalse(StorageScanner.isItemCloudBackedUp(sameKey));

        MediaItem flagBacked = item("dk1", "local:1", "a.jpg", 10L, 0L, 0L, "", 0L, "");
        flagBacked.isCloudBackedUp = true;
        assertTrue(StorageScanner.isItemCloudBackedUp(flagBacked));

        assertTrue(StorageScanner.isItemCloudBackedUp(
                item("dk1", "local:1", "a.jpg", 10L, 1024L, 0L, "", 0L, "")));
        assertTrue(StorageScanner.isItemCloudBackedUp(
                item("dk1", "local:1", "a.jpg", 10L, 0L, 0L, "  https://lh3.googleusercontent.com/x  ", 0L, "")));
        assertTrue(StorageScanner.isItemCloudBackedUp(
                item("dk1", "local:1", "a.jpg", 10L, 0L, 0L, "//lh3.googleusercontent.com/x", 0L, "")));
        assertTrue(StorageScanner.isItemCloudBackedUp(
                item("dk1", "AF1QipRemote", "a.jpg", 10L, 0L, 0L, "", 0L, "")));

        AlbumInfo untitled = new AlbumInfo("k", "", 3);
        assertEquals("Untitled Album", untitled.title);
        assertFalse(untitled.isShared);
        assertEquals("Untitled Album (3)", untitled.toString());

        AccountInfo acc = new AccountInfo(1, "user@example.com", "/data/gphotos1.db");
        assertEquals("", acc.gaiaId);
        assertEquals("user@example.com", acc.toString());
    }

    @Test
    public void formatBytesFormatsAllUnits() {
        assertEquals("0 B", StorageScanner.formatBytes(-10L));
        assertEquals("0 B", StorageScanner.formatBytes(0L));
        assertEquals("512 B", StorageScanner.formatBytes(512L));
        assertEquals("1.5 KB", StorageScanner.formatBytes(1536L));
        assertEquals("1.50 MB", StorageScanner.formatBytes(1572864L));
        assertEquals("1.50 GB", StorageScanner.formatBytes(1610612736L));
    }

    @Test
    public void exportToCsvEscapesFormulaInjectionAndFormatsTimestamps() {
        MediaItem risky = new MediaItem(
                "dk\"1", "mk1", "=cmd|a.jpg", 2048L, 512L, 1700000000000L,
                "https://example.com/p.jpg", 0L, 800, 600, 0L,
                true, false, false, "image/png", 12.5, -34.25, "hello \"world\""
        );
        MediaItem plainZeroTs = item("dk2", "mk2", "plain.jpg", 100L, 0L, 0L, "", 0L, "");

        String compact = StorageScanner.exportToCsv(Arrays.asList(risky, plainZeroTs));
        assertEquals(
                "fileName,takenAt,width,height,durationMs,sizeBytes,isArchived,isFavorite\n"
                        + "\"'=cmd|a.jpg\",2023-11-14T22:13:20Z,800,600,0,2048,true,false\n"
                        + "\"plain.jpg\",,4000,3000,0,100,false,false\n",
                compact
        );

        String full = StorageScanner.exportToCsv(Collections.singletonList(risky), true);
        assertEquals(
                "mediaKey,dedupKey,fileName,takenAt,width,height,durationMs,sizeBytes,"
                        + "takesUpSpace,spaceTakenBytes,isArchived,isFavorite,latitude,longitude,caption,thumbnailUrl\n"
                        + "\"mk1\",\"dk\"\"1\",\"'=cmd|a.jpg\",2023-11-14T22:13:20Z,800,600,0,2048,"
                        + "true,512,true,false,12.5,-34.25,\"hello \"\"world\"\"\",\"https://example.com/p.jpg\"\n",
                full
        );
    }

    @Test
    public void buildCollectionProtobufEncodesExpectedFields() {
        byte[] full = StorageScanner.buildCollectionProtobuf("colKey1", "My Album", "albId9", "gaia42");
        assertTrue(full.length > 0);
        String fullUtf8 = new String(full, StandardCharsets.UTF_8);
        assertTrue(fullUtf8.contains("colKey1"));
        assertTrue(fullUtf8.contains("My Album"));
        assertTrue(fullUtf8.contains("albId9"));
        assertTrue(fullUtf8.contains("gaia42"));

        byte[] minimal = StorageScanner.buildCollectionProtobuf("colKey1", "My Album", null, "");
        assertTrue(minimal.length > 0);
        assertTrue(minimal.length < full.length);
    }

    @Test
    public void parseDateFromFilenameRejectsInvalidDatesAndHandlesDotsInParentDirs() {
        assertNull(StorageScanner.parseDateFromFilename("IMG_20241301_120000.jpg"));
        assertNull(StorageScanner.parseDateFromFilename("IMG_20240010_120000.jpg"));
        assertNull(StorageScanner.parseDateFromFilename("IMG_20240132_120000.jpg"));
        assertNull(StorageScanner.parseDateFromFilename("file_1000000000.jpg"));
        assertNull(StorageScanner.parseDateFromFilename("file_9999999999999.jpg"));

        // Invalid time-of-day falls back to the date-only pattern (noon local time).
        Long dateOnlyTs = StorageScanner.parseDateFromFilename("IMG_20240110_250000.jpg");
        assertNotNull(dateOnlyTs);
        Calendar dateOnlyCal = Calendar.getInstance();
        dateOnlyCal.setTimeInMillis(dateOnlyTs);
        assertEquals(2024, dateOnlyCal.get(Calendar.YEAR));
        assertEquals(Calendar.JANUARY, dateOnlyCal.get(Calendar.MONTH));
        assertEquals(10, dateOnlyCal.get(Calendar.DAY_OF_MONTH));
        assertEquals(12, dateOnlyCal.get(Calendar.HOUR_OF_DAY));

        Long ts = StorageScanner.parseDateFromFilename("/storage/emulated/v1.0/IMG_20240102_030405.jpg");
        assertNotNull(ts);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(ts);
        assertEquals(2024, cal.get(Calendar.YEAR));
        assertEquals(Calendar.JANUARY, cal.get(Calendar.MONTH));
        assertEquals(2, cal.get(Calendar.DAY_OF_MONTH));
        assertEquals(3, cal.get(Calendar.HOUR_OF_DAY));
        assertEquals(4, cal.get(Calendar.MINUTE));
        assertEquals(5, cal.get(Calendar.SECOND));
    }
}
