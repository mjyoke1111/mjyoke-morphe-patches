package app.morphe.extension.shared.diagnostics;

import java.util.regex.Pattern;

/** Best-effort linear-time redaction of credentials, tokens, keys, paths, and PII from diagnostics. */
public final class DiagnosticRedactor {
    private static final int MAX_SCAN_CHARS = 49152;
    private static final int MAX_OUTPUT_CHARS = 32768;

    private static final Pattern PEM_KEY = Pattern.compile(
            "-----BEGIN [A-Z0-9 ]{1,32}PRIVATE KEY-----[\\s\\S]{1,16384}?-----END [A-Z0-9 ]{1,32}PRIVATE KEY-----");
    private static final Pattern URL = Pattern.compile("(?i)\\b(?:https?|content|file)://[^\\s<>\"']{1,2048}");
    private static final Pattern USERINFO_URI = Pattern.compile(
            "(?i)\\b(?:[a-z][a-z0-9+.-]{0,15}://)?[^/\\s:@\"'<]{1,64}:[^/\\s@\"'<]{1,128}@[^\\s<>\"']{1,512}");
    private static final Pattern EMAIL = Pattern.compile("[a-zA-Z0-9_.+-]{1,64}@[a-zA-Z0-9-]{1,128}\\.[a-zA-Z0-9-.]{1,64}");
    private static final Pattern HEADER = Pattern.compile(
            "(?im)\\b(?:authorization|proxy-authorization|cookie|set-cookie|x-api-key|x-auth-token|x-goog-api-key)[\"']?\\s*[:=][^\\r\\n]{0,2048}");
    private static final Pattern BEARER = Pattern.compile("(?i)\\b(?:bearer|basic)\\s+[^\\s,;\"']{1,2048}");
    private static final Pattern TOKEN = Pattern.compile(
            "(?i)\\b(auth_?token|access_?token|refresh_?token|id_?token|session_?token|api_?key|client_?secret|private_?key|passwd|password|secret|rapt|SAPISID|APISID|HSID|SSID|SID|NID|bearer)[\"']?\\s*[:=]\\s*(?:\"[^\"\\r\\n]{0,2048}\"|'[^'\\r\\n]{0,2048}'|[^\\s,;\"'}]{1,2048})");
    private static final Pattern JWT = Pattern.compile("\\beyJ[A-Za-z0-9_-]{4,512}\\.[A-Za-z0-9_-]{4,2048}\\.[A-Za-z0-9_-]{4,512}\\b");
    private static final Pattern GOOGLE_OAUTH = Pattern.compile("\\bya29\\.[A-Za-z0-9_.-]{20,2048}\\b");
    private static final Pattern CLOUD_AI_TOKEN = Pattern.compile(
            "\\b(?:AIza[0-9A-Za-z_-]{30,64}|sk-(?:proj-|ant-|live-|test-)?[A-Za-z0-9_-]{20,256}|(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{20,255}|github_pat_[A-Za-z0-9_]{20,255}|(?:AKIA|ASIA)[0-9A-Z]{16}|[MN][A-Za-z0-9_-]{23,28}\\.[A-Za-z0-9_-]{6}\\.[A-Za-z0-9_-]{27,64})\\b");
    private static final Pattern PATH = Pattern.compile("(?:/storage/|/sdcard/|/data/|/mnt/)[^\\r\\n<>\"]{1,1024}");
    private static final Pattern PHONE_E164 = Pattern.compile("(?<!\\w)\\+[1-9][0-9]{7,14}\\b");
    private static final Pattern UUID = Pattern.compile(
            "\\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\\b");
    private static final Pattern IPV4 = Pattern.compile(
            "(?<![vV\\d.])\\b(?:(?:25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(?:25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\b");

    private DiagnosticRedactor() {}

    public static String sanitize(String input) {
        if (input == null) return null;
        boolean preTruncated = input.length() > MAX_SCAN_CHARS;
        String work = preTruncated ? input.substring(0, MAX_SCAN_CHARS) : input;

        work = stripControlChars(work);

        if (work.indexOf("-----BEGIN ") >= 0 && work.indexOf("PRIVATE KEY-----") >= 0) {
            work = PEM_KEY.matcher(work).replaceAll("[REDACTED_PRIVATE_KEY]");
        }
        if (containsProtocolUrl(work)) {
            work = URL.matcher(work).replaceAll("[REDACTED_URL]");
        }
        if (containsUserinfoCandidate(work)) {
            work = USERINFO_URI.matcher(work).replaceAll("[REDACTED_URI_CREDENTIAL]");
        }
        if (containsEmailCandidate(work)) {
            work = EMAIL.matcher(work).replaceAll("[REDACTED_EMAIL]");
        }
        if ((work.indexOf(':') >= 0 || work.indexOf('=') >= 0) && containsHeaderKeyword(work)) {
            work = HEADER.matcher(work).replaceAll("[REDACTED_AUTH_HEADER]");
        }
        if (containsBearerKeyword(work)) {
            work = BEARER.matcher(work).replaceAll("[REDACTED_CREDENTIAL]");
        }
        if ((work.indexOf(':') >= 0 || work.indexOf('=') >= 0) && containsTokenKeyword(work)) {
            work = TOKEN.matcher(work).replaceAll("$1=[REDACTED_TOKEN]");
        }
        if (containsStoragePath(work)) {
            work = PATH.matcher(work).replaceAll("[REDACTED_PATH]");
        }
        if (containsJwtCandidate(work)) {
            work = JWT.matcher(work).replaceAll("[REDACTED_TOKEN]");
        }
        if (containsGoogleOauthCandidate(work)) {
            work = GOOGLE_OAUTH.matcher(work).replaceAll("[REDACTED_TOKEN]");
        }
        if (containsCloudAiTokenCandidate(work)) {
            work = CLOUD_AI_TOKEN.matcher(work).replaceAll("[REDACTED_TOKEN]");
        }
        if (containsPhoneCandidate(work)) {
            work = PHONE_E164.matcher(work).replaceAll("[REDACTED_PHONE]");
        }
        if (containsUuidCandidate(work)) {
            work = UUID.matcher(work).replaceAll("[REDACTED_UUID]");
        }
        if (containsIpv4Candidate(work)) {
            work = IPV4.matcher(work).replaceAll("[REDACTED_IP]");
        }

        if (work.length() > MAX_OUTPUT_CHARS) {
            return work.substring(0, MAX_OUTPUT_CHARS) + " [TRUNCATED]";
        }
        return preTruncated ? work + " [TRUNCATED]" : work;
    }

    private static boolean isStrippedControlChar(char c) {
        return (c <= '\u001F' && c != '\t' && c != '\n' && c != '\r') || c == '\u007F';
    }

    private static String stripControlChars(String s) {
        int len = s.length();
        for (int i = 0; i < len; i++) {
            if (isStrippedControlChar(s.charAt(i))) {
                StringBuilder sb = new StringBuilder(len);
                sb.append(s, 0, i);
                for (int j = i + 1; j < len; j++) {
                    char c = s.charAt(j);
                    if (!isStrippedControlChar(c)) {
                        sb.append(c);
                    }
                }
                return sb.toString();
            }
        }
        return s;
    }

    private static boolean containsProtocolUrl(String s) {
        int len = s.length();
        int idx = 0;
        while ((idx = s.indexOf("://", idx)) >= 0) {
            if (idx + 3 < len) {
                if ((idx >= 4 && (s.regionMatches(true, idx - 4, "http", 0, 4)
                        || s.regionMatches(true, idx - 4, "file", 0, 4)))
                        || (idx >= 5 && s.regionMatches(true, idx - 5, "https", 0, 5))
                        || (idx >= 7 && s.regionMatches(true, idx - 7, "content", 0, 7))) {
                    return true;
                }
            }
            idx += 3;
        }
        return false;
    }

    private static boolean containsUserinfoCandidate(String s) {
        int lastAt = s.lastIndexOf('@');
        if (lastAt < 3 || lastAt + 1 >= s.length()) {
            return false;
        }
        int firstColon = s.indexOf(':');
        return firstColon >= 1 && firstColon < lastAt - 1;
    }

    private static boolean containsEmailCandidate(String s) {
        int at = s.indexOf('@', 1);
        if (at < 1) {
            return false;
        }
        int dot = s.indexOf('.', at + 2);
        return dot >= 0 && dot + 1 < s.length();
    }

    private static boolean containsHeaderKeyword(String s) {
        int len = s.length();
        int limit = len - 6; // shortest keyword is "cookie"
        for (int i = 0; i <= limit; i++) {
            char c = s.charAt(i);
            switch (c) {
                case 'a':
                case 'A':
                    if (i + 13 <= len && (s.charAt(i + 1) | 32) == 'u'
                            && s.regionMatches(true, i, "authorization", 0, 13)) {
                        return true;
                    }
                    break;
                case 'c':
                case 'C':
                    if ((s.charAt(i + 1) | 32) == 'o'
                            && s.regionMatches(true, i, "cookie", 0, 6)) {
                        return true;
                    }
                    break;
                case 'x':
                case 'X':
                    if (s.charAt(i + 1) == '-') {
                        if ((i + 9 <= len && s.regionMatches(true, i + 2, "api-key", 0, 7))
                                || (i + 12 <= len && s.regionMatches(true, i + 2, "auth-token", 0, 10))
                                || (i + 14 <= len && s.regionMatches(true, i + 2, "goog-api-key", 0, 12))) {
                            return true;
                        }
                    }
                    break;
                default:
                    break;
            }
        }
        return false;
    }

    private static boolean containsBearerKeyword(String s) {
        int len = s.length();
        int limit = len - 7; // shortest is "basic " + 1 char
        for (int i = 0; i <= limit; i++) {
            char c = s.charAt(i);
            if (c == 'b' || c == 'B') {
                char c1 = (char) (s.charAt(i + 1) | 32);
                if (c1 == 'a') {
                    if (s.charAt(i + 5) <= ' ' && s.regionMatches(true, i, "basic", 0, 5)) {
                        return true;
                    }
                } else if (c1 == 'e') {
                    if (i + 7 <= len && s.charAt(i + 6) <= ' ' && s.regionMatches(true, i, "bearer", 0, 6)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean containsTokenKeyword(String s) {
        int len = s.length();
        int limit = len - 3; // shortest substrings are "sid", "nid", "key"
        for (int i = 0; i <= limit; i++) {
            char c = s.charAt(i);
            switch (c) {
                case 's':
                case 'S': {
                    char c1 = (char) (s.charAt(i + 1) | 32);
                    if (c1 == 'i' && (s.charAt(i + 2) | 32) == 'd') {
                        return true;
                    }
                    if (c1 == 'e' && i + 6 <= len && s.regionMatches(true, i, "secret", 0, 6)) {
                        return true;
                    }
                    break;
                }
                case 'n':
                case 'N':
                    if ((s.charAt(i + 1) | 32) == 'i' && (s.charAt(i + 2) | 32) == 'd') {
                        return true;
                    }
                    break;
                case 'k':
                case 'K':
                    if ((s.charAt(i + 1) | 32) == 'e' && (s.charAt(i + 2) | 32) == 'y') {
                        return true;
                    }
                    break;
                case 't':
                case 'T':
                    if (i + 5 <= len && (s.charAt(i + 1) | 32) == 'o'
                            && s.regionMatches(true, i, "token", 0, 5)) {
                        return true;
                    }
                    break;
                case 'p':
                case 'P':
                    if (i + 4 <= len && (s.charAt(i + 1) | 32) == 'a'
                            && s.regionMatches(true, i, "pass", 0, 4)) {
                        return true;
                    }
                    break;
                case 'r':
                case 'R':
                    if (i + 4 <= len && (s.charAt(i + 1) | 32) == 'a'
                            && s.regionMatches(true, i, "rapt", 0, 4)) {
                        return true;
                    }
                    break;
                case 'b':
                case 'B':
                    if (i + 6 <= len && (s.charAt(i + 1) | 32) == 'e'
                            && s.regionMatches(true, i, "bearer", 0, 6)) {
                        return true;
                    }
                    break;
                default:
                    break;
            }
        }
        return false;
    }

    private static boolean containsStoragePath(String s) {
        int len = s.length();
        int idx = 0;
        while ((idx = s.indexOf('/', idx)) >= 0) {
            if (idx + 1 < len) {
                char c1 = s.charAt(idx + 1);
                if (c1 == 's') {
                    if ((idx + 9 < len && s.startsWith("storage/", idx + 1))
                            || (idx + 8 < len && s.startsWith("sdcard/", idx + 1))) {
                        return true;
                    }
                } else if (c1 == 'd') {
                    if (idx + 6 < len && s.startsWith("data/", idx + 1)) {
                        return true;
                    }
                } else if (c1 == 'm') {
                    if (idx + 5 < len && s.startsWith("mnt/", idx + 1)) {
                        return true;
                    }
                }
            }
            idx++;
        }
        return false;
    }

    private static boolean containsJwtCandidate(String s) {
        int idx = s.indexOf("eyJ");
        return idx >= 0 && idx + 17 <= s.length() && s.indexOf('.', idx + 7) >= 0;
    }

    private static boolean containsGoogleOauthCandidate(String s) {
        int idx = s.indexOf("ya29.");
        return idx >= 0 && idx + 25 <= s.length();
    }

    private static boolean containsCloudAiTokenCandidate(String s) {
        int len = s.length();
        if (len < 20) {
            return false;
        }
        int idx;
        if ((idx = s.indexOf("AIza")) >= 0 && idx + 34 <= len) {
            return true;
        }
        if ((idx = s.indexOf("sk-")) >= 0 && idx + 23 <= len) {
            return true;
        }
        if ((idx = s.indexOf("AKIA")) >= 0 && idx + 20 <= len) {
            return true;
        }
        if ((idx = s.indexOf("ASIA")) >= 0 && idx + 20 <= len) {
            return true;
        }
        if ((idx = s.indexOf("github_pat_")) >= 0 && idx + 31 <= len) {
            return true;
        }
        idx = 0;
        while ((idx = s.indexOf("gh", idx)) >= 0 && idx + 24 <= len) {
            if (s.charAt(idx + 3) == '_') {
                return true;
            }
            idx += 2;
        }
        if (len >= 59) {
            int dot = 24;
            while ((dot = s.indexOf('.', dot)) >= 0 && dot + 35 <= len) {
                if (s.charAt(dot + 7) == '.') {
                    return true;
                }
                dot++;
            }
        }
        return false;
    }

    private static boolean containsPhoneCandidate(String s) {
        int len = s.length();
        int idx = 0;
        while ((idx = s.indexOf('+', idx)) >= 0 && idx + 9 <= len) {
            char c1 = s.charAt(idx + 1);
            if (c1 >= '1' && c1 <= '9') {
                boolean allDigits = true;
                for (int k = 2; k <= 8; k++) {
                    char ck = s.charAt(idx + k);
                    if (ck < '0' || ck > '9') {
                        allDigits = false;
                        break;
                    }
                }
                if (allDigits) {
                    return true;
                }
            }
            idx++;
        }
        return false;
    }

    private static boolean containsUuidCandidate(String s) {
        int len = s.length();
        if (len < 36) {
            return false;
        }
        int h1 = 8;
        while ((h1 = s.indexOf('-', h1)) >= 0 && h1 + 28 <= len) {
            if (s.charAt(h1 + 5) == '-'
                    && s.charAt(h1 + 10) == '-'
                    && s.charAt(h1 + 15) == '-'
                    && isHexDigit(s.charAt(h1 - 1))) {
                return true;
            }
            h1++;
        }
        return false;
    }

    private static boolean containsIpv4Candidate(String s) {
        int len = s.length();
        if (len < 7) {
            return false;
        }
        int dot1 = 1;
        while ((dot1 = s.indexOf('.', dot1)) >= 0 && dot1 + 5 < len) {
            if (isAsciiDigit(s.charAt(dot1 - 1)) && isAsciiDigit(s.charAt(dot1 + 1))) {
                int dot2 = findNextDotInOctetRange(s, dot1, len);
                if (dot2 >= 0 && dot2 + 3 < len && isAsciiDigit(s.charAt(dot2 + 1))) {
                    int dot3 = findNextDotInOctetRange(s, dot2, len);
                    if (dot3 >= 0 && dot3 + 1 < len && isAsciiDigit(s.charAt(dot3 + 1))) {
                        return true;
                    }
                }
            }
            dot1++;
        }
        return false;
    }

    private static int findNextDotInOctetRange(String s, int prevDot, int len) {
        int max = Math.min(prevDot + 4, len - 1);
        for (int i = prevDot + 2; i <= max; i++) {
            if (s.charAt(i) == '.') {
                return i;
            }
        }
        return -1;
    }

    private static boolean isAsciiDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isHexDigit(char c) {
        return (c >= '0' && c <= '9')
                || (c >= 'a' && c <= 'f')
                || (c >= 'A' && c <= 'F');
    }
}
