package app.morphe.extension.shared.patches.toolkit;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.AbstractWindowedCursor;
import android.database.Cursor;
import android.database.CursorWindow;
import android.database.DatabaseUtils;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.os.StatFs;
import android.provider.MediaStore;
import android.provider.Settings;
import app.morphe.extension.shared.diagnostics.SafeLog;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.morphe.extension.shared.Logger;

/**
 * Native engine that inspects Google Photos' internal SQLite databases directly.
 * Full 1:1 data model matching Google Photos Toolkit (GPTK v3.3.0).
 * Queries remote_media, shared_media, envelopes, collections, and remote_locked_media.
 */
public class StorageScanner {

    public enum SourceType {
        LIBRARY("Library"),
        SEARCH("Search"),
        ALBUMS("Albums"),
        SHARED("Shared"),
        FAVORITES("Favorites"),
        TRASH("Trash"),
        LOCKED("Locked Folder");

        public final String displayName;
        SourceType(String displayName) {
            this.displayName = displayName;
        }

        @Override
        public String toString() {
            return displayName;
        }
    }

    public enum SpaceFilter {
        ANY("Any"),
        CONSUMING("Consuming"),
        NON_CONSUMING("Non-Consuming");

        public final String label;
        SpaceFilter(String label) {
            this.label = label;
        }
    }

    public static class AlbumInfo {
        public final String mediaKey;
        public final String title;
        public final int itemCount;
        public final boolean isShared;

        public AlbumInfo(String mediaKey, String title, int itemCount, boolean isShared) {
            this.mediaKey = mediaKey;
            this.title = title != null && !title.isEmpty() ? title : "Untitled Album";
            this.itemCount = itemCount;
            this.isShared = isShared;
        }

        public AlbumInfo(String mediaKey, String title, int itemCount) {
            this(mediaKey, title, itemCount, false);
        }

        @Override
        public String toString() {
            return title + " (" + itemCount + ")";
        }
    }

    /**
     * Native filter criteria for library, trash, archive, favorites, albums, and locked folder scans.
     */
    public static class FilterCriteria {
        public SourceType source = SourceType.LIBRARY;

        // 1. Select Albums (Include)
        public List<String> albumsInclude = new ArrayList<>();

        // 2. Search Query
        public String searchQuery = "";

        // 3. Exclude Albums
        public List<String> albumsExclude = new ArrayList<>();

        // 4. Date Interval
        public long lowerBoundaryDate = 0;   // epoch ms
        public long higherBoundaryDate = 0;  // epoch ms
        public String intervalType = "include"; // "include" | "exclude"
        public String dateType = "taken";       // "taken" | "uploaded"

        // 5. Filename Regex
        public String fileNameRegex = "";
        public String fileNameMatchType = "include"; // "include" | "exclude"

        // 6. Description Regex
        public String descriptionRegex = "";
        public String descriptionMatchType = "include"; // "include" | "exclude"

        // 7. Space
        public SpaceFilter space = SpaceFilter.ANY;

        // 8. Similarity
        public float similarityThreshold = 0f; // 0 = disabled, 0.01 - 1.0
        public int imageHeight = 16;           // pixels for hashing (default 16)
        public int compareLimit = 5000;        // max items per similarity scan (100 - 50000)

        // 9. Size (bytes)
        public long lowerBoundarySize = 0;
        public long higherBoundarySize = 0;

        // 10. Resolution (pixels)
        public int minWidth = 0;
        public int maxWidth = 0;
        public int minHeight = 0;
        public int maxHeight = 0;

        // 11. Duration (seconds)
        public float minDuration = 0;
        public float maxDuration = 0;

        // 12. Quality (null=any, "original", "storage-saver")
        public String quality = null;

        // 13. Type (null=any, "image", "video", "live")
        public String mediaType = null;

        // 14. Upload Status (null=any, "full", "partial")
        public String uploadStatus = null;

        // 15. Archived (null=any, true, false)
        public Boolean archived = null;

        // 16. Ownership (null=any, true, false)
        public Boolean owned = null;

        // 17. Location & Bounding Box
        public Boolean hasLocation = null;
        public Double boundSouth = null;
        public Double boundWest = null;
        public Double boundNorth = null;
        public Double boundEast = null;

        // 18. Favorite (null=any, true, false)
        public Boolean favorite = null;

        // 19. Exclude Shared Links
        public boolean excludeShared = false;

        // 20. Exclude Favorites
        public boolean excludeFavorites = false;

        // 21. Sort by size
        public boolean sortBySize = true;

        // 22. Smart batch cumulative byte cap (0 = disabled, -1 = auto-fit free device storage, > 0 = cap bytes)
        public long maxCumulativeBytes = 0L;

        // Limit (matching Google Photos max album limit)
        public int limit = 20000;
    }

    public static class AccountInfo {
        public final int accountId;
        public final String accountName;
        public final String dbPath;
        public final String gaiaId;

        public AccountInfo(int accountId, String accountName, String dbPath, String gaiaId) {
            this.accountId = accountId;
            this.accountName = accountName;
            this.dbPath = dbPath;
            this.gaiaId = gaiaId != null ? gaiaId : "";
        }

        public AccountInfo(int accountId, String accountName, String dbPath) {
            this(accountId, accountName, dbPath, "");
        }

        @Override
        public String toString() {
            return accountName;
        }
    }

    public static class MediaItem {
        public final String dedupKey;
        public final String mediaKey;
        public final String filename;
        public final long sizeBytes;
        public final long quotaBytes;
        public final long captureTimestamp;
        public final String remoteUrl;
        public final long trashTimestamp;
        public final int width;
        public final int height;
        public final long duration;
        public final boolean isArchived;
        public final boolean isFavorite;
        public final boolean isMicroVideo;
        public final String mimeType;
        public final double latitude;
        public final double longitude;
        public final String caption;
        public long perceptualHash = 0;
        public int clusterId = -1;
        public boolean isDuplicate = false;
        public boolean isCloudBackedUp = false;

        public MediaItem(String dedupKey, String mediaKey, String filename, long sizeBytes,
                         long quotaBytes, long captureTimestamp, String remoteUrl,
                         long trashTimestamp, int width, int height, long duration,
                         boolean isArchived, boolean isFavorite, boolean isMicroVideo,
                         String mimeType, double latitude, double longitude, String caption) {
            this.dedupKey = dedupKey;
            this.mediaKey = mediaKey;
            this.filename = filename != null ? filename : "Unknown";
            this.sizeBytes = sizeBytes;
            this.quotaBytes = quotaBytes;
            this.captureTimestamp = captureTimestamp;
            this.remoteUrl = remoteUrl;
            this.trashTimestamp = trashTimestamp;
            this.width = width;
            this.height = height;
            this.duration = duration;
            this.isArchived = isArchived;
            this.isFavorite = isFavorite;
            this.isMicroVideo = isMicroVideo;
            this.mimeType = internMimeType(mimeType);
            this.latitude = latitude;
            this.longitude = longitude;
            this.caption = caption != null && !caption.isEmpty() ? caption : "";
        }

        private static String internMimeType(String mime) {
            if (mime == null || mime.isEmpty()) return "";
            if ("image/jpeg".equalsIgnoreCase(mime)) return "image/jpeg";
            if ("image/png".equalsIgnoreCase(mime)) return "image/png";
            if ("image/heic".equalsIgnoreCase(mime)) return "image/heic";
            if ("image/webp".equalsIgnoreCase(mime)) return "image/webp";
            if ("video/mp4".equalsIgnoreCase(mime)) return "video/mp4";
            if ("video/quicktime".equalsIgnoreCase(mime)) return "video/quicktime";
            return mime.intern();
        }

        public boolean isTrashed() {
            return trashTimestamp > 0;
        }

        public String getFormattedSize() {
            return formatBytes(sizeBytes);
        }

        public String getFormattedQuota() {
            return formatBytes(quotaBytes);
        }
    }

    private static final Pattern GPHOTOS_DB_FILENAME_PATTERN = Pattern.compile("gphotos(\\d+)\\.db");

    /**
     * Parses the numeric account ID from a Google Photos database filename (e.g. {@code gphotos1.db}),
     * or returns {@code -1} if {@code filename} does not match.
     */
    public static int parseAccountIdFromDbFilename(String filename) {
        if (filename == null || filename.isEmpty()) return -1;
        Matcher m = GPHOTOS_DB_FILENAME_PATTERN.matcher(filename);
        if (!m.matches()) return -1;
        try {
            return Integer.parseInt(m.group(1));
        } catch (Throwable ignored) {
            return -1;
        }
    }

    public static List<AccountInfo> getAvailableAccounts(Context context) {
        List<AccountInfo> accounts = new ArrayList<>();
        try {
            SharedPreferences sp = context.getSharedPreferences("accounts", Context.MODE_PRIVATE);
            for (int i = 0; i < 10; i++) {
                String accName = sp.getString(i + ".account_name", null);
                String gaiaId = sp.getString(i + ".gaia_id", "");
                File db = context.getDatabasePath("gphotos" + i + ".db");
                if (accName != null && db.exists()) {
                    accounts.add(new AccountInfo(i, accName, db.getAbsolutePath(), gaiaId));
                }
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Error discovering accounts", t);
        }

        if (accounts.isEmpty()) {
            File dbDir = context.getDatabasePath("gphotos1.db").getParentFile();
            if (dbDir != null && dbDir.exists()) {
                File[] dbs = dbDir.listFiles((dir, name) -> parseAccountIdFromDbFilename(name) >= 0);
                if (dbs != null) {
                    for (File f : dbs) {
                        int id = parseAccountIdFromDbFilename(f.getName());
                        if (id >= 0) {
                            accounts.add(new AccountInfo(id, "Account " + id, f.getAbsolutePath(), ""));
                        }
                    }
                }
            }
        }
        return accounts;
    }

    public static AccountInfo getActiveAccount(Context context) {
        List<AccountInfo> accounts = getAvailableAccounts(context);
        if (accounts.isEmpty()) return null;

        // 1. Check native Google Photos accounts.xml "key.active-account-key" (exact active account in app)
        try {
            SharedPreferences sp = context.getSharedPreferences("accounts", Context.MODE_PRIVATE);
            int activeKey = sp.getInt("key.active-account-key", -1);
            if (activeKey >= 0) {
                for (AccountInfo a : accounts) {
                    if (a.accountId == activeKey) return a;
                }
            }
        } catch (Throwable ignored) {}

        // 2. Check photos.backup.backup_prefs "backup_prefs_account_id"
        try {
            SharedPreferences backupSp = context.getSharedPreferences("photos.backup.backup_prefs", Context.MODE_PRIVATE);
            int activeId = backupSp.getInt("backup_prefs_account_id", -1);
            if (activeId >= 0) {
                for (AccountInfo a : accounts) {
                    if (a.accountId == activeId) return a;
                }
            }
        } catch (Throwable ignored) {}

        // 3. Check Morphe account prefs (if user previously manually switched inside Morphe)
        try {
            SharedPreferences morphePrefs = context.getSharedPreferences("morphe_account_prefs", Context.MODE_PRIVATE);
            int selectedIdx = morphePrefs.getInt("selected_account_index", -1);
            if (selectedIdx >= 0) {
                for (AccountInfo a : accounts) {
                    if (a.accountId == selectedIdx) return a;
                }
            }
        } catch (Throwable ignored) {}

        return accounts.get(0);
    }

    private static SQLiteDatabase openDatabaseWal(String dbPath, boolean readOnly) {
        int flags = (readOnly ? SQLiteDatabase.OPEN_READONLY : SQLiteDatabase.OPEN_READWRITE)
                | SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING;
        return SQLiteDatabase.openDatabase(dbPath, null, flags);
    }

    private static SQLiteDatabase openAccountDb(Context context, int accountId, boolean readOnly) {
        if (context == null) return null;
        File f = context.getDatabasePath("gphotos" + accountId + ".db");
        if (f == null || !f.exists()) return null;
        return openDatabaseWal(f.getAbsolutePath(), readOnly);
    }

    private static void closeQuietly(SQLiteDatabase db) {
        if (db != null) {
            try { db.close(); } catch (Throwable ignored) {}
        }
    }

    private static void execPragmaQuietly(SQLiteDatabase db, String pragmaSql) {
        if (db == null) return;
        try (Cursor c = db.rawQuery(pragmaSql, null)) {
            if (c != null) c.moveToFirst();
        } catch (Throwable ignored) {}
    }

    private static boolean queryExists(SQLiteDatabase db, String sql, String[] args) {
        if (db == null) return false;
        try (Cursor c = db.rawQuery(sql, args)) {
            return c != null && c.moveToFirst();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String queryFirstString(SQLiteDatabase db, String sql, String[] args) {
        if (db == null) return null;
        try (Cursor c = db.rawQuery(sql, args)) {
            if (c != null && c.moveToFirst()) {
                return c.getString(0);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static int queryFirstInt(SQLiteDatabase db, String sql, String[] args, int defaultValue) {
        if (db == null) return defaultValue;
        try (Cursor c = db.rawQuery(sql, args)) {
            if (c != null && c.moveToFirst()) {
                return c.getInt(0);
            }
        } catch (Throwable ignored) {}
        return defaultValue;
    }

    private static long queryFirstLong(SQLiteDatabase db, String sql, String[] args, long defaultValue) {
        if (db == null) return defaultValue;
        try (Cursor c = db.rawQuery(sql, args)) {
            if (c != null && c.moveToFirst()) {
                return c.getLong(0);
            }
        } catch (Throwable ignored) {}
        return defaultValue;
    }

    private static String resolveFirstExistingColumn(SQLiteDatabase db, String table, String... candidates) {
        for (String col : candidates) {
            if (hasColumn(db, table, col)) return col;
        }
        return null;
    }

    private static String buildCaptionExpr(SQLiteDatabase db, String table) {
        boolean hasCap = hasColumn(db, table, "caption");
        boolean hasUserCap = hasColumn(db, table, "user_specified_caption");
        if (hasCap && hasUserCap) {
            return "COALESCE(NULLIF(user_specified_caption, ''), caption, '')";
        }
        if (hasUserCap) {
            return "COALESCE(user_specified_caption, '')";
        }
        if (hasCap) {
            return "COALESCE(caption, '')";
        }
        return "''";
    }

    private static String buildMediaKeyExpr(SQLiteDatabase db, String table) {
        if (hasColumn(db, table, "remote_media_key")) {
            return "COALESCE(NULLIF(remote_media_key, ''), media_key)";
        }
        return hasColumn(db, table, "media_key") ? "media_key" : "dedup_key";
    }

    /** Parameterized SQL {@code WHERE} predicate and bound arguments. */
    public static final class SqlWhere {
        public final String clause;
        public final String[] args;

        public SqlWhere(String clause, String[] args) {
            this.clause = clause;
            this.args = args;
        }
    }

    /**
     * Builds a parameterized {@code WHERE} clause matching a {@code remote_media} row by
     * {@code dedup_key} and/or {@code media_key}/{@code remote_media_key}.
     */
    public static SqlWhere buildRemoteKeyWhere(String dedupKey, String mediaKey,
                                               boolean hasMediaKeyCol, boolean hasRemoteMediaKeyCol) {
        boolean hasDedup = dedupKey != null && !dedupKey.isEmpty();
        boolean hasDistinctMedia = mediaKey != null && !mediaKey.isEmpty() && !mediaKey.equals(dedupKey);
        if (hasDedup) {
            if (hasDistinctMedia) {
                if (hasRemoteMediaKeyCol && hasMediaKeyCol) {
                    return new SqlWhere("(dedup_key = ? OR media_key = ? OR remote_media_key = ?)",
                            new String[]{dedupKey, mediaKey, mediaKey});
                }
                if (hasRemoteMediaKeyCol) {
                    return new SqlWhere("(dedup_key = ? OR remote_media_key = ?)",
                            new String[]{dedupKey, mediaKey});
                }
                if (hasMediaKeyCol) {
                    return new SqlWhere("(dedup_key = ? OR media_key = ?)",
                            new String[]{dedupKey, mediaKey});
                }
            }
            return new SqlWhere("dedup_key = ?", new String[]{dedupKey});
        }
        if (mediaKey != null && !mediaKey.isEmpty()) {
            if (hasRemoteMediaKeyCol && hasMediaKeyCol) {
                return new SqlWhere("(media_key = ? OR remote_media_key = ?)",
                        new String[]{mediaKey, mediaKey});
            }
            if (hasRemoteMediaKeyCol) {
                return new SqlWhere("remote_media_key = ?", new String[]{mediaKey});
            }
            return new SqlWhere("media_key = ?", new String[]{mediaKey});
        }
        return null;
    }

    /**
     * Builds a parameterized {@code WHERE} clause matching a {@code media} table row by
     * {@code dedup_key} and/or {@code canonical_media_key}.
     */
    public static SqlWhere buildMediaTableKeyWhere(String dedupKey, String mediaKey, boolean hasCanonicalCol) {
        boolean hasDedup = dedupKey != null && !dedupKey.isEmpty();
        boolean hasDistinctMedia = mediaKey != null && !mediaKey.isEmpty() && !mediaKey.equals(dedupKey);
        if (hasDedup) {
            if (hasCanonicalCol && hasDistinctMedia) {
                return new SqlWhere("(dedup_key = ? OR canonical_media_key = ?)",
                        new String[]{dedupKey, mediaKey});
            }
            return new SqlWhere("dedup_key = ?", new String[]{dedupKey});
        }
        if (hasCanonicalCol && mediaKey != null && !mediaKey.isEmpty()) {
            return new SqlWhere("canonical_media_key = ?", new String[]{mediaKey});
        }
        return null;
    }

    /** Appends an {@code IN (?,?...)} clause and adds {@code values} to {@code args} when non-empty. */
    public static void appendInClause(StringBuilder where, List<String> args,
                                      String prefix, List<String> values, String suffix) {
        if (where == null || args == null || values == null || values.isEmpty()) return;
        where.append(prefix).append(buildPlaceholders(values.size())).append(suffix);
        args.addAll(values);
    }

    /** Evaluates an in-memory include/exclude regex filter; returns {@code true} if the item passes. */
    public static boolean matchesPatternFilter(Pattern pattern, String value, String matchType) {
        if (pattern == null) return true;
        boolean matches = pattern.matcher(value != null ? value : "").find();
        if ("exclude".equals(matchType) && matches) return false;
        if ("include".equals(matchType) && !matches) return false;
        return true;
    }

    /** Splits a comma-delimited parameter string into trimmed, non-empty tokens without regex overhead. */
    public static List<String> parseCommaDelimitedKeys(String param) {
        if (param == null || param.isEmpty()) return Collections.emptyList();
        List<String> keys = new ArrayList<>();
        int start = 0;
        int len = param.length();
        while (start <= len) {
            int comma = param.indexOf(',', start);
            int end = comma >= 0 ? comma : len;
            String token = param.substring(start, end).trim();
            if (!token.isEmpty()) {
                keys.add(token);
            }
            if (comma < 0) break;
            start = comma + 1;
        }
        return keys;
    }

    /** Trims a media key candidate and rejects empty or {@code local:} identifiers. */
    public static String sanitizeRemoteMediaKey(String rawKey) {
        if (rawKey == null) return null;
        String trimmed = rawKey.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("local:")) return null;
        return trimmed;
    }

    private static void tuneDatabasePerformance(SQLiteDatabase db) {
        if (db == null) return;
        execPragmaQuietly(db, "PRAGMA cache_size = -8000");
        execPragmaQuietly(db, "PRAGMA temp_store = MEMORY");
    }

    private static final java.util.Set<String> sArchiveCheckedAccounts = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    public static void ensureArchiveSyncTriggers(SQLiteDatabase db) {
        if (db == null || !hasTable(db, "remote_media") || !hasTable(db, "media") || !hasTable(db, "collections")) return;
        try {
            if (queryExists(db, "SELECT 1 FROM sqlite_master WHERE type='trigger' AND name='trg_main_library_sync' LIMIT 1", null)) {
                return;
            }

            db.execSQL("DROP TRIGGER IF EXISTS trg_main_archive;");
            db.execSQL("DROP TRIGGER IF EXISTS trg_album_insert_archive;");
            db.execSQL("DROP TRIGGER IF EXISTS trg_album_update_archive;");
            db.execSQL("DROP TRIGGER IF EXISTS trg_main_unarchive;");

            // 1. When the main library collection changes archive state, cascade to sibling album rows and media table
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_main_library_sync " +
                    "AFTER UPDATE OF is_archived ON remote_media " +
                    "WHEN NEW.collection_id NOT IN (SELECT collection_media_key FROM collections) " +
                    "BEGIN " +
                    "    UPDATE remote_media SET is_archived = NEW.is_archived WHERE dedup_key = NEW.dedup_key AND is_archived != NEW.is_archived; " +
                    "    UPDATE media SET is_archived = NEW.is_archived WHERE dedup_key = NEW.dedup_key AND is_archived != NEW.is_archived; " +
                    "END;");

            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_main_library_insert_sync " +
                    "AFTER INSERT ON remote_media " +
                    "WHEN NEW.collection_id NOT IN (SELECT collection_media_key FROM collections) " +
                    "BEGIN " +
                    "    UPDATE remote_media SET is_archived = NEW.is_archived WHERE dedup_key = NEW.dedup_key AND is_archived != NEW.is_archived; " +
                    "    UPDATE media SET is_archived = NEW.is_archived WHERE dedup_key = NEW.dedup_key AND is_archived != NEW.is_archived; " +
                    "END;");

            // 2. When an album row is inserted by delta sync, inherit the main library's archive state
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_album_insert_sync " +
                    "AFTER INSERT ON remote_media " +
                    "WHEN NEW.collection_id IN (SELECT collection_media_key FROM collections) " +
                    "BEGIN " +
                    "    UPDATE remote_media SET is_archived = COALESCE(( " +
                    "        SELECT is_archived FROM remote_media " +
                    "        WHERE dedup_key = NEW.dedup_key " +
                    "          AND collection_id NOT IN (SELECT collection_media_key FROM collections) " +
                    "        LIMIT 1 " +
                    "    ), 0) WHERE _id = NEW._id; " +
                    "END;");

            // 3. When media table is updated or inserted, guard it against desynchronizing from the main library row
            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_media_sync_guard " +
                    "AFTER UPDATE OF is_archived ON media " +
                    "WHEN EXISTS ( " +
                    "    SELECT 1 FROM remote_media " +
                    "    WHERE dedup_key = NEW.dedup_key " +
                    "      AND collection_id NOT IN (SELECT collection_media_key FROM collections) " +
                    "      AND is_archived != NEW.is_archived " +
                    ") " +
                    "BEGIN " +
                    "    UPDATE media SET is_archived = ( " +
                    "        SELECT is_archived FROM remote_media " +
                    "        WHERE dedup_key = NEW.dedup_key " +
                    "          AND collection_id NOT IN (SELECT collection_media_key FROM collections) " +
                    "        LIMIT 1 " +
                    "    ) WHERE _id = NEW._id; " +
                    "END;");

            db.execSQL("CREATE TRIGGER IF NOT EXISTS trg_media_insert_guard " +
                    "AFTER INSERT ON media " +
                    "WHEN EXISTS ( " +
                    "    SELECT 1 FROM remote_media " +
                    "    WHERE dedup_key = NEW.dedup_key " +
                    "      AND collection_id NOT IN (SELECT collection_media_key FROM collections) " +
                    "      AND is_archived != NEW.is_archived " +
                    ") " +
                    "BEGIN " +
                    "    UPDATE media SET is_archived = ( " +
                    "        SELECT is_archived FROM remote_media " +
                    "        WHERE dedup_key = NEW.dedup_key " +
                    "          AND collection_id NOT IN (SELECT collection_media_key FROM collections) " +
                    "        LIMIT 1 " +
                    "    ) WHERE _id = NEW._id; " +
                    "END;");

            // 4. Custom SQLite Partial Indices: Accelerate archive filtering, duplicate checks, and triggers
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_remote_media_active_archive " +
                    "ON remote_media (dedup_key, is_archived) " +
                    "WHERE state = 0 AND trash_timestamp = 0;");

            db.execSQL("CREATE INDEX IF NOT EXISTS idx_remote_media_archived_only " +
                    "ON remote_media (dedup_key) " +
                    "WHERE is_archived = 1;");
        } catch (Throwable t) {
            Logger.printException(() -> "Error ensuring archive sync triggers", t);
        }
    }

    public static void ensureArchiveConsistency(AccountInfo account) {
        if (account == null || account.dbPath == null) return;
        if (!sArchiveCheckedAccounts.add(account.dbPath)) return;
        File dbFile = new File(account.dbPath);
        if (!dbFile.exists()) return;
        new Thread(() -> {
            SQLiteDatabase db = null;
            try {
                db = openDatabaseWal(dbFile.getAbsolutePath(), false);
                ensureArchiveSyncTriggers(db);
                if (hasTable(db, "remote_media") && hasTable(db, "media") && hasTable(db, "collections")) {
                    db.beginTransactionNonExclusive();
                    try {
                        db.execSQL("UPDATE remote_media SET is_archived = ( " +
                                "    SELECT is_archived FROM remote_media rm2 " +
                                "    WHERE rm2.dedup_key = remote_media.dedup_key " +
                                "      AND rm2.collection_id NOT IN (SELECT collection_media_key FROM collections) " +
                                "    LIMIT 1 " +
                                ") " +
                                "WHERE collection_id IN (SELECT collection_media_key FROM collections) " +
                                "  AND EXISTS ( " +
                                "    SELECT 1 FROM remote_media rm2 " +
                                "    WHERE rm2.dedup_key = remote_media.dedup_key " +
                                "      AND rm2.collection_id NOT IN (SELECT collection_media_key FROM collections) " +
                                "      AND rm2.is_archived != remote_media.is_archived " +
                                ");");

                        db.execSQL("UPDATE media SET is_archived = ( " +
                                "    SELECT is_archived FROM remote_media " +
                                "    WHERE remote_media.dedup_key = media.dedup_key " +
                                "      AND remote_media.collection_id NOT IN (SELECT collection_media_key FROM collections) " +
                                "    LIMIT 1 " +
                                ") " +
                                "WHERE EXISTS ( " +
                                "    SELECT 1 FROM remote_media " +
                                "    WHERE remote_media.dedup_key = media.dedup_key " +
                                "      AND remote_media.collection_id NOT IN (SELECT collection_media_key FROM collections) " +
                                "      AND remote_media.is_archived != media.is_archived " +
                                ");");
                        db.setTransactionSuccessful();
                    } finally {
                        db.endTransaction();
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                closeQuietly(db);
            }
        }, "morphe-archive-consistency").start();
    }

    public static class StorageBreakdown {
        public long photoBytes = 0;
        public int photoCount = 0;
        public long videoBytes = 0;
        public int videoCount = 0;
        public long screenshotBytes = 0;
        public int screenshotCount = 0;
        public long quotaBytes = 0;
        public int quotaCount = 0;
        public long freeBytes = 0;
        public int freeCount = 0;
        public long totalBytes = 0;
        public int totalCount = 0;
    }

    public static StorageBreakdown getStorageSummary(AccountInfo account) {
        StorageBreakdown b = new StorageBreakdown();
        if (account == null || account.dbPath == null) return b;
        File dbFile = new File(account.dbPath);
        if (!dbFile.exists()) return b;

        SQLiteDatabase db = null;
        try {
            db = openDatabaseWal(dbFile.getAbsolutePath(), true);
            tuneDatabasePerformance(db);
            String table = hasTable(db, "remote_media") ? "remote_media" : "media";
            if (!hasTable(db, table)) return b;

            String sql = "SELECT " +
                    "SUM(CASE WHEN mime_type LIKE 'video/%' THEN coalesce(size_bytes, 0) ELSE 0 END), " +
                    "COUNT(CASE WHEN mime_type LIKE 'video/%' THEN 1 END), " +
                    "SUM(CASE WHEN mime_type LIKE 'image/%' AND filename NOT LIKE 'Screenshot%' AND filename NOT LIKE 'Screenshot_%' THEN coalesce(size_bytes, 0) ELSE 0 END), " +
                    "COUNT(CASE WHEN mime_type LIKE 'image/%' AND filename NOT LIKE 'Screenshot%' AND filename NOT LIKE 'Screenshot_%' THEN 1 END), " +
                    "SUM(CASE WHEN filename LIKE 'Screenshot%' OR filename LIKE 'Screenshot_%' THEN coalesce(size_bytes, 0) ELSE 0 END), " +
                    "COUNT(CASE WHEN filename LIKE 'Screenshot%' OR filename LIKE 'Screenshot_%' THEN 1 END), " +
                    "SUM(CASE WHEN quota_charged_bytes > 0 THEN quota_charged_bytes ELSE 0 END), " +
                    "COUNT(CASE WHEN quota_charged_bytes > 0 THEN 1 END), " +
                    "SUM(CASE WHEN coalesce(quota_charged_bytes, 0) <= 0 THEN coalesce(size_bytes, 0) ELSE 0 END), " +
                    "COUNT(CASE WHEN coalesce(quota_charged_bytes, 0) <= 0 THEN 1 END), " +
                    "SUM(coalesce(size_bytes, 0)), " +
                    "COUNT(1) " +
                    "FROM " + table + " WHERE (trash_timestamp IS NULL OR trash_timestamp = 0)";

            try (Cursor c = db.rawQuery(sql, null)) {
                if (c != null && c.moveToFirst()) {
                    b.videoBytes = c.getLong(0);
                    b.videoCount = c.getInt(1);
                    b.photoBytes = c.getLong(2);
                    b.photoCount = c.getInt(3);
                    b.screenshotBytes = c.getLong(4);
                    b.screenshotCount = c.getInt(5);
                    b.quotaBytes = c.getLong(6);
                    b.quotaCount = c.getInt(7);
                    b.freeBytes = c.getLong(8);
                    b.freeCount = c.getInt(9);
                    b.totalBytes = c.getLong(10);
                    b.totalCount = c.getInt(11);
                }
            }
        } catch (Throwable t) {
            SafeLog.e("morphe: StorageScanner", "getStorageSummary error: " + t.getMessage(), t);
        } finally {
            closeQuietly(db);
        }
        return b;
    }

    public static List<AlbumInfo> getAvailableAlbums(AccountInfo account) {
        List<AlbumInfo> albums = new ArrayList<>();
        if (account == null || account.dbPath == null) return albums;
        File dbFile = new File(account.dbPath);
        if (!dbFile.exists()) return albums;

        SQLiteDatabase db = null;
        try {
            db = openDatabaseWal(dbFile.getAbsolutePath(), true);
            tuneDatabasePerformance(db);
            Map<String, AlbumInfo> albumMap = new LinkedHashMap<>();

            // 1. Query collections (User Albums)
            if (hasTable(db, "collections")) {
                String titleCol = hasColumn(db, "collections", "title_text") ? "coalesce(title_text, title)" : "title";
                String hiddenCond = hasColumn(db, "collections", "is_hidden") ? "AND (is_hidden = 0 OR is_hidden IS NULL)" : "";
                String itemsCol = hasColumn(db, "collections", "total_items") ? "total_items" : "0";
                String audienceCol = hasColumn(db, "collections", "audience") ? "(audience > 1)" : "0";
                String sql = "SELECT collection_media_key, " + titleCol + " as album_title, " + itemsCol + ", " + audienceCol +
                        " FROM collections WHERE album_title IS NOT NULL AND album_title != '' " + hiddenCond +
                        " ORDER BY album_title COLLATE NOCASE ASC";
                try (Cursor c = db.rawQuery(sql, null)) {
                    while (c != null && c.moveToNext()) {
                        String mKey = c.getString(0);
                        String title = c.getString(1);
                        int count = c.getInt(2);
                        boolean isShared = c.getInt(3) == 1;
                        if (mKey != null && title != null && !title.trim().isEmpty()) {
                            albumMap.put(mKey, new AlbumInfo(mKey, title.trim(), count, isShared));
                        }
                    }
                } catch (Throwable tCol) {
                    Logger.printException(() -> "Error querying collections table", tCol);
                }
            }

            // 2. Query envelopes (Shared / Link-shared Albums)
            if (hasTable(db, "envelopes")) {
                String hiddenCond = hasColumn(db, "envelopes", "is_hidden") ? "AND (is_hidden = 0 OR is_hidden IS NULL)" : "";
                String countCol = hasColumn(db, "envelopes", "total_item_count") ? "total_item_count" : "0";
                String sql = "SELECT media_key, title, " + countCol +
                        " FROM envelopes WHERE title IS NOT NULL AND title != '' " + hiddenCond +
                        " ORDER BY title COLLATE NOCASE ASC";
                try (Cursor c = db.rawQuery(sql, null)) {
                    while (c != null && c.moveToNext()) {
                        String mKey = c.getString(0);
                        String title = c.getString(1);
                        int count = c.getInt(2);
                        if (mKey != null && title != null && !title.trim().isEmpty()) {
                            if (!albumMap.containsKey(mKey)) {
                                albumMap.put(mKey, new AlbumInfo(mKey, title.trim(), count, true));
                            }
                        }
                    }
                } catch (Throwable tEnv) {
                    Logger.printException(() -> "Error querying envelopes table", tEnv);
                }
            }

            // 3. Fallback: Distinct collection_id in remote_media or shared_media if collections/envelopes empty
            if (albumMap.isEmpty()) {
                if (hasTable(db, "remote_media")) {
                    String sql = "SELECT DISTINCT collection_id FROM remote_media WHERE collection_id IS NOT NULL AND collection_id != ''";
                    try (Cursor c = db.rawQuery(sql, null)) {
                        while (c != null && c.moveToNext()) {
                            String mKey = c.getString(0);
                            if (mKey != null && !mKey.isEmpty() && !albumMap.containsKey(mKey)) {
                                albumMap.put(mKey, new AlbumInfo(mKey, "Album (" + mKey.substring(0, Math.min(8, mKey.length())) + "…)", 0, false));
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            }

            albums.addAll(albumMap.values());
            SafeLog.i("morphe: StorageScanner", "getAvailableAlbums found " + albums.size() + " albums");
        } catch (Throwable t) {
            Logger.printException(() -> "Error fetching albums", t);
        } finally {
            closeQuietly(db);
        }
        return albums;
    }

    private static final long SCAN_CURSOR_WINDOW_BYTES = 16L * 1024L * 1024L;

    private static void tuneScanCursorWindow(Cursor c) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && c instanceof AbstractWindowedCursor) {
            try {
                ((AbstractWindowedCursor) c).setWindow(
                        new CursorWindow("MorpheScan", SCAN_CURSOR_WINDOW_BYTES));
            } catch (Throwable ignored) {}
        }
    }

    private static MediaItem readMediaItemFromCursor(Cursor c, String dedupKey, String filename,
                                                     String remoteUrlOverride, String caption) {
        return new MediaItem(
                dedupKey,
                c.getString(1),
                filename,
                c.getLong(3),
                c.getLong(4),
                c.getLong(5),
                remoteUrlOverride != null ? remoteUrlOverride : c.getString(6),
                c.getLong(7),
                c.getInt(8),
                c.getInt(9),
                c.getLong(10),
                c.getInt(11) == 1,
                c.getInt(12) == 1,
                c.getInt(13) == 1,
                c.getString(14),
                c.getDouble(15),
                c.getDouble(16),
                caption
        );
    }

    public static List<MediaItem> queryMedia(AccountInfo account, FilterCriteria crit) {
        List<MediaItem> items = new ArrayList<>();
        if (account == null || account.dbPath == null || crit == null) return items;
        File dbFile = new File(account.dbPath);
        if (!dbFile.exists()) return items;

        if (crit.source == SourceType.TRASH) {
            Context ctx = app.morphe.extension.shared.Utils.getContext();
            if (ctx != null) {
                syncCloudTrashToLocalDb(ctx, account);
            }
        }

        SQLiteDatabase db = null;
        try {
            db = openDatabaseWal(dbFile.getAbsolutePath(), true);
            tuneDatabasePerformance(db);
            String targetTable = "remote_media";
            if (crit.source == SourceType.SHARED) {
                targetTable = "shared_media";
            } else if (crit.source == SourceType.LOCKED) {
                targetTable = "remote_locked_media";
                if (!hasTable(db, targetTable) || getTableRowCount(db, targetTable) == 0) {
                    if (hasTable(db, "account_local_locked_media")) {
                        targetTable = "account_local_locked_media";
                    }
                }
            }

            if (!hasTable(db, targetTable)) return items;

            StringBuilder where = new StringBuilder("1=1");
            List<String> args = new ArrayList<>();

            // 1. Source constraint
            switch (crit.source) {
                case LIBRARY:
                    if (hasColumn(db, targetTable, "state")) {
                        where.append(" AND (state IS NULL OR state != 2)");
                    }
                    if (hasColumn(db, targetTable, "trash_timestamp")) {
                        where.append(" AND (trash_timestamp IS NULL OR trash_timestamp = 0)");
                    }
                    if (crit.excludeFavorites) {
                        where.append(" AND (is_favorite IS NULL OR is_favorite = 0)");
                    }
                    break;
                case SEARCH:
                    if (hasColumn(db, targetTable, "state")) {
                        where.append(" AND (state IS NULL OR state != 2)");
                    }
                    if (hasColumn(db, targetTable, "trash_timestamp")) {
                        where.append(" AND (trash_timestamp IS NULL OR trash_timestamp = 0)");
                    }
                    if (crit.searchQuery != null && !crit.searchQuery.trim().isEmpty()) {
                        String q = "%" + crit.searchQuery.trim() + "%";
                        boolean hasCap = hasColumn(db, targetTable, "caption");
                        boolean hasUserCap = hasColumn(db, targetTable, "user_specified_caption");
                        if (hasCap && hasUserCap) {
                            where.append(" AND (filename LIKE ? OR caption LIKE ? OR user_specified_caption LIKE ?)");
                            args.add(q);
                            args.add(q);
                            args.add(q);
                        } else if (hasCap || hasUserCap) {
                            String col = hasCap ? "caption" : "user_specified_caption";
                            where.append(" AND (filename LIKE ? OR ").append(col).append(" LIKE ?)");
                            args.add(q);
                            args.add(q);
                        } else {
                            where.append(" AND filename LIKE ?");
                            args.add(q);
                        }
                    }
                    break;
                case ALBUMS:
                    if (hasColumn(db, targetTable, "state")) {
                        where.append(" AND (state IS NULL OR state != 2)");
                    }
                    if (hasColumn(db, targetTable, "trash_timestamp")) {
                        where.append(" AND (trash_timestamp IS NULL OR trash_timestamp = 0)");
                    }
                    if (!crit.albumsInclude.isEmpty()) {
                        appendInClause(where, args, " AND collection_id IN (", crit.albumsInclude, ")");
                    } else {
                        // In Google Photos Toolkit, selecting Albums source requires picking album(s)
                        return items;
                    }
                    break;
                case SHARED:
                    break;
                case FAVORITES:
                    if (hasColumn(db, targetTable, "state")) {
                        where.append(" AND (state IS NULL OR state != 2)");
                    }
                    where.append(" AND is_favorite = 1");
                    if (hasColumn(db, targetTable, "trash_timestamp")) {
                        where.append(" AND (trash_timestamp IS NULL OR trash_timestamp = 0)");
                    }
                    break;
                case TRASH:
                    if (hasColumn(db, targetTable, "state")) {
                        where.append(" AND (state = 2 OR (trash_timestamp IS NOT NULL AND trash_timestamp > 0))");
                    } else {
                        where.append(" AND trash_timestamp > 0");
                    }
                    break;
                case LOCKED:
                    break;
            }

            // Exclude albums
            if (!crit.albumsExclude.isEmpty()) {
                appendInClause(where, args, " AND (collection_id IS NULL OR collection_id NOT IN (", crit.albumsExclude, "))");
                if ("remote_media".equals(targetTable) && hasTable(db, "shared_media")) {
                    appendInClause(where, args, " AND dedup_key NOT IN (SELECT dedup_key FROM shared_media WHERE collection_id IN (", crit.albumsExclude, "))");
                }
            }

            // Space filter
            if (hasColumn(db, targetTable, "quota_charged_bytes")) {
                if (crit.space == SpaceFilter.CONSUMING) {
                    where.append(" AND quota_charged_bytes > 0");
                } else if (crit.space == SpaceFilter.NON_CONSUMING) {
                    where.append(" AND (quota_charged_bytes = 0 OR quota_charged_bytes IS NULL)");
                }
            }

            // Date interval
            String dateCol = "uploaded".equals(crit.dateType) && hasColumn(db, targetTable, "utc_timestamp")
                    ? "utc_timestamp" : "capture_timestamp";

            if (crit.lowerBoundaryDate > 0 && crit.higherBoundaryDate > 0) {
                if ("include".equals(crit.intervalType)) {
                    where.append(" AND ").append(dateCol).append(" >= ? AND ").append(dateCol).append(" <= ?");
                    args.add(String.valueOf(crit.lowerBoundaryDate));
                    args.add(String.valueOf(crit.higherBoundaryDate));
                } else {
                    where.append(" AND NOT (").append(dateCol).append(" >= ? AND ").append(dateCol).append(" <= ?)");
                    args.add(String.valueOf(crit.lowerBoundaryDate));
                    args.add(String.valueOf(crit.higherBoundaryDate));
                }
            } else if (crit.lowerBoundaryDate > 0) {
                if ("include".equals(crit.intervalType)) {
                    where.append(" AND ").append(dateCol).append(" >= ?");
                } else {
                    where.append(" AND ").append(dateCol).append(" < ?");
                }
                args.add(String.valueOf(crit.lowerBoundaryDate));
            } else if (crit.higherBoundaryDate > 0) {
                if ("include".equals(crit.intervalType)) {
                    where.append(" AND ").append(dateCol).append(" <= ?");
                } else {
                    where.append(" AND ").append(dateCol).append(" > ?");
                }
                args.add(String.valueOf(crit.higherBoundaryDate));
            }

            // Size bounds
            if (crit.lowerBoundarySize > 0) {
                where.append(" AND size_bytes >= ?");
                args.add(String.valueOf(crit.lowerBoundarySize));
            }
            if (crit.higherBoundarySize > 0) {
                where.append(" AND size_bytes <= ?");
                args.add(String.valueOf(crit.higherBoundarySize));
            }

            // Resolution
            if (crit.minWidth > 0) {
                where.append(" AND width >= ?");
                args.add(String.valueOf(crit.minWidth));
            }
            if (crit.maxWidth > 0) {
                where.append(" AND width <= ?");
                args.add(String.valueOf(crit.maxWidth));
            }
            if (crit.minHeight > 0) {
                where.append(" AND height >= ?");
                args.add(String.valueOf(crit.minHeight));
            }
            if (crit.maxHeight > 0) {
                where.append(" AND height <= ?");
                args.add(String.valueOf(crit.maxHeight));
            }

            // Duration
            if (crit.minDuration > 0) {
                where.append(" AND duration >= ?");
                args.add(String.valueOf((long) (crit.minDuration * 1000)));
            }
            if (crit.maxDuration > 0) {
                where.append(" AND duration <= ?");
                args.add(String.valueOf((long) (crit.maxDuration * 1000)));
            }

            // Media Type
            if ("image".equalsIgnoreCase(crit.mediaType)) {
                where.append(" AND (mime_type LIKE 'image/%' OR type = 1)");
            } else if ("video".equalsIgnoreCase(crit.mediaType)) {
                where.append(" AND (mime_type LIKE 'video/%' OR type = 2)");
            } else if ("live".equalsIgnoreCase(crit.mediaType)) {
                where.append(" AND is_micro_video = 1");
            }

            // Archived
            if (crit.archived != null) {
                if ("remote_media".equals(targetTable)) {
                    if (crit.archived) {
                        where.append(" AND (is_archived = 1 OR dedup_key IN (SELECT dedup_key FROM remote_media WHERE is_archived = 1))");
                    } else {
                        where.append(" AND is_archived = 0 AND dedup_key NOT IN (SELECT dedup_key FROM remote_media WHERE is_archived = 1)");
                    }
                } else if (hasColumn(db, targetTable, "is_archived")) {
                    where.append(" AND is_archived = ").append(crit.archived ? "1" : "0");
                } else if (hasTable(db, "media")) {
                    // shared_media has no is_archived column; resolve archive state via the media table
                    where.append(" AND dedup_key ").append(crit.archived ? "IN" : "NOT IN")
                         .append(" (SELECT dedup_key FROM media WHERE is_archived = 1)");
                }
            }

            // Favorite
            if (crit.favorite != null && crit.source != SourceType.FAVORITES) {
                where.append(" AND is_favorite = ").append(crit.favorite ? "1" : "0");
            }

            // Quality
            if (hasColumn(db, targetTable, "quota_charged_bytes")) {
                if ("original".equalsIgnoreCase(crit.quality)) {
                    where.append(" AND quota_charged_bytes > 0");
                } else if ("storage-saver".equalsIgnoreCase(crit.quality)) {
                    where.append(" AND (quota_charged_bytes = 0 OR quota_charged_bytes IS NULL)");
                }
            }

            // Ownership
            if (crit.owned != null && hasColumn(db, targetTable, "is_owned")) {
                where.append(" AND is_owned = ").append(crit.owned ? "1" : "0");
            }

            // Upload Status
            if (crit.uploadStatus != null && hasColumn(db, targetTable, "upload_status")) {
                where.append(" AND upload_status = ?");
                args.add(crit.uploadStatus);
            }

            // Location
            boolean hasLat = hasColumn(db, targetTable, "latitude");
            boolean hasLon = hasColumn(db, targetTable, "longitude");
            if (hasLat && hasLon) {
                if (Boolean.TRUE.equals(crit.hasLocation)) {
                    where.append(" AND (latitude IS NOT NULL AND latitude != 0.0)");
                } else if (Boolean.FALSE.equals(crit.hasLocation)) {
                    where.append(" AND (latitude IS NULL OR latitude = 0.0)");
                }
                if (crit.boundSouth != null && crit.boundNorth != null) {
                    where.append(" AND (latitude >= ? AND latitude <= ?)");
                    args.add(String.valueOf(crit.boundSouth));
                    args.add(String.valueOf(crit.boundNorth));
                }
                if (crit.boundWest != null && crit.boundEast != null) {
                    where.append(" AND (longitude >= ? AND longitude <= ?)");
                    args.add(String.valueOf(crit.boundWest));
                    args.add(String.valueOf(crit.boundEast));
                }
            }

            String orderBy = crit.sortBySize ? "size_bytes DESC" : "capture_timestamp DESC";
            if (crit.space == SpaceFilter.CONSUMING && hasColumn(db, targetTable, "quota_charged_bytes")) {
                orderBy = "quota_charged_bytes DESC, size_bytes DESC";
            }

            String latExpr = hasLat ? "latitude" : "0.0";
            String lonExpr = hasLon ? "longitude" : "0.0";
            String captionExpr = buildCaptionExpr(db, targetTable);
            String mediaKeyExpr = buildMediaKeyExpr(db, targetTable);
            String remoteUrlExpr = hasColumn(db, targetTable, "remote_url")
                    ? "remote_url"
                    : (hasColumn(db, targetTable, "private_file_path") ? "private_file_path" : "''");
            String quotaExpr = hasColumn(db, targetTable, "quota_charged_bytes") ? "quota_charged_bytes" : "0";
            String trashExpr = hasColumn(db, targetTable, "trash_timestamp")
                    ? (hasColumn(db, targetTable, "state")
                            ? "CASE WHEN state = 2 AND (trash_timestamp IS NULL OR trash_timestamp = 0) THEN 1 ELSE COALESCE(trash_timestamp, 0) END"
                            : "COALESCE(trash_timestamp, 0)")
                    : (hasColumn(db, targetTable, "state")
                            ? "CASE WHEN state = 2 THEN 1 ELSE 0 END"
                            : "0");

            String groupByClause = "remote_media".equals(targetTable) ? " GROUP BY dedup_key" : "";
            String sql = "SELECT dedup_key, " + mediaKeyExpr + ", filename, size_bytes, " + quotaExpr + ", capture_timestamp, " + remoteUrlExpr + ", " +
                    trashExpr + ", " +
                    "width, height, duration, " +
                    (hasColumn(db, targetTable, "is_archived") ? "is_archived" : "0") + ", " +
                    (hasColumn(db, targetTable, "is_favorite") ? "is_favorite" : "0") + ", " +
                    (hasColumn(db, targetTable, "is_micro_video") ? "is_micro_video" : "0") + ", " +
                    "mime_type, " + latExpr + ", " + lonExpr + ", " + captionExpr + " " +
                    "FROM " + targetTable + " " +
                    "WHERE " + where + groupByClause + " " +
                    "ORDER BY " + orderBy + " LIMIT " + crit.limit;

            Pattern fileNamePat = getCachedPattern(crit.fileNameRegex);
            Pattern descPat = getCachedPattern(crit.descriptionRegex);

            boolean cloudTable = "remote_media".equals(targetTable)
                    || "shared_media".equals(targetTable)
                    || "remote_locked_media".equals(targetTable);
            boolean localLockedTable = "account_local_locked_media".equals(targetTable);

            try (Cursor c = db.rawQuery(sql, args.toArray(new String[0]))) {
                tuneScanCursorWindow(c);
                if (c != null) {
                    while (c.moveToNext()) {
                        String filename = c.getString(2);
                        String caption = c.getString(17);

                        if (!matchesPatternFilter(fileNamePat, filename, crit.fileNameMatchType)) continue;
                        if (!matchesPatternFilter(descPat, caption, crit.descriptionMatchType)) continue;

                        MediaItem mi = readMediaItemFromCursor(c, c.getString(0), filename, null, caption);
                        if (cloudTable) {
                            mi.isCloudBackedUp = true;
                        } else if (localLockedTable && mi.dedupKey != null && !mi.dedupKey.isEmpty()
                                && existsInTableByDedupKey(db, "remote_locked_media", mi.dedupKey)) {
                            mi.isCloudBackedUp = true;
                        }
                        items.add(mi);
                    }
                }
            }

            // If Source is ALBUMS, also query shared_media in case items belong to a shared album
            if (crit.source == SourceType.ALBUMS && hasTable(db, "shared_media") && !crit.albumsInclude.isEmpty()) {
                try {
                    StringBuilder sharedWhere = new StringBuilder();
                    List<String> sharedArgs = new ArrayList<>();
                    appendInClause(sharedWhere, sharedArgs, "collection_id IN (", crit.albumsInclude, ")");

                    String sharedMediaKeyExpr = buildMediaKeyExpr(db, "shared_media");
                    String sharedLatExpr = hasColumn(db, "shared_media", "latitude") ? "latitude" : "0.0";
                    String sharedLonExpr = hasColumn(db, "shared_media", "longitude") ? "longitude" : "0.0";
                    String sharedCapExpr = buildCaptionExpr(db, "shared_media");

                    String sharedSql = "SELECT dedup_key, " + sharedMediaKeyExpr + ", filename, size_bytes, quota_charged_bytes, capture_timestamp, remote_url, " +
                            "0, width, height, duration, 0, (is_favorite IS NOT NULL AND is_favorite = 1), (is_micro_video IS NOT NULL AND is_micro_video = 1), mime_type, " +
                            sharedLatExpr + ", " + sharedLonExpr + ", " + sharedCapExpr + " " +
                            "FROM shared_media WHERE " + sharedWhere;
                    try (Cursor sc = db.rawQuery(sharedSql, sharedArgs.toArray(new String[0]))) {
                        tuneScanCursorWindow(sc);
                        if (sc != null) {
                            HashSet<String> seen = new HashSet<>();
                            for (MediaItem it : items) seen.add(it.dedupKey);

                            while (sc.moveToNext()) {
                                String dKey = sc.getString(0);
                                if (dKey == null || seen.contains(dKey)) continue;

                                String filename = sc.getString(2);
                                String caption = sc.getString(17);

                                if (!matchesPatternFilter(fileNamePat, filename, crit.fileNameMatchType)) continue;
                                if (!matchesPatternFilter(descPat, caption, crit.descriptionMatchType)) continue;

                                MediaItem smi = readMediaItemFromCursor(sc, dKey, filename, null, caption);
                                smi.isCloudBackedUp = true;
                                items.add(smi);
                                seen.add(dKey);
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }

            // If Source is LOCKED, also query account_local_locked_media for any local locked items
            if (crit.source == SourceType.LOCKED && hasTable(db, "account_local_locked_media")) {
                try {
                    String localLockedSql = "SELECT dedup_key, dedup_key, filename, size_bytes, 0, capture_timestamp, private_file_path, " +
                            "0, width, height, duration, 0, 0, (is_micro_video IS NOT NULL AND is_micro_video = 1), mime_type, " +
                            (hasColumn(db, "account_local_locked_media", "latitude") ? "latitude" : "0.0") + ", " +
                            (hasColumn(db, "account_local_locked_media", "longitude") ? "longitude" : "0.0") + ", '' " +
                            "FROM account_local_locked_media";
                    try (Cursor lc = db.rawQuery(localLockedSql, null)) {
                        HashSet<String> seen = new HashSet<>();
                        for (MediaItem it : items) seen.add(it.dedupKey);
                        while (lc != null && lc.moveToNext()) {
                            String dKey = lc.getString(0);
                            if (dKey == null || seen.contains(dKey)) continue;

                            String filename = lc.getString(2);
                            if (!matchesPatternFilter(fileNamePat, filename, crit.fileNameMatchType)) continue;

                            String path = lc.getString(6);
                            String fileUri = (path != null && !path.isEmpty()) ? (path.startsWith("/") ? "file://" + path : path) : "";

                            MediaItem lmi = readMediaItemFromCursor(lc, dKey, filename, fileUri, "");
                            if (!dKey.isEmpty() && existsInTableByDedupKey(db, "remote_locked_media", dKey)) {
                                lmi.isCloudBackedUp = true;
                            }
                            items.add(lmi);
                            seen.add(dKey);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Error querying media items", t);
        } finally {
            closeQuietly(db);
        }
        Logger.printInfo(() -> "queryMedia finished: " + items.size() + " items returned (mediaType=" + crit.mediaType + ", source=" + crit.source + ")");
        return items;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Perceptual Hashing & Similarity Clustering
    // Uses dHash (difference hash) — robust to brightness/contrast/filter edits.
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Difference Hash (dHash) — 9×8 grid → 64 horizontal gradient bits.
     * Much more robust than aHash for filter-edited duplicates:
     * - Brightness/contrast changes → same gradient direction → same hash
     * - Color filters → grayscale conversion removes color → same hash
     * - Slight crops → most bits survive → high similarity
     * - Heavy crops or rotations → lower similarity (expected)
     */
    public static long calculateAverageHash(Bitmap bitmap, int hashSize) {
        return app.morphe.extension.shared.patches.toolkit.similarity.ImageSimilarityEngine.calculateDifferenceHash(bitmap, hashSize);
    }

    public static float calculateSimilarity(long hashA, long hashB, int hashSize) {
        return app.morphe.extension.shared.patches.toolkit.similarity.ImageSimilarityEngine.calculateSimilarity(hashA, hashB, hashSize);
    }

    public static List<List<MediaItem>> clusterSimilarItems(List<MediaItem> items, float threshold, int hashSize) {
        return app.morphe.extension.shared.patches.toolkit.similarity.ImageSimilarityEngine.clusterSimilarItems(items, threshold, hashSize);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Action Execution Engine (Step 3: All 14 Actions)
    // ─────────────────────────────────────────────────────────────────────────
    public static class ActionResult {
        public final boolean success;
        public final int affectedCount;
        public final String message;

        public ActionResult(boolean success, int affectedCount, String message) {
            this.success = success;
            this.affectedCount = affectedCount;
            this.message = message;
        }
    }

    private static volatile Class<?> sAddMediaToAlbumBuilderClass = null;

    private static Class<?> findFirstClass(List<String> candidates) {
        if (candidates == null) return null;
        for (String name : candidates) {
            Class<?> c = ReflectionCache.findClassOrNull(name);
            if (c != null) return c;
        }
        return null;
    }

    private static Class<?> findDedupKeyFeatureClass() {
        return findFirstClass(ToolkitBindings.candidates(
                ToolkitBindings.getDedupKeyFeatureClass(),
                ToolkitMappings.DEDUP_KEY_FEATURE_CLASSES));
    }

    private static Class<?> findRemoteMediaKeyFeatureClass() {
        return findFirstClass(ToolkitBindings.candidates(
                ToolkitBindings.getRemoteMediaKeyFeatureClass(),
                ToolkitMappings.REMOTE_MEDIA_KEY_FEATURE_CLASSES));
    }

    private static Constructor<?> firstPublicConstructor(Class<?> clazz) throws NoSuchMethodException {
        Constructor<?>[] ctors = ReflectionCache.getConstructors(clazz);
        if (ctors.length == 0) {
            throw new NoSuchMethodException(clazz != null ? clazz.getName() + ".<init>" : "<init>");
        }
        return ctors[0];
    }

    private static Field getPublicOrDeclaredField(Class<?> clazz, String name) throws NoSuchFieldException {
        Field f = ReflectionCache.getFieldOrNull(clazz, name);
        if (f != null) return f;
        return ReflectionCache.getDeclaredField(clazz, name);
    }

    private static Object readFieldOrNull(Object target, String fieldName) {
        if (target == null || fieldName == null) return null;
        Field f = ReflectionCache.getFieldOrNull(target.getClass(), fieldName);
        if (f == null) return null;
        try {
            return f.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int readCollectionSizeField(Object obj, String fieldName) throws Exception {
        Field f = ReflectionCache.getField(obj.getClass(), fieldName);
        Object val = f.get(obj);
        return (val instanceof Collection) ? ((Collection<?>) val).size() : 0;
    }

    private static int readIntFieldOrDefault(Object obj, String fieldName, int defaultValue) {
        if (obj == null) return defaultValue;
        try {
            Field f = ReflectionCache.getFieldOrNull(obj.getClass(), fieldName);
            if (f != null) {
                return f.getInt(obj);
            }
        } catch (Throwable ignored) {}
        return defaultValue;
    }

    private static Object unwrapTaskFromQdp(Object qdp) throws Exception {
        if (qdp == null) return null;
        Method bMethod = ReflectionCache.getMethod(qdp.getClass(), "b");
        Object qdn = bMethod.invoke(qdp);
        if (qdn == null) return null;
        Method aMethod = ReflectionCache.getMethod(qdn.getClass(), "a");
        return aMethod.invoke(qdn);
    }

    private static Class<?> resolveAddMediaToAlbumBuilderClass() {
        if (sAddMediaToAlbumBuilderClass != null) {
            return sAddMediaToAlbumBuilderClass;
        }
        String boundBuilder = ToolkitBindings.getAddMediaToAlbumBuilderClass();
        if (!boundBuilder.isEmpty()) {
            Class<?> boundClass = ReflectionCache.findClassOrNull(boundBuilder);
            if (boundClass != null) {
                sAddMediaToAlbumBuilderClass = boundClass;
                return boundClass;
            }
        }
        try {
            Class<?> taskClass = ReflectionCache.findClass("com.google.android.apps.photos.album.tasks.AddMediaToAlbumTask");
            for (Constructor<?> c : ReflectionCache.getDeclaredConstructors(taskClass)) {
                Class<?>[] p = c.getParameterTypes();
                if (p.length == 1 && !p[0].equals(Object.class)) {
                    sAddMediaToAlbumBuilderClass = p[0];
                    return p[0];
                }
            }
        } catch (Throwable t) {
            Logger.printInfo(() -> "Could not resolve builder from AddMediaToAlbumTask: " + t.getMessage());
        }
        for (String name : ToolkitMappings.ADD_MEDIA_TO_ALBUM_BUILDER_CLASSES) {
            Class<?> found = ReflectionCache.findClassOrNull(name);
            if (found != null) {
                sAddMediaToAlbumBuilderClass = found;
                return found;
            }
        }
        return null;
    }

    private static Object buildAddMediaToAlbumTask(Class<?> builderClass, int accountId,
                                                    String targetFieldName, String targetValue,
                                                    List<String> mediaKeys) throws Exception {
        Constructor<?>[] declaredCtors = ReflectionCache.getDeclaredConstructors(builderClass);
        Constructor<?> mqwCtor = null;
        for (Constructor<?> c : declaredCtors) {
            Class<?>[] p = c.getParameterTypes();
            if (p.length == 1 && (p[0] == int.class || p[0] == Integer.class || p[0] == Integer.TYPE)) {
                mqwCtor = c;
                break;
            }
        }
        if (mqwCtor == null && declaredCtors.length > 0) {
            mqwCtor = declaredCtors[0];
        }
        if (mqwCtor == null) {
            throw new NoSuchMethodException("No constructor found for builder " + builderClass.getName());
        }
        Object builder = mqwCtor.newInstance(accountId);

        Field targetField = getPublicOrDeclaredField(builderClass, targetFieldName);
        targetField.set(builder, targetValue);

        if (mediaKeys != null && !mediaKeys.isEmpty()) {
            Field fD = getPublicOrDeclaredField(builderClass, "d");
            fD.set(builder, mediaKeys);
        }

        Method aMethod = null;
        for (Method m : ReflectionCache.getDeclaredMethods(builderClass)) {
            if (m.getReturnType().getName().contains("AddMediaToAlbumTask") && m.getParameterTypes().length == 0) {
                aMethod = m;
                break;
            }
        }
        if (aMethod == null) {
            aMethod = ReflectionCache.getMethod(builderClass, "a");
        }
        return aMethod.invoke(builder);
    }

    private static volatile Method sTaskRunnerSyncMethod = null;
    private static volatile Method sTaskRunnerAsyncMethod = null;
    private static volatile boolean sTaskRunnerResolved = false;

    private static boolean tryBindTaskRunner(Class<?> clazz, Class<?> taskBase) {
        if (clazz == null) return false;
        Method syncM = null;
        Method asyncM = null;
        for (Method m : ReflectionCache.getMethods(clazz)) {
            if (java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 2 && Context.class.isAssignableFrom(p[0]) &&
                    (taskBase == null || p[1].isAssignableFrom(taskBase) || taskBase.isAssignableFrom(p[1]))) {
                    if (m.getReturnType() != void.class && syncM == null) {
                        try { m.setAccessible(true); } catch (RuntimeException ignored) {}
                        syncM = m;
                    } else if (m.getReturnType() == void.class && asyncM == null) {
                        try { m.setAccessible(true); } catch (RuntimeException ignored) {}
                        asyncM = m;
                    }
                }
            }
        }
        if (syncM != null) {
            sTaskRunnerSyncMethod = syncM;
            if (asyncM != null) {
                sTaskRunnerAsyncMethod = asyncM;
            }
            return true;
        }
        return false;
    }

    public static synchronized void resolveTaskRunner() {
        if (sTaskRunnerResolved && sTaskRunnerSyncMethod != null) return;
        sTaskRunnerResolved = true;
        try {
            Class<?> taskBase = null;
            try {
                taskBase = ReflectionCache.findClass("com.google.android.apps.photos.actionqueue.ActionWrapper").getSuperclass();
            } catch (Throwable ignored) {}

            for (String name : ToolkitBindings.candidates(
                    ToolkitBindings.getTaskRunnerClass(),
                    ToolkitMappings.TASK_RUNNER_CLASSES)) {
                Class<?> clazz = ReflectionCache.findClassOrNull(name);
                if (clazz != null && tryBindTaskRunner(clazz, taskBase)) {
                    final String resolvedName = name;
                    Logger.printInfo(() -> "Resolved TaskRunner via candidate: " + resolvedName);
                    return;
                }
            }

            // Dynamic discovery via UpdateFolderStatusTask (references TaskRunner in static helper)
            try {
                Class<?> updateTask = ReflectionCache.findClassOrNull("com.google.android.apps.photos.folderstatus.mixin.UpdateFolderStatusTask");
                if (updateTask != null) {
                    for (Method m : ReflectionCache.getDeclaredMethods(updateTask)) {
                        if (java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
                            Class<?>[] p = m.getParameterTypes();
                            if (p.length >= 1 && tryBindTaskRunner(p[0], taskBase)) {
                                Logger.printInfo(() -> "Dynamically resolved TaskRunner via UpdateFolderStatusTask: " + p[0].getName());
                                return;
                            }
                        }
                    }
                }
            } catch (Throwable tDyn) {
                Logger.printInfo(() -> "Dynamic TaskRunner discovery error: " + tDyn.getMessage());
            }

            // Dynamic discovery via AlbumActivity
            try {
                Class<?> albumAct = ReflectionCache.findClassOrNull("com.google.android.apps.photos.envelope.AlbumActivity");
                if (albumAct != null) {
                    for (Field f : ReflectionCache.getDeclaredFields(albumAct)) {
                        if (tryBindTaskRunner(f.getType(), taskBase)) {
                            Logger.printInfo(() -> "Dynamically resolved TaskRunner via AlbumActivity field " + f.getName() + ": " + f.getType().getName());
                            return;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        } catch (Throwable t) {
            Logger.printException(() -> "Error resolving TaskRunner", t);
        }
    }

    public static Object runTaskSync(Context context, Object task) {
        if (context == null || task == null) return null;
        resolveTaskRunner();
        if (sTaskRunnerSyncMethod != null) {
            try {
                return sTaskRunnerSyncMethod.invoke(null, context, task);
            } catch (Throwable t) {
                Logger.printInfo(() -> "runTaskSync invoke error: " + t.getMessage());
            }
        }
        return null;
    }

    public static void runTaskAsync(Context context, Object task) {
        if (context == null || task == null) return;
        resolveTaskRunner();
        if (sTaskRunnerAsyncMethod != null) {
            try {
                sTaskRunnerAsyncMethod.invoke(null, context, task);
                return;
            } catch (Throwable t) {
                Logger.printInfo(() -> "runTaskAsync invoke error: " + t.getMessage());
            }
        }
        new Thread(() -> runTaskSync(context, task)).start();
    }

    public static int getTaskStatusCode(Object result) {
        if (result == null) return -1;
        try {
            Field f = ReflectionCache.getFieldOrNull(result.getClass(), "d");
            if (f != null) {
                return f.getInt(result);
            }
        } catch (Throwable ignored) {}
        try {
            Method m = ReflectionCache.getMethodOrNull(result.getClass(), "e");
            if (m != null) {
                boolean ok = (Boolean) m.invoke(result);
                return ok ? 200 : 500;
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    public static Bundle getTaskResultBundle(Object result) {
        if (result == null) return null;
        try {
            Method m = ReflectionCache.getMethodOrNull(result.getClass(), "b");
            if (m != null) {
                return (Bundle) m.invoke(result);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public static Object getServiceLocator(Context context, Class<?> serviceClass) {
        if (context == null || serviceClass == null) return null;
        String boundSlMethod = ToolkitBindings.getServiceLocatorMethod();
        List<String> slMethods = ToolkitBindings.candidates(
                boundSlMethod, ToolkitMappings.SERVICE_LOCATOR_METHOD, "e");
        for (String slName : ToolkitBindings.candidates(
                ToolkitBindings.getServiceLocatorClass(),
                ToolkitMappings.SERVICE_LOCATOR_CLASSES)) {
            Class<?> slClass = ReflectionCache.findClassOrNull(slName);
            if (slClass == null) continue;
            for (String mName : slMethods) {
                try {
                    Method m = ReflectionCache.getMethodOrNull(slClass, mName, Context.class, Class.class);
                    if (m != null) {
                        Object res = m.invoke(null, context, serviceClass);
                        if (res != null) return res;
                    }
                } catch (Throwable ignored) {}
            }
        }
        return StructuralSymbolResolver.resolveServiceLocator(context, serviceClass);
    }

    public static void flushActionQueue(Context context, int accountId, long actionId) {
        if (context == null || actionId <= 0) return;
        for (String flusherName : ToolkitBindings.candidates(
                ToolkitBindings.getActionFlusherClass(),
                ToolkitMappings.ACTION_FLUSHER_CLASSES)) {
            try {
                Class<?> flusherClass = ReflectionCache.findClassOrNull(flusherName);
                if (flusherClass != null) {
                    Constructor<?> ctor = ReflectionCache.getConstructorOrNull(flusherClass, int.class, long.class);
                    Method m = ReflectionCache.getMethodOrNull(flusherClass, "a", Context.class);
                    if (ctor != null && m != null) {
                        Object inst = ctor.newInstance(accountId, actionId);
                        m.invoke(inst, context);
                        Logger.printInfo(() -> "ActionQueue flushed via " + flusherName + " for actionId=" + actionId);
                        return;
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    private static Object instantiateMediaKeyFromClass(Class<?> clazz, String key) throws Exception {
        if (clazz == null) return null;
        Method aM = ReflectionCache.getMethodOrNull(clazz, "a", String.class);
        if (aM != null) {
            try {
                return aM.invoke(null, key);
            } catch (Throwable ignored) {}
        }
        Constructor<?> keyCtor = ReflectionCache.getConstructor(clazz, String.class);
        return keyCtor.newInstance(key);
    }

    public static Object resolveMediaKey(String key) {
        if (key == null) return null;
        String boundLocalId = ToolkitBindings.getLocalIdClass();
        if (!boundLocalId.isEmpty()) {
            Class<?> clazz = ReflectionCache.findClassOrNull(boundLocalId);
            if (clazz != null) {
                try {
                    return instantiateMediaKeyFromClass(clazz, key);
                } catch (Throwable ignored) {}
            }
        }
        try {
            Class<?> delTaskClass = ReflectionCache.findClass("com.google.android.apps.photos.album.removealbum.DeleteSharedCollectionTask");
            for (Constructor<?> c : ReflectionCache.getConstructors(delTaskClass)) {
                Class<?>[] pt = c.getParameterTypes();
                if (pt.length >= 2 && pt[0] == int.class) {
                    return instantiateMediaKeyFromClass(pt[1], key);
                }
            }
        } catch (Throwable t) {
            Logger.printInfo(() -> "resolveMediaKey error: " + t.getMessage());
        }
        for (String cName : new String[]{"ajzv", "ajxa", "akch", "ahnr"}) {
            Class<?> clazz = ReflectionCache.findClassOrNull(cName);
            if (clazz != null) {
                try {
                    return instantiateMediaKeyFromClass(clazz, key);
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    public static String createNativeCloudAlbum(Context context, int accountId, String title, List<String> mediaKeys) {
        return createNativeCloudAlbum(context, accountId, title, mediaKeys, null);
    }

    public static String createNativeCloudAlbum(Context context, int accountId, String title, List<String> mediaKeys, int[] outAdded) {
        String createdKey = null;
        int totalAdded = 0;
        try {
            Logger.printInfo(() -> "Creating native cloud album: '" + title + "' for account " + accountId + " with " + (mediaKeys != null ? mediaKeys.size() : 0) + " items");

            // Method 1 (Primary): Create private personal album with title & media items via AddMediaToAlbumTask (single RPC!)
            try {
                Logger.printInfo(() -> "Attempting Method 1: AddMediaToAlbumTask for private album '" + title + "' with " + (mediaKeys != null ? mediaKeys.size() : 0) + " items");
                Class<?> builderClass = resolveAddMediaToAlbumBuilderClass();
                if (builderClass == null) {
                    throw new ClassNotFoundException("Could not find AddMediaToAlbumTask builder class");
                }
                Object task = buildAddMediaToAlbumTask(builderClass, accountId, "c", title, mediaKeys);

                if (task != null) {
                    Object result = runTaskSync(context, task);

                    if (result != null) {
                        int statusCode = getTaskStatusCode(result);
                        Logger.printInfo(() -> "Method 1 AddMediaToAlbumTask status: " + statusCode);
                        if (statusCode == 200) {
                            Bundle bundle = getTaskResultBundle(result);
                            if (bundle != null) {
                                createdKey = bundle.getString("album_media_key");
                                int added = bundle.getInt("num_added", mediaKeys != null ? mediaKeys.size() : 0);
                                totalAdded = added;
                            }
                            if (createdKey != null && !createdKey.isEmpty()) {
                                final String finalKey = createdKey;
                                final int finalAdded = totalAdded;
                                Logger.printInfo(() -> "Method 1 created private album successfully! Key: " + finalKey + ", added: " + finalAdded);
                                if (outAdded != null && outAdded.length > 0) {
                                    outAdded[0] = totalAdded;
                                }
                                triggerOnlineSync(context, accountId);
                                notifyUiChanges(context, accountId);
                                return createdKey;
                            }
                        } else {
                            try {
                                Object exc = ReflectionCache.getField(result.getClass(), "e").get(result);
                                String msg = (String) ReflectionCache.getField(result.getClass(), "f").get(result);
                                Logger.printInfo(() -> "Method 1 AddMediaToAlbumTask error: status=" + statusCode + ", msg=" + msg + ", exc=" + exc);
                            } catch (Throwable ignored) {}
                        }
                    } else {
                        Logger.printInfo(() -> "Method 1 AddMediaToAlbumTask: runTaskSync returned null");
                    }
                } else {
                    Logger.printInfo(() -> "Method 1 AddMediaToAlbumTask: builder.a() returned null");
                }
            } catch (Throwable tMethod1) {
                Logger.printException(() -> "Method 1 AddMediaToAlbumTask failed, falling back to Method 2", tMethod1);
            }

            // Method 2 (Fallback): Create Envelope via adwr (Shared Album fallback)

            // Method B (Fallback): Create empty envelope, then add items via AddMediaToEnvelopeTask
            if (createdKey == null || createdKey.isEmpty()) {
                try {
                    Class<?> bemfClass = ReflectionCache.findClassOrNull("bemf");
                    if (bemfClass != null) {
                        Constructor<?> bemfCtor = ReflectionCache.getConstructorOrNull(bemfClass, long.class);
                        if (bemfCtor != null) {
                            Object builder = bemfCtor.newInstance(System.currentTimeMillis());

                            ReflectionCache.getField(bemfClass, "x").setInt(builder, 4); // 4 = ENVELOPE_TYPE_ALBUM_EMPTY (required by adwr.e)
                            ReflectionCache.getField(bemfClass, "g").set(builder, title);
                            Field fR = ReflectionCache.getFieldOrNull(bemfClass, "r");
                            if (fR != null) {
                                try {
                                    fR.setBoolean(builder, title != null && !title.isEmpty());
                                } catch (Throwable ignored) {}
                            }

                            Class<?> bemgClass = ReflectionCache.findClass("bemg");
                            Constructor<?> bemgCtor = ReflectionCache.getConstructor(bemgClass, bemfClass);
                            Object bemgObj = bemgCtor.newInstance(builder);

                            Class<?> ladwrClass = ReflectionCache.findClass("adwr");
                            Method dMethod = ReflectionCache.getMethod(ladwrClass, "d", int.class, bemgClass);
                            Object task = dMethod.invoke(null, accountId, bemgObj);

                            if (task != null) {
                                Object result = runTaskSync(context, task);

                                if (result != null) {
                                    int statusCode = getTaskStatusCode(result);
                                    Logger.printInfo(() -> "Method B CreateEnvelopeTask status: " + statusCode);
                                    Bundle bundle = getTaskResultBundle(result);
                                    if (bundle != null) {
                                        createdKey = bundle.getString("envelope_media_key");
                                        if (createdKey == null || createdKey.isEmpty()) {
                                            Parcelable shareDetails = bundle.getParcelable("envelope_share_details");
                                            if (shareDetails != null) {
                                                Class<?> bemkClass = ReflectionCache.findClass("bemk");
                                                createdKey = (String) ReflectionCache.getField(bemkClass, "a").get(shareDetails);
                                            }
                                        }
                                    }
                                }
                            }

                            if (createdKey != null && !createdKey.isEmpty()) {
                                final String keyB = createdKey;
                                Logger.printInfo(() -> "Method B created empty album. Key: " + keyB);
                                if (mediaKeys != null && !mediaKeys.isEmpty()) {
                                    totalAdded = addMediaToCloudAlbum(context, accountId, createdKey, mediaKeys);
                                }
                            }
                        }
                    }
                } catch (Throwable tMethodB) {
                    Logger.printInfo(() -> "Method B CreateEnvelopeTask failed: " + tMethodB.getMessage());
                }
            }

            if (createdKey != null && !createdKey.isEmpty()) {
                final String finalKey = createdKey;
                // Set title online and locally across both methods
                if (title != null && !title.isEmpty()) {
                    setCloudAlbumTitle(context, accountId, finalKey, title);
                }
                if (outAdded != null && outAdded.length > 0) {
                    outAdded[0] = totalAdded;
                }
                triggerOnlineSync(context, accountId);
                notifyUiChanges(context, accountId);
                return createdKey;
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Error in createNativeCloudAlbum", t);
        }
        return null;
    }

    public static boolean setCloudAlbumTitle(Context context, int accountId, String envelopeMediaKey, String title) {
        if (context == null || envelopeMediaKey == null || envelopeMediaKey.isEmpty() || title == null || title.isEmpty()) {
            return false;
        }
        boolean ok = false;
        try {
            Logger.printInfo(() -> "Setting cloud album title: '" + title + "' for " + envelopeMediaKey + " (account " + accountId + ")");

            // 1. Online mutation via mbs (ChangeEnvTitleOptAction) + ActionWrapper
            // Note: mbw proto: c = collection_media_key, e = title, b = 7 (bitmask)
            try {
                Class<?> mbwClass = ReflectionCache.findClass("mbw");
                Constructor<?> mbwCtor = ReflectionCache.getDeclaredConstructor(mbwClass);
                Object mbwObj = mbwCtor.newInstance();

                ReflectionCache.getField(mbwClass, "c").set(mbwObj, envelopeMediaKey);
                ReflectionCache.getField(mbwClass, "e").set(mbwObj, title);
                ReflectionCache.getField(mbwClass, "b").setInt(mbwObj, 7); // bitmask for title present

                Class<?> mbsClass = ReflectionCache.findClass("mbs");
                Constructor<?> mbsCtor = ReflectionCache.getDeclaredConstructor(mbsClass, Context.class, int.class, mbwClass);
                Object mbsAction = mbsCtor.newInstance(context, accountId, mbwObj);

                Class<?> wrapperClass = ReflectionCache.findClass("com.google.android.apps.photos.actionqueue.ActionWrapper");
                String actionIface = ToolkitBindings.getActionInterfaceClass();
                Class<?> ltyClass = !actionIface.isEmpty() ? ReflectionCache.findClassOrNull(actionIface) : ReflectionCache.findClassOrNull("lty");
                Constructor<?> wrapperCtor = ltyClass != null
                        ? ReflectionCache.getConstructor(wrapperClass, int.class, ltyClass)
                        : firstPublicConstructor(wrapperClass);
                Object actionWrapper = wrapperCtor.newInstance(accountId, mbsAction);

                Object res = runTaskSync(context, actionWrapper);

                if (res != null) {
                    Bundle bundle = getTaskResultBundle(res);
                    long actionId = bundle != null ? bundle.getLong("LocalResult__action_id", -1L) : -1L;
                    if (actionId != -1L) {
                        flushActionQueue(context, accountId, actionId);
                        ok = true;
                    }
                }
            } catch (Throwable tOpt) {
                Logger.printInfo(() -> "mbs title action failed: " + tOpt.getMessage());
            }

            // Direct online RPC via mms (EditEnvelope) for instant server persistence
            try {
                Class<?> ahnvClass = ReflectionCache.findClass("ahnv");
                Method aM = ReflectionCache.getMethod(ahnvClass, "a", String.class);
                Object ahnvInst = aM.invoke(null, envelopeMediaKey);

                Class<?> mmsClass = ReflectionCache.findClass("mms");
                Constructor<?> mmsCtor = ReflectionCache.getConstructor(mmsClass, ahnvClass, String.class, int.class);
                Object mmsRpc = mmsCtor.newInstance(ahnvInst, title, 2);

                Class<?> cetrClass = ReflectionCache.findClass("cetr");
                Object cetrInst = getServiceLocator(context, cetrClass);
                if (cetrInst != null) {
                    Class<?> ceupClass = ReflectionCache.findClass("ceup");
                    Method bMethod = ReflectionCache.getMethod(cetrClass, "b", Integer.class, ceupClass);
                    bMethod.invoke(cetrInst, accountId, mmsRpc);
                    Logger.printInfo(() -> "Directly sent EditEnvelope (mms) RPC for title update!");
                    ok = true;
                }
            } catch (Throwable tRpc) {
                Logger.printInfo(() -> "Direct mms RPC failed: " + tRpc.getMessage());
            }

            // 2. Local SQLite write in WAL mode as immediate safety net
            try {
                try (SQLiteDatabase db = openAccountDb(context, accountId, false)) {
                    if (db != null) {
                        ContentValues cv = new ContentValues();
                        cv.put("title", title);
                        if (hasTable(db, "envelopes")) {
                            int envRows = db.update("envelopes", cv, "media_key = ?", new String[]{envelopeMediaKey});
                            Logger.printInfo(() -> "Directly updated envelopes title rows: " + envRows);
                            if (envRows > 0) ok = true;
                        }
                        if (hasTable(db, "collections")) {
                            int colRows = db.update("collections", cv, "associated_envelope_media_key = ? OR collection_media_key = ?", new String[]{envelopeMediaKey, envelopeMediaKey});
                            Logger.printInfo(() -> "Directly updated collections title rows: " + colRows);
                            if (colRows > 0) ok = true;
                        }
                    }
                }
            } catch (Throwable tDb) {
                Logger.printInfo(() -> "Direct db title write failed: " + tDb.getMessage());
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Error in setCloudAlbumTitle", t);
        }
        return ok;
    }

    public static int addMediaToCloudAlbum(Context context, int accountId, String envelopeMediaKey, List<String> mediaKeys) {
        if (context == null || envelopeMediaKey == null || envelopeMediaKey.isEmpty() || mediaKeys == null || mediaKeys.isEmpty()) {
            return 0;
        }

        // 1. Check if target is a private personal album (collections table)
        boolean isPrivateCollection = false;
        try (SQLiteDatabase db = openAccountDb(context, accountId, true)) {
            if (db != null && hasTable(db, "collections")) {
                isPrivateCollection = queryExists(db,
                        "SELECT 1 FROM collections WHERE collection_media_key = ? LIMIT 1",
                        new String[]{envelopeMediaKey});
            }
        } catch (Throwable ignored) {}

        if (isPrivateCollection) {
            try {
                Logger.printInfo(() -> "Adding " + mediaKeys.size() + " items to private collection " + envelopeMediaKey + " via AddMediaToAlbumTask");
                Class<?> builderClass = resolveAddMediaToAlbumBuilderClass();
                if (builderClass == null) {
                    throw new ClassNotFoundException("Could not find AddMediaToAlbumTask builder class");
                }
                Object task = buildAddMediaToAlbumTask(builderClass, accountId, "b", envelopeMediaKey, mediaKeys);

                if (task != null) {
                    Object result = runTaskSync(context, task);

                    if (result != null) {
                        int statusCode = getTaskStatusCode(result);
                        Logger.printInfo(() -> "AddMediaToAlbumTask status: " + statusCode);
                        if (statusCode == 200) {
                            Bundle bundle = getTaskResultBundle(result);
                            int added = bundle != null ? bundle.getInt("num_added", mediaKeys.size()) : mediaKeys.size();
                            return added;
                        }
                    }
                }
            } catch (Throwable tCol) {
                Logger.printException(() -> "AddMediaToAlbumTask failed for collection, falling back to envelope chunking", tCol);
            }
        }

        // 2. Fallback: Envelope addition via AddMediaToEnvelopeTask
        int totalAdded = 0;
        int chunkSize = 100;
        for (int i = 0; i < mediaKeys.size(); i += chunkSize) {
            List<String> chunk = mediaKeys.subList(i, Math.min(i + chunkSize, mediaKeys.size()));
            try {
                Logger.printInfo(() -> "Adding chunk of " + chunk.size() + " items to cloud album " + envelopeMediaKey + " for account " + accountId);

                Class<?> lamwaClass = findFirstClass(ToolkitBindings.candidates(
                        ToolkitBindings.getAddMediaToEnvelopeBuilderClass(),
                        ToolkitMappings.ADD_MEDIA_TO_ENVELOPE_BUILDER_CLASSES));
                if (lamwaClass == null) {
                    throw new ClassNotFoundException("AddMediaToEnvelopeTask builder not found");
                }
                Constructor<?> lamwaCtor = null;
                for (Constructor<?> c : ReflectionCache.getDeclaredConstructors(lamwaClass)) {
                    if (c.getParameterTypes().length == 1) {
                        lamwaCtor = c;
                        break;
                    }
                }
                if (lamwaCtor == null) {
                    lamwaCtor = ReflectionCache.getConstructor(lamwaClass, byte[].class);
                }
                Object builder = lamwaCtor.newInstance(new Object[]{null});

                ReflectionCache.getField(lamwaClass, "a").setInt(builder, accountId);
                ReflectionCache.getField(lamwaClass, "g").set(builder, envelopeMediaKey);
                ReflectionCache.getField(lamwaClass, "h").set(builder, chunk);

                Field fD = ReflectionCache.getFieldOrNull(lamwaClass, "d");
                if (fD != null) {
                    try {
                        fD.set(builder, Collections.emptyMap());
                    } catch (Throwable ignored) {}
                }

                Method dMethod = ReflectionCache.getMethod(lamwaClass, "d");
                Object task = dMethod.invoke(builder);

                if (task != null) {
                    Object result = runTaskSync(context, task);

                    if (result != null) {
                        int statusCode = getTaskStatusCode(result);
                        Logger.printInfo(() -> "AddMediaToEnvelopeTask chunk status code: " + statusCode);
                        if (statusCode == 200) {
                            Bundle bundle = getTaskResultBundle(result);
                            int added = bundle != null ? bundle.getInt("added_media_count", chunk.size()) : chunk.size();
                            totalAdded += added;
                        } else {
                            try {
                                Object exc = ReflectionCache.getField(result.getClass(), "e").get(result);
                                String msg = (String) ReflectionCache.getField(result.getClass(), "f").get(result);
                                Logger.printInfo(() -> "AddMediaToEnvelopeTask error status: " + statusCode + ", msg: " + msg + ", exc: " + exc);
                            } catch (Throwable ignored) {}
                            if (chunk.size() > 1) {
                                Logger.printInfo(() -> "Chunk of " + chunk.size() + " items failed, splitting into halves...");
                                int mid = chunk.size() / 2;
                                totalAdded += addMediaToCloudAlbum(context, accountId, envelopeMediaKey, chunk.subList(0, mid));
                                totalAdded += addMediaToCloudAlbum(context, accountId, envelopeMediaKey, chunk.subList(mid, chunk.size()));
                            }
                        }
                    }
                }
            } catch (Throwable t) {
                Logger.printException(() -> "Error in addMediaToCloudAlbum chunk", t);
            }
        }
        final int finalTotal = totalAdded;
        Logger.printInfo(() -> "Finished adding to cloud album. Total items added: " + finalTotal);
        return totalAdded;
    }

    public static boolean deleteCloudAlbum(Context context, int accountId, String albumMediaKey) {
        if (context == null || albumMediaKey == null || albumMediaKey.isEmpty()) return false;
        try {
            Logger.printInfo(() -> "Deleting cloud album: " + albumMediaKey + " for account " + accountId);

            Object optionalKey = resolveMediaKey(albumMediaKey);

            // Determine whether album is a shared envelope (envelopes table) or private album (collections table)
            boolean isSharedEnvelope = false;
            boolean isOwner = true;
            try (SQLiteDatabase checkDb = openAccountDb(context, accountId, true)) {
                if (checkDb != null) {
                    try (Cursor c = checkDb.rawQuery("SELECT owner_actor_id, viewer_actor_id FROM envelopes WHERE media_key = ? LIMIT 1", new String[]{albumMediaKey})) {
                        if (c != null && c.moveToFirst()) {
                            isSharedEnvelope = true;
                            String owner = c.getString(0);
                            String viewer = c.getString(1);
                            if (owner != null && viewer != null) {
                                isOwner = owner.equals(viewer);
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}

            boolean success = false;
            if (isSharedEnvelope && optionalKey != null) {
                // 1. Shared Envelope: invoke official DeleteSharedCollectionTask synchronously
                // Constructor: DeleteSharedCollectionTask(int accountId, collectionMediaKey, boolean isLeave, boolean isDelete)
                try {
                    boolean isLeave = !isOwner;
                    boolean isDelete = isOwner;
                    Class<?> delTaskClass = ReflectionCache.findClass("com.google.android.apps.photos.album.removealbum.DeleteSharedCollectionTask");
                    Constructor<?> delCtor = firstPublicConstructor(delTaskClass);
                    Object delTask = delCtor.newInstance(accountId, optionalKey, isLeave, isDelete);
                    Object res = runTaskSync(context, delTask);
                    if (res != null) {
                        int statusCode = getTaskStatusCode(res);
                        Logger.printInfo(() -> "DeleteSharedCollectionTask synchronous result status: " + statusCode);
                        if (statusCode == 200) success = true;
                    }
                    final boolean fSuccess = success;
                    Logger.printInfo(() -> "Dispatched DeleteSharedCollectionTask for " + albumMediaKey + " (isLeave=" + isLeave + ", isDelete=" + isDelete + "), success=" + fSuccess);
                } catch (Throwable tDel) {
                    Logger.printException(() -> "Error calling DeleteSharedCollectionTask", tDel);
                }
            } else {
                // 2. Private Album: invoke RemoteOptimisticallyDeleteCollectionTask synchronously
                try {
                    Class<?> removeTaskClass = ReflectionCache.findClass("com.google.android.apps.photos.album.removealbum.RemoteOptimisticallyDeleteCollectionTask");
                    Constructor<?> removeCtor = ReflectionCache.getConstructor(removeTaskClass, int.class, String.class);
                    Object removeTask = removeCtor.newInstance(accountId, albumMediaKey);
                    Object res = runTaskSync(context, removeTask);
                    if (res != null) {
                        int statusCode = getTaskStatusCode(res);
                        Logger.printInfo(() -> "RemoteOptimisticallyDeleteCollectionTask status: " + statusCode);
                        if (statusCode == 200) success = true;
                    }
                } catch (Throwable tRemove) {
                    Logger.printException(() -> "Error calling RemoteOptimisticallyDeleteCollectionTask", tRemove);
                }
            }

            // 3. Local SQLite cleanup: purge local album records so the UI immediately drops the album
            try (SQLiteDatabase localDb = openAccountDb(context, accountId, false)) {
                if (localDb != null) {
                    localDb.delete("collections", "collection_media_key = ?", new String[]{albumMediaKey});
                    localDb.delete("envelopes", "media_key = ?", new String[]{albumMediaKey});
                    ContentValues nullCv = new ContentValues();
                    nullCv.putNull("collection_id");
                    localDb.update("remote_media", nullCv, "collection_id = ?", new String[]{albumMediaKey});
                    localDb.update("shared_media", nullCv, "collection_id = ?", new String[]{albumMediaKey});
                    success = true;
                }
            } catch (Throwable tDb) {
                Logger.printException(() -> "Error cleaning up local album SQLite rows", tDb);
            }

            return success;
        } catch (Throwable t) {
            Logger.printException(() -> "Error in deleteCloudAlbum", t);
        }
        return false;
    }

    /**
     * Checks which Safe Offload originals have a confirmed, quota-free active cloud re-upload
     * under a distinct dedup_key in Photos' local_media + remote_media tables.
     */
    public static java.util.Set<String> findVerifiedReuploadDedupKeys(
            Context context, AccountInfo account, java.util.Map<String, String> origDedupToPublishedUri) {
        java.util.Set<String> verified = new java.util.HashSet<>();
        if (account == null || account.dbPath == null || origDedupToPublishedUri == null || origDedupToPublishedUri.isEmpty()) {
            return verified;
        }
        File dbf = new File(account.dbPath);
        if (!dbf.exists()) return verified;
        try (SQLiteDatabase db = openDatabaseWal(dbf.getAbsolutePath(), true)) {
            if (!hasTable(db, "remote_media") || !hasTable(db, "local_media")) return verified;
            boolean hasQuotaCol = hasColumn(db, "remote_media", "quota_charged_bytes");
            boolean hasTrashCol = hasColumn(db, "remote_media", "trash_timestamp");
            String quotaFilter = hasQuotaCol ? "AND (quota_charged_bytes IS NULL OR quota_charged_bytes = 0) " : "";
            String trashFilter = hasTrashCol ? "AND (trash_timestamp IS NULL OR trash_timestamp = 0) " : "";

            for (java.util.Map.Entry<String, String> pair : origDedupToPublishedUri.entrySet()) {
                String origDedup = pair.getKey();
                String publishedUri = pair.getValue();
                if (origDedup == null || origDedup.isEmpty() || publishedUri == null || publishedUri.isEmpty()) continue;

                String copyDedup = queryFirstString(db,
                        "SELECT dedup_key FROM local_media WHERE (content_uri = ? OR filepath = ?) LIMIT 1",
                        new String[]{publishedUri, publishedUri});

                if (copyDedup == null || copyDedup.isEmpty() || copyDedup.equals(origDedup)) continue;

                if (queryExists(db,
                        "SELECT 1 FROM remote_media WHERE dedup_key = ? AND state = 0 "
                                + trashFilter + quotaFilter + "LIMIT 1",
                        new String[]{copyDedup})) {
                    verified.add(origDedup);
                }
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Error verifying Safe Offload re-uploads", t);
        }
        return verified;
    }

    /**
     * Resolves Photos' local {@code dedup_key} values for already-published export URIs/paths so
     * {@link ManualBackupScheduler} can schedule their re-upload.
     */
    public static java.util.Map<String, String> resolveExportedCopyDedupKeys(
            Context context, AccountInfo account, java.util.Map<String, String> origDedupToPublishedUri) {
        java.util.Map<String, String> result = new java.util.LinkedHashMap<>();
        if (account == null || account.dbPath == null || origDedupToPublishedUri == null || origDedupToPublishedUri.isEmpty()) {
            return result;
        }
        File dbf = new File(account.dbPath);
        if (!dbf.exists()) return result;
        try (SQLiteDatabase db = openDatabaseWal(dbf.getAbsolutePath(), true)) {
            if (!hasTable(db, "local_media")) return result;
            for (java.util.Map.Entry<String, String> pair : origDedupToPublishedUri.entrySet()) {
                String origDedup = pair.getKey();
                String publishedUri = pair.getValue();
                if (origDedup == null || origDedup.isEmpty() || publishedUri == null || publishedUri.isEmpty()) continue;
                String copyDedup = queryFirstString(db,
                        "SELECT dedup_key FROM local_media WHERE (content_uri = ? OR filepath = ?) LIMIT 1",
                        new String[]{publishedUri, publishedUri});
                if (copyDedup != null && !copyDedup.isEmpty() && !copyDedup.equals(origDedup)) {
                    result.put(origDedup, copyDedup);
                }
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Error resolving exported copy dedup keys", t);
        }
        return result;
    }

    /**
     * Scans a local folder, matches readable media files against quota-consuming cloud originals
     * (via {@code local_media} or {@code filename + size_bytes}), stamps each copy in-place via
     * {@link DedupBreaker}, and returns matching {@link MediaItem}s paired with their file paths.
     */
    public static java.util.Map<MediaItem, String> prepareOffloadFolderCandidates(
            Context context, AccountInfo account, File folder, String stampTag) {
        java.util.Map<MediaItem, String> matched = new java.util.LinkedHashMap<>();
        if (account == null || account.dbPath == null || folder == null || !folder.isDirectory()) {
            return matched;
        }
        File[] files = folder.listFiles();
        if (files == null || files.length == 0) return matched;

        File dbf = new File(account.dbPath);
        if (!dbf.exists()) return matched;

        String tag = (stampTag != null && !stampTag.trim().isEmpty())
                ? stampTag.trim()
                : ("morphe-offload:" + Long.toHexString(System.currentTimeMillis()));

        List<String> rescannedPaths = new ArrayList<>();
        try (SQLiteDatabase db = openDatabaseWal(dbf.getAbsolutePath(), true)) {
            if (!hasTable(db, "remote_media")) return matched;
            String mediaKeyExpr = buildMediaKeyExpr(db, "remote_media");
            String quotaExpr = hasColumn(db, "remote_media", "quota_charged_bytes") ? "quota_charged_bytes" : "0";
            String trashFilter = hasColumn(db, "remote_media", "trash_timestamp")
                    ? "AND (trash_timestamp IS NULL OR trash_timestamp = 0) " : "";

            for (File f : files) {
                if (!f.isFile() || f.length() <= 0L) continue;
                String absPath = f.getAbsolutePath();
                String fileName = f.getName();
                long fileSize = f.length();

                MediaItem found = null;
                if (hasTable(db, "local_media")) {
                    try (Cursor lc = db.rawQuery(
                            "SELECT r.dedup_key, " + mediaKeyExpr.replace("remote_media_key", "r.remote_media_key").replace("media_key", "r.media_key")
                                    + ", r.filename, r.size_bytes, r.quota_charged_bytes, r.capture_timestamp, r.remote_url, r.mime_type "
                                    + "FROM local_media l JOIN remote_media r ON l.dedup_key = r.dedup_key "
                                    + "WHERE l.filepath = ? AND r.state = 0 " + trashFilter
                                    + "AND COALESCE(r.quota_charged_bytes, 0) > 0 LIMIT 1",
                            new String[]{absPath})) {
                        if (lc != null && lc.moveToFirst()) {
                            found = new MediaItem(
                                    lc.getString(0), lc.getString(1), lc.getString(2),
                                    lc.getLong(3), lc.getLong(4), lc.getLong(5), lc.getString(6),
                                    0L, 0, 0, 0L, false, false, false, lc.getString(7), 0.0, 0.0, "");
                        }
                    } catch (Throwable ignored) {}
                }
                if (found == null) {
                    try (Cursor rc = db.rawQuery(
                            "SELECT dedup_key, " + mediaKeyExpr + ", filename, size_bytes, " + quotaExpr
                                    + ", capture_timestamp, remote_url, mime_type "
                                    + "FROM remote_media WHERE filename = ? AND size_bytes = ? AND state = 0 "
                                    + trashFilter + "AND COALESCE(" + quotaExpr + ", 0) > 0 LIMIT 1",
                            new String[]{fileName, String.valueOf(fileSize)})) {
                        if (rc != null && rc.moveToFirst()) {
                            found = new MediaItem(
                                    rc.getString(0), rc.getString(1), rc.getString(2),
                                    rc.getLong(3), rc.getLong(4), rc.getLong(5), rc.getString(6),
                                    0L, 0, 0, 0L, false, false, false, rc.getString(7), 0.0, 0.0, "");
                        }
                    } catch (Throwable ignored) {}
                }

                if (found != null) {
                    try {
                        if (DedupBreaker.tag(f, tag + ":" + found.dedupKey)) {
                            matched.put(found, absPath);
                            rescannedPaths.add(absPath);
                        }
                    } catch (Throwable t) {
                        Logger.printException(() -> "Offload folder stamp failed for " + fileName, t);
                    }
                }
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Error scanning offload folder", t);
        }

        if (context != null && !rescannedPaths.isEmpty()) {
            try {
                android.media.MediaScannerConnection.scanFile(
                        context.getApplicationContext(),
                        rescannedPaths.toArray(new String[0]),
                        null, null);
            } catch (Throwable ignored) {}
        }
        return matched;
    }

    private static List<String> resolveRemoteMediaKeys(Context context, int accountId, List<MediaItem> items) {
        Set<String> mediaKeys = new LinkedHashSet<>();
        if (items == null || items.isEmpty()) return new ArrayList<>(mediaKeys);

        SQLiteDatabase db = null;
        try {
            db = openAccountDb(context, accountId, true);
        } catch (Throwable ignored) {}

        try {
            boolean hasRemoteMedia = db != null && hasTable(db, "remote_media");
            boolean hasCollections = db != null && hasTable(db, "collections");
            boolean hasMediaCanonical = db != null && hasTable(db, "media") && hasColumn(db, "media", "canonical_media_key");
            boolean hasSharedMedia = db != null && hasTable(db, "shared_media");
            boolean hasRemoteLocked = db != null && hasTable(db, "remote_locked_media");

            for (MediaItem it : items) {
                String remoteKey = null;
                boolean hasDedup = it.dedupKey != null && !it.dedupKey.trim().isEmpty();

                // 1. Look up remote_media table first by dedupKey (guaranteed backed-up cloud photos)
                if (hasRemoteMedia && hasDedup) {
                    String orderClause = hasCollections
                            ? "ORDER BY (collection_id IN (SELECT collection_media_key FROM collections)) ASC, is_canonical DESC LIMIT 1"
                            : "ORDER BY is_canonical DESC LIMIT 1";
                    remoteKey = sanitizeRemoteMediaKey(queryFirstString(db,
                            "SELECT COALESCE(NULLIF(remote_media_key, ''), media_key) FROM remote_media WHERE dedup_key = ? " + orderClause,
                            new String[]{it.dedupKey}));
                }

                // 2. Look up media table for canonical_media_key if not found yet
                if (remoteKey == null && hasMediaCanonical && hasDedup) {
                    remoteKey = sanitizeRemoteMediaKey(queryFirstString(db,
                            "SELECT canonical_media_key FROM media WHERE dedup_key = ? AND canonical_media_key IS NOT NULL AND canonical_media_key != '' AND canonical_media_key NOT LIKE 'local:%' LIMIT 1",
                            new String[]{it.dedupKey}));
                }

                // 3. Look up shared_media table if not found yet
                if (remoteKey == null && hasSharedMedia && hasDedup) {
                    remoteKey = sanitizeRemoteMediaKey(queryFirstString(db,
                            "SELECT remote_media_key FROM shared_media WHERE dedup_key = ? AND remote_media_key IS NOT NULL AND remote_media_key != '' AND remote_media_key NOT LIKE 'local:%' LIMIT 1",
                            new String[]{it.dedupKey}));
                }

                // 4. Look up remote_locked_media table if not found yet
                if (remoteKey == null && hasRemoteLocked && hasDedup) {
                    remoteKey = sanitizeRemoteMediaKey(queryFirstString(db,
                            "SELECT COALESCE(NULLIF(remote_media_key, ''), media_key) FROM remote_locked_media WHERE dedup_key = ? LIMIT 1",
                            new String[]{it.dedupKey}));
                }

                // 5. Fallback: only if item.mediaKey exists, is not local, AND is verified present in remote_media or remote_locked_media
                if (remoteKey == null && sanitizeRemoteMediaKey(it.mediaKey) != null && !it.mediaKey.startsWith("local:")) {
                    if (hasRemoteMedia || hasRemoteLocked) {
                        String checkSql = (hasRemoteMedia && hasRemoteLocked)
                                ? "SELECT 1 FROM remote_media WHERE media_key = ? OR remote_media_key = ? UNION SELECT 1 FROM remote_locked_media WHERE media_key = ? OR remote_media_key = ? LIMIT 1"
                                : (hasRemoteMedia
                                    ? "SELECT 1 FROM remote_media WHERE media_key = ? OR remote_media_key = ? LIMIT 1"
                                    : "SELECT 1 FROM remote_locked_media WHERE media_key = ? OR remote_media_key = ? LIMIT 1");
                        String[] checkArgs = (hasRemoteMedia && hasRemoteLocked)
                                ? new String[]{it.mediaKey, it.mediaKey, it.mediaKey, it.mediaKey}
                                : new String[]{it.mediaKey, it.mediaKey};
                        if (queryExists(db, checkSql, checkArgs)) {
                            remoteKey = it.mediaKey.trim();
                        }
                    }
                }

                if (remoteKey != null && !remoteKey.isEmpty()) {
                    mediaKeys.add(remoteKey);
                }
            }
        } finally {
            closeQuietly(db);
        }
        return new ArrayList<>(mediaKeys);
    }

    private static boolean existsInTableByDedupKey(SQLiteDatabase db, String table, String dedupKey) {
        return hasTable(db, table) && queryExists(db, "SELECT 1 FROM " + table + " WHERE dedup_key = ? LIMIT 1", new String[]{dedupKey});
    }

    /**
     * Returns true if any item exists in {@code shared_media} without a corresponding library row
     * in {@code remote_media} or {@code remote_locked_media} (for example, shared conversation items).
     */
    private static boolean hasSharedOnlyItems(String dbPath, List<MediaItem> items) {
        if (dbPath == null || dbPath.isEmpty() || items == null || items.isEmpty()) return false;
        File dbFile = new File(dbPath);
        if (!dbFile.exists()) return false;
        try (SQLiteDatabase db = openDatabaseWal(dbFile.getAbsolutePath(), true)) {
            if (!hasTable(db, "shared_media")) return false;
            for (MediaItem it : items) {
                if (it == null || it.dedupKey == null || it.dedupKey.trim().isEmpty()) continue;
                String dedupKey = it.dedupKey.trim();
                if (existsInTableByDedupKey(db, "shared_media", dedupKey)
                        && !existsInTableByDedupKey(db, "remote_media", dedupKey)
                        && !existsInTableByDedupKey(db, "remote_locked_media", dedupKey)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static List<String> resolveRemoteMediaKeys(AccountInfo account, List<MediaItem> items) {
        if (items == null || items.isEmpty()) return new ArrayList<>();
        Context ctx = app.morphe.extension.shared.Utils.getContext();
        int accId = account != null ? account.accountId : 0;
        return resolveRemoteMediaKeys(ctx, accId, items);
    }

    private static Object createMediaCollectionForKeys(int accountId, List<String> mediaKeys) {
        return createMediaCollectionForKeys(null, accountId, mediaKeys);
    }

    private static Object createMediaCollectionForKeys(Context context, int accountId, List<String> mediaKeys) {
        if (mediaKeys == null || mediaKeys.isEmpty()) return null;
        // 1. Static factory f(int accountId, List mediaKeys)
        for (String[] pair : ToolkitBindings.pairCandidates(
                ToolkitBindings.getKeysCollectionClass(),
                ToolkitBindings.getKeysCollectionMethod(),
                ToolkitMappings.KEYS_COLLECTION_FACTORIES)) {
            try {
                Class<?> clazz = ReflectionCache.findClassOrNull(pair[0]);
                if (clazz != null) {
                    Method m = ReflectionCache.getMethodOrNull(clazz, pair[1], int.class, List.class);
                    if (m != null) {
                        return m.invoke(null, accountId, mediaKeys);
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 2. Builder classes
        for (String bName : ToolkitBindings.candidates(
                ToolkitBindings.getKeysCollectionBuilder(),
                ToolkitMappings.KEYS_COLLECTION_BUILDERS)) {
            try {
                Class<?> bClass = ReflectionCache.findClassOrNull(bName);
                if (bClass != null) {
                    Constructor<?> ctor = ReflectionCache.getConstructorOrNull(bClass);
                    if (ctor == null) continue;
                    Object builder = ctor.newInstance();
                    ReflectionCache.getField(bClass, "a").setInt(builder, accountId);
                    ReflectionCache.getField(bClass, "b").set(builder, mediaKeys);
                    ReflectionCache.getField(bClass, "d").setBoolean(builder, true);
                    ReflectionCache.getField(bClass, "e").setBoolean(builder, true);
                    Method buildMethod = ReflectionCache.getMethod(bClass, "a");
                    return buildMethod.invoke(builder);
                }
            } catch (Throwable ignored) {}
        }
        return StructuralSymbolResolver.resolveKeysMediaCollection(context, accountId, mediaKeys);
    }

    private static volatile Class<?> sCoreMediaLoaderClass = null;
    private static volatile Object sDefaultFeaturesRequest = null;
    private static volatile boolean sCoreLoaderResolved = false;

    private static boolean isValidCoreLoader(Class<?> c) {
        if (c == null) return false;
        for (Method m : ReflectionCache.getMethods(c)) {
            if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) &&
                List.class.isAssignableFrom(m.getReturnType())) {
                Class<?>[] pts = m.getParameterTypes();
                if (pts.length >= 2 && pts[0] == Context.class) {
                    return true;
                }
            }
        }
        return false;
    }

    private static synchronized void resolveCoreLoader() {
        if (sCoreLoaderResolved) return;
        for (String name : ToolkitBindings.candidates(
                ToolkitBindings.getCoreMediaLoaderClass(),
                ToolkitMappings.CORE_MEDIA_LOADER_CLASSES)) {
            Class<?> c = ReflectionCache.findClassOrNull(name);
            if (c != null && isValidCoreLoader(c)) {
                sCoreMediaLoaderClass = c;
                Logger.printInfo(() -> "Resolved sCoreMediaLoaderClass via: " + name);
                break;
            }
        }

        if (sCoreMediaLoaderClass != null) {
            for (Method m : ReflectionCache.getMethods(sCoreMediaLoaderClass)) {
                if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) &&
                    List.class.isAssignableFrom(m.getReturnType())) {
                    Class<?>[] pts = m.getParameterTypes();
                    if (pts.length >= 3 && pts[0] == Context.class) {
                        Class<?> pClass = pts[2];
                        Field f = ReflectionCache.getFieldOrNull(pClass, "a");
                        if (f != null) {
                            try {
                                Object val = f.get(null);
                                if (val != null) {
                                    sDefaultFeaturesRequest = val;
                                    Logger.printInfo(() -> "Resolved sDefaultFeaturesRequest via loader parameter: " + pClass.getName());
                                    break;
                                }
                            } catch (Throwable ignored) {}
                        }
                    }
                }
            }
        }

        if (sDefaultFeaturesRequest == null) {
            for (String name : ToolkitBindings.candidates(
                    ToolkitBindings.getFeaturesRequestClass(),
                    "zex", "yqf", "ytc", "yyr", "wqb", "yvp")) {
                Class<?> c = ReflectionCache.findClassOrNull(name);
                if (c != null && android.os.Parcelable.class.isAssignableFrom(c)) {
                    Field f = ReflectionCache.getFieldOrNull(c, "a");
                    if (f != null) {
                        try {
                            Object val = f.get(null);
                            if (val != null) {
                                sDefaultFeaturesRequest = val;
                                Logger.printInfo(() -> "Resolved sDefaultFeaturesRequest via candidate: " + name);
                                break;
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            }
        }
        sCoreLoaderResolved = true;
    }

    private static List<?> loadMediaCollection(Context context, Object mediaCollection) {
        return loadMediaCollection(context, mediaCollection, null);
    }

    private static List<?> loadMediaCollection(Context context, Object mediaCollection, Object featuresOverride) {
        if (context == null || mediaCollection == null) return Collections.emptyList();
        resolveCoreLoader();
        Class<?> loaderClass = sCoreMediaLoaderClass;
        Object featuresRequest = featuresOverride != null ? featuresOverride : sDefaultFeaturesRequest;

        if (loaderClass != null) {
            Method[] loaderMethods = ReflectionCache.getMethods(loaderClass);
            // 1. Try 3-arg static method: (Context, MediaCollection, FeaturesRequest) -> List
            if (featuresRequest != null) {
                for (Method m : loaderMethods) {
                    if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) &&
                        List.class.isAssignableFrom(m.getReturnType())) {
                        Class<?>[] pts = m.getParameterTypes();
                        if (pts.length == 3 &&
                            pts[0] == Context.class &&
                            pts[1].isAssignableFrom(mediaCollection.getClass()) &&
                            pts[2].isAssignableFrom(featuresRequest.getClass())) {
                            try {
                                List<?> res = (List<?>) m.invoke(null, context, mediaCollection, featuresRequest);
                                if (res != null) return res;
                            } catch (Throwable t) {
                                Throwable cause = t.getCause() != null ? t.getCause() : t;
                                SafeLog.w("morphe: StorageScanner", "3-arg loader invocation error: " + cause, cause);
                            }
                        }
                    }
                }
            }
            // 2. Try any static method on loader taking (Context, MediaCollection, ...)
            for (Method m : loaderMethods) {
                if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) &&
                    List.class.isAssignableFrom(m.getReturnType())) {
                    Class<?>[] pts = m.getParameterTypes();
                    if (pts.length >= 2 &&
                        pts[0] == Context.class &&
                        pts[1].isAssignableFrom(mediaCollection.getClass())) {
                        try {
                            Object[] args = new Object[pts.length];
                            args[0] = context;
                            args[1] = mediaCollection;
                            for (int i = 2; i < args.length; i++) {
                                Class<?> pClass = pts[i];
                                if (featuresRequest != null && pClass.isAssignableFrom(featuresRequest.getClass())) {
                                    args[i] = featuresRequest;
                                } else {
                                    Field fa = ReflectionCache.getFieldOrNull(pClass, "a");
                                    if (fa != null) {
                                        try {
                                            args[i] = fa.get(null);
                                        } catch (Throwable ignored) {}
                                    }
                                }
                            }
                            List<?> res = (List<?>) m.invoke(null, args);
                            if (res != null) return res;
                        } catch (Throwable t) {
                            Throwable cause = t.getCause() != null ? t.getCause() : t;
                            SafeLog.w("morphe: StorageScanner", "N-arg loader invocation error: " + cause, cause);
                        }
                    }
                }
            }
        }
        return Collections.emptyList();
    }

    private static Object buildCoreFeaturesRequest(Context context) {
        try {
            Class<?> wqaClass = null;
            Class<?> wqbClass = null;
            for (String[] pair : ToolkitBindings.pairCandidates(
                    ToolkitBindings.getFeaturesRequestBuilderClass(),
                    ToolkitBindings.getFeaturesRequestClass(),
                    ToolkitMappings.FEATURES_REQUEST_PAIRS)) {
                Class<?> b = ReflectionCache.findClassOrNull(pair[0]);
                Class<?> r = ReflectionCache.findClassOrNull(pair[1]);
                if (b != null && r != null) {
                    wqaClass = b;
                    wqbClass = r;
                    break;
                }
            }
            if (wqaClass == null || wqbClass == null) {
                return sDefaultFeaturesRequest;
            }
            Constructor<?> wqaCtor = ReflectionCache.getConstructor(wqaClass, boolean.class);
            Object builder = wqaCtor.newInstance(true);
            Method dMethod = ReflectionCache.getMethod(wqaClass, "d", wqbClass);

            // Add DedupKeyFeature and RemoteMediaKeyFeature directly to builder
            try {
                Method bMethod = ReflectionCache.getMethod(wqaClass, "b", Class.class);
                Class<?> dedupFeat = findDedupKeyFeatureClass();
                if (dedupFeat != null) {
                    bMethod.invoke(builder, dedupFeat);
                }
                Class<?> remoteKeyFeat = findRemoteMediaKeyFeatureClass();
                if (remoteKeyFeat != null) {
                    bMethod.invoke(builder, remoteKeyFeat);
                }
            } catch (Throwable tFeat) {
                Logger.printInfo(() -> "Could not add direct feature classes: " + tFeat.getMessage());
            }

            // 1. Core Trash Features: neb.a (contains zon, bams, Axdq, Laflw)
            try {
                Class<?> nebClass = ReflectionCache.findClass("neb");
                Field f = ReflectionCache.getField(nebClass, "a");
                Object fVal = f.get(null);
                if (fVal != null) dMethod.invoke(builder, fVal);
            } catch (Throwable t) {
                Logger.printInfo(() -> "neb.a not resolved: " + t.getMessage());
            }

            // 2. Favorites Features: FavoritesTask.c (contains bfwt, bfwu, Axdq, bams)
            try {
                Class<?> favClass = ReflectionCache.findClass("com.google.android.apps.photos.favorites.FavoritesTask");
                Field f = ReflectionCache.getDeclaredField(favClass, "c");
                Object fVal = f.get(null);
                if (fVal != null) dMethod.invoke(builder, fVal);
            } catch (Throwable t) {
                Logger.printInfo(() -> "FavoritesTask.c not resolved: " + t.getMessage());
            }

            // 3. Restore Features: bjiq.a (contains bams, zon)
            try {
                Class<?> bjiqClass = ReflectionCache.findClass("bjiq");
                Field f = ReflectionCache.getField(bjiqClass, "a");
                Object fVal = f.get(null);
                if (fVal != null) dMethod.invoke(builder, fVal);
            } catch (Throwable t) {
                Logger.printInfo(() -> "bjiq.a not resolved: " + t.getMessage());
            }

            // 4. Delete Label features: out.a(context)
            if (context != null) {
                try {
                    Class<?> outClass = ReflectionCache.findClass("out");
                    Method aMethod = ReflectionCache.getMethod(outClass, "a", Context.class);
                    Object outVal = aMethod.invoke(null, context);
                    if (outVal != null) dMethod.invoke(builder, outVal);
                } catch (Throwable t) {
                    Logger.printInfo(() -> "out.a not resolved: " + t.getMessage());
                }
            }

            // 5. Archive Features
            for (String psuCandidate : ToolkitBindings.candidates(
                    ToolkitBindings.getArchiveServiceClass(),
                    ToolkitMappings.ARCHIVE_SERVICE_CLASSES)) {
                try {
                    Class<?> psuClass = ReflectionCache.findClassOrNull(psuCandidate);
                    Field f = ReflectionCache.getFieldOrNull(psuClass, "a");
                    Object fVal = f != null ? f.get(null) : null;
                    if (fVal != null) {
                        dMethod.invoke(builder, fVal);
                        break;
                    }
                } catch (Throwable ignored) {}
            }

            // 6. Core Mars Features: ajbk.b (contains bams, Lakka, Laflw, Lrkz, Lzon, Lankt)
            try {
                Class<?> ajbkClass = ReflectionCache.findClass("ajbk");
                Field f = ReflectionCache.getField(ajbkClass, "b");
                Object fVal = f.get(null);
                if (fVal != null) dMethod.invoke(builder, fVal);
            } catch (Throwable t) {
                Logger.printInfo(() -> "ajbk.b not resolved: " + t.getMessage());
            }

            Method aMethod = ReflectionCache.getMethod(wqaClass, "a");
            return aMethod.invoke(builder);
        } catch (Throwable t) {
            Logger.printException(() -> "Error constructing composite FeaturesRequest", t);
            return sDefaultFeaturesRequest;
        }
    }

    private static Object createMediaCollectionForIds(int accountId, List<Long> mediaIds) {
        if (mediaIds == null || mediaIds.isEmpty()) return null;
        try {
            Constructor<?> ahnjCtor = null;
            for (String name : new String[]{"ahnj", "ahed", "ahdy"}) {
                Class<?> c = ReflectionCache.findClassOrNull(name);
                if (c != null) {
                    ahnjCtor = ReflectionCache.getConstructorOrNull(c, long.class);
                    if (ahnjCtor != null) break;
                }
            }
            List<Object> idList = new ArrayList<>(mediaIds.size());
            if (ahnjCtor != null) {
                for (Long id : mediaIds) {
                    idList.add(ahnjCtor.newInstance(id));
                }
            } else {
                idList.addAll(mediaIds);
            }
            for (String name : new String[]{"pfr", "pda", "pgw", "nbw"}) {
                Class<?> collClass = ReflectionCache.findClassOrNull(name);
                if (collClass != null) {
                    Constructor<?> ctor = ReflectionCache.getConstructorOrNull(collClass, int.class, List.class);
                    if (ctor != null) {
                        try {
                            return ctor.newInstance(accountId, idList);
                        } catch (Throwable ignored) {}
                    }
                }
            }
        } catch (Throwable t) {
            Logger.printInfo(() -> "Error building media collection for ids: " + t.getMessage());
        }
        return null;
    }

    private static List<Long> resolveMediaIds(Context context, int accountId, List<MediaItem> items) {
        List<Long> ids = new ArrayList<>();
        if (items == null || items.isEmpty()) return ids;
        try (SQLiteDatabase db = openAccountDb(context, accountId, true)) {
            if (db == null) return ids;
            String[] candidateTables = new String[]{"media", "account_local_locked_media", "remote_locked_media"};
            for (MediaItem it : items) {
                if (it.dedupKey == null || it.dedupKey.trim().isEmpty()) continue;
                String trimmedKey = it.dedupKey.trim();
                for (String tbl : candidateTables) {
                    if (!hasTable(db, tbl)) continue;
                    long id = queryFirstLong(db, "SELECT _id FROM " + tbl + " WHERE dedup_key = ? LIMIT 1",
                            new String[]{trimmedKey}, Long.MIN_VALUE);
                    if (id != Long.MIN_VALUE) {
                        ids.add(id);
                        break;
                    }
                }
            }
        } catch (Throwable t) {
            SafeLog.w("morphe: StorageScanner", "Error resolving media ids from database", t);
        }
        return ids;
    }

    private static Object resolveTrashFeatures(Context context) {
        resolveCoreLoader();
        for (String name : ToolkitMappings.TRASH_PROVIDER_CLASSES) {
            Class<?> c = ReflectionCache.findClassOrNull(name);
            Field f = ReflectionCache.getFieldOrNull(c, "a");
            if (f != null) {
                try {
                    Object fVal = f.get(null);
                    if (fVal != null) return fVal;
                } catch (Throwable ignored) {}
            }
        }
        return buildCoreFeaturesRequest(context);
    }

    private static List<?> loadCoreMediaItems(Context context, int accountId, List<MediaItem> items) {
        return loadCoreMediaItems(context, accountId, items, false);
    }

    private static List<?> loadCoreMediaItems(Context context, int accountId, List<MediaItem> items, boolean forTrash) {
        List<Object> result = new ArrayList<>();
        if (context == null || items == null || items.isEmpty()) return result;
        Object features = forTrash ? resolveTrashFeatures(context) : null;

        // Strategy 1: Remote media keys via dynamic KeysMediaCollection (bisecting on partial/missing failures)
        List<String> keys = resolveRemoteMediaKeys(context, accountId, items);
        if (!keys.isEmpty()) {
            int chunkSize = 100;
            for (int i = 0; i < keys.size(); i += chunkSize) {
                List<String> chunkKeys = keys.subList(i, Math.min(i + chunkSize, keys.size()));
                loadKeysSplitting(context, accountId, chunkKeys, features, result);
            }
        }

        // Strategy 2: For any local-only items or items not loaded by remote keys, load via MediaIdCollection
        if (result.size() < items.size()) {
            List<Long> mediaIds = resolveMediaIds(context, accountId, items);
            if (!mediaIds.isEmpty()) {
                int chunkSize = 100;
                for (int i = 0; i < mediaIds.size(); i += chunkSize) {
                    List<Long> chunkIds = mediaIds.subList(i, Math.min(i + chunkSize, mediaIds.size()));
                    loadIdsSplitting(context, accountId, chunkIds, features, result);
                }
            }
        }

        SafeLog.i("morphe: StorageScanner", "Loaded " + result.size() + " core media items for " + items.size() + " requested items");
        return result;
    }

    private static void loadKeysSplitting(Context context, int accountId, List<String> chunkKeys,
                                          Object features, List<Object> out) {
        if (chunkKeys.isEmpty()) return;
        try {
            Object mediaCollection = createMediaCollectionForKeys(context, accountId, chunkKeys);
            if (mediaCollection != null) {
                List<?> loaded = loadMediaCollection(context, mediaCollection, features);
                if (loaded != null && loaded.size() >= chunkKeys.size()) {
                    out.addAll(loaded);
                    return;
                }
                if (chunkKeys.size() == 1 && loaded != null && !loaded.isEmpty()) {
                    out.addAll(loaded);
                    return;
                }
            }
        } catch (Throwable t) {
            SafeLog.e("morphe: StorageScanner", "Error loading core media items chunk (" + chunkKeys.size() + " keys)", t);
        }
        if (chunkKeys.size() >= 2) {
            int half = chunkKeys.size() / 2;
            loadKeysSplitting(context, accountId, chunkKeys.subList(0, half), features, out);
            loadKeysSplitting(context, accountId, chunkKeys.subList(half, chunkKeys.size()), features, out);
        }
    }

    private static void loadIdsSplitting(Context context, int accountId, List<Long> chunkIds,
                                         Object features, List<Object> out) {
        if (chunkIds.isEmpty()) return;
        try {
            Object idCollection = createMediaCollectionForIds(accountId, chunkIds);
            if (idCollection != null) {
                List<?> loaded = loadMediaCollection(context, idCollection, features);
                if (loaded != null && loaded.size() >= chunkIds.size()) {
                    out.addAll(loaded);
                    return;
                }
                if (chunkIds.size() == 1 && loaded != null && !loaded.isEmpty()) {
                    out.addAll(loaded);
                    return;
                }
            }
        } catch (Throwable t) {
            SafeLog.e("morphe: StorageScanner", "Error loading core media items by ID chunk (" + chunkIds.size() + " ids)", t);
        }
        if (chunkIds.size() >= 2) {
            int half = chunkIds.size() / 2;
            loadIdsSplitting(context, accountId, chunkIds.subList(0, half), features, out);
            loadIdsSplitting(context, accountId, chunkIds.subList(half, chunkIds.size()), features, out);
        }
    }

    public static void syncPendingLocalTrash(Context context, int accountId) {
        if (context == null) return;
        new Thread(() -> {
            SQLiteDatabase db = null;
            try {
                File dbf = context.getDatabasePath("gphotos" + accountId + ".db");
                if (dbf == null || !dbf.exists()) {
                    List<AccountInfo> accounts = getAvailableAccounts(context);
                    for (AccountInfo a : accounts) {
                        if (a.accountId == accountId) {
                            dbf = new File(a.dbPath);
                            break;
                        }
                    }
                }
                if (dbf == null || !dbf.exists()) return;

                // Self-healing: clear trash_timestamp on items marked as archived
                try (SQLiteDatabase healDb = openDatabaseWal(dbf.getAbsolutePath(), false)) {
                    healDb.execSQL("UPDATE remote_media SET trash_timestamp = 0 WHERE is_archived = 1 AND trash_timestamp > 0;");
                    if (hasTable(healDb, "media")) {
                        healDb.execSQL("UPDATE media SET trash_timestamp = 0, is_deleted = 0 WHERE is_archived = 1 AND trash_timestamp > 0;");
                    }
                    // Keep all rows sharing the same dedup_key consistent with archived state
                    ensureArchiveSyncTriggers(healDb);
                    if (hasTable(healDb, "collections")) {
                        healDb.execSQL("UPDATE remote_media SET is_archived = 1 WHERE is_archived = 0 AND dedup_key IN (SELECT dedup_key FROM remote_media WHERE is_archived = 1 AND collection_id NOT IN (SELECT collection_media_key FROM collections));");
                        if (hasTable(healDb, "media")) {
                            healDb.execSQL("UPDATE media SET is_archived = 1 WHERE (is_archived IS NULL OR is_archived = 0) AND dedup_key IN (SELECT dedup_key FROM remote_media WHERE is_archived = 1 AND collection_id NOT IN (SELECT collection_media_key FROM collections));");
                        }
                    } else {
                        healDb.execSQL("UPDATE remote_media SET is_archived = 1 WHERE is_archived = 0 AND dedup_key IN (SELECT dedup_key FROM remote_media WHERE is_archived = 1);");
                        if (hasTable(healDb, "media")) {
                            healDb.execSQL("UPDATE media SET is_archived = 1 WHERE (is_archived IS NULL OR is_archived = 0) AND dedup_key IN (SELECT dedup_key FROM remote_media WHERE is_archived = 1);");
                        }
                    }
                    // Self-healing: purge ghost local media rows from media table where local file no longer exists in local_media
                    if (hasTable(healDb, "media") && hasTable(healDb, "local_media")) {
                        healDb.execSQL("DELETE FROM media WHERE has_local = 1 AND dedup_key NOT IN (SELECT dedup_key FROM local_media);");
                        // Self-healing: resync in_camera_folder state from local_media to media table so non-camera items never linger in home feed
                        healDb.execSQL("UPDATE media SET in_camera_folder = (SELECT l.in_camera_folder FROM local_media l WHERE l.dedup_key = media.dedup_key) WHERE has_local = 1 AND dedup_key IN (SELECT dedup_key FROM local_media) AND in_camera_folder != (SELECT l.in_camera_folder FROM local_media l WHERE l.dedup_key = media.dedup_key);");
                    }
                } catch (Throwable tHeal) {
                    Logger.printInfo(() -> "Heal query skipped: " + tHeal.getMessage());
                }

                db = openDatabaseWal(dbf.getAbsolutePath(), true);
                if (!hasTable(db, "remote_media")) return;

                List<MediaItem> pendingItems = new ArrayList<>();
                Set<String> seenDedupKeys = new HashSet<>();
                String remoteKeyExpr = hasColumn(db, "remote_media", "remote_media_key") ? "COALESCE(NULLIF(remote_media_key, ''), media_key) AS media_key" : "media_key";
                String sql = "SELECT dedup_key, " + remoteKeyExpr + ", filename, size_bytes FROM remote_media WHERE (state = 2 OR (trash_timestamp IS NOT NULL AND trash_timestamp > 0)) AND (is_archived IS NULL OR is_archived = 0) " +
                        (hasTable(db, "media") ? "UNION SELECT dedup_key, '' AS media_key, '' as filename, 0 as size_bytes FROM media WHERE (is_deleted = 1 OR (trash_timestamp IS NOT NULL AND trash_timestamp > 0)) AND (is_archived IS NULL OR is_archived = 0) AND dedup_key NOT IN (SELECT dedup_key FROM remote_media)" : "");
                try (Cursor c = db.rawQuery(sql, null)) {
                    while (c != null && c.moveToNext()) {
                        String dKey = c.getString(0);
                        String mKey = c.getString(1);
                        String fname = c.getString(2);
                        long sz = c.getLong(3);
                        if (dKey != null && !dKey.isEmpty() && seenDedupKeys.add(dKey)) {
                            pendingItems.add(new MediaItem(dKey, mKey, fname, sz, 0, 0, "", 1, 0, 0, 0, false, false, false, "", 0, 0, ""));
                        }
                    }
                }

                if (!pendingItems.isEmpty()) {
                    Logger.printInfo(() -> "syncPendingLocalTrash: Found " + pendingItems.size() + " locally trashed items pending cloud sync. Syncing...");
                    boolean dispatched = executeOnlineTrashTask(context, accountId, pendingItems);
                    if (dispatched) {
                        triggerOnlineSync(context, accountId);
                        notifyUiChanges(context, accountId);
                    }
                }
            } catch (Throwable t) {
                Logger.printException(() -> "Error in syncPendingLocalTrash", t);
            } finally {
                closeQuietly(db);
            }
        }).start();
    }

    private static Object resolveSourceToken(Context context, Class<?> sourceClass) {
        if (context == null) return null;
        String boundClass = ToolkitBindings.getMoveToTrashSourceHelperClass();
        String boundMethod = ToolkitBindings.getMoveToTrashSourceHelperMethod();
        if (!boundClass.isEmpty() && !boundMethod.isEmpty()) {
            try {
                Class<?> helper = ReflectionCache.findClassOrNull(boundClass);
                if (helper != null) {
                    Method m = ReflectionCache.getMethodOrNull(helper, boundMethod, Context.class);
                    if (m != null) {
                        Object res = m.invoke(null, context);
                        if (res != null && (sourceClass == null || sourceClass.isInstance(res))) {
                            return res;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        for (String helperName : ToolkitBindings.candidates(
                boundClass, "udm", "ttk", "trf", "two", "rom", "tpk", "trn")) {
            Class<?> helper = ReflectionCache.findClassOrNull(helperName);
            if (helper == null) continue;
            for (Method m : ReflectionCache.getMethods(helper)) {
                if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) &&
                    m.getParameterTypes().length == 1 &&
                    Context.class.isAssignableFrom(m.getParameterTypes()[0]) &&
                    (sourceClass != null
                        ? m.getReturnType().equals(sourceClass)
                        : !m.getReturnType().equals(void.class))) {
                    try {
                        Object res = m.invoke(null, context);
                        if (res != null) return res;
                    } catch (Throwable ignored) {}
                }
            }
        }
        if (sourceClass != null) {
            Field f = ReflectionCache.getFieldOrNull(sourceClass, "a");
            if (f != null) {
                try {
                    return f.get(null);
                } catch (Throwable ignored) {}
            }
        }
        return null;
    }

    private static Collection<?> buildLocalIdCollection(Collection<String> keys) {
        if (keys == null || keys.isEmpty()) return Collections.emptyList();
        List<Object> list = new ArrayList<>(keys.size());
        for (String k : keys) {
            Object localId = resolveMediaKey(k);
            if (localId != null) {
                list.add(localId);
            }
        }
        return list;
    }

    private static Object wrapAction(int accountId, Object action) throws Exception {
        Class<?> wrapperClass = ReflectionCache.findClass("com.google.android.apps.photos.actionqueue.ActionWrapper");
        String boundIface = ToolkitBindings.getActionInterfaceClass();
        if (!boundIface.isEmpty()) {
            Class<?> ifaceClass = ReflectionCache.findClassOrNull(boundIface);
            if (ifaceClass != null && ifaceClass.isInstance(action)) {
                Constructor<?> ctor = ReflectionCache.getConstructorOrNull(wrapperClass, int.class, ifaceClass);
                if (ctor != null) {
                    return ctor.newInstance(accountId, action);
                }
            }
        }
        for (Constructor<?> ctor : ReflectionCache.getConstructors(wrapperClass)) {
            Class<?>[] pts = ctor.getParameterTypes();
            if (pts.length == 2 && pts[0] == int.class && pts[1].isAssignableFrom(action.getClass())) {
                return ctor.newInstance(accountId, action);
            }
        }
        throw new NoSuchMethodException("No matching ActionWrapper(int, Action) constructor for " + action.getClass().getName());
    }

    private static Object copyToImmutableList(Collection<?> items) {
        String boundClass = ToolkitBindings.getImmutableListClass();
        String boundMethod = ToolkitBindings.getImmutableListCopyMethod();
        if (!boundClass.isEmpty() && !boundMethod.isEmpty()) {
            try {
                Class<?> immClass = ReflectionCache.findClassOrNull(boundClass);
                if (immClass != null) {
                    Method m = ReflectionCache.getMethodOrNull(immClass, boundMethod, Collection.class);
                    if (m != null) return m.invoke(null, items);
                }
            } catch (Throwable ignored) {}
        }
        for (String[] pair : new String[][]{
                {"ccrg", "h"},
                {"cgmi", "h"},
                {"com.google.common.collect.ImmutableList", "copyOf"}
        }) {
            try {
                Class<?> immClass = ReflectionCache.findClassOrNull(pair[0]);
                if (immClass != null) {
                    Method m = ReflectionCache.getMethodOrNull(immClass, pair[1], Collection.class);
                    if (m != null) return m.invoke(null, items);
                }
            } catch (Throwable ignored) {}
        }
        return items;
    }

    public static boolean executeOnlineTrashTask(Context context, int accountId, List<MediaItem> items) {
        if (context == null || items == null || items.isEmpty()) return false;
        SafeLog.i("morphe: StorageScanner", "executeOnlineTrashTask: starting for " + items.size() + " items");

        int chunkSize = 100;
        int totalChunks = (items.size() + chunkSize - 1) / chunkSize;
        int successCount = 0;

        for (int i = 0; i < items.size(); i += chunkSize) {
            int chunkIndex = (i / chunkSize) + 1;
            List<MediaItem> chunk = items.subList(i, Math.min(i + chunkSize, items.size()));
            boolean chunkSuccess = false;

            // Strategy 1: MoveToTrashActionWrapper (Official TaskRunner task with REMOTE_ONLY)
            // Uses trash features request + recursive bisecting (splitting) so one missing key fails alone.
            try {
                List<?> coreItems = loadCoreMediaItems(context, accountId, chunk, true);
                if (!coreItems.isEmpty()) {
                    Class<?> wrapperClass = ReflectionCache.findClass("com.google.android.apps.photos.trash.MoveToTrashActionWrapper");
                    Constructor<?> wrapperCtor = firstPublicConstructor(wrapperClass);
                    Class<?>[] pTypes = wrapperCtor.getParameterTypes();
                    Class<?> mediaGroupClass = pTypes[1];
                    Object mediaGroup = ReflectionCache.getConstructor(mediaGroupClass, Collection.class).newInstance(coreItems);

                    Class<?> targetModeClass = pTypes[2];
                    Object targetMode = null;
                    Field modeField = ReflectionCache.getFieldOrNull(targetModeClass, "b");
                    if (modeField != null) {
                        try {
                            targetMode = modeField.get(null);
                        } catch (Throwable ignored) {}
                    }
                    if (targetMode == null) {
                        Object[] modes = targetModeClass.getEnumConstants();
                        if (modes != null && modes.length > 1) targetMode = modes[1];
                    }

                    Class<?> sourceClass = pTypes[3];
                    Object cjizSource = resolveSourceToken(context, sourceClass);

                    Object task = wrapperCtor.newInstance(accountId, mediaGroup, targetMode, cjizSource);
                    Object res = runTaskSync(context, task);
                    if (res != null) {
                        int statusCode = getTaskStatusCode(res);
                        if (statusCode == 200) chunkSuccess = true;
                    }
                    if (chunkSuccess) {
                        SafeLog.i("morphe: StorageScanner", "MoveToTrashActionWrapper succeeded for chunk " + chunkIndex + "/" + totalChunks);
                    }
                }
            } catch (Throwable t) {
                SafeLog.w("morphe: StorageScanner", "MoveToTrashActionWrapper failed for chunk " + chunkIndex, t);
            }

            // Strategy 2: MoveToTrashAction (bmpy.r) + ActionWrapper
            if (!chunkSuccess) {
                try {
                    List<String> chunkMediaKeys = resolveRemoteMediaKeys(context, accountId, chunk);
                    LinkedHashSet<String> uniqueChunkDedupKeys = new LinkedHashSet<>();
                    for (MediaItem it : chunk) {
                        if (it.dedupKey != null && !it.dedupKey.trim().isEmpty()) {
                            uniqueChunkDedupKeys.add(it.dedupKey.trim());
                        }
                    }
                    List<String> chunkDedupKeys = new ArrayList<>(uniqueChunkDedupKeys);

                    if (!chunkMediaKeys.isEmpty() || !chunkDedupKeys.isEmpty()) {
                        Class<?> bjirClass = null;
                        Method rMethod = null;
                        String boundTrashMethod = ToolkitBindings.getMoveToTrashActionMethod();
                        List<String> methodNames = ToolkitBindings.candidates(boundTrashMethod, "r");
                        for (String cand : ToolkitBindings.candidates(
                                ToolkitBindings.getMoveToTrashActionClass(),
                                ToolkitMappings.MOVE_TO_TRASH_ACTION_CLASSES)) {
                            Class<?> c = ReflectionCache.findClassOrNull(cand);
                            if (c == null) continue;
                            for (Method m : ReflectionCache.getMethods(c)) {
                                if (methodNames.contains(m.getName()) &&
                                    java.lang.reflect.Modifier.isStatic(m.getModifiers()) &&
                                    m.getParameterTypes().length == 6 &&
                                    m.getParameterTypes()[0] == int.class &&
                                    Collection.class.isAssignableFrom(m.getParameterTypes()[1])) {
                                    bjirClass = c;
                                    rMethod = m;
                                    break;
                                }
                            }
                            if (bjirClass != null) break;
                        }
                        if (bjirClass == null || rMethod == null) {
                            throw new ClassNotFoundException("MoveToTrashAction class with static 6-arg method not found");
                        }

                        Class<?> sourceClass = rMethod.getParameterTypes()[5];
                        Object cjizSource = resolveSourceToken(context, sourceClass);

                        Collection<String> keyStrings = !chunkMediaKeys.isEmpty() ? chunkMediaKeys : chunkDedupKeys;
                        Collection<?> localIds = buildLocalIdCollection(keyStrings);

                        Collection<?> col1 = localIds;
                        Collection<String> col2 = chunkMediaKeys; // Remote media keys for PhotosDeleteItemsRequest
                        Collection<String> col3 = chunkDedupKeys; // Dedup keys for local tombstone
                        Collection<?> col4 = localIds;

                        Object bjirAction = rMethod.invoke(null, accountId, col1, col2, col3, col4, cjizSource);

                        // 1. Try ActionWrapper execution (official ActionQueue mechanism in Google Photos)
                        try {
                            Object wrapper = wrapAction(accountId, bjirAction);
                            Method cMethod = ReflectionCache.getMethodOrNull(wrapper.getClass(), "c");
                            if (cMethod != null) {
                                try {
                                    cMethod.invoke(wrapper);
                                } catch (Throwable ignored) {}
                            }
                            Object res = runTaskSync(context, wrapper);
                            if (res != null) {
                                int status = getTaskStatusCode(res);
                                if (status == 200) {
                                    chunkSuccess = true;
                                    SafeLog.i("morphe: StorageScanner", "ActionWrapper online trash succeeded for chunk " + chunkIndex);
                                }
                            }
                        } catch (Throwable tWrap) {
                            SafeLog.w("morphe: StorageScanner", "ActionWrapper failed for chunk " + chunkIndex, tWrap);
                        }

                        // 2. Fallback to direct RPC execution
                        if (!chunkSuccess) {
                            try {
                                Method aMethod = ReflectionCache.getMethodOrNull(bjirAction.getClass(), "a", Context.class);
                                if (aMethod != null) {
                                    aMethod.invoke(bjirAction, context);
                                }
                            } catch (Throwable ignored) {}

                            try {
                                Method dMethod = ReflectionCache.getMethod(bjirAction.getClass(), "d", Context.class, int.class);
                                Object ltvRes = dMethod.invoke(bjirAction, context, 0);
                                if (ltvRes != null && ltvRes.toString().contains("SUCCESS")) {
                                    chunkSuccess = true;
                                    SafeLog.i("morphe: StorageScanner", "direct RPC d() succeeded for chunk " + chunkIndex);
                                }
                            } catch (Throwable tDirect) {
                                SafeLog.w("morphe: StorageScanner", "direct RPC d() failed for chunk " + chunkIndex, tDirect);
                            }
                        }
                    }
                } catch (Throwable tBjir) {
                    SafeLog.w("morphe: StorageScanner", "MoveToTrash Action fallback failed for chunk " + chunkIndex, tBjir);
                }
            }

            if (chunkSuccess) successCount++;
        }

        SafeLog.i("morphe: StorageScanner", "executeOnlineTrashTask finished: " + successCount + "/" + totalChunks + " chunks successful");
        return successCount > 0;
    }

    private static Object getMediaFeature(Object media, Class<?> featureClass) {
        if (media == null || featureClass == null) return null;
        try {
            Method bMethod = ReflectionCache.getMethod(media.getClass(), "b", Class.class);
            return bMethod.invoke(media, featureClass);
        } catch (Throwable t) {
            try {
                Method cMethod = ReflectionCache.getMethod(media.getClass(), "c", Class.class);
                return cMethod.invoke(media, featureClass);
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static String extractDedupKey(Object media, Class<?> zonClass) {
        if (media == null || zonClass == null) return null;
        try {
            Object feat = getMediaFeature(media, zonClass);
            if (feat != null) {
                try {
                    Method aM = ReflectionCache.getMethodOrNull(feat.getClass(), "a");
                    if (aM != null && aM.getReturnType() == String.class) {
                        String s = (String) aM.invoke(feat);
                        if (s != null && !s.isEmpty()) return s;
                    }
                } catch (Throwable ignored) {}
                Field af = ReflectionCache.getDeclaredField(feat.getClass(), "a");
                Object opt = af.get(feat);
                if (opt != null) {
                    try {
                        Method isPresent = ReflectionCache.getMethod(opt.getClass(), "isPresent");
                        if (Boolean.TRUE.equals(isPresent.invoke(opt))) {
                            Object val = ReflectionCache.getMethod(opt.getClass(), "get").invoke(opt);
                            if (val != null) {
                                try {
                                    Field bField = ReflectionCache.getDeclaredField(val.getClass(), "b");
                                    Object bVal = bField.get(val);
                                    if (bVal != null) return bVal.toString();
                                } catch (Throwable ignored) {
                                    return val.toString();
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                        return opt.toString();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static List<String> extractMediaKeys(Object media, Class<?> bamsClass) {
        List<String> res = new ArrayList<>();
        if (media == null || bamsClass == null) return res;
        try {
            Object feat = getMediaFeature(media, bamsClass);
            if (feat != null) {
                Field af = ReflectionCache.getDeclaredField(feat.getClass(), "a");
                Object val = af.get(feat);
                if (val instanceof List) {
                    for (Object k : (List<?>) val) {
                        if (k != null) {
                            res.add(k.toString());
                        }
                    }
                } else if (val instanceof String) {
                    res.add((String) val);
                } else if (val != null) {
                    res.add(val.toString());
                }
            }
        } catch (Throwable ignored) {}
        return res;
    }

    private static Object createTrashMediaCollection(int accountId) {
        return createTrashMediaCollection(null, accountId);
    }

    private static Object createTrashMediaCollection(Context context, int accountId) {
        for (String[] pair : ToolkitBindings.pairCandidates(
                ToolkitBindings.getTrashFactoryClass(),
                ToolkitBindings.getTrashFactoryMethod(),
                ToolkitMappings.TRASH_FACTORIES)) {
            try {
                Class<?> fClass = ReflectionCache.findClassOrNull(pair[0]);
                Method m = ReflectionCache.getMethodOrNull(fClass, pair[1], int.class);
                if (m != null) {
                    Object coll = m.invoke(null, accountId);
                    if (coll != null) return coll;
                }
            } catch (Throwable ignored) {}
        }

        for (String tName : ToolkitBindings.candidates(
                ToolkitBindings.getTrashCollectionClass(),
                ToolkitMappings.TRASH_COLLECTION_CLASSES)) {
            try {
                Class<?> tClass = ReflectionCache.findClassOrNull(tName);
                if (tClass != null) {
                    Constructor<?> ctor = ReflectionCache.getConstructorOrNull(tClass, int.class);
                    if (ctor != null) {
                        try {
                            Object coll = ctor.newInstance(accountId);
                            if (coll != null) return coll;
                        } catch (Throwable ignored) {}
                    }
                    Method mA = ReflectionCache.getMethodOrNull(tClass, "a", int.class);
                    if (mA != null) {
                        try {
                            Object coll = mA.invoke(null, accountId);
                            if (coll != null) return coll;
                        } catch (Throwable ignored) {}
                    }
                    Method mB = ReflectionCache.getMethodOrNull(tClass, "b", int.class);
                    if (mB != null) {
                        try {
                            Object coll = mB.invoke(null, accountId);
                            if (coll != null) return coll;
                        } catch (Throwable ignored) {}
                    }
                }
            } catch (Throwable ignored) {}
        }
        return StructuralSymbolResolver.resolveTrashMediaCollection(context, accountId);
    }

    private static void syncCloudTrashToLocalDb(Context context, AccountInfo account) {
        if (context == null || account == null) return;
        try {
            Object trashCollectionRef = createTrashMediaCollection(context, account.accountId);
            if (trashCollectionRef == null) {
                SafeLog.w("morphe: StorageScanner", "syncCloudTrashToLocalDb: Trash collection ref not found");
                return;
            }

            List<?> allTrashMedia = loadMediaCollection(context, trashCollectionRef);
            if (allTrashMedia == null || allTrashMedia.isEmpty()) {
                SafeLog.i("morphe: StorageScanner", "syncCloudTrashToLocalDb: Trash collection returned 0 items");
                return;
            }

            SafeLog.i("morphe: StorageScanner", "syncCloudTrashToLocalDb: Loaded " + allTrashMedia.size() + " items from trash collection");

            Class<?> zonClass = findDedupKeyFeatureClass();
            Class<?> bamsClass = findRemoteMediaKeyFeatureClass();

            List<String> dedupKeys = new ArrayList<>();
            List<String> mediaKeys = new ArrayList<>();
            for (Object m : allTrashMedia) {
                String d = (zonClass != null) ? extractDedupKey(m, zonClass) : null;
                if (d != null && !d.isEmpty()) dedupKeys.add(d);
                if (bamsClass != null) {
                    List<String> mks = extractMediaKeys(m, bamsClass);
                    mediaKeys.addAll(mks);
                }
            }

            File dbf = new File(account.dbPath);
            if (!dbf.exists()) return;

            SQLiteDatabase db = openDatabaseWal(dbf.getAbsolutePath(), false);
            try {
                db.beginTransaction();
                long now = System.currentTimeMillis();
                int updated = 0;
                for (String dk : dedupKeys) {
                    ContentValues cv = new ContentValues();
                    if (hasColumn(db, "remote_media", "state")) cv.put("state", 2);
                    cv.put("trash_timestamp", now);
                    updated += db.update("remote_media", cv, "dedup_key = ? AND (state != 2 OR trash_timestamp IS NULL OR trash_timestamp = 0)", new String[]{dk});
                    if (hasTable(db, "media")) {
                        ContentValues mCv = new ContentValues();
                        mCv.put("trash_timestamp", now);
                        mCv.put("is_deleted", 1);
                        db.update("media", mCv, "dedup_key = ?", new String[]{dk});
                    }
                }
                for (String mk : mediaKeys) {
                    ContentValues cv = new ContentValues();
                    if (hasColumn(db, "remote_media", "state")) cv.put("state", 2);
                    cv.put("trash_timestamp", now);
                    updated += db.update("remote_media", cv, "media_key = ? AND (state != 2 OR trash_timestamp IS NULL OR trash_timestamp = 0)", new String[]{mk});
                }
                db.setTransactionSuccessful();
                SafeLog.i("morphe: StorageScanner", "syncCloudTrashToLocalDb: Marked " + updated + " cloud trash items as state=2 locally");
            } finally {
                db.endTransaction();
                db.close();
            }
        } catch (Throwable t) {
            SafeLog.w("morphe: StorageScanner", "syncCloudTrashToLocalDb failed: " + t.getMessage());
        }
    }

    private static List<?> loadTrashMediaItems(Context context, int accountId, List<MediaItem> items) {
        List<Object> result = new ArrayList<>();
        if (context == null || items == null || items.isEmpty()) return result;

        try {
            Object trashCollectionRef = createTrashMediaCollection(context, accountId);
            if (trashCollectionRef == null) {
                SafeLog.w("morphe: StorageScanner", "loadTrashMediaItems: Failed to create TrashMediaCollection");
                return result;
            }

            List<?> allTrashMedia = loadMediaCollection(context, trashCollectionRef);
            if (allTrashMedia == null || allTrashMedia.isEmpty()) {
                SafeLog.w("morphe: StorageScanner", "loadTrashMediaItems: Trash collection returned 0 items");
                return result;
            }

            SafeLog.i("morphe: StorageScanner", "loadTrashMediaItems: Loaded " + allTrashMedia.size() + " items from trash collection");

            // Filter for matching items by dedupKey or mediaKey
            Set<String> targetDedupKeys = new HashSet<>();
            Set<String> targetMediaKeys = new HashSet<>();
            for (MediaItem it : items) {
                if (it.dedupKey != null && !it.dedupKey.trim().isEmpty()) {
                    targetDedupKeys.add(it.dedupKey.trim().toLowerCase());
                }
                if (it.mediaKey != null && !it.mediaKey.trim().isEmpty()) {
                    targetMediaKeys.add(it.mediaKey.trim().toLowerCase());
                }
            }

            Class<?> zonClass = findDedupKeyFeatureClass();
            Class<?> bamsClass = findRemoteMediaKeyFeatureClass();

            for (Object media : allTrashMedia) {
                if (media == null) continue;
                boolean match = false;

                String dKey = (zonClass != null) ? extractDedupKey(media, zonClass) : null;
                if (dKey != null && !dKey.isEmpty()) {
                    String lower = dKey.toLowerCase();
                    for (String target : targetDedupKeys) {
                        if (lower.contains(target) || target.contains(lower)) {
                            match = true;
                            break;
                        }
                    }
                }

                if (!match && bamsClass != null) {
                    List<String> mKeys = extractMediaKeys(media, bamsClass);
                    for (String k : mKeys) {
                        String lower = k.toLowerCase();
                        for (String target : targetMediaKeys) {
                            if (lower.contains(target) || target.contains(lower)) {
                                match = true;
                                break;
                            }
                        }
                        if (match) break;
                    }
                }

                if (match) {
                    result.add(media);
                }
            }

            // Fallback: If feature matching returned 0 but trash collection has items, take all items
            if (result.isEmpty() && !allTrashMedia.isEmpty()) {
                SafeLog.i("morphe: StorageScanner", "loadTrashMediaItems: feature matching empty, using all " + allTrashMedia.size() + " trash collection items");
                result.addAll(allTrashMedia);
            }
        } catch (Throwable t) {
            SafeLog.e("morphe: StorageScanner", "Error in loadTrashMediaItems", t);
        }

        SafeLog.i("morphe: StorageScanner", "loadTrashMediaItems: Returning " + result.size() + " items for restore");
        return result;
    }

    private static boolean executeOnlineRestoreTask(Context context, int accountId, List<MediaItem> items) {
        if (context == null || items == null || items.isEmpty()) return false;
        SafeLog.i("morphe: StorageScanner", "executeOnlineRestoreTask: starting for " + items.size() + " items");

        int chunkSize = 100;
        int totalChunks = (items.size() + chunkSize - 1) / chunkSize;
        int successCount = 0;

        for (int i = 0; i < items.size(); i += chunkSize) {
            int chunkIndex = (i / chunkSize) + 1;
            List<MediaItem> chunk = items.subList(i, Math.min(i + chunkSize, items.size()));
            boolean chunkSuccess = false;

            try {
                // 1. Primary: load CoreMedia from the official Trash collection
                List<?> coreItems = loadTrashMediaItems(context, accountId, chunk);
                if (coreItems.isEmpty()) {
                    // Fallback to library loader if items were somehow already untrashed locally
                    coreItems = loadCoreMediaItems(context, accountId, chunk);
                }

                if (!coreItems.isEmpty()) {
                    Class<?> restoreClass = ReflectionCache.findClass("com.google.android.apps.photos.trash.restore.RestoreActionTask");
                    Constructor<?> restoreCtor = firstPublicConstructor(restoreClass);
                    Class<?> mediaGroupClass = restoreCtor.getParameterTypes()[1];
                    Object mediaGroup = ReflectionCache.getConstructor(mediaGroupClass, Collection.class).newInstance(coreItems);

                    // Strategy 1: RestoreActionTask via runTaskSync
                    try {
                        Object task = restoreCtor.newInstance(accountId, mediaGroup, true);
                        Object res = runTaskSync(context, task);
                        if (res != null) {
                            int statusCode = getTaskStatusCode(res);
                            if (statusCode == 200) {
                                chunkSuccess = true;
                            } else {
                                Object exc = readFieldOrNull(res, "e");
                                Object msgObj = readFieldOrNull(res, "f");
                                if (exc != null || msgObj != null) {
                                    SafeLog.w("morphe: StorageScanner", "RestoreActionTask returned status " + statusCode + ", msg: " + msgObj, (Throwable) exc);
                                }
                            }
                        }
                    } catch (Throwable tTask) {
                        SafeLog.w("morphe: StorageScanner", "RestoreActionTask failed for chunk " + chunkIndex, tTask);
                    }

                    // Strategy 2: Direct restore interface fallback
                    if (!chunkSuccess) {
                        try {
                            Class<?> restoreInterface = findFirstClass(ToolkitBindings.candidates(
                                    ToolkitBindings.getRestoreServiceClass(), "bmpt", "bjim"));
                            if (restoreInterface != null) {
                                Object restoreImpl = getServiceLocator(context, restoreInterface);
                                if (restoreImpl == null) {
                                    for (String implName : ToolkitBindings.candidates(
                                            ToolkitBindings.getRestoreImplClass(), "bmrk")) {
                                        Class<?> implClass = ReflectionCache.findClassOrNull(implName);
                                        Constructor<?> implCtor = ReflectionCache.getConstructorOrNull(implClass, Context.class);
                                        if (implCtor != null) {
                                            try {
                                                restoreImpl = implCtor.newInstance(context);
                                                if (restoreImpl != null) break;
                                            } catch (Throwable ignored) {}
                                        }
                                    }
                                }

                                if (restoreImpl != null) {
                                    Method aMethod = null;
                                    for (Method m : ReflectionCache.getMethods(restoreImpl.getClass())) {
                                        if (m.getName().equals("a") && m.getParameterTypes().length == 4 &&
                                            m.getParameterTypes()[0].equals(int.class) &&
                                            Collection.class.isAssignableFrom(m.getParameterTypes()[1]) &&
                                            m.getParameterTypes()[2].equals(boolean.class)) {
                                            aMethod = m;
                                            break;
                                        }
                                    }
                                    if (aMethod != null) {
                                        Object source = resolveSourceToken(context, aMethod.getParameterTypes()[3]);
                                        if (source != null) {
                                            Object action = aMethod.invoke(restoreImpl, accountId, coreItems, false, source);
                                            if (action != null) {
                                                Method execMethod = ReflectionCache.getMethod(action.getClass(), "a");
                                                Object execRes = execMethod.invoke(action);
                                                SafeLog.i("morphe: StorageScanner", "Direct restore returned: " + execRes);
                                                chunkSuccess = true;
                                            }
                                        }
                                    }
                                }
                            }
                        } catch (Throwable tRestore) {
                            SafeLog.w("morphe: StorageScanner", "Direct restore fallback failed for chunk " + chunkIndex, tRestore);
                        }
                    }

                    if (chunkSuccess) {
                        SafeLog.i("morphe: StorageScanner", "Online restore succeeded for chunk " + chunkIndex + "/" + totalChunks);
                    }
                } else {
                    SafeLog.w("morphe: StorageScanner", "RestoreActionTask chunk " + chunkIndex + ": 0 core items loaded");
                }
            } catch (Throwable t) {
                SafeLog.w("morphe: StorageScanner", "RestoreActionTask chunk " + chunkIndex + " failed", t);
            }

            if (chunkSuccess) successCount++;
        }

        SafeLog.i("morphe: StorageScanner", "executeOnlineRestoreTask finished: " + successCount + "/" + totalChunks + " chunks successful");
        return successCount > 0;
    }

    private static boolean executeOnlineArchiveTask(Context context, int accountId, List<MediaItem> items, boolean archive) {
        if (context == null || items == null || items.isEmpty()) return false;
        SafeLog.i("morphe: StorageScanner", "executeOnlineArchiveTask: starting for " + items.size() + " items, archive=" + archive);

        int chunkSize = 100;
        int totalChunks = (items.size() + chunkSize - 1) / chunkSize;
        int successCount = 0;

        for (int i = 0; i < items.size(); i += chunkSize) {
            int chunkIndex = (i / chunkSize) + 1;
            List<MediaItem> chunk = items.subList(i, Math.min(i + chunkSize, items.size()));
            boolean chunkSuccess = false;

            try {
                List<String> chunkRemoteKeys = resolveRemoteMediaKeys(context, accountId, chunk);
                List<?> coreItems = loadCoreMediaItems(context, accountId, chunk);

                // 1. Dispatch official TaskRunner MediaUndoActionTask (supports both archive & unarchive)
                if (!coreItems.isEmpty()) {
                    try {
                        Class<?> taskClass = ReflectionCache.findClass("com.google.android.apps.photos.undoaction.MediaUndoActionTask");
                        Constructor<?> taskCtor = firstPublicConstructor(taskClass);
                        Class<?> actionInterface = taskCtor.getParameterTypes()[1];

                        Constructor<?> archiveActionCtor = null;
                        for (String name : ToolkitBindings.candidates(
                                ToolkitBindings.getArchiveUndoActionClass(),
                                "shn", "rxq", "rvh", "rzl", "ptf")) {
                            Class<?> c = ReflectionCache.findClassOrNull(name);
                            if (c != null && actionInterface.isAssignableFrom(c)) {
                                for (Constructor<?> ctor : ReflectionCache.getConstructors(c)) {
                                    Class<?>[] pts = ctor.getParameterTypes();
                                    if (pts.length == 5 &&
                                        pts[0] == int.class &&
                                        pts[1] == boolean.class &&
                                        pts[2] == int.class &&
                                        pts[4] == String.class) {
                                        archiveActionCtor = ctor;
                                        break;
                                    }
                                }
                            }
                            if (archiveActionCtor != null) break;
                        }
                        if (archiveActionCtor != null) {
                            Class<?> mediaGroupClass = archiveActionCtor.getParameterTypes()[3];
                            Object mediaGroup = ReflectionCache.getConstructor(mediaGroupClass, Collection.class).newInstance(coreItems);
                            Object undoAction = archiveActionCtor.newInstance(accountId, archive, 2, mediaGroup, "UndoableActionManager-Act");
                            Object undoTask = taskCtor.newInstance("UndoableActionManager-Act", undoAction, false, true);
                            Object res = runTaskSync(context, undoTask);
                            if (res != null && getTaskStatusCode(res) == 200) {
                                chunkSuccess = true;
                                SafeLog.i("morphe: StorageScanner", "MediaUndoActionTask succeeded for chunk " + chunkIndex + "/" + totalChunks);
                            }
                        }
                    } catch (Throwable tTask) {
                        SafeLog.w("morphe: StorageScanner", "Error running MediaUndoActionTask chunk " + chunkIndex + ": " + tTask.getMessage());
                    }

                    // 2. Unobfuscated ArchiveTask fallback (archive == true)
                    if (!chunkSuccess && archive) {
                        try {
                            Class<?> archTaskClass = ReflectionCache.findClassOrNull("com.google.android.apps.photos.archive.ArchiveTask");
                            Constructor<?> ctor = ReflectionCache.getConstructorOrNull(archTaskClass, int.class, Set.class, int.class);
                            if (ctor != null) {
                                Object archTask = ctor.newInstance(accountId, new LinkedHashSet<>(coreItems), 2);
                                Object res = runTaskSync(context, archTask);
                                if (res != null && getTaskStatusCode(res) == 200) {
                                    chunkSuccess = true;
                                    SafeLog.i("morphe: StorageScanner", "ArchiveTask succeeded for chunk " + chunkIndex + "/" + totalChunks);
                                }
                            }
                        } catch (Throwable tArchTask) {
                            SafeLog.w("morphe: StorageScanner", "ArchiveTask fallback failed chunk " + chunkIndex + ": " + tArchTask.getMessage());
                        }
                    }

                    // 3. Direct Archive Service invocation (OptimisticArchiveHdl: shd.a)
                    if (!chunkSuccess) {
                        String boundSvcMethod = ToolkitBindings.getArchiveServiceMethod();
                        List<String> svcMethods = ToolkitBindings.candidates(boundSvcMethod, "a");
                        for (String svcCandidate : ToolkitBindings.candidates(
                                ToolkitBindings.getArchiveServiceClass(),
                                ToolkitMappings.ARCHIVE_SERVICE_CLASSES)) {
                            try {
                                Class<?> svcClass = ReflectionCache.findClassOrNull(svcCandidate);
                                if (svcClass == null) continue;
                                Object svcInst = getServiceLocator(context, svcClass);
                                if (svcInst == null) {
                                    Constructor<?> svcCtor = ReflectionCache.getConstructorOrNull(svcClass, Context.class);
                                    if (svcCtor != null) {
                                        try {
                                            svcInst = svcCtor.newInstance(context);
                                        } catch (Throwable ignored) {}
                                    }
                                }
                                if (svcInst != null) {
                                    for (String mName : svcMethods) {
                                        Method aMethod = ReflectionCache.getMethodOrNull(
                                                svcClass, mName, int.class, List.class, boolean.class, int.class);
                                        if (aMethod == null) continue;
                                        Object res = aMethod.invoke(svcInst, accountId, coreItems, archive, 2);
                                        if (res != null) {
                                            if (res instanceof Future) {
                                                ((Future<?>) res).get(15, TimeUnit.SECONDS);
                                            } else {
                                                Method getRes = ReflectionCache.getMethodOrNull(res.getClass(), "a");
                                                if (getRes != null) {
                                                    try {
                                                        getRes.invoke(res);
                                                    } catch (Throwable ignored) {}
                                                }
                                            }
                                            chunkSuccess = true;
                                            SafeLog.i("morphe: StorageScanner", "Archive service " + svcCandidate + "." + mName + " succeeded for chunk " + chunkIndex);
                                            break;
                                        }
                                    }
                                    if (chunkSuccess) break;
                                }
                            } catch (Throwable tSvc) {
                                SafeLog.w("morphe: StorageScanner", "Error in " + svcCandidate + " archive service fallback: " + tSvc.getMessage());
                            }
                        }
                    }
                }

                // 4. Fallback: OptimisticAction builder (shh -> shi) + ActionWrapper
                if (!chunkSuccess && !chunkRemoteKeys.isEmpty()) {
                    try {
                        Class<?> builderClass = null;
                        for (String bCandidate : ToolkitBindings.candidates(
                                ToolkitBindings.getArchiveBuilderClass(),
                                ToolkitMappings.ARCHIVE_BUILDER_CLASSES)) {
                            Class<?> c = ReflectionCache.findClassOrNull(bCandidate);
                            if (c != null && ReflectionCache.getMethodOrNull(c, "d", int.class) != null) {
                                builderClass = c;
                                break;
                            }
                        }
                        if (builderClass == null) {
                            throw new ClassNotFoundException("Archive builder class not found");
                        }
                        Object builder = ReflectionCache.getConstructor(builderClass).newInstance();
                        ReflectionCache.getMethod(builderClass, "d", int.class).invoke(builder, accountId);
                        ReflectionCache.getField(builderClass, "b").setBoolean(builder, archive);
                        ReflectionCache.getField(builderClass, "c").setInt(builder, 2);
                        Method cMethod = ReflectionCache.getMethodOrNull(builderClass, "c", List.class);
                        if (cMethod != null) {
                            cMethod.invoke(builder, chunkRemoteKeys);
                        }
                        Object actionInst = ReflectionCache.getMethod(builderClass, "a").invoke(builder);

                        // Enqueue via ActionWrapper & flush with flusher
                        try {
                            Object actionWrapper = wrapAction(accountId, actionInst);
                            Object res = runTaskSync(context, actionWrapper);
                            if (res != null) {
                                Bundle bundle = getTaskResultBundle(res);
                                long actionId = bundle != null ? bundle.getLong("LocalResult__action_id", -1L) : -1L;
                                if (actionId != -1L) {
                                    flushActionQueue(context, accountId, actionId);
                                    chunkSuccess = true;
                                    SafeLog.i("morphe: StorageScanner", "Archive ActionQueue flushed chunk " + chunkIndex + "/" + totalChunks);
                                } else if (getTaskStatusCode(res) == 200) {
                                    chunkSuccess = true;
                                }
                            }
                        } catch (Throwable tQueue) {
                            SafeLog.w("morphe: StorageScanner", "Error in archive ActionWrapper/flusher chunk " + chunkIndex + ": " + tQueue.getMessage());
                        }

                        // Direct synchronous RPC fallback if ActionWrapper did not succeed
                        if (!chunkSuccess) {
                            try {
                                Method hMethod = ReflectionCache.getMethod(actionInst.getClass(), "h", Context.class, int.class);
                                Object future = hMethod.invoke(actionInst, context, 0);
                                if (future instanceof Future) {
                                    ((Future<?>) future).get(15, TimeUnit.SECONDS);
                                    chunkSuccess = true;
                                    SafeLog.i("morphe: StorageScanner", "Direct archive RPC confirmed chunk " + chunkIndex + "/" + totalChunks);
                                }
                            } catch (Throwable tRpc) {
                                SafeLog.w("morphe: StorageScanner", "Error invoking direct archive RPC chunk " + chunkIndex + ": " + tRpc.getMessage());
                            }
                        }
                    } catch (Throwable tBuilder) {
                        SafeLog.w("morphe: StorageScanner", "Error constructing archive optimistic action chunk " + chunkIndex + ": " + tBuilder.getMessage());
                    }
                }
            } catch (Throwable tChunk) {
                SafeLog.e("morphe: StorageScanner", "Error processing chunk " + chunkIndex + "/" + totalChunks, tChunk);
            }

            if (chunkSuccess) successCount++;
        }

        SafeLog.i("morphe: StorageScanner", "executeOnlineArchiveTask finished: " + successCount + "/" + totalChunks + " chunks successful");
        return successCount > 0;
    }

    private static boolean executeOnlineFavoriteTask(Context context, int accountId, List<MediaItem> items, boolean favorite) {
        if (context == null || items == null || items.isEmpty()) return false;
        SafeLog.i("morphe: StorageScanner", "executeOnlineFavoriteTask: starting for " + items.size() + " items, favorite=" + favorite);

        int chunkSize = 100;
        int totalChunks = (items.size() + chunkSize - 1) / chunkSize;
        int successCount = 0;

        for (int i = 0; i < items.size(); i += chunkSize) {
            int chunkIndex = (i / chunkSize) + 1;
            List<MediaItem> chunk = items.subList(i, Math.min(i + chunkSize, items.size()));
            boolean chunkSuccess = false;

            try {
                List<?> coreItems = loadCoreMediaItems(context, accountId, chunk);
                if (!coreItems.isEmpty()) {
                    Class<?> favClass = ReflectionCache.findClass("com.google.android.apps.photos.favorites.FavoritesTask");
                    Constructor<?> favCtor = firstPublicConstructor(favClass);
                    Class<?> reasonClass = favCtor.getParameterTypes()[3];
                    Object reason = null;
                    Field reasonField = ReflectionCache.getFieldOrNull(reasonClass, "a");
                    if (reasonField != null) {
                        try {
                            reason = reasonField.get(null);
                        } catch (Throwable ignored) {}
                    }
                    if (reason == null && reasonClass.getEnumConstants() != null && reasonClass.getEnumConstants().length > 0) {
                        reason = reasonClass.getEnumConstants()[0];
                    }

                    Object task = favCtor.newInstance(accountId, coreItems, favorite, reason);
                    Object res = runTaskSync(context, task);
                    if (res != null) {
                        int statusCode = getTaskStatusCode(res);
                        if (statusCode == 200) chunkSuccess = true;
                    }
                    if (chunkSuccess) {
                        SafeLog.i("morphe: StorageScanner", "FavoritesTask chunk " + chunkIndex + "/" + totalChunks + " succeeded");
                    }
                } else {
                    SafeLog.w("morphe: StorageScanner", "FavoritesTask chunk " + chunkIndex + ": 0 core items loaded");
                }
            } catch (Throwable t) {
                SafeLog.w("morphe: StorageScanner", "Error invoking FavoritesTask chunk " + chunkIndex, t);
            }

            if (chunkSuccess) successCount++;
        }

        SafeLog.i("morphe: StorageScanner", "executeOnlineFavoriteTask finished: " + successCount + "/" + totalChunks + " chunks successful");
        return successCount > 0;
    }

    private static Object createMarsMoveTask(Context context, int accountId, Collection<?> coreItems) {
        try {
            String basePhotosPkg = "com.google." + "android.apps.photos";
            String taskName = basePhotosPkg + ".mars.actionhandler.impl.MarsMoveTask";
            ClassLoader cl = context != null ? context.getClassLoader() : null;
            Class<?> taskClass = ReflectionCache.loadClassOrNull(cl, taskName);
            if (taskClass == null) {
                taskClass = ReflectionCache.findClass(taskName);
            }
            for (Constructor<?> ctor : ReflectionCache.getDeclaredConstructors(taskClass)) {
                Class<?>[] params = ctor.getParameterTypes();
                if (params.length == 3 && params[0] == Context.class && params[1] == int.class && Collection.class.isAssignableFrom(params[2])) {
                    return ctor.newInstance(context, accountId, coreItems);
                }
                if (params.length == 2 && params[0] == int.class && Collection.class.isAssignableFrom(params[1])) {
                    return ctor.newInstance(accountId, coreItems);
                }
                if (params.length == 1 && params[0] == String.class) {
                    Object task = ctor.newInstance("mars_move_result");
                    for (Field f : ReflectionCache.getDeclaredFields(taskClass)) {
                        if (f.getType() == int.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                            f.setInt(task, accountId);
                        } else if (Collection.class.isAssignableFrom(f.getType())) {
                            f.set(task, coreItems);
                        }
                    }
                    return task;
                }
            }
        } catch (Throwable t) {
            Logger.printException(() -> "createMarsMoveTask error", t);
        }
        return null;
    }

    private static boolean executeOnlineMarsMoveTask(Context context, int accountId, List<MediaItem> items) {
        if (context == null || items == null || items.isEmpty()) return false;
        SafeLog.i("morphe: StorageScanner", "executeOnlineMarsMoveTask: starting for " + items.size() + " items");

        int chunkSize = 5;
        int totalChunks = (items.size() + chunkSize - 1) / chunkSize;
        int successCount = 0;
        int totalMovedCount = 0;

        for (int i = 0; i < items.size(); i += chunkSize) {
            int chunkIndex = (i / chunkSize) + 1;
            List<MediaItem> chunk = items.subList(i, Math.min(i + chunkSize, items.size()));
            boolean chunkSuccess = false;

            java.util.function.Consumer<String> cb = sActionProgressCallback;
            if (cb != null) {
                cb.accept("Encrypting & moving items (" + (i + 1) + "–" + Math.min(i + chunkSize, items.size()) + " of " + items.size() + ")...");
            }

            try {
                List<?> coreItems = loadCoreMediaItems(context, accountId, chunk);
                if (!coreItems.isEmpty()) {
                    Object task = createMarsMoveTask(context, accountId, coreItems);
                    if (task != null) {
                        Object res = runTaskSync(context, task);
                        if (res != null) {
                            try {
                                Bundle bundle = getTaskResultBundle(res);
                                if (bundle != null) {
                                    bundle.setClassLoader(context.getClassLoader());
                                    Object moveResult = bundle.getParcelable("mars_move_result");
                                    if (moveResult != null) {
                                        int moved = readCollectionSizeField(moveResult, "a");
                                        int failed = readCollectionSizeField(moveResult, "b");
                                        int cancelled = readCollectionSizeField(moveResult, "c");
                                        int rCode = readIntFieldOrDefault(moveResult, "d", 0);

                                        SafeLog.i("morphe: StorageScanner", "MarsMoveTask chunk " + chunkIndex + ": moved=" + moved + ", failed=" + failed + ", cancelled=" + cancelled + ", code=" + rCode);
                                        if (moved > 0) {
                                            chunkSuccess = true;
                                            totalMovedCount += moved;
                                        }
                                    }
                                }
                            } catch (Throwable tBundle) {
                                SafeLog.w("morphe: StorageScanner", "Error reading mars_move_result bundle: " + tBundle.getMessage());
                            }
                            if (!chunkSuccess && totalMovedCount == 0) {
                                int statusCode = readIntFieldOrDefault(res, "d", -1);
                                if (statusCode == 200) {
                                    SafeLog.i("morphe: StorageScanner", "MarsMoveTask returned statusCode 200 (fallback check)");
                                }
                            }
                        }
                    } else {
                        SafeLog.w("morphe: StorageScanner", "createMarsMoveTask returned null for chunk " + chunkIndex);
                    }
                } else {
                    SafeLog.w("morphe: StorageScanner", "loadCoreMediaItems returned 0 items for chunk " + chunkIndex);
                }
            } catch (Throwable t) {
                SafeLog.w("morphe: StorageScanner", "Error invoking MarsMoveTask chunk " + chunkIndex, t);
            }

            if (chunkSuccess) successCount++;
        }

        SafeLog.i("morphe: StorageScanner", "executeOnlineMarsMoveTask finished: " + successCount + "/" + totalChunks + " chunks successful, moved " + totalMovedCount + " items");
        return totalMovedCount > 0;
    }

    public static volatile List<MediaItem> sPendingUnlockItems = null;
    public static volatile int sPendingUnlockAccountId = -1;
    public static volatile Runnable sPendingUnlockCallback = null;
    public static volatile java.util.function.Consumer<String> sActionProgressCallback = null;

    public static void onMarsGridActivityCreated(final Activity activity) {
        SafeLog.i("morphe: StorageScanner", "onMarsGridActivityCreated called: activity=" + activity + " pendingItems=" + sPendingUnlockItems + " accountId=" + sPendingUnlockAccountId);
        if (activity == null) return;
        final List<MediaItem> itemsToUnlock = sPendingUnlockItems;
        final int accountId = sPendingUnlockAccountId;
        final Runnable onDoneCallback = sPendingUnlockCallback;
        if (itemsToUnlock == null || itemsToUnlock.isEmpty()) {
            SafeLog.w("morphe: StorageScanner", "onMarsGridActivityCreated: no pending items — skipping unlock");
            return;
        }
        sPendingUnlockItems = null;
        sPendingUnlockAccountId = -1;
        sPendingUnlockCallback = null;

        SafeLog.i("morphe: StorageScanner", "onMarsGridActivityCreated: starting auto-unlock for " + itemsToUnlock.size() + " items");

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            Toast.makeText(activity, "Unlocking " + itemsToUnlock.size() + " item(s) from Locked Folder...", Toast.LENGTH_SHORT).show();

            new Thread(() -> {
                boolean ok = false;
                try {
                    ok = executeOnlineMarsRemoveTask(activity, accountId, itemsToUnlock);
                } catch (Throwable t) {
                    SafeLog.e("morphe: StorageScanner", "Error in auto-unlock thread", t);
                }
                final boolean finalOk = ok;
                activity.runOnUiThread(() -> {
                    Toast.makeText(activity, finalOk ? "Successfully unlocked " + itemsToUnlock.size() + " item(s)!" : "Failed to unlock items.", Toast.LENGTH_SHORT).show();
                    triggerOnlineSync(activity, accountId);
                    notifyUiChanges(activity, accountId);
                    if (onDoneCallback != null) onDoneCallback.run();
                    activity.finish();
                });
            }).start();
        }, 600);
    }

    private static List<Object> filterLoadedMediaByItems(List<?> allLoaded, List<MediaItem> items,
                                                         boolean returnAllWhenEmptyItems) {
        List<Object> matched = new ArrayList<>();
        if (allLoaded == null || allLoaded.isEmpty()) return matched;
        if (items == null || items.isEmpty()) {
            if (returnAllWhenEmptyItems) matched.addAll(allLoaded);
            return matched;
        }
        if (items.size() == allLoaded.size()) {
            matched.addAll(allLoaded);
            return matched;
        }
        Set<String> targetKeys = new HashSet<>();
        for (MediaItem mi : items) {
            if (mi.dedupKey != null && !mi.dedupKey.isEmpty()) targetKeys.add(mi.dedupKey);
            if (mi.mediaKey != null && !mi.mediaKey.isEmpty()) targetKeys.add(mi.mediaKey);
        }
        Class<?> zonClass = findDedupKeyFeatureClass();
        for (Object media : allLoaded) {
            String dKey = (zonClass != null) ? extractDedupKey(media, zonClass) : null;
            if (dKey != null && targetKeys.contains(dKey)) {
                matched.add(media);
            }
        }
        if (matched.isEmpty()) {
            matched.addAll(allLoaded);
        }
        return matched;
    }

    private static List<?> loadDirectMarsMedia(Context context, int accountId, List<MediaItem> items) {
        List<Object> matched = new ArrayList<>();
        try {
            List<String> marsCollClasses = ToolkitBindings.candidates(
                    ToolkitBindings.getMarsCollectionClass(),
                    ToolkitMappings.MARS_COLLECTION_CLASSES);
            Object marsColl = null;
            for (String cn : marsCollClasses) {
                try {
                    Class<?> clazz = ReflectionCache.findClassOrNull(cn);
                    Constructor<?> ctor = ReflectionCache.getConstructorOrNull(clazz, int.class);
                    if (ctor != null) {
                        marsColl = ctor.newInstance(accountId);
                        if (marsColl != null) {
                            Logger.printInfo(() -> "Resolved MarsCollection via: " + cn);
                            break;
                        }
                    }
                } catch (Throwable ignored) {}
            }

            if (marsColl != null) {
                List<?> allLoaded = loadMediaCollection(context, marsColl);
                if (allLoaded != null && !allLoaded.isEmpty()) {
                    Logger.printInfo(() -> "loadDirectMarsMedia: loaded " + allLoaded.size() + " items from MarsCollection");
                    matched.addAll(filterLoadedMediaByItems(allLoaded, items, true));
                }
            }
        } catch (Throwable t) {
            Logger.printException(() -> "loadDirectMarsMedia error", t);
        }
        return matched;
    }

    private static Object buildMarsRemoveTaskFromConfig(String[] cfg, String taskName,
                                                        int accountId, Object immutableList) {
        if (cfg == null || cfg.length < 5) return null;
        try {
            Class<?> argClass = ReflectionCache.findClassOrNull(cfg[0]);
            if (argClass == null) return null;
            Constructor<?> argCtor = ReflectionCache.getConstructorOrNull(argClass, Object.class, int.class, int.class);
            if (argCtor == null) {
                for (Constructor<?> c : ReflectionCache.getDeclaredConstructors(argClass)) {
                    if (c.getParameterTypes().length == 3) {
                        argCtor = c;
                        break;
                    }
                }
            }
            if (argCtor == null) return null;
            Object argInstance = (argCtor.getParameterTypes()[0] == int.class)
                    ? argCtor.newInstance(accountId, immutableList, 7)
                    : argCtor.newInstance(immutableList, accountId, 7);

            Class<?> enumClass = ReflectionCache.findClassOrNull(cfg[1]);
            Field enumField = ReflectionCache.getFieldOrNull(enumClass, cfg[2]);
            if (enumField == null) return null;
            Object enumVal = enumField.get(null);

            Class<?> builderClass = ReflectionCache.findClassOrNull(cfg[3]);
            if (builderClass == null) return null;
            Method builderMethod = null;
            for (Method m : ReflectionCache.getMethods(builderClass)) {
                if (m.getName().equals(cfg[4]) && m.getParameterTypes().length == 4) {
                    builderMethod = m;
                    break;
                }
            }
            if (builderMethod == null) return null;
            try { builderMethod.setAccessible(true); } catch (RuntimeException ignored) {}
            Object qdp = builderMethod.invoke(null, taskName, enumVal, "mars_remove_result", argInstance);
            return unwrapTaskFromQdp(qdp);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean executeOnlineMarsRemoveTask(Context context, int accountId, List<MediaItem> items) {
        if (context == null || items == null || items.isEmpty()) return false;
        SafeLog.i("morphe: StorageScanner", "executeOnlineMarsRemoveTask: starting for " + items.size() + " items");

        List<?> allCoreMedia = loadDirectMarsMedia(context, accountId, items);
        if (allCoreMedia == null || allCoreMedia.isEmpty()) {
            allCoreMedia = loadCoreMediaItems(context, accountId, items);
        }

        if (allCoreMedia == null || allCoreMedia.isEmpty()) {
            SafeLog.w("morphe: StorageScanner", "executeOnlineMarsRemoveTask: could not load core media for " + items.size() + " items");
            return false;
        }

        int chunkSize = 25;
        int totalItems = allCoreMedia.size();
        int totalChunks = (totalItems + chunkSize - 1) / chunkSize;
        int successCount = 0;
        int totalRemovedCount = 0;

        for (int i = 0; i < totalItems; i += chunkSize) {
            int chunkIndex = (i / chunkSize) + 1;
            List<?> chunkCore = allCoreMedia.subList(i, Math.min(i + chunkSize, totalItems));
            List<MediaItem> chunkItems = (i < items.size())
                    ? items.subList(i, Math.min(i + chunkSize, items.size()))
                    : Collections.emptyList();
            boolean chunkSuccess = false;

            java.util.function.Consumer<String> cb = sActionProgressCallback;
            if (cb != null) {
                cb.accept("Decrypting & moving items (" + (i + 1) + "–" + Math.min(i + chunkSize, totalItems) + " of " + totalItems + ")...");
            }

            try {
                Object immutableList = copyToImmutableList(chunkCore);

                String taskName = "com.google." + "android.apps.photos.mars.actionhandler.impl.MarsMoveHandlerImpl.MarsRemoveTask";

                Object task = null;
                List<String[]> configs = new ArrayList<>();
                String boundMars = ToolkitBindings.getMarsRemoveConfig();
                if (!boundMars.isEmpty()) {
                    String[] parts = boundMars.split(",");
                    if (parts.length == 5) configs.add(parts);
                }
                Collections.addAll(configs, ToolkitMappings.MARS_REMOVE_CONFIGS);

                for (String[] cfg : configs) {
                    task = buildMarsRemoveTaskFromConfig(cfg, taskName, accountId, immutableList);
                    if (task != null) {
                        Logger.printInfo(() -> "Created MarsRemoveTask via: " + cfg[0] + " / " + cfg[3]);
                        break;
                    }
                }

                if (task == null) {
                    String[] dynCfg = StructuralSymbolResolver.resolveMarsRemoveConfig(context);
                    if (dynCfg != null) {
                        task = buildMarsRemoveTaskFromConfig(dynCfg, taskName, accountId, immutableList);
                    }
                }

                if (task != null) {
                    Object res = runTaskSync(context, task);

                    if (res != null) {
                        try {
                            Bundle bundle = getTaskResultBundle(res);
                            if (bundle != null) {
                                bundle.setClassLoader(context.getClassLoader());
                                Object removeResult = bundle.getParcelable("mars_remove_result");
                                if (removeResult != null) {
                                    int removed = readCollectionSizeField(removeResult, "a");
                                    SafeLog.i("morphe: StorageScanner", "MarsRemoveTask chunk " + chunkIndex + ": removed=" + removed);
                                    if (removed > 0) {
                                        chunkSuccess = true;
                                        totalRemovedCount += removed;
                                    }
                                }
                            }
                        } catch (Throwable tBundle) {
                            SafeLog.w("morphe: StorageScanner", "Error reading mars_remove_result bundle: " + tBundle.getMessage());
                        }
                        if (!chunkSuccess) {
                            int statusCode = readIntFieldOrDefault(res, "d", -1);
                            if (statusCode == 200) {
                                SafeLog.i("morphe: StorageScanner", "MarsRemoveTask returned statusCode 200 for chunk " + chunkIndex);
                                chunkSuccess = true;
                                totalRemovedCount += chunkCore.size();
                            }
                        }
                    }
                }

                // Fallback to direct ajac.a if rga.l did not complete
                if (!chunkSuccess) {
                    try {
                        Class<?> ajacClass = ReflectionCache.findClass("ajac");
                        Object ajac = getServiceLocator(context, ajacClass);
                        if (ajac != null) {
                            Method aMethod = ReflectionCache.getMethod(ajacClass, "a", int.class, Collection.class, java.util.concurrent.Executor.class);
                            java.util.concurrent.Executor directExecutor = Runnable::run;
                            Object future = aMethod.invoke(ajac, accountId, immutableList, directExecutor);
                            if (future instanceof java.util.concurrent.Future) {
                                Object removeResult = ((java.util.concurrent.Future<?>) future).get(15, java.util.concurrent.TimeUnit.SECONDS);
                                if (removeResult != null) {
                                    SafeLog.i("morphe: StorageScanner", "MarsRemoveAction (ajac.a) returned " + removeResult + " for chunk " + chunkIndex);
                                    chunkSuccess = true;
                                    totalRemovedCount += chunkCore.size();
                                }
                            }
                        }
                    } catch (Throwable tAjac) {
                        SafeLog.w("morphe: StorageScanner", "ajac.a fallback failed for chunk " + chunkIndex, tAjac);
                    }
                }
            } catch (Throwable t) {
                SafeLog.w("morphe: StorageScanner", "Error invoking MarsRemoveTask chunk " + chunkIndex, t);
            }

            if (chunkSuccess) {
                successCount++;
                try (SQLiteDatabase db = openAccountDb(context, accountId, false)) {
                    if (db != null) {
                        db.beginTransaction();
                        try {
                            for (MediaItem it : chunkItems) {
                                boolean existsInRemoteMars = false;
                                ContentValues remoteMediaValues = new ContentValues();
                                if (hasTable(db, "remote_locked_media") && hasTable(db, "remote_media")) {
                                    String sel = "dedup_key = ?";
                                    List<String> selArgs = new ArrayList<>();
                                    selArgs.add(it.dedupKey);
                                    if (it.mediaKey != null && !it.mediaKey.isEmpty() && !it.mediaKey.equals(it.dedupKey)) {
                                        sel = "(dedup_key = ? OR media_key = ?)";
                                        selArgs.add(it.mediaKey);
                                    }
                                    try (Cursor rmc = db.query("remote_locked_media", null, sel, selArgs.toArray(new String[0]), null, null, null, "1")) {
                                        if (rmc != null && rmc.moveToFirst()) {
                                            existsInRemoteMars = true;
                                            for (int ci = 0; ci < rmc.getColumnCount(); ci++) {
                                                String col = rmc.getColumnName(ci);
                                                if ("_id".equalsIgnoreCase(col)) continue;
                                                if (hasColumn(db, "remote_media", col)) {
                                                    switch (rmc.getType(ci)) {
                                                        case Cursor.FIELD_TYPE_INTEGER:
                                                            remoteMediaValues.put(col, rmc.getLong(ci));
                                                            break;
                                                        case Cursor.FIELD_TYPE_FLOAT:
                                                            remoteMediaValues.put(col, rmc.getDouble(ci));
                                                            break;
                                                        case Cursor.FIELD_TYPE_STRING:
                                                            remoteMediaValues.put(col, rmc.getString(ci));
                                                            break;
                                                        case Cursor.FIELD_TYPE_BLOB:
                                                            remoteMediaValues.put(col, rmc.getBlob(ci));
                                                            break;
                                                        case Cursor.FIELD_TYPE_NULL:
                                                            remoteMediaValues.putNull(col);
                                                            break;
                                                    }
                                                }
                                            }
                                        }
                                    } catch (Throwable tQuery) {
                                        SafeLog.w("morphe: StorageScanner", "Failed to read remote_locked_media row for " + it.dedupKey, tQuery);
                                    }
                                }

                                if (existsInRemoteMars || it.isCloudBackedUp) {
                                    if (hasTable(db, "remote_media")) {
                                        if (hasColumn(db, "remote_media", "state")) remoteMediaValues.put("state", 0);
                                        if (hasColumn(db, "remote_media", "is_archived")) remoteMediaValues.put("is_archived", 0);
                                        if (hasColumn(db, "remote_media", "trash_timestamp")) remoteMediaValues.put("trash_timestamp", 0);
                                        if (!remoteMediaValues.containsKey("dedup_key") && it.dedupKey != null) {
                                            remoteMediaValues.put("dedup_key", it.dedupKey);
                                        }
                                        if (!remoteMediaValues.containsKey("media_key") && it.mediaKey != null) {
                                            remoteMediaValues.put("media_key", it.mediaKey);
                                        }
                                        if (!remoteMediaValues.containsKey("capture_timestamp") && it.captureTimestamp > 0) {
                                            remoteMediaValues.put("capture_timestamp", it.captureTimestamp);
                                        }
                                        if (!remoteMediaValues.containsKey("utc_timestamp") && it.captureTimestamp > 0) {
                                            remoteMediaValues.put("utc_timestamp", it.captureTimestamp);
                                        }
                                        if (!remoteMediaValues.containsKey("filename") && it.filename != null) {
                                            remoteMediaValues.put("filename", it.filename);
                                        }
                                        if (!remoteMediaValues.containsKey("size_bytes") && it.sizeBytes > 0) {
                                            remoteMediaValues.put("size_bytes", it.sizeBytes);
                                        }
                                        if (!remoteMediaValues.containsKey("type")) {
                                            remoteMediaValues.put("type", (it.duration > 0 || (it.mimeType != null && it.mimeType.startsWith("video/"))) ? 2 : 1);
                                        }
                                        if (!remoteMediaValues.containsKey("mime_type") && it.mimeType != null && !it.mimeType.isEmpty()) {
                                            remoteMediaValues.put("mime_type", it.mimeType);
                                        }
                                        if (!remoteMediaValues.containsKey("quota_charged_bytes") && it.quotaBytes >= 0 && hasColumn(db, "remote_media", "quota_charged_bytes")) {
                                            remoteMediaValues.put("quota_charged_bytes", it.quotaBytes);
                                        }
                                        db.insertWithOnConflict("remote_media", null, remoteMediaValues, SQLiteDatabase.CONFLICT_REPLACE);
                                        SafeLog.i("morphe: StorageScanner", "Restored unlocked item into remote_media: " + it.dedupKey);
                                    }
                                } else {
                                    if (hasTable(db, "remote_media")) {
                                        ContentValues cv = new ContentValues();
                                        if (hasColumn(db, "remote_media", "state")) cv.put("state", 0);
                                        if (hasColumn(db, "remote_media", "is_archived")) cv.put("is_archived", 0);
                                        if (hasColumn(db, "remote_media", "trash_timestamp")) cv.put("trash_timestamp", 0);
                                        String whereRemote = "dedup_key = ?";
                                        List<String> argsRemote = new ArrayList<>();
                                        argsRemote.add(it.dedupKey);
                                        if (hasColumn(db, "remote_media", "media_key") && it.mediaKey != null && !it.mediaKey.isEmpty() && !it.mediaKey.equals(it.dedupKey)) {
                                            whereRemote = "(dedup_key = ? OR media_key = ?)";
                                            argsRemote.add(it.mediaKey);
                                        }
                                        db.update("remote_media", cv, whereRemote, argsRemote.toArray(new String[0]));
                                    }
                                }

                                if (hasTable(db, "remote_locked_media")) {
                                    String where = "dedup_key = ?";
                                    List<String> args = new ArrayList<>();
                                    args.add(it.dedupKey);
                                    if (it.mediaKey != null && !it.mediaKey.isEmpty() && !it.mediaKey.equals(it.dedupKey)) {
                                        where = "(dedup_key = ? OR media_key = ?)";
                                        args.add(it.mediaKey);
                                    }
                                    db.delete("remote_locked_media", where, args.toArray(new String[0]));
                                }
                                if (hasTable(db, "account_local_locked_media") && it.dedupKey != null && !it.dedupKey.isEmpty()) {
                                    db.delete("account_local_locked_media", "dedup_key = ?", new String[]{it.dedupKey});
                                }
                                if (hasTable(db, "media")) {
                                    ContentValues mCv = new ContentValues();
                                    mCv.put("is_archived", 0);
                                    mCv.put("trash_timestamp", 0);
                                    mCv.put("is_deleted", 0);
                                    String whereMedia = "dedup_key = ?";
                                    List<String> argsMedia = new ArrayList<>();
                                    argsMedia.add(it.dedupKey);
                                    if (hasColumn(db, "media", "canonical_media_key") && it.mediaKey != null && !it.mediaKey.isEmpty() && !it.mediaKey.equals(it.dedupKey)) {
                                        whereMedia = "(dedup_key = ? OR canonical_media_key = ?)";
                                        argsMedia.add(it.mediaKey);
                                    }
                                    db.update("media", mCv, whereMedia, argsMedia.toArray(new String[0]));
                                }
                            }
                            db.setTransactionSuccessful();
                        } finally {
                            db.endTransaction();
                        }
                    }
                } catch (Throwable tDb) {
                    SafeLog.w("morphe: StorageScanner", "Error syncing local locked media DB tables", tDb);
                }
            }
        }

        SafeLog.i("morphe: StorageScanner", "executeOnlineMarsRemoveTask finished: " + successCount + "/" + totalChunks + " chunks successful, removed " + totalRemovedCount + " items");
        return successCount > 0;
    }

    public static boolean isItemCloudBackedUp(MediaItem item) {
        if (item == null) return false;
        if (item.isCloudBackedUp) return true;
        if (item.quotaBytes > 0) return true;
        if (item.remoteUrl != null && !item.remoteUrl.trim().isEmpty()) {
            String u = item.remoteUrl.trim();
            if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("//")) {
                return true;
            }
        }
        if (item.mediaKey != null && !item.mediaKey.trim().isEmpty()) {
            String k = item.mediaKey.trim();
            if (!k.startsWith("local:") && !k.startsWith("/") && !k.startsWith("file:") && !k.equals(item.dedupKey)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isLockedFolderBackupEnabled(Context context, int accountId) {
        if (context == null) return false;
        try {
            SharedPreferences backupSp = context.getSharedPreferences("photos.backup.backup_prefs", Context.MODE_PRIVATE);
            if (backupSp != null) {
                if (backupSp.getBoolean("photos.backup.back_up_mars", false)) {
                    return true;
                }
                int backupAccountId = backupSp.getInt("backup_prefs_account_id", -1);
                if (backupAccountId != -1 && (accountId < 0 || backupAccountId == accountId)) {
                    if (backupSp.getBoolean("photos.backup.back_up_mars", false)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}

        // Fallback: Check if remote_locked_media has records in gphotos<accountId>.db
        if (accountId >= 0) {
            try (SQLiteDatabase db = openAccountDb(context, accountId, true)) {
                if (db != null && hasTable(db, "remote_locked_media")) {
                    long count = DatabaseUtils.queryNumEntries(db, "remote_locked_media");
                    if (count > 0) return true;
                }
            } catch (Throwable ignored) {}
        }

        return false;
    }

    public static boolean launchMarsUnlockIntent(Context context, int accountId) {
        if (context == null) return false;
        try {
            // Use split literal to prevent GmsCoreSupport bytecode renamer from rewriting official class paths
            String basePhotosPkg = "com.google." + "android.apps.photos";
            ClassLoader cl = context.getClassLoader();
            String marsGridName = basePhotosPkg + ".mars.grid.MarsGridActivity";
            Class<?> marsGridClass = ReflectionCache.loadClassOrNull(cl, marsGridName);
            if (marsGridClass == null) {
                marsGridClass = ReflectionCache.findClass(marsGridName);
            }

            Intent gridIntent = new Intent(context, marsGridClass);
            gridIntent.putExtra("account_id", accountId);
            gridIntent.putExtra("is_mars_screen", true);
            if (!(context instanceof Activity)) {
                gridIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }

            Intent targetIntent;
            try {
                String reauthName = basePhotosPkg + ".mars.auth.MarsReauthActivity";
                Class<?> reauthClass = ReflectionCache.loadClassOrNull(cl, reauthName);
                if (reauthClass == null) {
                    reauthClass = ReflectionCache.findClass(reauthName);
                }
                Intent reauthIntent = new Intent(context, reauthClass);
                reauthIntent.putExtra("account_id", accountId);
                reauthIntent.putExtra("pass_through_intent", gridIntent);
                if (!(context instanceof Activity)) {
                    reauthIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                }
                targetIntent = reauthIntent;
            } catch (Throwable tReauth) {
                Logger.printInfo(() -> "MarsReauth fallback directly to MarsGridActivity: " + tReauth.getMessage());
                targetIntent = gridIntent;
            }

            final Intent launchIntent = targetIntent;
            if (context instanceof Activity) {
                ((Activity) context).runOnUiThread(() -> {
                    try {
                        context.startActivity(launchIntent);
                    } catch (Throwable t) {
                        Logger.printException(() -> "Error starting Mars activity on UI thread", t);
                    }
                });
            } else {
                context.startActivity(launchIntent);
            }
            return true;
        } catch (Throwable t) {
            Logger.printException(() -> "Failed to launch Locked Folder authentication", t);
            return false;
        }
    }

    private static Object createLocalId(String key) {
        if (key == null || key.isEmpty()) return null;
        Object resolved = resolveMediaKey(key);
        if (resolved != null) return resolved;
        for (String cName : ToolkitBindings.candidates(
                ToolkitBindings.getLocalIdClass(), "ajzv", "ahnr", "ahnl", "aijl")) {
            try {
                Class<?> clazz = ReflectionCache.findClassOrNull(cName);
                Method m = ReflectionCache.getMethodOrNull(clazz, "a", String.class);
                if (m != null) {
                    Object res = m.invoke(null, key);
                    if (res != null) return res;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static Object getEmptyFeatureSet() {
        String[] candidates = new String[]{"yxd", "wrr"};
        for (String cName : candidates) {
            try {
                Class<?> clazz = ReflectionCache.findClassOrNull(cName);
                Field f = ReflectionCache.getFieldOrNull(clazz, "a");
                if (f != null) {
                    Object res = f.get(null);
                    if (res != null) return res;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static Object createAlbumCollection(Context context, int accountId, String albumMediaKey) {
        if (albumMediaKey == null || albumMediaKey.isEmpty()) return null;
        long envelopeId = 0L;
        long collectionId = 0L;
        try (SQLiteDatabase db = openAccountDb(context, accountId, true)) {
            if (db != null) {
                if (hasTable(db, "envelopes")) {
                    envelopeId = queryFirstLong(db, "SELECT _id FROM envelopes WHERE media_key = ? LIMIT 1",
                            new String[]{albumMediaKey}, 0L);
                }
                if (hasTable(db, "collections")) {
                    collectionId = queryFirstLong(db, "SELECT _id FROM collections WHERE collection_media_key = ? LIMIT 1",
                            new String[]{albumMediaKey}, 0L);
                }
            }
        } catch (Throwable ignored) {}

        Object localId = createLocalId(albumMediaKey);
        Object emptyFeatures = getEmptyFeatureSet();

        // 1. Try qcs(int accountId, LocalId localId, FeatureSet features) [Google Photos 7.97]
        if (localId != null && emptyFeatures != null) {
            try {
                Class<?> qcsClass = ReflectionCache.findClassOrNull("qcs");
                Constructor<?> ctor = ReflectionCache.getConstructorOrNull(
                        qcsClass, int.class, localId.getClass(), emptyFeatures.getClass());
                if (ctor != null) {
                    Object res = ctor.newInstance(accountId, localId, emptyFeatures);
                    if (res != null) return res;
                }
            } catch (Throwable ignored) {}
        }

        // 2. Try bjld(int accountId, long albumId, LocalId localId, FeatureSet features) [Google Photos 7.97 collections]
        if (localId != null && emptyFeatures != null && collectionId != 0L) {
            try {
                Class<?> bjldClass = ReflectionCache.findClassOrNull("bjld");
                Constructor<?> ctor = ReflectionCache.getConstructorOrNull(
                        bjldClass, int.class, long.class, localId.getClass(), emptyFeatures.getClass());
                if (ctor != null) {
                    Object res = ctor.newInstance(accountId, collectionId, localId, emptyFeatures);
                    if (res != null) return res;
                }
            } catch (Throwable ignored) {}
        }

        // 3. Shared album via bfqo(int, long, LocalId, FeatureSet) [Google Photos 7.96]
        if (envelopeId != 0L && localId != null && emptyFeatures != null) {
            try {
                Class<?> bfqoClass = ReflectionCache.findClassOrNull("bfqo");
                Constructor<?> ctor = ReflectionCache.getConstructorOrNull(
                        bfqoClass, int.class, long.class, localId.getClass(), emptyFeatures.getClass());
                if (ctor != null) {
                    Object res = ctor.newInstance(accountId, envelopeId, localId, emptyFeatures);
                    if (res != null) return res;
                }
            } catch (Throwable ignored) {}
        }

        // 4. Try dyu.x / dyu.w
        Class<?> dyuClass = ReflectionCache.findClassOrNull("dyu");
        if (dyuClass != null) {
            try {
                Method xMethod = ReflectionCache.getMethodOrNull(dyuClass, "x", int.class, String.class);
                if (xMethod != null) {
                    Object res = xMethod.invoke(null, accountId, albumMediaKey);
                    if (res != null) return res;
                }
            } catch (Throwable ignored) {}

            try {
                Method wMethod = ReflectionCache.getMethodOrNull(dyuClass, "w", int.class, String.class);
                if (wMethod != null) {
                    Object res = wMethod.invoke(null, accountId, albumMediaKey);
                    if (res != null) return res;
                }
            } catch (Throwable ignored) {}
        }

        return null;
    }

    private static List<?> loadAlbumMediaItems(Context context, int accountId, String albumMediaKey, List<MediaItem> items) {
        List<Object> matched = new ArrayList<>();
        if (context == null || albumMediaKey == null || albumMediaKey.isEmpty() || items == null || items.isEmpty()) return matched;
        try {
            Object collection = createAlbumCollection(context, accountId, albumMediaKey);
            if (collection != null) {
                List<?> allLoaded = loadMediaCollection(context, collection);
                matched.addAll(filterLoadedMediaByItems(allLoaded, items, false));
            }
        } catch (Throwable t) {
            SafeLog.w("morphe: StorageScanner", "loadAlbumMediaItems error: " + t.getMessage());
        }
        return matched;
    }

    private static boolean executeOnlineRemoveFromAlbumTask(Context context, int accountId, String albumMediaKey, List<MediaItem> items) {
        if (context == null || albumMediaKey == null || albumMediaKey.isEmpty() || items == null || items.isEmpty()) return false;
        SafeLog.i("morphe: StorageScanner", "executeOnlineRemoveFromAlbumTask: starting for " + items.size() + " items from " + albumMediaKey);

        int chunkSize = 50;
        int totalChunks = (items.size() + chunkSize - 1) / chunkSize;
        int successCount = 0;

        for (int i = 0; i < items.size(); i += chunkSize) {
            int chunkIndex = (i / chunkSize) + 1;
            List<MediaItem> chunk = items.subList(i, Math.min(i + chunkSize, items.size()));
            boolean chunkSuccess = false;

            try {
                List<?> coreItems = loadAlbumMediaItems(context, accountId, albumMediaKey, chunk);
                if (coreItems.isEmpty()) {
                    coreItems = loadCoreMediaItems(context, accountId, chunk);
                }
                if (!coreItems.isEmpty()) {
                    Object collection = createAlbumCollection(context, accountId, albumMediaKey);
                    Object task = null;

                    // Strategy 1: Static task factory via ToolkitBindings / PRIVATE_ALBUM_REMOVE_CLASSES
                    if (collection != null) {
                        for (String rClassCandidate : ToolkitBindings.candidates(
                                ToolkitBindings.getPrivateAlbumRemoveClass(),
                                ToolkitMappings.PRIVATE_ALBUM_REMOVE_CLASSES)) {
                            try {
                                Class<?> rClazz = ReflectionCache.findClassOrNull(rClassCandidate);
                                if (rClazz != null) {
                                    for (Method m : ReflectionCache.getMethods(rClazz)) {
                                        if (java.lang.reflect.Modifier.isStatic(m.getModifiers()) &&
                                            m.getParameterTypes().length == 3 &&
                                            m.getParameterTypes()[0] == int.class &&
                                            (m.getParameterTypes()[2] == List.class || m.getParameterTypes()[2] == Collection.class)) {
                                            task = m.invoke(null, accountId, collection, coreItems);
                                            if (task != null) {
                                                SafeLog.i("morphe: StorageScanner", "Created RemoveMediaFromPrivateAlbumTask via " + rClassCandidate + "." + m.getName() + ": " + task);
                                                break;
                                            }
                                        }
                                    }
                                    if (task != null) break;
                                }
                            } catch (Throwable tRemove) {
                                SafeLog.w("morphe: StorageScanner", rClassCandidate + " reflection failed: " + tRemove.getMessage());
                            }
                        }
                    }

                    // Try 3: Task worker orj / mom with rga.h
                    if (task == null) {
                        Object localId = createLocalId(albumMediaKey);
                        String[] workerCandidates = new String[]{"orj", "mom"};
                        for (String wName : workerCandidates) {
                            try {
                                Class<?> wClass = ReflectionCache.findClassOrNull(wName);
                                Constructor<?> wCtor = ReflectionCache.getConstructorOrNull(
                                        wClass, int.class, Object.class, Object.class, int.class);
                                if (wCtor == null) continue;
                                Object worker = (localId != null)
                                        ? wCtor.newInstance(accountId, localId, coreItems, 1)
                                        : (collection != null ? wCtor.newInstance(accountId, collection, coreItems, 0) : null);
                                if (worker != null) {
                                    Class<?> rgaClass = ReflectionCache.findClassOrNull("rga");
                                    if (rgaClass == null) continue;
                                    Object priority = null;
                                    String[] enumCandidates = new String[]{"bdft", "azlk"};
                                    for (String eName : enumCandidates) {
                                        Class<?> eClass = ReflectionCache.findClassOrNull(eName);
                                        Field ykField = ReflectionCache.getFieldOrNull(eClass, "yK");
                                        if (ykField != null) {
                                            try {
                                                priority = ykField.get(null);
                                                if (priority != null) break;
                                            } catch (Throwable ignored) {}
                                        }
                                    }
                                    for (Method m : ReflectionCache.getMethods(rgaClass)) {
                                        if ("h".equals(m.getName()) && m.getParameterTypes().length == 3) {
                                            Object qdpInst = m.invoke(null, "RemoveMediaFromPrivateAlbumTask", priority, worker);
                                            task = unwrapTaskFromQdp(qdpInst);
                                            SafeLog.i("morphe: StorageScanner", "Created RemoveMediaFromPrivateAlbumTask via " + wName + ": " + task);
                                            break;
                                        }
                                    }
                                    if (task != null) break;
                                }
                            } catch (Throwable ignored) {}
                        }
                    }

                    // Try 4: RemoveFromCollectionTask (Shared collections)
                    if (task == null && collection != null) {
                        try {
                            Class<?> taskClass = ReflectionCache.findClass("com.google.android.apps.photos.album.removefromalbum.RemoveFromCollectionTask");
                            Class<?> colClass = findFirstClass(java.util.Arrays.asList("camh", "bwpg"));
                            if (colClass != null) {
                                Constructor<?> ctor = ReflectionCache.getConstructor(taskClass, int.class, Collection.class, colClass);
                                task = ctor.newInstance(accountId, coreItems, collection);
                                SafeLog.i("morphe: StorageScanner", "Created RemoveFromCollectionTask: " + task);
                            }
                        } catch (Throwable tTask) {
                            SafeLog.w("morphe: StorageScanner", "RemoveFromCollectionTask reflection failed: " + tTask.getMessage());
                        }
                    }

                    if (task != null) {
                        Object res = runTaskSync(context, task);
                        if (res != null) {
                            try {
                                int statusCode = getTaskStatusCode(res);
                                SafeLog.i("morphe: StorageScanner", "Remove task chunk " + chunkIndex + " status: " + statusCode);
                                if (statusCode == 200) {
                                    chunkSuccess = true;
                                } else {
                                    Object exc = readFieldOrNull(res, "e");
                                    if (exc != null) {
                                        SafeLog.w("morphe: StorageScanner", "Remove task returned error status " + statusCode, (Throwable) exc);
                                    }
                                }
                            } catch (Throwable ignored) {
                                chunkSuccess = true;
                            }
                        }
                    }
                } else {
                    SafeLog.w("morphe: StorageScanner", "loadAlbumMediaItems returned 0 items for chunk " + chunkIndex);
                }
            } catch (Throwable t) {
                SafeLog.w("morphe: StorageScanner", "Error invoking Remove task chunk " + chunkIndex, t);
            }

            if (chunkSuccess) successCount++;
        }

        // Optimistic purge in local tables (remote_media, shared_media, item_collection_data) with WAL enabled
        int localDeletedRows = 0;
        try (SQLiteDatabase db = openAccountDb(context, accountId, false)) {
            if (db != null) {
                for (MediaItem it : items) {
                    String mKey = it.mediaKey != null && !it.mediaKey.isEmpty() ? it.mediaKey : it.dedupKey;
                    if (hasTable(db, "remote_media")) {
                        localDeletedRows += db.delete("remote_media", "(dedup_key = ? OR media_key = ?) AND collection_id = ?", new String[]{it.dedupKey, mKey, albumMediaKey});
                    }
                    if (hasTable(db, "shared_media")) {
                        localDeletedRows += db.delete("shared_media", "(dedup_key = ? OR media_key = ?) AND collection_id = ?", new String[]{it.dedupKey, mKey, albumMediaKey});
                    }
                    if (hasTable(db, "item_collection_data")) {
                        localDeletedRows += db.delete("item_collection_data", "(canonical_id = ? OR canonical_id = ? OR icd_id LIKE ? OR icd_id LIKE ?) AND collection_id = ?",
                                new String[]{mKey, it.dedupKey, "%" + mKey + "%", "%" + it.dedupKey + "%", albumMediaKey});
                    }
                }
                if (hasTable(db, "collections")) {
                    db.execSQL("UPDATE collections SET total_items = MAX(0, total_items - " + items.size() + ") WHERE collection_media_key = ?", new Object[]{albumMediaKey});
                }
                if (hasTable(db, "envelopes")) {
                    db.execSQL("UPDATE envelopes SET total_items = MAX(0, total_items - " + items.size() + ") WHERE media_key = ?", new Object[]{albumMediaKey});
                }
            }
        } catch (Throwable ignored) {}

        SafeLog.i("morphe: StorageScanner", "executeOnlineRemoveFromAlbumTask finished: " + successCount + "/" + totalChunks + " chunks successful, localDeletedRows=" + localDeletedRows);
        return successCount > 0 || localDeletedRows > 0;
    }

    private static final Pattern FILENAME_DATETIME_PATTERN = Pattern.compile(
            ".*?(20\\d{2}|19\\d{2})[-_]?([01]\\d)[-_]?([0-3]\\d)[_T -]?([0-2]\\d)[-_:.]?([0-5]\\d)[-_:.]?([0-5]\\d).*");
    private static final Pattern FILENAME_DATE_PATTERN = Pattern.compile(
            ".*?(20\\d{2}|19\\d{2})[-_]?([01]\\d)[-_]?([0-3]\\d).*");
    private static final Pattern FILENAME_EPOCH_MILLIS_PATTERN = Pattern.compile(
            ".*?(1[5-8]\\d{11})(?:\\D.*)?$");
    private static final Pattern FILENAME_EPOCH_SECONDS_PATTERN = Pattern.compile(
            ".*?(1[5-8]\\d{8})(?:\\D.*)?$");

    public static Long parseDateFromFilename(String filename) {
        if (filename == null || filename.trim().isEmpty()) return null;
        String baseName = new File(filename).getName();
        int dot = baseName.lastIndexOf('.');
        if (dot > 0) baseName = baseName.substring(0, dot);

        // Pattern 1: YYYYMMDD_HHMMSS or YYYYMMDD-HHMMSS or YYYYMMDDTHHMMSS
        Matcher m1 = FILENAME_DATETIME_PATTERN.matcher(baseName);
        if (m1.matches()) {
            try {
                int y = Integer.parseInt(m1.group(1));
                int mo = Integer.parseInt(m1.group(2));
                int d = Integer.parseInt(m1.group(3));
                int h = Integer.parseInt(m1.group(4));
                int mi = Integer.parseInt(m1.group(5));
                int s = Integer.parseInt(m1.group(6));
                if (mo >= 1 && mo <= 12 && d >= 1 && d <= 31 && h <= 23 && mi <= 59 && s <= 59) {
                    java.util.Calendar cal = java.util.Calendar.getInstance();
                    cal.set(y, mo - 1, d, h, mi, s);
                    cal.set(java.util.Calendar.MILLISECOND, 0);
                    return cal.getTimeInMillis();
                }
            } catch (Throwable ignored) {}
        }

        // Pattern 2: YYYYMMDD or YYYY-MM-DD or YYYY_MM_DD
        Matcher m2 = FILENAME_DATE_PATTERN.matcher(baseName);
        if (m2.matches()) {
            try {
                int y = Integer.parseInt(m2.group(1));
                int mo = Integer.parseInt(m2.group(2));
                int d = Integer.parseInt(m2.group(3));
                if (mo >= 1 && mo <= 12 && d >= 1 && d <= 31) {
                    java.util.Calendar cal = java.util.Calendar.getInstance();
                    cal.set(y, mo - 1, d, 12, 0, 0);
                    cal.set(java.util.Calendar.MILLISECOND, 0);
                    return cal.getTimeInMillis();
                }
            } catch (Throwable ignored) {}
        }

        // Pattern 3: Unix epoch timestamp in milliseconds (13 digits: 15xxxxxxxxxxx to 18xxxxxxxxxxx)
        Matcher m3 = FILENAME_EPOCH_MILLIS_PATTERN.matcher(baseName);
        if (m3.matches()) {
            try {
                long epochMillis = Long.parseLong(m3.group(1));
                if (epochMillis > 946684800000L && epochMillis < 2524608000000L) { // Year 2000 to 2050
                    return epochMillis;
                }
            } catch (Throwable ignored) {}
        }

        // Pattern 4: Unix epoch timestamp in seconds (10 digits: 1500000000 to 1899999999)
        Matcher m4 = FILENAME_EPOCH_SECONDS_PATTERN.matcher(baseName);
        if (m4.matches()) {
            try {
                long epochSec = Long.parseLong(m4.group(1));
                long epochMillis = epochSec * 1000L;
                if (epochMillis > 946684800000L && epochMillis < 2524608000000L) {
                    return epochMillis;
                }
            } catch (Throwable ignored) {}
        }

        return null;
    }

    private static ActionResult executeSetDateFromFilename(Context context, AccountInfo account, List<MediaItem> items) {
        if (context == null || account == null || items == null || items.isEmpty()) {
            return new ActionResult(false, 0, "No items to process");
        }

        int updatedCount = 0;
        int skippedCount = 0;

        File dbFile = new File(account.dbPath);
        SQLiteDatabase db = null;
        try {
            if (dbFile.exists()) {
                db = openDatabaseWal(dbFile.getAbsolutePath(), false);
                db.beginTransaction();
            }

            Class<?> bwzeClass = ReflectionCache.findClassOrNull("bwze");
            Constructor<?> bwzeCtor = (bwzeClass != null) ? ReflectionCache.getConstructorOrNull(bwzeClass, long.class, long.class) : null;
            Class<?> ccrgClass = ReflectionCache.findClassOrNull("ccrg");
            Method copyOfMethod = (ccrgClass != null) ? ReflectionCache.getMethodOrNull(ccrgClass, "h", Collection.class) : null;
            Class<?> ajwaClass = ReflectionCache.findClassOrNull("ajwa");
            Constructor<?> ajwaCtor = (ajwaClass != null && bwzeClass != null && ccrgClass != null)
                    ? ReflectionCache.getConstructorOrNull(ajwaClass, int.class, ccrgClass, bwzeClass, bwzeClass, int.class) : null;
            Class<?> azlkClass = ReflectionCache.findClassOrNull("azlk");
            Field muField = (azlkClass != null) ? ReflectionCache.getDeclaredFieldOrNull(azlkClass, "mu") : null;
            Object azlkMu = null;
            try {
                if (muField != null) azlkMu = muField.get(null);
            } catch (Throwable ignored) {}
            Class<?> rgaClass = ReflectionCache.findClassOrNull("rga");
            Class<?> azllClass = ReflectionCache.findClassOrNull("azll");
            Class<?> qdoClass = ReflectionCache.findClassOrNull("qdo");
            Method gMethod = (rgaClass != null && azllClass != null && qdoClass != null)
                    ? ReflectionCache.getMethodOrNull(rgaClass, "g", String.class, azllClass, qdoClass) : null;

            for (MediaItem item : items) {
                Long parsedDate = parseDateFromFilename(item.filename);
                if (parsedDate == null) {
                    skippedCount++;
                    continue;
                }

                long oldUtc = item.captureTimestamp > 0 ? item.captureTimestamp : System.currentTimeMillis();
                long newUtc = parsedDate;

                // 1. Dispatch EditDateTimeTask
                try {
                    List<?> coreItems = loadCoreMediaItems(context, account.accountId, Collections.singletonList(item));
                    if (!coreItems.isEmpty() && bwzeCtor != null && copyOfMethod != null && ajwaCtor != null && gMethod != null) {
                        Object oldBwze = bwzeCtor.newInstance(oldUtc, 0L);
                        Object newBwze = bwzeCtor.newInstance(newUtc, 0L);
                        Object immutableList = copyOfMethod.invoke(null, coreItems);
                        Object ajwaInstance = ajwaCtor.newInstance(account.accountId, immutableList, oldBwze, newBwze, 1);
                        Object qdp = gMethod.invoke(null, "com.google.android.photos.mediadetails.datetime.EditDateTimeTask", azlkMu, ajwaInstance);
                        Object task = unwrapTaskFromQdp(qdp);
                        if (task != null) {
                            runTaskSync(context, task);
                        }
                    }
                } catch (Throwable tTask) {
                    SafeLog.w("morphe: StorageScanner", "EditDateTimeTask error for " + "[MEDIA]", tTask);
                }

                // 2. Local database update
                if (db != null) {
                    try {
                        long tzOffset = java.util.TimeZone.getDefault().getOffset(newUtc);
                        ContentValues cv = new ContentValues();
                        cv.put("capture_timestamp", newUtc);
                        cv.put("utc_timestamp", newUtc);
                        cv.put("timezone_offset", tzOffset);
                        db.update("remote_media", cv, "dedup_key = ?", new String[]{item.dedupKey});
                        if (hasTable(db, "media")) db.update("media", cv, "dedup_key = ?", new String[]{item.dedupKey});
                        if (hasTable(db, "local_media")) db.update("local_media", cv, "dedup_key = ?", new String[]{item.dedupKey});
                    } catch (Throwable tDb) {
                        SafeLog.w("morphe: StorageScanner", "Local db date update error for " + "[MEDIA]", tDb);
                    }
                }

                updatedCount++;
            }

            if (db != null) {
                db.setTransactionSuccessful();
            }
        } finally {
            if (db != null) {
                try { db.endTransaction(); } catch (Throwable ignored) {}
                closeQuietly(db);
            }
        }

        triggerOnlineSync(context, account.accountId);
        notifyUiChanges(context, account.accountId);

        if (updatedCount == 0 && skippedCount > 0) {
            return new ActionResult(false, 0, "No parseable timestamps found in filenames (" + skippedCount + " skipped)");
        }
        return new ActionResult(true, updatedCount, "Successfully updated dates for " + updatedCount + " items" + (skippedCount > 0 ? " (" + skippedCount + " skipped)" : ""));
    }

    private static void triggerOnlineSync(Context context, int accountId) {
        if (context == null) return;
        try {
            Class<?> syncTaskClass = ReflectionCache.findClass("com.google.android.apps.photos.metasync.actionqueue.block.SyncActionQueueBlock$SyncBackgroundTask");
            Constructor<?> syncCtor = ReflectionCache.getConstructor(syncTaskClass, int.class);
            Object syncTask = syncCtor.newInstance(accountId);
            try {
                runTaskSync(context, syncTask);
                Logger.printInfo(() -> "Successfully executed SyncActionQueueBlock synchronously for account " + accountId);
            } catch (Throwable tSync) {
                runTaskAsync(context, syncTask);
                Logger.printInfo(() -> "Scheduled SyncActionQueueBlock asynchronously for account " + accountId);
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Could not run SyncActionQueueBlock", t);
        }

        try {
            Class<?> userMediaSyncTaskClass = ReflectionCache.findClass("com.google.android.apps.photos.assistant.remote.provider.PerformSyncUserMediaBackgroundTask");
            Constructor<?> userMediaCtor = ReflectionCache.getConstructor(userMediaSyncTaskClass, int.class);
            Object userMediaTask = userMediaCtor.newInstance(accountId);
            runTaskAsync(context, userMediaTask);
            Logger.printInfo(() -> "Scheduled PerformSyncUserMediaBackgroundTask for account " + accountId);
        } catch (Throwable t) {
            try {
                Class<?> deltaSyncClass = ReflectionCache.findClass("com.google.android.apps.photos.metasync.fetcher.PerformDeltaSyncBackgroundTask");
                Constructor<?> deltaCtor = ReflectionCache.getConstructor(deltaSyncClass, int.class);
                Object deltaTask = deltaCtor.newInstance(accountId);
                runTaskAsync(context, deltaTask);
                Logger.printInfo(() -> "Scheduled PerformDeltaSyncBackgroundTask for account " + accountId);
            } catch (Throwable ignored) {}
        }
    }

    private static void notifyUiChanges(Context context, int accountId) {
        if (context == null) return;
        try {
            Class<?> bbphClass = ReflectionCache.findClass("bbph");
            Constructor<?> ctor = ReflectionCache.getConstructor(bbphClass, Context.class);
            Object monitor = ctor.newInstance(context);
            ReflectionCache.getMethod(bbphClass, "c", int.class).invoke(monitor, accountId);
            ReflectionCache.getMethod(bbphClass, "d", int.class).invoke(monitor, accountId);
            SafeLog.i("morphe: StorageScanner", "Notified bbph UI monitor for account " + accountId);
        } catch (Throwable t) {
            SafeLog.w("morphe: StorageScanner", "Error in bbph UI notification: " + t.getMessage());
        }

        // Notify Google Photos native MediaMonitor to reload photo feeds and archive screens
        try {
            Class<?> bybjClass = ReflectionCache.findClass("bybj");
            Constructor<?> bybjCtor = ReflectionCache.getConstructor(bybjClass, Context.class);
            Object bybjInst = bybjCtor.newInstance(context);
            ReflectionCache.getMethod(bybjClass, "a").invoke(bybjInst);
            SafeLog.i("morphe: StorageScanner", "Notified bybj MediaMonitor for account " + accountId);
        } catch (Throwable t) {
            SafeLog.w("morphe: StorageScanner", "Error in bybj MediaMonitor: " + t.getMessage());
        }

        try {
            Intent fireAlarm = new Intent("com.google.android.libraries.social.mediamonitor.FIRE_ALARM");
            fireAlarm.setPackage(context.getPackageName());
            context.sendBroadcast(fireAlarm);
        } catch (Throwable ignored) {}

        try {
            ContentResolver cr = context.getContentResolver();
            cr.notifyChange(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, null);
            cr.notifyChange(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, null);

            String pkg = context.getPackageName();
            String[] authorities = new String[]{
                pkg + ".contentprovider",
                "com.google.android.apps.photos.contentprovider",
                "GPhotos"
            };
            for (String auth : authorities) {
                try {
                    cr.notifyChange(Uri.parse("content://" + auth + "/media"), null);
                    cr.notifyChange(Uri.parse("content://" + auth + "/all_media"), null);
                    cr.notifyChange(Uri.parse("content://" + auth + "/remote_media"), null);
                    cr.notifyChange(Uri.parse("content://" + auth + "/archive"), null);
                    cr.notifyChange(Uri.parse("content://" + auth + "/trash"), null);
                    cr.notifyChange(Uri.parse("content://" + auth + "/collections"), null);
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}

        try {
            app.morphe.extension.shared.patches.PhotosTimelineFilter.clearGridCache(context);
        } catch (Throwable ignored) {}
    }

    private static boolean hasAnyLocalFilePath(AccountInfo account, List<MediaItem> items) {
        if (account == null || items == null) return false;
        for (MediaItem it : items) {
            if (it != null && resolveLocalFilePath(account, it.dedupKey) != null) {
                return true;
            }
        }
        return false;
    }

    private static void applyLocalArchiveState(SQLiteDatabase db, List<MediaItem> items, boolean archive) {
        int archVal = archive ? 1 : 0;
        boolean hasRemoteArchiveOrigin = hasColumn(db, "remote_media", "last_archive_origin");
        boolean hasMediaTable = hasTable(db, "media");
        boolean hasMediaArchiveOrigin = hasMediaTable && hasColumn(db, "media", "last_archive_origin");
        boolean hasLocalTable = hasTable(db, "local_media");
        boolean hasLocalArchiveOrigin = hasLocalTable && hasColumn(db, "local_media", "last_archive_origin");
        boolean hasRemoteMediaKey = hasColumn(db, "remote_media", "media_key");
        boolean hasRemoteRemoteMediaKey = hasColumn(db, "remote_media", "remote_media_key");
        boolean hasRemoteState = hasColumn(db, "remote_media", "state");
        boolean hasMediaCanonical = hasMediaTable && hasColumn(db, "media", "canonical_media_key");
        boolean hasLocalState = hasLocalTable && hasColumn(db, "local_media", "state");
        boolean hasLocalDesiredState = hasLocalTable && hasColumn(db, "local_media", "desired_state");

        for (MediaItem it : items) {
            SqlWhere remoteWhere = buildRemoteKeyWhere(it.dedupKey, it.mediaKey, hasRemoteMediaKey, hasRemoteRemoteMediaKey);
            if (remoteWhere == null) continue;

            ContentValues cv = new ContentValues();
            cv.put("is_archived", archVal);
            cv.put("trash_timestamp", 0);
            if (hasRemoteArchiveOrigin) cv.put("last_archive_origin", archVal);
            if (hasRemoteState) cv.put("state", 0);
            db.update("remote_media", cv, remoteWhere.clause, remoteWhere.args);

            if (hasMediaTable) {
                ContentValues mCv = new ContentValues();
                mCv.put("is_archived", archVal);
                mCv.put("trash_timestamp", 0);
                mCv.put("is_deleted", 0);
                if (hasMediaArchiveOrigin) mCv.put("last_archive_origin", archVal);
                SqlWhere mediaWhere = buildMediaTableKeyWhere(it.dedupKey, it.mediaKey, hasMediaCanonical);
                if (mediaWhere != null) {
                    db.update("media", mCv, mediaWhere.clause, mediaWhere.args);
                }
            }
            if (hasLocalTable && it.dedupKey != null && !it.dedupKey.isEmpty()) {
                ContentValues lCv = new ContentValues();
                lCv.put("is_archived", archVal);
                lCv.put("trash_timestamp", 0);
                if (hasLocalArchiveOrigin) lCv.put("last_archive_origin", archVal);
                if (hasLocalState) lCv.put("state", 0);
                if (hasLocalDesiredState) lCv.put("desired_state", 0);
                db.update("local_media", lCv, "dedup_key = ?", new String[]{it.dedupKey});
            }
        }

        ensureArchiveSyncTriggers(db);
        if (hasTable(db, "remote_media") && hasMediaTable && hasTable(db, "collections")) {
            if (archive) {
                db.execSQL("UPDATE remote_media SET is_archived = 1 WHERE is_archived = 0 AND dedup_key IN (SELECT dedup_key FROM remote_media WHERE is_archived = 1 AND collection_id NOT IN (SELECT collection_media_key FROM collections));");
                db.execSQL("UPDATE media SET is_archived = 1 WHERE (is_archived IS NULL OR is_archived = 0) AND dedup_key IN (SELECT dedup_key FROM remote_media WHERE is_archived = 1 AND collection_id NOT IN (SELECT collection_media_key FROM collections));");
            } else {
                db.execSQL("UPDATE remote_media SET is_archived = 0 WHERE is_archived = 1 AND dedup_key IN (SELECT dedup_key FROM remote_media WHERE is_archived = 0 AND collection_id NOT IN (SELECT collection_media_key FROM collections));");
                db.execSQL("UPDATE media SET is_archived = 0 WHERE is_archived = 1 AND dedup_key IN (SELECT dedup_key FROM remote_media WHERE is_archived = 0 AND collection_id NOT IN (SELECT collection_media_key FROM collections));");
            }
        }
    }

    private static void applyLocalFavoriteState(SQLiteDatabase db, List<MediaItem> items, boolean favorite) {
        int favVal = favorite ? 1 : 0;
        boolean hasRemoteMediaKey = hasColumn(db, "remote_media", "media_key");
        boolean hasRemoteRemoteMediaKey = hasColumn(db, "remote_media", "remote_media_key");
        boolean hasMediaTable = hasTable(db, "media");
        boolean hasMediaCanonical = hasMediaTable && hasColumn(db, "media", "canonical_media_key");
        boolean hasLocalTable = hasTable(db, "local_media");

        for (MediaItem it : items) {
            ContentValues cv = new ContentValues();
            cv.put("is_favorite", favVal);

            SqlWhere remoteWhere = buildRemoteKeyWhere(it.dedupKey, it.mediaKey, hasRemoteMediaKey, hasRemoteRemoteMediaKey);
            if (remoteWhere != null) {
                db.update("remote_media", cv, remoteWhere.clause, remoteWhere.args);
            }

            if (hasMediaTable) {
                SqlWhere mediaWhere = buildMediaTableKeyWhere(it.dedupKey, it.mediaKey, hasMediaCanonical);
                if (mediaWhere != null) {
                    db.update("media", cv, mediaWhere.clause, mediaWhere.args);
                }
            }
            if (hasLocalTable && it.dedupKey != null && !it.dedupKey.isEmpty()) {
                db.update("local_media", cv, "dedup_key = ?", new String[]{it.dedupKey});
            }
        }
    }

    public static ActionResult executeDatabaseAction(Context context, AccountInfo account, String actionId, List<MediaItem> items, String param) {
        if (account == null) return new ActionResult(false, 0, "No account selected");
        if ((items == null || items.isEmpty()) && !("toTrash".equals(actionId) && param != null && !param.trim().isEmpty())) {
            return new ActionResult(false, 0, "No items selected");
        }

        // Native Cloud Album handling (runs via Google Photos TaskRunner and syncs to cloud)
        if ("toNewAlbum".equals(actionId)) {
            String newAlbumName = param != null && !param.trim().isEmpty() ? param.trim() : "New Album";
            List<String> mediaKeys = resolveRemoteMediaKeys(account, items);
            int[] outAdded = new int[1];
            String cloudAlbumKey = createNativeCloudAlbum(context, account.accountId, newAlbumName, mediaKeys, outAdded);
            if (cloudAlbumKey == null) {
                return new ActionResult(false, 0, "Failed to create cloud album on Google Photos servers. Please check your internet connection.");
            }
            int count = outAdded[0];
            if (mediaKeys.isEmpty() && items != null && !items.isEmpty()) {
                return new ActionResult(true, count, "Created album '" + newAlbumName + "'. Note: Selected local item(s) must be backed up to cloud before adding to album.");
            }
            return new ActionResult(true, count, "Successfully created album '" + newAlbumName + "' with " + count + " items");
        }

        if ("toExistingAlbum".equals(actionId)) {
            if (param == null || param.trim().isEmpty()) {
                return new ActionResult(false, 0, "No album selected");
            }
            String existingColKey = param.trim();
            List<String> mediaKeys = resolveRemoteMediaKeys(account, items);
            if (mediaKeys.isEmpty()) {
                return new ActionResult(false, 0, "None of the selected items are backed up to cloud yet. Google Photos albums require backed-up photos.");
            }
            int added = addMediaToCloudAlbum(context, account.accountId, existingColKey, mediaKeys);
            if (added <= 0) {
                return new ActionResult(false, 0, "Failed to add items to cloud album on Google Photos servers.");
            }
            return new ActionResult(true, added, "Successfully added " + added + " items to album");
        }

        if ("lock".equals(actionId)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()
                    && hasAnyLocalFilePath(account, items)) {
                try {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                    intent.setData(Uri.parse("package:" + context.getPackageName()));
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(intent);
                    return new ActionResult(false, 0, "All files access is required to move local camera media to Locked Folder. Please allow access in Settings.");
                } catch (Throwable tSettings) {
                    try {
                        Intent intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        context.startActivity(intent);
                        return new ActionResult(false, 0, "All files access is required to move local camera media to Locked Folder. Please allow access in Settings.");
                    } catch (Throwable ignored) {}
                }
            }

            boolean dispatched = executeOnlineMarsMoveTask(context, account.accountId, items);
            Logger.printInfo(() -> "executeOnlineMarsMoveTask result: " + dispatched);
            triggerOnlineSync(context, account.accountId);
            notifyUiChanges(context, account.accountId);
            int count = (items != null) ? items.size() : 0;
            return new ActionResult(dispatched, count, dispatched ? "Successfully moved " + count + " items to Locked Folder" : "Failed to move items to Locked Folder");
        }

        if ("unLock".equals(actionId)) {
            java.util.function.Consumer<String> cb = sActionProgressCallback;
            if (cb != null) {
                cb.accept("Unlocking " + ((items != null) ? items.size() : 0) + " items from Locked Folder...");
            }
            boolean ok = executeOnlineMarsRemoveTask(context, account.accountId, items);
            Logger.printInfo(() -> "executeOnlineMarsRemoveTask result: " + ok);
            triggerOnlineSync(context, account.accountId);
            notifyUiChanges(context, account.accountId);
            int count = (items != null) ? items.size() : 0;
            return new ActionResult(ok, count, ok
                    ? "Successfully moved " + count + " items out of Locked Folder to Cloud Library"
                    : "Failed to unlock items from Locked Folder");
        }

        if ("removeFromAlbum".equals(actionId)) {
            List<String> albumKeys = parseCommaDelimitedKeys(param);
            if (albumKeys.isEmpty()) {
                return new ActionResult(false, 0, "No album specified to remove items from");
            }
            boolean dispatched = false;
            for (String key : albumKeys) {
                if (executeOnlineRemoveFromAlbumTask(context, account.accountId, key, items)) {
                    dispatched = true;
                }
            }
            final boolean finalDispatched = dispatched;
            Logger.printInfo(() -> "executeOnlineRemoveFromAlbumTask result: " + finalDispatched);
            triggerOnlineSync(context, account.accountId);
            notifyUiChanges(context, account.accountId);
            int count = (items != null) ? items.size() : 0;
            return new ActionResult(dispatched, count, dispatched ? "Successfully removed " + count + " items from album" : "Failed to remove items from album");
        }

        if ("setDateFromFilename".equals(actionId)) {
            ActionResult res = executeSetDateFromFilename(context, account, items);
            triggerOnlineSync(context, account.accountId);
            notifyUiChanges(context, account.accountId);
            return res;
        }

        if ("toTrash".equals(actionId)) {
            boolean hasCloudItems = items != null && !items.isEmpty()
                    && !resolveRemoteMediaKeys(context, account.accountId, items).isEmpty();
            // 1. Invoke official Google Photos MoveToTrashActionWrapper synchronously FIRST
            boolean dispatchedOnlineTrash = executeOnlineTrashTask(context, account.accountId, items);
            Logger.printInfo(() -> "Executed official online trash task: " + dispatchedOnlineTrash + " (hasCloudItems=" + hasCloudItems + ")");

            if (!dispatchedOnlineTrash && hasSharedOnlyItems(account.dbPath, items)) {
                return new ActionResult(false, 0,
                        "Cannot move shared/conversation items to Trash: items not saved to your library must be cleared by leaving the conversation or using Remove from Album on a shared album.");
            }
            if (hasCloudItems && !dispatchedOnlineTrash) {
                return new ActionResult(false, 0,
                        "Cloud trash failed: Google Photos rejected or could not dispatch the server trash action. No local changes were made.");
            }


            // 2. Invoke official Google Photos DeleteSharedCollectionTask / mne synchronously SECOND while envelopes/collections are intact
            int deletedAlbums = 0;
            for (String key : parseCommaDelimitedKeys(param)) {
                boolean albSuccess = deleteCloudAlbum(context, account.accountId, key);
                Logger.printInfo(() -> "deleteCloudAlbum(" + key + ") result: " + albSuccess);
                deletedAlbums++;
            }

            // 3. Optimistic local database update on media, remote_media, local_media
            if (items != null && !items.isEmpty()) {
                File dbFile = new File(account.dbPath);
                if (dbFile.exists()) {
                    SQLiteDatabase localDb = null;
                    try {
                        localDb = openDatabaseWal(dbFile.getAbsolutePath(), false);
                        localDb.beginTransaction();
                        long now = System.currentTimeMillis();
                        for (MediaItem it : items) {
                            ContentValues cv = new ContentValues();
                            cv.put("trash_timestamp", now);
                            if (hasColumn(localDb, "remote_media", "state")) cv.put("state", 2);
                            cv.put("is_archived", 0);
                            localDb.update("remote_media", cv, "dedup_key = ?", new String[]{it.dedupKey});
                            if (hasTable(localDb, "media")) {
                                ContentValues mCv = new ContentValues();
                                mCv.put("trash_timestamp", now);
                                mCv.put("is_deleted", 1);
                                mCv.put("is_archived", 0);
                                localDb.update("media", mCv, "dedup_key = ?", new String[]{it.dedupKey});
                            }
                            // Do not modify local_media.trash_timestamp directly: local disk files must only be
                            // trashed via Android MediaStore, otherwise Google Photos app restore will conflict with OS MediaStore.
                        }
                        localDb.setTransactionSuccessful();
                        localDb.endTransaction();
                    } catch (Throwable tLocal) {
                        Logger.printException(() -> "Error in local trash update", tLocal);
                    } finally {
                        closeQuietly(localDb);
                    }
                }
            }

            // 4. Trigger MetaSync & ActionQueue sync to flush to Google Photos servers
            triggerOnlineSync(context, account.accountId);
            notifyUiChanges(context, account.accountId);

            int count = (items != null) ? items.size() : 0;
            if (deletedAlbums > 0) {
                return new ActionResult(true, count, "Moved " + count + " items to Trash & deleted " + deletedAlbums + " album(s)");
            }
            return new ActionResult(true, count, "Successfully moved " + count + " items to Trash");
        }

        File dbFile = new File(account.dbPath);
        if (!dbFile.exists()) return new ActionResult(false, 0, "Database file not found");

        int count = (items != null) ? items.size() : 0;
        long now = System.currentTimeMillis();

        boolean hasCloudItems = items != null && !items.isEmpty()
                && !resolveRemoteMediaKeys(context, account.accountId, items).isEmpty();

        // Dispatch online RPC tasks first, before opening a local database transaction,
        // so background/worker tasks and archive service do not experience SQLite lock contention.
        if ("restoreTrash".equals(actionId)) {
            boolean dispatchedOnlineRestore = executeOnlineRestoreTask(context, account.accountId, items);
            Logger.printInfo(() -> "Dispatched official online restore task: " + dispatchedOnlineRestore);
            if (!dispatchedOnlineRestore) {
                return new ActionResult(false, 0, "Cloud restore failed: unable to resolve trash items from Google Photos servers");
            }
        } else if ("toArchive".equals(actionId)) {
            boolean dispatchedOnlineArchive = executeOnlineArchiveTask(context, account.accountId, items, true);
            Logger.printInfo(() -> "Dispatched official online archive task: " + dispatchedOnlineArchive);
            if (hasCloudItems && !dispatchedOnlineArchive) {
                return new ActionResult(false, 0,
                        "Cloud archive failed: unable to sync archive state to Google Photos servers. No local changes were made.");
            }
        } else if ("unArchive".equals(actionId)) {
            boolean dispatchedOnlineUnarchive = executeOnlineArchiveTask(context, account.accountId, items, false);
            Logger.printInfo(() -> "Dispatched official online unarchive task: " + dispatchedOnlineUnarchive);
            if (hasCloudItems && !dispatchedOnlineUnarchive) {
                return new ActionResult(false, 0,
                        "Cloud unarchive failed: unable to sync unarchive state to Google Photos servers. No local changes were made.");
            }
        } else if ("toFavorite".equals(actionId)) {
            boolean dispatchedOnlineFav = executeOnlineFavoriteTask(context, account.accountId, items, true);
            Logger.printInfo(() -> "Dispatched official online favorite task: " + dispatchedOnlineFav);
            if (hasCloudItems && !dispatchedOnlineFav) {
                return new ActionResult(false, 0,
                        "Cloud favorite failed: unable to sync favorite state to Google Photos servers. No local changes were made.");
            }
        } else if ("unFavorite".equals(actionId)) {
            boolean dispatchedOnlineUnfav = executeOnlineFavoriteTask(context, account.accountId, items, false);
            Logger.printInfo(() -> "Dispatched official online unfavorite task: " + dispatchedOnlineUnfav);
            if (hasCloudItems && !dispatchedOnlineUnfav) {
                return new ActionResult(false, 0,
                        "Cloud unfavorite failed: unable to sync favorite state to Google Photos servers. No local changes were made.");
            }
        }

        SQLiteDatabase db = null;
        try {
            db = openDatabaseWal(dbFile.getAbsolutePath(), false);
            db.beginTransaction();

            String successMessage;
            switch (actionId) {
                case "restoreTrash":
                    for (MediaItem it : items) {
                        ContentValues cv = new ContentValues();
                        cv.put("trash_timestamp", 0);
                        if (hasColumn(db, "remote_media", "state")) cv.put("state", 0);
                        db.update("remote_media", cv, "dedup_key = ?", new String[]{it.dedupKey});
                        if (hasTable(db, "media")) {
                            ContentValues mCv = new ContentValues();
                            mCv.put("trash_timestamp", 0);
                            mCv.put("is_deleted", 0);
                            db.update("media", mCv, "dedup_key = ?", new String[]{it.dedupKey});
                        }
                        if (hasTable(db, "local_media")) {
                            ContentValues lCv = new ContentValues();
                            lCv.put("trash_timestamp", 0);
                            if (hasColumn(db, "local_media", "state")) lCv.put("state", 0);
                            if (hasColumn(db, "local_media", "desired_state")) lCv.put("desired_state", 0);
                            db.update("local_media", lCv, "dedup_key = ?", new String[]{it.dedupKey});
                        }
                    }
                    successMessage = "Successfully restored " + count + " items from Trash";
                    break;

                case "toArchive":
                    applyLocalArchiveState(db, items, true);
                    successMessage = "Successfully archived " + count + " items";
                    break;

                case "unArchive":
                    applyLocalArchiveState(db, items, false);
                    successMessage = "Successfully un-archived " + count + " items";
                    break;

                case "toFavorite":
                    applyLocalFavoriteState(db, items, true);
                    successMessage = "Successfully added " + count + " items to favorites";
                    break;

                case "unFavorite":
                    applyLocalFavoriteState(db, items, false);
                    successMessage = "Successfully removed " + count + " items from favorites";
                    break;

                case "copyDescFromOther":
                    db.endTransaction();
                    return new ActionResult(false, 0, "Action 'copyDescFromOther' deprecated to prevent cloud desynchronization");

                default:
                    db.endTransaction();
                    return new ActionResult(false, 0, "Action " + actionId + " not supported directly");
            }

            db.setTransactionSuccessful();
            db.endTransaction();
            closeQuietly(db);
            db = null;

            triggerOnlineSync(context, account.accountId);
            notifyUiChanges(context, account.accountId);

            return new ActionResult(true, count, successMessage);
        } catch (Throwable t) {
            Logger.printException(() -> "Error executing database action " + actionId, t);
            if (db != null && db.inTransaction()) {
                try { db.endTransaction(); } catch (Throwable ignored) {}
            }
            return new ActionResult(false, 0, "Error: " + t.getMessage());
        } finally {
            closeQuietly(db);
        }
    }

    public static String exportToCsv(List<MediaItem> items) {
        return exportToCsv(items, false);
    }

    public static String exportToCsv(List<MediaItem> items, boolean full) {
        java.io.StringWriter sw = new java.io.StringWriter();
        try {
            exportToCsv(items, full, sw);
        } catch (java.io.IOException ignored) {}
        return sw.toString();
    }

    public static void exportToCsv(List<MediaItem> items, boolean full, java.io.Writer writer) throws java.io.IOException {
        writer.write(full ? "mediaKey,dedupKey,fileName,takenAt,width,height,durationMs,sizeBytes,takesUpSpace,spaceTakenBytes,isArchived,isFavorite,latitude,longitude,caption,thumbnailUrl\n" : "fileName,takenAt,width,height,durationMs,sizeBytes,isArchived,isFavorite\n");
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        sdf.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));

        for (MediaItem item : items) {
            if (!full) {
                writer.write(escapeCsv(item.filename) + "," + (item.captureTimestamp > 0 ? sdf.format(new Date(item.captureTimestamp)) : "") + ","
                    + item.width + "," + item.height + "," + item.duration + "," + item.sizeBytes + ","
                    + item.isArchived + "," + item.isFavorite + "\n");
                continue;
            }
            writer.write(escapeCsv(item.mediaKey) + ",");
            writer.write(escapeCsv(item.dedupKey) + ",");
            writer.write(escapeCsv(item.filename) + ",");
            writer.write((item.captureTimestamp > 0 ? sdf.format(new Date(item.captureTimestamp)) : "") + ",");
            writer.write(item.width + ",");
            writer.write(item.height + ",");
            writer.write(item.duration + ",");
            writer.write(item.sizeBytes + ",");
            writer.write((item.quotaBytes > 0 ? "true" : "false") + ",");
            writer.write(item.quotaBytes + ",");
            writer.write(item.isArchived + ",");
            writer.write(item.isFavorite + ",");
            writer.write(item.latitude + ",");
            writer.write(item.longitude + ",");
            writer.write(escapeCsv(item.caption) + ",");
            writer.write(escapeCsv(item.remoteUrl) + "\n");
        }
        writer.flush();
    }

    private static String escapeCsv(String val) {
        return app.morphe.extension.shared.requests.ExportSafety.csvCell(val);
    }

    private static final int MAX_SCHEMA_CACHE_ENTRIES = 512;
    private static final int MAX_PATTERN_CACHE_ENTRIES = 256;

    private static <K, V> Map<K, V> createBoundedLruMap(int maxEntries) {
        return Collections.synchronizedMap(new LinkedHashMap<K, V>(32, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > maxEntries;
            }
        });
    }

    private static final Map<String, Boolean> TABLE_EXISTS_CACHE = createBoundedLruMap(MAX_SCHEMA_CACHE_ENTRIES);
    private static final Map<String, Set<String>> TABLE_COLUMN_CACHE = createBoundedLruMap(MAX_SCHEMA_CACHE_ENTRIES);
    private static final Map<String, Pattern> PATTERN_CACHE = createBoundedLruMap(MAX_PATTERN_CACHE_ENTRIES);

    public static void clearSchemaCache() {
        TABLE_EXISTS_CACHE.clear();
        TABLE_COLUMN_CACHE.clear();
        PATTERN_CACHE.clear();
    }

    public static Pattern getCachedPattern(String regex) {
        if (regex == null || regex.isEmpty()) return null;
        Pattern cached = PATTERN_CACHE.get(regex);
        if (cached != null) return cached;
        try {
            Pattern compiled = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
            PATTERN_CACHE.put(regex, compiled);
            return compiled;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean hasTable(SQLiteDatabase db, String tableName) {
        if (db == null || tableName == null) return false;
        String key = db.getPath() + ":" + tableName.toLowerCase();
        Boolean cached = TABLE_EXISTS_CACHE.get(key);
        if (cached != null) return cached;

        try (Cursor c = db.rawQuery(
                "SELECT 1 FROM sqlite_master WHERE type IN ('table','view') AND name=?", new String[]{tableName})) {
            boolean exists = (c != null && c.moveToFirst());
            TABLE_EXISTS_CACHE.put(key, exists);
            return exists;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int getTableRowCount(SQLiteDatabase db, String tableName) {
        return queryFirstInt(db, "SELECT count(*) FROM " + tableName, null, 0);
    }

    private static boolean hasColumn(SQLiteDatabase db, String table, String col) {
        if (db == null || table == null || col == null) return false;
        String key = db.getPath() + ":" + table.toLowerCase();
        Set<String> columns = TABLE_COLUMN_CACHE.get(key);
        if (columns == null) {
            columns = new HashSet<>();
            try (Cursor c = db.rawQuery("PRAGMA table_info(" + table + ")", null)) {
                while (c != null && c.moveToNext()) {
                    String colName = c.getString(1);
                    if (colName != null) {
                        columns.add(colName.toLowerCase());
                    }
                }
            } catch (Throwable ignored) {}
            TABLE_COLUMN_CACHE.put(key, columns);
        }
        return columns.contains(col.toLowerCase());
    }

    public static byte[] buildCollectionProtobuf(String colKey, String title, String albumId, String gaiaId) {
        try {
            ByteArrayOutputStream f1 = new ByteArrayOutputStream();
            writeStringField(f1, 1, colKey);

            ByteArrayOutputStream f2Inner = new ByteArrayOutputStream();
            writeStringField(f2Inner, 5, title);
            ByteArrayOutputStream f2 = new ByteArrayOutputStream();
            writeMsgField(f2, 2, f2Inner.toByteArray());

            ByteArrayOutputStream f4Sub = new ByteArrayOutputStream();
            if (albumId != null && !albumId.isEmpty()) {
                writeStringField(f4Sub, 3, albumId);
            }
            if (gaiaId != null && !gaiaId.isEmpty()) {
                writeStringField(f4Sub, 1, gaiaId);
            }
            ByteArrayOutputStream f4Inner = new ByteArrayOutputStream();
            writeStringField(f4Inner, 1, colKey);
            writeMsgField(f4Inner, 2, f4Sub.toByteArray());
            ByteArrayOutputStream f4 = new ByteArrayOutputStream();
            writeMsgField(f4, 4, f4Inner.toByteArray());

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(f1.toByteArray());
            out.write(f2.toByteArray());
            out.write(f4.toByteArray());
            return out.toByteArray();
        } catch (Throwable t) {
            return new byte[0];
        }
    }

    private static void writeVarint(OutputStream os, long val) throws IOException {
        while ((val & ~0x7FL) != 0) {
            os.write((int) ((val & 0x7F) | 0x80));
            val >>>= 7;
        }
        os.write((int) val);
    }

    private static void writeStringField(OutputStream os, int fieldNum, String s) throws IOException {
        if (s == null) return;
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        writeVarint(os, (fieldNum << 3) | 2);
        writeVarint(os, b.length);
        os.write(b);
    }

    private static void writeMsgField(OutputStream os, int fieldNum, byte[] body) throws IOException {
        if (body == null) return;
        writeVarint(os, (fieldNum << 3) | 2);
        writeVarint(os, body.length);
        os.write(body);
    }

    public static String resolveLocalFilePath(AccountInfo account, String dedupKey) {
        if (account == null || account.dbPath == null || dedupKey == null || dedupKey.isEmpty()) return null;
        File dbFile = new File(account.dbPath);
        if (!dbFile.exists()) return null;
        SQLiteDatabase db = null;
        try {
            db = openDatabaseWal(dbFile.getAbsolutePath(), true);
            if (hasTable(db, "local_media")) {
                String pathCol = resolveFirstExistingColumn(db, "local_media", "content_uri", "filepath", "_data", "file_path");
                if (pathCol != null) {
                    String p = queryFirstString(db, "SELECT " + pathCol + " FROM local_media WHERE dedup_key = ? LIMIT 1",
                            new String[]{dedupKey});
                    if (p != null && !p.isEmpty()) return p;
                }
            }
            if (hasTable(db, "synced_folder_media_metadata")) {
                String p = queryFirstString(db, "SELECT file_path FROM synced_folder_media_metadata WHERE dedup_key = ? LIMIT 1",
                        new String[]{dedupKey});
                if (p != null && !p.isEmpty()) return p;
            }
        } catch (Throwable ignored) {
        } finally {
            closeQuietly(db);
        }
        return null;
    }

    /**
     * Resolves a full-quality local original path or {@code content://} URI via:
     * 1) exact {@code local_media.dedup_key},
     * 2) {@code local_media} matching {@code filename} and {@code capture_timestamp} (±2s), or
     * 3) Android {@code MediaStore} matching {@code DISPLAY_NAME} and {@code datetaken} (±2s),
     * verifying byte size and pixel resolution before returning a candidate.
     */
    public static String resolveLocalOriginalPath(Context context, AccountInfo account, MediaItem item) {
        if (context == null || item == null) return null;

        // 1. Direct local_media dedup_key hit
        if (account != null && item.dedupKey != null && !item.dedupKey.isEmpty()) {
            String direct = resolveLocalFilePath(account, item.dedupKey);
            if (isVerifiedLocalSource(context, direct, item)) {
                return direct;
            }
        }

        // 2. Fallback match inside local_media by filename + capture_timestamp (±2s)
        if (account != null && account.dbPath != null && item.filename != null && !item.filename.isEmpty()) {
            File dbFile = new File(account.dbPath);
            if (dbFile.exists()) {
                SQLiteDatabase db = null;
                try {
                    db = openDatabaseWal(dbFile.getAbsolutePath(), true);
                    if (hasTable(db, "local_media")) {
                        String pathCol = resolveFirstExistingColumn(db, "local_media", "content_uri", "filepath", "_data", "file_path");
                        String tsCol = resolveFirstExistingColumn(db, "local_media", "capture_timestamp", "utc_timestamp");
                        if (pathCol != null && tsCol != null) {
                            String sizeExpr = hasColumn(db, "local_media", "size_bytes") ? "size_bytes" : "0";
                            String wExpr = hasColumn(db, "local_media", "width") ? "width" : "0";
                            String hExpr = hasColumn(db, "local_media", "height") ? "height" : "0";
                            String stateFilter = hasColumn(db, "local_media", "state")
                                    ? " AND (state IS NULL OR state = 0)" : "";
                            long itemMs = LocalOriginalStaging.normalizeEpochMs(item.captureTimestamp);
                            long minTs = itemMs > LocalOriginalStaging.CAPTURE_TOLERANCE_MS
                                    ? itemMs - LocalOriginalStaging.CAPTURE_TOLERANCE_MS : 0L;
                            long maxTs = itemMs > 0L
                                    ? itemMs + LocalOriginalStaging.CAPTURE_TOLERANCE_MS : Long.MAX_VALUE;
                            boolean hasFn = hasColumn(db, "local_media", "filename");
                            String sql = "SELECT " + pathCol + ", " + tsCol + ", " + sizeExpr + ", " + wExpr + ", " + hExpr
                                    + " FROM local_media WHERE "
                                    + (hasFn ? "filename = ? AND " : "")
                                    + tsCol + " BETWEEN ? AND ?" + stateFilter + " LIMIT 16";
                            String[] args = hasFn
                                    ? new String[]{item.filename, String.valueOf(minTs), String.valueOf(maxTs)}
                                    : new String[]{String.valueOf(minTs), String.valueOf(maxTs)};
                            try (Cursor c = db.rawQuery(sql, args)) {
                                while (c != null && c.moveToNext()) {
                                    String path = c.getString(0);
                                    long ts = c.getLong(1);
                                    long sz = c.getLong(2);
                                    int w = c.getInt(3);
                                    int h = c.getInt(4);
                                    if (path == null || path.isEmpty()) continue;
                                    if (!hasFn && !item.filename.equalsIgnoreCase(new File(path).getName())) continue;
                                    if (itemMs > 0L && !LocalOriginalStaging.withinTimestampTolerance(ts, itemMs)) continue;
                                    if (isVerifiedLocalSource(context, path, item, sz, w, h)) {
                                        return path;
                                    }
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    closeQuietly(db);
                }
            }
        }

        // 3. Fallback match in Android MediaStore by DISPLAY_NAME + datetaken (±2s)
        if (item.filename != null && !item.filename.isEmpty()) {
            long itemMs = LocalOriginalStaging.normalizeEpochMs(item.captureTimestamp);
            if (itemMs > 0L) {
                Uri[] collections = new Uri[]{
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                };
                String[] projection = new String[]{"_id", "_size", "width", "height", "datetaken"};
                String selection = "_display_name = ? AND datetaken BETWEEN ? AND ?";
                String[] selArgs = new String[]{
                        item.filename,
                        String.valueOf(itemMs - LocalOriginalStaging.CAPTURE_TOLERANCE_MS),
                        String.valueOf(itemMs + LocalOriginalStaging.CAPTURE_TOLERANCE_MS)
                };
                ContentResolver cr = context.getContentResolver();
                for (Uri baseUri : collections) {
                    try (Cursor c = cr.query(baseUri, projection, selection, selArgs, null)) {
                        while (c != null && c.moveToNext()) {
                            long id = c.getLong(0);
                            long sz = c.getLong(1);
                            int w = c.getInt(2);
                            int h = c.getInt(3);
                            long taken = c.getLong(4);
                            if (!LocalOriginalStaging.withinTimestampTolerance(taken, itemMs)) continue;
                            if (!LocalOriginalStaging.matchesQuality(sz, w, h, item)) continue;
                            String contentStr = ContentUris.withAppendedId(baseUri, id).toString();
                            if (isVerifiedLocalSource(context, contentStr, item, sz, w, h)) {
                                return contentStr;
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            }
        }
        return null;
    }

    private static boolean isVerifiedLocalSource(Context context, String source, MediaItem item) {
        return isVerifiedLocalSource(context, source, item, 0L, 0, 0);
    }

    private static boolean isVerifiedLocalSource(Context context, String source, MediaItem item,
                                                 long hintBytes, int hintW, int hintH) {
        if (source == null || source.isEmpty() || item == null) return false;
        if (source.startsWith("content://")) {
            try (java.io.InputStream is = context.getContentResolver().openInputStream(Uri.parse(source))) {
                if (is == null) return false;
            } catch (Throwable t) {
                return false;
            }
            if (hintBytes > 0L || item.sizeBytes <= 0L) {
                return LocalOriginalStaging.matchesQuality(
                        hintBytes > 0L ? hintBytes : Math.max(1L, item.sizeBytes), hintW, hintH, item);
            }
            return false;
        }
        String filePath = source.startsWith("file://") ? source.substring(7) : source;
        File f = new File(filePath);
        if (!f.exists() || !f.isFile() || !f.canRead()) return false;
        long len = f.length();
        int w = hintW;
        int h = hintH;
        boolean isVideo = item.duration > 0L
                || (item.mimeType != null && item.mimeType.toLowerCase(Locale.ROOT).startsWith("video/"));
        if ((w <= 0 || h <= 0) && item.width > 0 && item.height > 0 && !isVideo) {
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
                if (opts.outWidth > 0 && opts.outHeight > 0) {
                    w = opts.outWidth;
                    h = opts.outHeight;
                }
            } catch (Throwable ignored) {}
        }
        return LocalOriginalStaging.matchesQuality(len, w, h, item);
    }

    /**
     * Reads favorite, archive, and album memberships for an item from {@code gphotos<id>.db}.
     */
    public static LibraryCarry.MetadataSnapshot readItemMetadataSnapshot(
            Context context, int accountId, String dedupKey) {
        if (context == null || dedupKey == null || dedupKey.isEmpty()) {
            return new LibraryCarry.MetadataSnapshot(dedupKey, false, false, Collections.emptyList());
        }
        boolean isFav = false;
        boolean isArch = false;
        Set<String> albumKeys = new LinkedHashSet<>();
        SQLiteDatabase db = null;
        try {
            db = openAccountDb(context, accountId, true);
            if (db == null) {
                return new LibraryCarry.MetadataSnapshot(dedupKey, false, false, Collections.emptyList());
            }
            if (hasTable(db, "remote_media")) {
                String favCol = hasColumn(db, "remote_media", "is_favorite") ? "MAX(is_favorite)" : "0";
                String archCol = hasColumn(db, "remote_media", "is_archived") ? "MAX(is_archived)" : "0";
                try (Cursor c = db.rawQuery(
                        "SELECT " + favCol + ", " + archCol + " FROM remote_media WHERE dedup_key = ?",
                        new String[]{dedupKey})) {
                    if (c != null && c.moveToFirst()) {
                        isFav = c.getInt(0) == 1;
                        isArch = c.getInt(1) == 1;
                    }
                }
                if (hasColumn(db, "remote_media", "collection_id")) {
                    String trashFilter = hasColumn(db, "remote_media", "trash_timestamp")
                            ? " AND (trash_timestamp IS NULL OR trash_timestamp = 0)" : "";
                    String stateFilter = hasColumn(db, "remote_media", "state")
                            ? " AND (state IS NULL OR state = 0)" : "";
                    String colFilter = hasTable(db, "collections")
                            ? " AND collection_id IN (SELECT collection_media_key FROM collections)"
                            : "";
                    try (Cursor c = db.rawQuery(
                            "SELECT DISTINCT collection_id FROM remote_media WHERE dedup_key = ?"
                                    + " AND collection_id IS NOT NULL AND collection_id != ''"
                                    + trashFilter + stateFilter + colFilter,
                            new String[]{dedupKey})) {
                        while (c != null && c.moveToNext()) {
                            String ck = c.getString(0);
                            if (ck != null && !ck.isEmpty()) albumKeys.add(ck);
                        }
                    }
                }
            }
            if ((!isFav || !isArch) && hasTable(db, "media")) {
                String favCol = hasColumn(db, "media", "is_favorite") ? "MAX(is_favorite)" : "0";
                String archCol = hasColumn(db, "media", "is_archived") ? "MAX(is_archived)" : "0";
                try (Cursor c = db.rawQuery(
                        "SELECT " + favCol + ", " + archCol + " FROM media WHERE dedup_key = ?",
                        new String[]{dedupKey})) {
                    if (c != null && c.moveToFirst()) {
                        if (c.getInt(0) == 1) isFav = true;
                        if (c.getInt(1) == 1) isArch = true;
                    }
                }
            }
            if (hasTable(db, "shared_media") && hasColumn(db, "shared_media", "collection_id")) {
                try (Cursor c = db.rawQuery(
                        "SELECT DISTINCT collection_id FROM shared_media WHERE dedup_key = ?"
                                + " AND collection_id IS NOT NULL AND collection_id != ''",
                        new String[]{dedupKey})) {
                    while (c != null && c.moveToNext()) {
                        String ck = c.getString(0);
                        if (ck != null && !ck.isEmpty()) albumKeys.add(ck);
                    }
                }
            }
        } catch (Throwable t) {
            Logger.printException(() -> "readItemMetadataSnapshot failed", t);
        } finally {
            closeQuietly(db);
        }
        return new LibraryCarry.MetadataSnapshot(dedupKey, isFav, isArch, new ArrayList<>(albumKeys));
    }

    public static final class LocalExportFile {
        public final Uri contentUri;
        public final String filePath;
        public final String displayName;
        public final long sizeBytes;
        public final String dedupKey;
        public final ToolkitBatchPlanner.LocalCleanVerdict verdict;

        public LocalExportFile(Uri contentUri, String filePath, String displayName,
                               long sizeBytes, String dedupKey,
                               ToolkitBatchPlanner.LocalCleanVerdict verdict) {
            this.contentUri = contentUri;
            this.filePath = filePath;
            this.displayName = displayName;
            this.sizeBytes = sizeBytes;
            this.dedupKey = dedupKey;
            this.verdict = verdict;
        }
    }

    public static final class LocalCleanScanResult {
        public final List<LocalExportFile> safeFiles;
        public final List<LocalExportFile> blockedFiles;
        public final long safeBytes;
        public final long blockedBytes;
        public final int cloudTrashCount;
        public final String errorMessage;

        public LocalCleanScanResult(List<LocalExportFile> safeFiles,
                                    List<LocalExportFile> blockedFiles,
                                    long safeBytes, long blockedBytes,
                                    int cloudTrashCount, String errorMessage) {
            this.safeFiles = safeFiles;
            this.blockedFiles = blockedFiles;
            this.safeBytes = safeBytes;
            this.blockedBytes = blockedBytes;
            this.cloudTrashCount = cloudTrashCount;
            this.errorMessage = errorMessage;
        }
    }

    /**
     * Scans {@code Pictures/GooglePhotos_Export} via MediaStore and cross-checks each file's exact
     * {@code local_media} dedup key against {@code remote_media} so only confirmed, backed-up
     * zero-quota (or allowed) cloud items are eligible for local cleanup.
     */
    public static LocalCleanScanResult scanExportFolderForSafeClean(Context context,
                                                                    AccountInfo account,
                                                                    boolean allowQuotaConsuming) {
        List<LocalExportFile> safe = new ArrayList<>();
        List<LocalExportFile> blocked = new ArrayList<>();
        long safeBytes = 0L;
        long blockedBytes = 0L;
        int cloudTrashCount = 0;

        if (context == null || account == null || account.dbPath == null) {
            return new LocalCleanScanResult(safe, blocked, 0L, 0L, 0, "Missing account database");
        }
        File dbFile = new File(account.dbPath);
        if (!dbFile.exists()) {
            return new LocalCleanScanResult(safe, blocked, 0L, 0L, 0, "Photos database not found");
        }

        List<LocalExportFile> candidates = queryExportFolderMediaStore(context);
        if (candidates.isEmpty()) {
            return new LocalCleanScanResult(safe, blocked, 0L, 0L, 0, "");
        }

        SQLiteDatabase db = null;
        try {
            db = openDatabaseWal(dbFile.getAbsolutePath(), true);
            execPragmaQuietly(db, "PRAGMA busy_timeout = 3000");

            if (hasTable(db, "remote_media")) {
                cloudTrashCount = queryFirstInt(db,
                        "SELECT COUNT(*) FROM remote_media WHERE state = 2 OR trash_timestamp > 0", null, 0);
            }

            Map<String, String> uriToDedup = new LinkedHashMap<>();
            Map<String, String> pathToDedup = new LinkedHashMap<>();
            if (hasTable(db, "local_media")) {
                boolean hasUriCol = hasColumn(db, "local_media", "content_uri");
                String pathCol = resolveFirstExistingColumn(db, "local_media", "filepath", "file_path", "_data");
                String uriExpr = hasUriCol ? "content_uri" : "''";
                String pathExpr = pathCol != null ? pathCol : "''";

                if (pathCol != null) {
                    try (Cursor lc = db.rawQuery(
                            "SELECT dedup_key, " + uriExpr + ", " + pathExpr + " FROM local_media WHERE " + pathCol + " LIKE ?",
                            new String[]{"%GooglePhotos_Export%"})) {
                        if (lc != null) {
                            while (lc.moveToNext()) {
                                String dk = lc.getString(0);
                                String cu = lc.getString(1);
                                String fp = lc.getString(2);
                                if (dk == null || dk.isEmpty()) continue;
                                if (cu != null && !cu.isEmpty()) uriToDedup.put(cu, dk);
                                if (fp != null && !fp.isEmpty()) pathToDedup.put(fp, dk);
                            }
                        }
                    } catch (Throwable ignored) {}
                }

                if (hasUriCol) {
                    List<String> missingUris = new ArrayList<>();
                    for (LocalExportFile f : candidates) {
                        String u = f.contentUri != null ? f.contentUri.toString() : "";
                        if (!u.isEmpty() && !uriToDedup.containsKey(u)) missingUris.add(u);
                    }
                    for (int off = 0; off < missingUris.size(); off += 150) {
                        int end = Math.min(missingUris.size(), off + 150);
                        List<String> chunk = missingUris.subList(off, end);
                        try (Cursor lc = db.rawQuery(
                                "SELECT dedup_key, content_uri FROM local_media WHERE content_uri IN (" + buildPlaceholders(chunk.size()) + ")",
                                chunk.toArray(new String[0]))) {
                            if (lc != null) {
                                while (lc.moveToNext()) {
                                    String dk = lc.getString(0);
                                    String cu = lc.getString(1);
                                    if (dk != null && !dk.isEmpty() && cu != null) uriToDedup.put(cu, dk);
                                }
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            }

            Set<String> dedupKeys = new LinkedHashSet<>();
            List<String> resolvedDks = new ArrayList<>(candidates.size());
            for (LocalExportFile c : candidates) {
                String u = c.contentUri != null ? c.contentUri.toString() : "";
                String dk = uriToDedup.get(u);
                if ((dk == null || dk.isEmpty()) && c.filePath != null && !c.filePath.isEmpty()) {
                    dk = pathToDedup.get(c.filePath);
                }
                resolvedDks.add(dk);
                if (dk != null && !dk.isEmpty()) dedupKeys.add(dk);
            }

            Map<String, long[]> remoteMeta = new LinkedHashMap<>(); // [active, trashed, width, height, size, quota]
            if (!dedupKeys.isEmpty() && hasTable(db, "remote_media")) {
                List<String> dkList = new ArrayList<>(dedupKeys);
                String quotaCol = hasColumn(db, "remote_media", "quota_charged_bytes") ? "quota_charged_bytes" : "0";
                String mediaKeyCol = hasColumn(db, "remote_media", "media_key") ? "media_key" : "''";
                String trashCol = hasColumn(db, "remote_media", "trash_timestamp") ? "trash_timestamp" : "0";
                for (int off = 0; off < dkList.size(); off += 150) {
                    int end = Math.min(dkList.size(), off + 150);
                    List<String> chunk = dkList.subList(off, end);
                    try (Cursor rc = db.rawQuery(
                            "SELECT dedup_key, state, " + mediaKeyCol + ", width, height, size_bytes, " + quotaCol + ", " + trashCol +
                                    " FROM remote_media WHERE dedup_key IN (" + buildPlaceholders(chunk.size()) + ")",
                            chunk.toArray(new String[0]))) {
                        if (rc != null) {
                            while (rc.moveToNext()) {
                                String dk = rc.getString(0);
                                int st = rc.getInt(1);
                                String mk = rc.getString(2);
                                int w = rc.getInt(3);
                                int h = rc.getInt(4);
                                long sz = rc.getLong(5);
                                long qb = rc.getLong(6);
                                long ts = rc.getLong(7);
                                if (dk == null) continue;
                                long[] cur = remoteMeta.get(dk);
                                if (cur == null) {
                                    cur = new long[6];
                                    remoteMeta.put(dk, cur);
                                }
                                boolean hasServerKey = mk != null && !mk.isEmpty() && !mk.startsWith("local:");
                                if (st == 2 || ts > 0L) {
                                    cur[1] = 1L;
                                } else if (st == 0 && hasServerKey) {
                                    cur[0] = 1L;
                                    cur[2] = Math.max(cur[2], w);
                                    cur[3] = Math.max(cur[3], h);
                                    cur[4] = Math.max(cur[4], sz);
                                    cur[5] = Math.max(cur[5], qb);
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            }

            Set<String> pendingUploads = new HashSet<>();
            if (!dedupKeys.isEmpty() && hasTable(db, "backup_item_status")
                    && hasColumn(db, "backup_item_status", "try_reupload_if_remote_exists")) {
                List<String> dkList = new ArrayList<>(dedupKeys);
                for (int off = 0; off < dkList.size(); off += 150) {
                    int end = Math.min(dkList.size(), off + 150);
                    List<String> chunk = dkList.subList(off, end);
                    try (Cursor bc = db.rawQuery(
                            "SELECT dedup_key FROM backup_item_status WHERE dedup_key IN (" + buildPlaceholders(chunk.size()) + ") AND try_reupload_if_remote_exists > 0",
                            chunk.toArray(new String[0]))) {
                        if (bc != null) {
                            while (bc.moveToNext()) {
                                String dk = bc.getString(0);
                                if (dk != null) pendingUploads.add(dk);
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            }

            for (int i = 0; i < candidates.size(); i++) {
                LocalExportFile c = candidates.get(i);
                String dk = resolvedDks.get(i);
                long[] rm = (dk != null) ? remoteMeta.get(dk) : null;
                boolean hasActive = rm != null && rm[0] == 1L;
                boolean hasTrash = rm != null && rm[1] == 1L;
                int rw = rm != null ? (int) rm[2] : 0;
                int rh = rm != null ? (int) rm[3] : 0;
                long rsz = rm != null ? rm[4] : 0L;
                long rqb = rm != null ? rm[5] : 0L;
                boolean isPending = dk != null && pendingUploads.contains(dk);

                ToolkitBatchPlanner.LocalCleanVerdict verdict = ToolkitBatchPlanner.evaluateLocalCleanCandidate(
                        hasActive, hasTrash, isPending, rw, rh, rsz, rqb, allowQuotaConsuming);
                LocalExportFile evaluated = new LocalExportFile(
                        c.contentUri, c.filePath, c.displayName, c.sizeBytes, dk != null ? dk : "", verdict);
                if (verdict == ToolkitBatchPlanner.LocalCleanVerdict.SAFE_TO_DELETE) {
                    safe.add(evaluated);
                    safeBytes += Math.max(0L, c.sizeBytes);
                } else {
                    blocked.add(evaluated);
                    blockedBytes += Math.max(0L, c.sizeBytes);
                }
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Safe Local Clean scan failed", t);
            return new LocalCleanScanResult(safe, blocked, safeBytes, blockedBytes, cloudTrashCount,
                    t.getMessage() != null ? t.getMessage() : "Scan failed");
        } finally {
            closeQuietly(db);
        }
        return new LocalCleanScanResult(safe, blocked, safeBytes, blockedBytes, cloudTrashCount, "");
    }

    /** Returns available user storage bytes across external/internal storage partitions. */
    public static long getAvailableDeviceBytes() {
        try {
            StatFs ext = new StatFs(Environment.getExternalStorageDirectory().getPath());
            long avail = ext.getAvailableBytes();
            if (avail > 0L) return avail;
        } catch (Throwable ignored) {}
        try {
            StatFs data = new StatFs(Environment.getDataDirectory().getPath());
            long avail = data.getAvailableBytes();
            if (avail > 0L) return avail;
        } catch (Throwable ignored) {}
        return 0L;
    }

    /** Returns [fileCount, totalBytes] for exported media in Pictures/GooglePhotos_Export. */
    public static long[] getExportFolderSummary(Context context) {
        if (context == null) return new long[]{0L, 0L};
        List<LocalExportFile> msFiles = queryExportFolderMediaStore(context);
        if (!msFiles.isEmpty()) {
            long bytes = 0L;
            for (LocalExportFile f : msFiles) {
                bytes += Math.max(0L, f.sizeBytes);
            }
            return new long[]{msFiles.size(), bytes};
        }
        long count = 0L;
        long bytes = 0L;
        try {
            File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "GooglePhotos_Export");
            File[] files = dir.exists() ? dir.listFiles() : null;
            if (files != null) {
                for (File f : files) {
                    if (f != null && f.isFile() && !f.getName().endsWith(".part")
                            && !f.getName().startsWith("export_failures_")) {
                        count++;
                        bytes += f.length();
                    }
                }
            }
        } catch (Throwable ignored) {}
        return new long[]{count, bytes};
    }

    private static List<LocalExportFile> queryExportFolderMediaStore(Context context) {
        List<LocalExportFile> list = new ArrayList<>();
        try {
            ContentResolver cr = context.getContentResolver();
            Uri filesUri = MediaStore.Files.getContentUri("external");
            String[] proj = new String[]{
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.DISPLAY_NAME,
                    MediaStore.Files.FileColumns.SIZE,
                    MediaStore.Files.FileColumns.DATA,
                    MediaStore.Files.FileColumns.MEDIA_TYPE
            };
            String sel;
            String[] args;
            if (Build.VERSION.SDK_INT >= 29) {
                sel = MediaStore.Files.FileColumns.MEDIA_TYPE + " IN (1, 3) AND ("
                        + MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ? OR "
                        + MediaStore.Files.FileColumns.DATA + " LIKE ?)";
                args = new String[]{"Pictures/GooglePhotos_Export%", "%/Pictures/GooglePhotos_Export/%"};
            } else {
                sel = MediaStore.Files.FileColumns.MEDIA_TYPE + " IN (1, 3) AND "
                        + MediaStore.Files.FileColumns.DATA + " LIKE ?";
                args = new String[]{"%/Pictures/GooglePhotos_Export/%"};
            }
            try (Cursor c = cr.query(filesUri, proj, sel, args, MediaStore.Files.FileColumns._ID + " DESC")) {
                if (c != null) {
                    while (c.moveToNext()) {
                        long id = c.getLong(0);
                        String name = c.getString(1);
                        long sz = c.getLong(2);
                        String path = c.getString(3);
                        int mType = c.getInt(4);
                        Uri base = (mType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO)
                                ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                        Uri itemUri = ContentUris.withAppendedId(base, id);
                        list.add(new LocalExportFile(
                                itemUri,
                                path != null ? path : "",
                                name != null ? name : ("file_" + id),
                                Math.max(0L, sz),
                                "",
                                ToolkitBatchPlanner.LocalCleanVerdict.BLOCKED_NOT_BACKED_UP
                        ));
                    }
                }
            }
        } catch (Throwable t) {
            Logger.printException(() -> "queryExportFolderMediaStore failed", t);
        }
        return list;
    }

    public static ActionResult deleteLocalExportFiles(Context context, List<LocalExportFile> files) {
        if (context == null || files == null || files.isEmpty()) {
            return new ActionResult(true, 0, "No verified local export files to clean");
        }
        ContentResolver cr = context.getContentResolver();
        int deleted = 0;
        long freedBytes = 0L;
        int skipped = 0;
        for (LocalExportFile f : files) {
            boolean removed = false;
            try {
                if (f.contentUri != null && cr.delete(f.contentUri, null, null) > 0) {
                    removed = true;
                }
            } catch (Throwable ignored) {}
            if (!removed && f.filePath != null && !f.filePath.isEmpty()) {
                try {
                    File disk = new File(f.filePath);
                    if (disk.exists() && disk.delete()) {
                        removed = true;
                    }
                } catch (Throwable ignored) {}
            }
            if (removed) {
                deleted++;
                freedBytes += Math.max(0L, f.sizeBytes);
            } else {
                skipped++;
            }
        }
        String msg = "Cleaned " + deleted + " verified local file(s), freed " + formatBytes(freedBytes)
                + (skipped > 0 ? " (" + skipped + " skipped due to storage permission)" : "");
        return new ActionResult(deleted > 0 || skipped == 0, deleted, msg);
    }

    /** Returns a comma-separated placeholder list ({@code "?, ?, ..."}) of length {@code count}. */
    public static String buildPlaceholders(int count) {
        if (count <= 0) return "";
        StringBuilder ph = new StringBuilder(count * 2 - 1);
        for (int i = 0; i < count; i++) {
            if (i > 0) ph.append(',');
            ph.append('?');
        }
        return ph.toString();
    }

    public static String formatBytes(long bytes) {
        if (bytes <= 0) return "0 B";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024 * 1024 * 1024) return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }
}
