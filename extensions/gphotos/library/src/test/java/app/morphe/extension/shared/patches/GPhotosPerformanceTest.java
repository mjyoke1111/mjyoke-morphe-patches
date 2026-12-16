package app.morphe.extension.shared.patches;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import app.morphe.extension.gphotos.usbscanner.UsbScannerConfig;
import app.morphe.extension.shared.diagnostics.DiagnosticRedactor;
import app.morphe.extension.shared.patches.library.LibraryDateParser;
import app.morphe.extension.shared.patches.toolkit.ReflectionCache;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.Test;

public class GPhotosPerformanceTest {

    // -------------------------------------------------------------------------
    // ReflectionCache test fixtures
    // -------------------------------------------------------------------------

    @SuppressWarnings("unused")
    public static class SampleBase {
        public int publicBaseField = 42;
        private String inheritedSecret = "base_secret";

        private int baseHidden(int x) {
            return x + 100;
        }
    }

    @SuppressWarnings("unused")
    public static class SampleChild extends SampleBase {
        public final String label;
        private String childSecret = "child_secret";

        private SampleChild() {
            this.label = "default";
        }

        public SampleChild(String label) {
            this.label = label;
        }

        protected SampleChild(String label, int code) {
            this.label = label + ":" + code;
        }

        public SampleChild(String label, int code, boolean flag) {
            this.label = label + ":" + code + ":" + flag;
        }

        public int zeroArg() {
            return 7;
        }

        public String oneArg(String value) {
            return "1:" + value;
        }

        public int twoArgs(int a, int b) {
            return a + b;
        }

        public String threeArgs(String a, int b, boolean c) {
            return a + "#" + b + "#" + c;
        }

        private String privateMethod(int n) {
            return "priv:" + n;
        }
    }

    // -------------------------------------------------------------------------
    // 1. ReflectionCache tests: hits, misses, superclass, 0/1/2/3+ params, bulk
    // -------------------------------------------------------------------------

    @Test
    public void reflectionCacheMethodFastPathsAndCachingWork() throws Exception {
        // 0, 1, 2, 3 parameter public fast paths + identity caching
        Method m0a = ReflectionCache.getMethod(SampleChild.class, "zeroArg");
        Method m0b = ReflectionCache.getMethodOrNull(SampleChild.class, "zeroArg");
        assertNotNull(m0a);
        assertSame(m0a, m0b);

        Method m1a = ReflectionCache.getMethod(SampleChild.class, "oneArg", String.class);
        Method m1b = ReflectionCache.getMethodOrNull(SampleChild.class, "oneArg", String.class);
        assertNotNull(m1a);
        assertSame(m1a, m1b);

        Method m2a = ReflectionCache.getMethod(SampleChild.class, "twoArgs", int.class, int.class);
        Method m2b = ReflectionCache.getMethodOrNull(SampleChild.class, "twoArgs", int.class, int.class);
        assertNotNull(m2a);
        assertSame(m2a, m2b);

        Method m3a = ReflectionCache.getMethod(SampleChild.class, "threeArgs", String.class, int.class, boolean.class);
        Method m3b = ReflectionCache.getMethodOrNull(SampleChild.class, "threeArgs", String.class, int.class, boolean.class);
        assertNotNull(m3a);
        assertSame(m3a, m3b);

        SampleChild instance = new SampleChild("ok");
        assertEquals(7, m0a.invoke(instance));
        assertEquals("1:hi", m1a.invoke(instance, "hi"));
        assertEquals(9, m2a.invoke(instance, 4, 5));
        assertEquals("a#2#true", m3a.invoke(instance, "a", 2, true));

        // Varargs dispatch to 0/1/2 fast paths must yield the exact same cached Method
        assertSame(m0a, ReflectionCache.getMethodOrNull(SampleChild.class, "zeroArg", new Class<?>[0]));
        assertSame(m1a, ReflectionCache.getMethodOrNull(SampleChild.class, "oneArg", new Class<?>[]{String.class}));
        assertSame(m2a, ReflectionCache.getMethodOrNull(SampleChild.class, "twoArgs", new Class<?>[]{int.class, int.class}));

        // Declared private method is accessible without extra setAccessible()
        Method priv = ReflectionCache.getDeclaredMethod(SampleChild.class, "privateMethod", int.class);
        assertSame(priv, ReflectionCache.getDeclaredMethodOrNull(SampleChild.class, "privateMethod", int.class));
        assertEquals("priv:11", priv.invoke(instance, 11));
        assertNull(ReflectionCache.getMethodOrNull(SampleChild.class, "privateMethod", int.class));

        // Declared lookup does not traverse superclasses, whereas hierarchy lookup finds it
        assertNull(ReflectionCache.getDeclaredMethodOrNull(SampleChild.class, "baseHidden", int.class));
        Method baseHidden = ReflectionCache.getDeclaredMethodOrNull(SampleBase.class, "baseHidden", int.class);
        assertNotNull(baseHidden);
        assertEquals(105, baseHidden.invoke(instance, 5));
    }

    @Test
    public void reflectionCacheNegativeCachingAndNullSafetyWork() {
        // Missing 0/1/2/3-param methods hit negative sentinel cleanly
        for (int i = 0; i < 3; i++) {
            assertNull(ReflectionCache.getMethodOrNull(SampleChild.class, "missing0"));
            assertNull(ReflectionCache.getMethodOrNull(SampleChild.class, "missing1", String.class));
            assertNull(ReflectionCache.getMethodOrNull(SampleChild.class, "missing2", String.class, int.class));
            assertNull(ReflectionCache.getMethodOrNull(
                    SampleChild.class, "missing3", String.class, int.class, boolean.class));
            assertNull(ReflectionCache.getDeclaredMethodOrNull(SampleChild.class, "missingDecl"));
            assertNull(ReflectionCache.getFieldOrNull(SampleChild.class, "missingField"));
            assertNull(ReflectionCache.getDeclaredFieldOrNull(SampleChild.class, "missingDeclField"));
            assertNull(ReflectionCache.findFieldInHierarchy(SampleChild.class, "missingHierarchyField"));
            assertNull(ReflectionCache.getConstructorOrNull(SampleChild.class, Double.class));
            assertNull(ReflectionCache.getDeclaredConstructorOrNull(SampleChild.class, Double.class, Long.class, Short.class));
        }

        // Throwing variants must still throw NoSuchMethodException / NoSuchFieldException / ClassNotFoundException
        try {
            ReflectionCache.getMethod(SampleChild.class, "missing0");
            fail("Expected NoSuchMethodException");
        } catch (NoSuchMethodException expected) {
        }
        try {
            ReflectionCache.getDeclaredMethod(SampleChild.class, "missing1", String.class);
            fail("Expected NoSuchMethodException");
        } catch (NoSuchMethodException expected) {
        }
        try {
            ReflectionCache.getField(SampleChild.class, "missingField");
            fail("Expected NoSuchFieldException");
        } catch (NoSuchFieldException expected) {
        }
        try {
            ReflectionCache.getDeclaredField(SampleChild.class, "missingDeclField");
            fail("Expected NoSuchFieldException");
        } catch (NoSuchFieldException expected) {
        }
        try {
            ReflectionCache.getDeclaredConstructor(SampleChild.class, Double.class);
            fail("Expected NoSuchMethodException");
        } catch (NoSuchMethodException expected) {
        }

        // Null class/name/param guards must never throw NPE in ConcurrentHashMap
        assertNull(ReflectionCache.getMethodOrNull(null, "foo"));
        assertNull(ReflectionCache.getMethodOrNull(SampleChild.class, null));
        assertNull(ReflectionCache.getMethodOrNull(SampleChild.class, "oneArg", (Class<?>) null));
        assertNull(ReflectionCache.getMethodOrNull(SampleChild.class, "twoArgs", int.class, null));
        assertNull(ReflectionCache.getMethodOrNull(SampleChild.class, "threeArgs", String.class, null, boolean.class));
        assertNull(ReflectionCache.getDeclaredFieldOrNull(null, "a"));
        assertNull(ReflectionCache.getDeclaredFieldOrNull(SampleChild.class, null));
        assertNull(ReflectionCache.findFieldInHierarchy(null, "a"));
        assertNull(ReflectionCache.getDeclaredConstructorOrNull(null));
        assertNull(ReflectionCache.getDeclaredConstructorOrNull(SampleChild.class, (Class<?>) null));
    }

    @Test
    public void reflectionCacheFieldsSuperclassConstructorsAndClassLoadingWork() throws Exception {
        SampleChild child = new SampleChild("x");

        Field pub = ReflectionCache.getField(SampleChild.class, "publicBaseField");
        assertSame(pub, ReflectionCache.getFieldOrNull(SampleChild.class, "publicBaseField"));
        assertEquals(42, pub.getInt(child));

        Field childSecret = ReflectionCache.getDeclaredField(SampleChild.class, "childSecret");
        assertSame(childSecret, ReflectionCache.getDeclaredFieldOrNull(SampleChild.class, "childSecret"));
        assertEquals("child_secret", childSecret.get(child));
        assertNull(ReflectionCache.getFieldOrNull(SampleChild.class, "childSecret"));

        // Superclass private field must not be in getDeclaredFieldOrNull(SampleChild), must be in findFieldInHierarchy
        assertNull(ReflectionCache.getDeclaredFieldOrNull(SampleChild.class, "inheritedSecret"));
        Field inherited = ReflectionCache.findFieldInHierarchy(SampleChild.class, "inheritedSecret");
        assertNotNull(inherited);
        assertSame(inherited, ReflectionCache.findFieldInHierarchy(SampleChild.class, "inheritedSecret"));
        assertEquals("base_secret", inherited.get(child));

        // Constructors: private 0-arg, public 1-arg, protected 2-arg, public 3-arg
        assertNull(ReflectionCache.getConstructorOrNull(SampleChild.class));
        Constructor<?> c0 = ReflectionCache.getDeclaredConstructor(SampleChild.class);
        assertSame(c0, ReflectionCache.getDeclaredConstructorOrNull(SampleChild.class));
        SampleChild from0 = (SampleChild) c0.newInstance();
        assertEquals("default", from0.label);

        Constructor<?> c1 = ReflectionCache.getConstructor(SampleChild.class, String.class);
        assertSame(c1, ReflectionCache.getConstructorOrNull(SampleChild.class, String.class));
        assertEquals(c1, ReflectionCache.getDeclaredConstructor(SampleChild.class, String.class));
        assertEquals("alpha", ((SampleChild) c1.newInstance("alpha")).label);

        Constructor<?> c2 = ReflectionCache.getDeclaredConstructor(SampleChild.class, String.class, int.class);
        assertSame(c2, ReflectionCache.getDeclaredConstructorOrNull(SampleChild.class, String.class, int.class));
        assertEquals("beta:9", ((SampleChild) c2.newInstance("beta", 9)).label);

        Constructor<?> c3 = ReflectionCache.getConstructor(SampleChild.class, String.class, int.class, boolean.class);
        assertSame(c3, ReflectionCache.getConstructorOrNull(SampleChild.class, String.class, int.class, boolean.class));
        assertEquals(c3, ReflectionCache.getDeclaredConstructorOrNull(SampleChild.class, String.class, int.class, boolean.class));
        assertEquals("gamma:3:false", ((SampleChild) c3.newInstance("gamma", 3, false)).label);

        // Bulk array caches (identical array references + already accessible declared members)
        Field[] declFields = ReflectionCache.getDeclaredFields(SampleChild.class);
        assertSame(declFields, ReflectionCache.getDeclaredFields(SampleChild.class));
        assertTrue(declFields.length >= 2);
        Field secretFromBulk = null;
        for (Field f : declFields) {
            if ("childSecret".equals(f.getName())) {
                secretFromBulk = f;
                break;
            }
        }
        assertNotNull(secretFromBulk);
        assertEquals("child_secret", secretFromBulk.get(child));

        Method[] declMethods = ReflectionCache.getDeclaredMethods(SampleChild.class);
        assertSame(declMethods, ReflectionCache.getDeclaredMethods(SampleChild.class));
        assertTrue(declMethods.length >= 5);

        Method[] pubMethods = ReflectionCache.getMethods(SampleChild.class);
        assertSame(pubMethods, ReflectionCache.getMethods(SampleChild.class));
        assertTrue(pubMethods.length >= 4);

        Constructor<?>[] pubCtors = ReflectionCache.getConstructors(SampleChild.class);
        assertSame(pubCtors, ReflectionCache.getConstructors(SampleChild.class));
        assertEquals(2, pubCtors.length);

        Constructor<?>[] declCtors = ReflectionCache.getDeclaredConstructors(SampleChild.class);
        assertSame(declCtors, ReflectionCache.getDeclaredConstructors(SampleChild.class));
        assertEquals(4, declCtors.length);

        assertEquals(0, ReflectionCache.getDeclaredFields(null).length);
        assertEquals(0, ReflectionCache.getDeclaredMethods(null).length);
        assertEquals(0, ReflectionCache.getMethods(null).length);
        assertEquals(0, ReflectionCache.getConstructors(null).length);
        assertEquals(0, ReflectionCache.getDeclaredConstructors(null).length);

        // Class loading
        ClassLoader cl = GPhotosPerformanceTest.class.getClassLoader();
        assertSame(SampleChild.class, ReflectionCache.findClass(SampleChild.class.getName()));
        assertSame(SampleChild.class, ReflectionCache.findClass(cl, SampleChild.class.getName()));
        assertSame(SampleChild.class, ReflectionCache.findClassOrNull(SampleChild.class.getName()));
        assertSame(SampleChild.class, ReflectionCache.findClassOrNull(cl, SampleChild.class.getName()));
        assertSame(String.class, ReflectionCache.findClassOrNull((ClassLoader) null, "java.lang.String"));
        assertSame(SampleChild.class, ReflectionCache.loadClassOrNull(cl, SampleChild.class.getName()));
        assertNull(ReflectionCache.findClassOrNull("app.morphe.nonexistent.DoesNotExist"));
        assertNull(ReflectionCache.findClassOrNull(cl, "app.morphe.nonexistent.DoesNotExist"));
        assertNull(ReflectionCache.loadClassOrNull(cl, ""));
        assertNull(ReflectionCache.loadClassOrNull(cl, null));
        try {
            ReflectionCache.findClass(cl, "app.morphe.nonexistent.DoesNotExist");
            fail("Expected ClassNotFoundException");
        } catch (ClassNotFoundException expected) {
        }
    }

    // -------------------------------------------------------------------------
    // 2. DiagnosticRedactor parity across every rule + zero-alloc clean bypass
    // -------------------------------------------------------------------------

    private static final Pattern LEGACY_CONTROL_CHARS = Pattern.compile("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]");
    private static final Pattern LEGACY_PEM_KEY = Pattern.compile(
            "-----BEGIN [A-Z0-9 ]{1,32}PRIVATE KEY-----[\\s\\S]{1,16384}?-----END [A-Z0-9 ]{1,32}PRIVATE KEY-----");
    private static final Pattern LEGACY_URL = Pattern.compile("(?i)\\b(?:https?|content|file)://[^\\s<>\"']{1,2048}");
    private static final Pattern LEGACY_USERINFO_URI = Pattern.compile(
            "(?i)\\b(?:[a-z][a-z0-9+.-]{0,15}://)?[^/\\s:@\"'<]{1,64}:[^/\\s@\"'<]{1,128}@[^\\s<>\"']{1,512}");
    private static final Pattern LEGACY_EMAIL = Pattern.compile("[a-zA-Z0-9_.+-]{1,64}@[a-zA-Z0-9-]{1,128}\\.[a-zA-Z0-9-.]{1,64}");
    private static final Pattern LEGACY_HEADER = Pattern.compile(
            "(?im)\\b(?:authorization|proxy-authorization|cookie|set-cookie|x-api-key|x-auth-token|x-goog-api-key)[\"']?\\s*[:=][^\\r\\n]{0,2048}");
    private static final Pattern LEGACY_BEARER = Pattern.compile("(?i)\\b(?:bearer|basic)\\s+[^\\s,;\"']{1,2048}");
    private static final Pattern LEGACY_TOKEN = Pattern.compile(
            "(?i)\\b(auth_?token|access_?token|refresh_?token|id_?token|session_?token|api_?key|client_?secret|private_?key|passwd|password|secret|rapt|SAPISID|APISID|HSID|SSID|SID|NID|bearer)[\"']?\\s*[:=]\\s*(?:\"[^\"\\r\\n]{0,2048}\"|'[^'\\r\\n]{0,2048}'|[^\\s,;\"'}]{1,2048})");
    private static final Pattern LEGACY_JWT = Pattern.compile("\\beyJ[A-Za-z0-9_-]{4,512}\\.[A-Za-z0-9_-]{4,2048}\\.[A-Za-z0-9_-]{4,512}\\b");
    private static final Pattern LEGACY_GOOGLE_OAUTH = Pattern.compile("\\bya29\\.[A-Za-z0-9_.-]{20,2048}\\b");
    private static final Pattern LEGACY_CLOUD_AI_TOKEN = Pattern.compile(
            "\\b(?:AIza[0-9A-Za-z_-]{30,64}|sk-(?:proj-|ant-|live-|test-)?[A-Za-z0-9_-]{20,256}|(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{20,255}|github_pat_[A-Za-z0-9_]{20,255}|(?:AKIA|ASIA)[0-9A-Z]{16}|[MN][A-Za-z0-9_-]{23,28}\\.[A-Za-z0-9_-]{6}\\.[A-Za-z0-9_-]{27,64})\\b");
    private static final Pattern LEGACY_PATH = Pattern.compile("(?:/storage/|/sdcard/|/data/|/mnt/)[^\\r\\n<>\"]{1,1024}");
    private static final Pattern LEGACY_PHONE_E164 = Pattern.compile("(?<!\\w)\\+[1-9][0-9]{7,14}\\b");
    private static final Pattern LEGACY_UUID = Pattern.compile(
            "\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b");
    private static final Pattern LEGACY_IPV4 = Pattern.compile(
            "(?<![vV\\d.])\\b(?:(?:25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(?:25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\b");

    private static String legacySanitize(String input) {
        if (input == null) return null;
        boolean preTruncated = input.length() > 49152;
        String work = preTruncated ? input.substring(0, 49152) : input;
        work = LEGACY_CONTROL_CHARS.matcher(work).replaceAll("");
        work = LEGACY_PEM_KEY.matcher(work).replaceAll("[REDACTED_PRIVATE_KEY]");
        work = LEGACY_URL.matcher(work).replaceAll("[REDACTED_URL]");
        work = LEGACY_USERINFO_URI.matcher(work).replaceAll("[REDACTED_URI_CREDENTIAL]");
        work = LEGACY_EMAIL.matcher(work).replaceAll("[REDACTED_EMAIL]");
        work = LEGACY_HEADER.matcher(work).replaceAll("[REDACTED_AUTH_HEADER]");
        work = LEGACY_BEARER.matcher(work).replaceAll("[REDACTED_CREDENTIAL]");
        work = LEGACY_TOKEN.matcher(work).replaceAll("$1=[REDACTED_TOKEN]");
        work = LEGACY_PATH.matcher(work).replaceAll("[REDACTED_PATH]");
        work = LEGACY_JWT.matcher(work).replaceAll("[REDACTED_TOKEN]");
        work = LEGACY_GOOGLE_OAUTH.matcher(work).replaceAll("[REDACTED_TOKEN]");
        work = LEGACY_CLOUD_AI_TOKEN.matcher(work).replaceAll("[REDACTED_TOKEN]");
        work = LEGACY_PHONE_E164.matcher(work).replaceAll("[REDACTED_PHONE]");
        work = LEGACY_UUID.matcher(work).replaceAll("[REDACTED_UUID]");
        work = LEGACY_IPV4.matcher(work).replaceAll("[REDACTED_IP]");
        if (work.length() > 32768) {
            return work.substring(0, 32768) + " [TRUNCATED]";
        }
        return preTruncated ? work + " [TRUNCATED]" : work;
    }

    @Test
    public void diagnosticRedactorCleanInputBypassesZeroAlloc() {
        assertNull(DiagnosticRedactor.sanitize(null));
        String empty = "";
        assertSame(empty, DiagnosticRedactor.sanitize(empty));

        String[] cleanLogs = new String[]{
                "2026-04-17 INFO GPhotosSync: synced 42 items in 18ms (photos 7.10)",
                "BackupWorker: state=IDLE queued=0 wifi=true\tbattery=94%\n",
                "Cache lookup hit=true key=folder_dcim_camera elapsed=3ms\r\n",
                "USB volume initialized label=SanDisk sector=4096 status=ready"
        };
        for (String clean : cleanLogs) {
            assertSame("Expected zero-alloc bypass for: " + clean, clean, DiagnosticRedactor.sanitize(clean));
            assertEquals(legacySanitize(clean), DiagnosticRedactor.sanitize(clean));
        }

        // Near-miss candidates (must match legacy output cleanly)
        String[] nearMisses = new String[]{
                "Photos version v1.2.3.4 build 999.888.777.666 x://noturl a-b-c-d-e",
                "foo@nodot user+tag+123 not_token=123 auth_token_not_eq value",
                "/stor/a /sdcar/b /dat/c /mn/d eyJshort ya29.short AIzashort sk-short"
        };
        for (String sample : nearMisses) {
            assertEquals(legacySanitize(sample), DiagnosticRedactor.sanitize(sample));
        }
    }

    @Test
    public void diagnosticRedactorMatchesLegacyParityAcrossAllRules() {
        List<String> samples = Arrays.asList(
                // Control chars (keep tab/lf/cr, strip NUL/BEL/VT/FF/ESC/DEL)
                "a\0b\u0007c\u000Bd\u000Ce\u001Bf\u007Fg\th\ni\rj",
                // PEM keys
                "before\n-----BEGIN RSA PRIVATE KEY-----\nMIIEpAIBAAKCAQEA12345\n-----END RSA PRIVATE KEY-----\nafter",
                "-----BEGIN EC PRIVATE KEY-----\nabc\n-----END EC PRIVATE KEY-----",
                // URLs
                "fetch https://photos.googleapis.com/v1/mediaItems?pageSize=10 failed",
                "uri=HTTP://example.org/a content://media/external/images/media/42 file:///sdcard/DCIM/a.jpg",
                // Userinfo URIs & Emails
                "proxy ftp://alice:s3cr3t@proxy.internal:8080/ok and user:pw@10.0.0.1",
                "contact alice.bob+work@sub.example.com or admin@test.org",
                // Headers
                "Authorization: Bearer abc.def.ghi\nX-Goog-Api-Key: secret123\nCookie: SID=xyz; HSID=123\nSafe: ok",
                "Proxy-Authorization=Basic dXNlcjpwYXNz\nSet-Cookie='a=b'\nx-auth-token: tok999",
                // Bearer / Basic
                "header Bearer my_secret_token_99 and basic QWxhZGRpbjpvcGVuIHNlc2FtZQ==",
                // Token parameters (all key names & quote styles)
                "access_token=tok1 refresh_token: \"tok 2\" password='p w' api_key=abc client_secret=sec SAPISID=111 bearer=raw",
                "id_token=\"id9\" session_token=s9 private_key=pk passwd=pw rapt=r1 APISID=a HSID=h SSID=s SID=sid NID=nid",
                // Storage paths
                "open /storage/emulated/0/DCIM/Camera/PXL_1.jpg and /sdcard/Download/x.txt and /data/user/0/app/db and /mnt/media_rw/USB1/a.mp4",
                // JWT & Google OAuth
                "jwt eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjM0NTY3OCJ9.SflKxwRJSMeKKF2QT4fwpMeJf36POk6yJV_adQssw5c done",
                "oauth ya29.a0AfH6SMBxYz1234567890abcdefghijklmnop done",
                // Cloud & AI tokens
                "gapi AIzaSyD-1234567890abcdefghijklmnopqrstuvwx openai sk-proj-1234567890abcdefghijklmnopqrstuv",
                "gh ghp_1234567890abcdefghijklmnop pat github_pat_1234567890_abcdefghijklmnop",
                "aws AKIAIOSFODNN7EXAMPLE asia ASIAIOSFODNN7EXAMPLE",
                "discord MTIzNDU2Nzg5MDEyMzQ1Njc4OTA1Ng.GaBcDe.abcdefghijklmnopqrstuvwxyz12345 end",
                // Phones, UUIDs, IPv4
                "call +14155552671 or +447911123456 not abc+14155552671",
                "id 550e8400-e29b-41d4-a716-446655440000 and ABCDEF01-2345-6789-ABCD-EF0123456789",
                "host 192.168.1.10 dns 8.8.8.8 mask 255.255.255.0 ignore v1.2.3.4 and 999.0.0.1",
                // Combined complex log line
                "POST https://user:pw@upload.example.com/u Authorization: Bearer tok123 "
                        + "email user@example.com phone +12025550199 uuid 550e8400-e29b-41d4-a716-446655440000 "
                        + "ip 10.1.2.3 path /storage/emulated/0/a.jpg jwt eyJhbGciOiJIUzI1NiJ9.eyJhIjoxfQ.abcDEF123456 "
                        + "token=ignored access_token=real_secret"
        );

        for (String sample : samples) {
            String expected = legacySanitize(sample);
            String actual = DiagnosticRedactor.sanitize(sample);
            assertEquals("Mismatch for input: " + sample, expected, actual);
        }

        // Truncation boundaries (> 32768 output and > 49152 pre-scan)
        StringBuilder sb35k = new StringBuilder(35100);
        for (int i = 0; i < 3500; i++) {
            sb35k.append("0123456789");
        }
        sb35k.append(" user@example.com");
        String input35k = sb35k.toString();
        assertEquals(legacySanitize(input35k), DiagnosticRedactor.sanitize(input35k));
        assertTrue(DiagnosticRedactor.sanitize(input35k).endsWith(" [TRUNCATED]"));

        StringBuilder sb55k = new StringBuilder(55000);
        for (int i = 0; i < 5500; i++) {
            sb55k.append("abcdefghij");
        }
        String input55k = sb55k.toString();
        assertEquals(legacySanitize(input55k), DiagnosticRedactor.sanitize(input55k));
        assertTrue(DiagnosticRedactor.sanitize(input55k).endsWith(" [TRUNCATED]"));
    }

    // -------------------------------------------------------------------------
    // 3. LibraryDateParser & UsbScannerConfig tests
    // -------------------------------------------------------------------------

    @Test
    public void libraryDateParserParsesFilenamesSidecarAndExportsManifest() {
        assertNull(LibraryDateParser.parseFromFilename(null));
        assertNull(LibraryDateParser.parseFromFilename(""));
        assertNull(LibraryDateParser.parseFromFilename("vacation.jpg"));
        assertNull(LibraryDateParser.parseFromFilename("PXL_19991231_235959.jpg"));
        assertNull(LibraryDateParser.parseFromFilename("IMG_20241301_120000.jpg"));

        // Camera prefix
        LibraryDateParser.ParsedDate pxl = LibraryDateParser.parseFromFilename("/DCIM/Camera/PXL_20240715_143022.jpg");
        assertNotNull(pxl);
        assertEquals("2024-07-15 14:30:22 UTC", pxl.formattedUtc);
        assertEquals(LibraryDateParser.SOURCE_FILENAME, pxl.source);

        // Screenshot compact & hyphenated
        LibraryDateParser.ParsedDate shotCompact = LibraryDateParser.parseFromFilename("Screenshot_20230801_090501.png");
        assertNotNull(shotCompact);
        assertEquals("2023-08-01 09:05:01 UTC", shotCompact.formattedUtc);

        LibraryDateParser.ParsedDate shotHyphen = LibraryDateParser.parseFromFilename("Screenshot_2022-02-14-18-07-55.png");
        assertNotNull(shotHyphen);
        assertEquals("2022-02-14 18:07:55 UTC", shotHyphen.formattedUtc);

        // WhatsApp media + messaging classification (including offset/prefix edge cases)
        LibraryDateParser.ParsedDate wa = LibraryDateParser.parseFromFilename("IMG-20231104-WA0001.jpg");
        assertNotNull(wa);
        assertEquals("2023-11-04 12:00:00 UTC", wa.formattedUtc);
        assertTrue(LibraryDateParser.isMessagingMedia("IMG-20231104-WA0001.jpg", null));
        assertTrue(LibraryDateParser.isMessagingMedia("photo.jpg", "WhatsApp Images"));
        assertFalse(LibraryDateParser.isMessagingMedia("PXL_20240715_143022.jpg", "Camera"));

        // Generic compact with earlier underscore and ISO separated with earlier hyphen
        LibraryDateParser.ParsedDate generic = LibraryDateParser.parseFromFilename("photo_20200101_120000.jpg");
        assertNotNull(generic);
        assertEquals("2020-01-01 12:00:00 UTC", generic.formattedUtc);

        LibraryDateParser.ParsedDate isoEdge = LibraryDateParser.parseFromFilename("a-b_2021-05-06 07:08:09");
        assertNotNull(isoEdge);
        assertEquals("2021-05-06 07:08:09 UTC", isoEdge.formattedUtc);

        // Takeout sidecar JSON
        LibraryDateParser.ParsedDate takeout = LibraryDateParser.parseFromTakeoutSidecarJson(
                "{\"title\":\"a.jpg\",\"photoTakenTime\":{\"timestamp\":\"1700000000\"}}");
        assertNotNull(takeout);
        assertEquals(1700000000L * 1000L, takeout.epochMs);
        assertEquals(LibraryDateParser.SOURCE_TAKEOUT_SIDECAR, takeout.source);
        assertEquals(LibraryDateParser.formatUtc(0L), "1970-01-01 00:00:00 UTC");

        // Manifest JSON escaping + summary
        LibraryDateParser.MediaRecord rec = new LibraryDateParser.MediaRecord(
                "shot\"1\\n.png", "Screenshots", "image/png", 1024L, 0L, false, shotCompact);
        LibraryDateParser.LibrarySummary summary = LibraryDateParser.summarize(Collections.singletonList(rec));
        assertEquals(1, summary.totalItems);
        assertEquals(1, summary.screenshotCount);
        assertEquals(1, summary.localOnlyCount);
        assertEquals(1, summary.driftedDateCount);

        String json = LibraryDateParser.exportManifestJson(Collections.singletonList(rec), 1700000000000L);
        assertTrue(json.contains("\"manifest_version\": 1"));
        assertTrue(json.contains("\"filename\": \"shot\\\"1\\\\n.png\""));
        assertTrue(json.contains("\"parsedCaptureMs\": " + shotCompact.epochMs));
    }

    @Test
    public void usbScannerConfigRootsDatesAndSafPathsWork() {
        assertTrue(UsbScannerConfig.parseConfiguredRoots(null).isEmpty());
        assertTrue(UsbScannerConfig.parseConfiguredRoots("   ").isEmpty());

        List<String> roots = UsbScannerConfig.parseConfiguredRoots(
                "# comment line\n/mnt/usb1; /storage/DCIM\r\n/mnt/usb1\n ; \n# another\n/mnt/usb2;");
        assertEquals(Arrays.asList("/mnt/usb1", "/storage/DCIM", "/mnt/usb2"), roots);

        assertEquals(0L, UsbScannerConfig.parseDateFromFileName(null));
        assertEquals(0L, UsbScannerConfig.parseDateFromFileName("no_date.jpg"));
        assertEquals(0L, UsbScannerConfig.parseDateFromFileName("19990101_120000.jpg"));

        long compactTs = UsbScannerConfig.parseDateFromFileName("PXL_20240715_143022.jpg");
        assertTrue(compactTs > 0L);
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(compactTs);
        assertEquals(2024, cal.get(Calendar.YEAR));
        assertEquals(Calendar.JULY, cal.get(Calendar.MONTH));
        assertEquals(15, cal.get(Calendar.DAY_OF_MONTH));
        assertEquals(14, cal.get(Calendar.HOUR_OF_DAY));
        assertEquals(30, cal.get(Calendar.MINUTE));
        assertEquals(22, cal.get(Calendar.SECOND));

        long dashedTs = UsbScannerConfig.parseDateFromFileName("Screenshot_2022-03-04-05-06-07.png");
        assertTrue(dashedTs > 0L);
        cal.setTimeInMillis(dashedTs);
        assertEquals(2022, cal.get(Calendar.YEAR));
        assertEquals(Calendar.MARCH, cal.get(Calendar.MONTH));
        assertEquals(4, cal.get(Calendar.DAY_OF_MONTH));

        long dateOnlyTs = UsbScannerConfig.parseDateFromFileName("IMG-20210910-WA0002.jpg");
        assertTrue(dateOnlyTs > 0L);
        cal.setTimeInMillis(dateOnlyTs);
        assertEquals(2021, cal.get(Calendar.YEAR));
        assertEquals(Calendar.SEPTEMBER, cal.get(Calendar.MONTH));
        assertEquals(10, cal.get(Calendar.DAY_OF_MONTH));

        // SAF clean path mapping (colon stripping, traversal sanitization, USB folder tagging)
        UsbScannerConfig.SafPathInfo usbInfo = UsbScannerConfig.buildCleanSafPathInfo(
                "FB76-DFF0:", "/DCIM/Camera/", "IMG_001.jpg", true);
        assertEquals("FB76-DFF0", usbInfo.volumeId);
        assertEquals("USB/FB76-DFF0/DCIM/Camera/", usbInfo.relativePath);
        assertEquals("/storage/FB76-DFF0/DCIM/Camera", usbInfo.syntheticParentDir);
        assertEquals("/storage/FB76-DFF0/DCIM/Camera/IMG_001.jpg", usbInfo.syntheticDataPath);
        assertEquals("Camera (USB)", usbInfo.bucketDisplayName);

        UsbScannerConfig.SafPathInfo primaryInfo = UsbScannerConfig.buildCleanSafPathInfo(
                "primary:", "", "test.jpg", true);
        assertEquals("primary", primaryInfo.volumeId);
        assertEquals("", primaryInfo.relativePath);
        assertEquals("/storage/emulated/0", primaryInfo.syntheticParentDir);
        assertEquals("Internal", primaryInfo.bucketDisplayName);

        assertEquals("FB76-DFF0", UsbScannerConfig.extractVolumeIdFromDocId("FB76-DFF0:Photos/a.jpg"));
        assertEquals("Photos/a.jpg", UsbScannerConfig.extractSubPathFromDocId("FB76-DFF0:Photos/a.jpg"));
    }
}
